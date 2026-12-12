#!/usr/bin/env python3
"""Prepare private, persistent credentials for the local Compose and IDE profiles."""

import argparse
import errno
import fcntl
import getpass
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import socket
import subprocess
import sys
import tempfile
import warnings

from dev_rmi_tls import ensure_development_database_encryption, ensure_development_rmi_tls


ROOT = Path(__file__).resolve().parents[1]
DIRECTORY = ROOT / "run/etc/ecpds/development-secrets"
NAMES = (
    "MYSQL_ROOT_PASSWORD", "KEYSTORE_PASSWORD", "RCC_SHARED_SECRET",
    "CLI_SHARED_SECRET", "JOLOKIA_PASSWORD", "HAWTIO_PASSWORD", "DEVELOPMENT_API_SECRET",
)
KEYSTORE_SERVICES = ("monitor", "mover")
ACCOUNT_NAMES = ("admin", "monitor", "operator", "test")
RUNTIME_DIRECTORIES = tuple(
    ROOT / f"run/var/{kind}/ecpds/{service}"
    for kind, services in (("lib", ("database", "master", "mover")),
                           ("log", ("master", "monitor", "mover")),
                           ("tmp", ("master", "monitor", "mover")))
    for service in services
)


def database_exists():
    data = ROOT / "run/var/lib/ecpds/database"
    return data.is_symlink() or data.exists() and (
        not data.is_dir() or any(path.name != ".gitignore" for path in data.iterdir()))


def account_hasher():
    try:
        from argon2 import PasswordHasher, Type
    except ImportError:
        advice = ("Install it with: " if os.getenv("IN_DEV_CONTAINER") == "true" else
                  "Run make dev-secrets inside the development container, or install it with: ")
        raise ValueError("Missing dependency: argon2-cffi (required to generate account passwords). "
                         + advice +
                         "python3 -m pip install -r .devcontainer/requirements-dev-secrets.txt") from None
    return PasswordHasher(time_cost=2, memory_cost=19456, parallelism=1,
                          hash_len=32, salt_len=16, type=Type.ID)


def generate_accounts():
    hasher = account_hasher()
    accounts = {}
    for name in ACCOUNT_NAMES:
        password = secrets.token_urlsafe(18)
        accounts[name] = {"password": password, "hash": hasher.hash(password)}
    return accounts


def account_outputs(accounts):
    sql = DIRECTORY / "initial-accounts.sql"
    if accounts is None:
        return {sql: ""}
    if not isinstance(accounts, dict) or set(accounts) != set(ACCOUNT_NAMES):
        raise ValueError("Invalid saved initial account credentials")
    for account in accounts.values():
        if (not isinstance(account, dict)
                or not isinstance(account.get("password"), str)
                or not re.fullmatch(r"[A-Za-z0-9_-]{24}", account["password"])
                or not isinstance(account.get("hash"), str)
                or not re.fullmatch(r"\$argon2id\$v=19\$m=19456,t=2,p=1\$[A-Za-z0-9+/]{22}\$[A-Za-z0-9+/]{43}",
                                    account["hash"])):
            raise ValueError("Invalid saved initial account credentials")
    statements = ["USE ecpds;", "START TRANSACTION;"]
    for name in ("admin", "monitor", "operator"):
        statements.append("UPDATE WEB_USER SET WEU_PASSWORD=NULL, "
                          f"WEU_PASSWORD_HASH='{accounts[name]['hash']}' WHERE WEU_ID='{name}';")
    statements.append("UPDATE INCOMING_USER SET INU_PASSWORD=NULL, "
                      f"INU_PASSWORD_HASH='{accounts['test']['hash']}' WHERE INU_ID='test';")
    statements.append("COMMIT;")
    return {
        DIRECTORY / "initial-accounts": "".join(f"{name}={accounts[name]['password']}\n" for name in ACCOUNT_NAMES),
        sql: "\n".join(statements) + "\n",
    }


def check_service_pids(services):
    for service in services:
        pidfile = ROOT / f"run/var/tmp/ecpds/{service}/{service}.pid"
        if pidfile.is_symlink():
            raise ValueError(f"Cannot verify service PID file: {pidfile}")
        if pidfile.exists():
            try:
                pid = int(pidfile.read_text().strip())
                if pid <= 0:
                    raise ValueError()
            except ValueError:
                raise ValueError(f"Cannot verify service PID file: {pidfile}") from None
            try:
                os.kill(pid, 0)
            except ProcessLookupError:
                continue
            except PermissionError:
                pass
            raise ValueError(f"Stop {service} before regenerating development credentials (PID {pid})")


def check_empty_database():
    if database_exists():
        raise ValueError("Existing development database data prevents credential regeneration. "
                         "Stop all services, back up any data you need, and prepare an empty development "
                         "database directory, or run make dev-secrets interactively to explicitly reset runtime data. "
                         "No database data has been deleted.")


def check_runtime_path(path, allow_leaf_link=False):
    if not path.is_relative_to(ROOT) or path == ROOT:
        raise ValueError(f"Runtime cleanup path is outside the checkout: {path}")
    for parent in (path, *path.parents):
        if parent == ROOT:
            break
        if parent.is_symlink() and (parent != path or not allow_leaf_link):
            raise ValueError(f"Refusing runtime cleanup through a symbolic link: {parent}")


def runtime_cleanup_paths():
    paths = []

    def collect(directory):
        preserved = False
        for path in sorted(directory.iterdir()):
            check_runtime_path(path, allow_leaf_link=True)
            if path.name == ".gitignore":
                if path.is_symlink() or not path.is_file():
                    raise ValueError(f"Expected a regular runtime placeholder: {path}")
                preserved = True
            elif not path.is_symlink() and path.is_dir():
                if collect(path):
                    preserved = True
                else:
                    paths.append(path)
            else:
                paths.append(path)
        return preserved

    for directory in RUNTIME_DIRECTORIES:
        check_runtime_path(directory)
        if directory.exists():
            if not directory.is_dir():
                raise ValueError(f"Expected a runtime directory: {directory}")
            collect(directory)
    return paths


def confirm_runtime_reset(paths):
    if not paths:
        return
    print("WARNING: Full local runtime reset permanently deletes the database (including all "
          "configuration and file/transfer records), Master/Mover stored data, logs and temporary files.")
    print("Runtime directories to clear (relative to the project root):\n"
          + "\n".join(f"  {path.relative_to(ROOT)}" for path in RUNTIME_DIRECTORIES))
    print("Runtime data is NOT backed up. Back up anything you need before continuing. "
          "Build outputs, images, configuration files and registration/encryption credentials are preserved.")
    if input("Type RESET to permanently delete local runtime data and regenerate credentials (anything else cancels): ") != "RESET":
        raise ValueError("Runtime reset cancelled; no runtime data has been deleted")


def cleanup_runtime_data(paths):
    if runtime_cleanup_paths() != paths:
        raise ValueError("Runtime data changed during confirmation; retry with all services stopped")
    for path in paths:
        check_runtime_path(path, allow_leaf_link=True)
        if not path.is_symlink() and path.is_dir():
            path.rmdir()
        else:
            path.unlink()


def choose_existing_credentials(options, existing_database):
    if not sys.stdin.isatty():
        print("No interactive terminal: keeping existing credentials. "
              "Run make dev-secrets in a terminal to choose regeneration.")
        return
    print("Existing development setup found.")
    if existing_database:
        print("Database data is present. Existing account passwords will not be changed; "
              "regeneration will offer a separately confirmed full runtime reset.")
    print("1. Keep current credentials (default)\n"
          "2. Regenerate all managed credentials (offers runtime reset if data remains; services must be stopped)\n"
          "3. Cancel")
    choice = input("Choice [1]: ").strip()
    if choice in ("", "1"):
        return
    if choice != "2":
        raise ValueError("Development credential setup cancelled")
    account_hasher()
    print("This replaces managed runtime, database and initial account passwords. "
          "Existing credentials and TLS material will be backed up. "
          "Any runtime data deletion requires a separate RESET confirmation.")
    if os.getenv("IN_DEV_CONTAINER") == "true":
        print("Stop all OpenECPDS services running in Eclipse on the host. "
              "The development container cannot verify host IDE processes.")
    if input("Type REGENERATE to confirm all OpenECPDS Eclipse services and application/database containers are stopped: ") != "REGENERATE":
        raise ValueError("Development credential regeneration cancelled")
    options.regenerate = True
    options.services_stopped = True
    options.offer_runtime_reset = True


def check_regeneration(options, allow_runtime_reset=False):
    if not options.services_stopped:
        raise ValueError("Stop all IDE/container application and database services, then use "
                         "--regenerate --services-stopped to acknowledge they are stopped")
    in_dev_container = os.getenv("IN_DEV_CONTAINER") == "true"
    if not in_dev_container:
        check_service_pids(("master", "monitor", "mover", "database", "hawtio"))
    engine = shutil.which("podman") or shutil.which("docker")
    if engine is None:
        raise ValueError("Docker or Podman is required to verify stopped development containers")
    try:
        result = subprocess.run([engine, "ps", "--format", "{{.Names}}"],
                                capture_output=True, text=True, timeout=15)
    except subprocess.TimeoutExpired:
        raise ValueError("Cannot verify stopped containers: container engine timed out") from None
    if result.returncode:
        raise ValueError("Cannot verify stopped containers: check the Docker/Podman connection")
    running = set(result.stdout.splitlines()) & {"master", "monitor", "mover", "database", "hawtio"}
    if running:
        raise ValueError("Stop development containers before regeneration: " + ", ".join(sorted(running)))
    if not in_dev_container:
        jps = shutil.which("jps")
        if jps is None:
            raise ValueError("The JDK's jps command is required to verify stopped IDE services")
        try:
            result = subprocess.run([jps, "-l"], capture_output=True, text=True, timeout=15)
        except subprocess.TimeoutExpired:
            raise ValueError("Cannot verify stopped IDE services: jps timed out") from None
        if result.returncode:
            raise ValueError("Cannot verify stopped IDE services: jps failed")
        for line in result.stdout.splitlines():
            process = line.split()
            if len(process) >= 2 and (process[1] == "ecmwf.common.starter.Starter"
                                      or process[1].startswith("ecmwf.ecpds.")):
                raise ValueError(f"Stop the IDE/application JVM before regeneration (PID {process[0]})")
    configuration = ROOT / "run/etc/ecpds/database/mysqld.cnf"
    match = re.search(r"(?m)^\s*port\s*=\s*(\d+)\s*$",
                      configuration.read_text() if configuration.exists() else "")
    port = int(match.group(1)) if match else 3309
    if not 1 <= port <= 65535:
        raise ValueError("Invalid development database port")
    for host in ("127.0.0.1", "::1"):
        try:
            connection = socket.create_connection((host, port), timeout=0.5)
        except OSError as error:
            if error.errno in (errno.ECONNREFUSED, errno.EAFNOSUPPORT, errno.EADDRNOTAVAIL, errno.ENETUNREACH):
                continue
            raise ValueError(f"Cannot verify the database is stopped on {host}:{port}") from None
        connection.close()
        raise ValueError(f"Stop the database: a service is listening on {host}:{port}; "
                         "regeneration requires all application/database services stopped and an empty database")
    if not allow_runtime_reset:
        check_empty_database()


def write_private(path, content):
    if path.is_symlink() or path.exists() and not path.is_file():
        raise ValueError(f"Expected a regular credential file: {path}")
    descriptor, temporary = tempfile.mkstemp(prefix=".credentials-", dir=DIRECTORY)
    try:
        with os.fdopen(descriptor, "w", encoding="utf-8") as output:
            output.write(content)
        os.replace(temporary, path)
    finally:
        if os.path.exists(temporary):
            os.unlink(temporary)


def validate_values(values):
    for name in (*NAMES, "JOLOKIA_USER", "HAWTIO_USER"):
        value = values.get(name)
        if not isinstance(value, str) or not re.fullmatch(r"[A-Za-z0-9._~!@%+/=-]+", value):
            raise ValueError(f"{name} must be nonempty and contain only letters, digits or ._~!@%+/=-")


def existing_keystores():
    paths = []
    for service in KEYSTORE_SERVICES:
        key = ROOT / f"run/etc/ecpds/{service}/ecpds-{service}.pfx"
        for path in (key, key.with_name(key.name + ".pending")):
            if path.is_symlink() or path.parent.is_symlink() or path.exists() and not path.is_file():
                raise ValueError(f"Expected a regular development TLS keystore: {path}")
            if path.exists():
                paths.append(path)
    return paths


def validate_keystores(paths, password):
    descriptor, temporary = tempfile.mkstemp(prefix=".keystore-password-", dir=DIRECTORY)
    try:
        with os.fdopen(descriptor, "w", encoding="utf-8") as output:
            output.write(password + "\n")
        environment = {name: value for name, value in os.environ.items()
                       if name in ("PATH", "HOME", "JAVA_HOME", "LANG", "LC_ALL")}
        for path in paths:
            try:
                result = subprocess.run(
                    ["keytool", "-J-Xmx128m", "-J-XX:ActiveProcessorCount=2", "-list",
                     "-keystore", str(path), "-storepass:file", temporary],
                    stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, env=environment, timeout=30)
            except FileNotFoundError:
                raise ValueError("keytool from a JDK is required to validate existing keystores") from None
            except subprocess.TimeoutExpired:
                raise ValueError(f"Timed out validating development TLS keystore: {path}") from None
            if result.returncode:
                raise ValueError(f"Cannot open development TLS keystore with the supplied password: {path}")
    finally:
        os.unlink(temporary)


def confirm_recreation(paths, acknowledged):
    print("Recreating development TLS keystores changes certificates and private keys.")
    print("Original keystores and any pending TLS keys will be backed up; encryption keys are not reset.")
    if not acknowledged:
        if not sys.stdin.isatty():
            raise ValueError("Stop the affected IDE/container services, then use "
                             "--recreate-keystores --services-stopped to acknowledge they are stopped")
        if input("Type RECREATE to confirm all affected IDE/container services are stopped: ") != "RECREATE":
            raise ValueError("Development keystore setup cancelled")
    check_service_pids(sorted({path.parent.name for path in paths}))


def restore_keystores(moved):
    for original, backup, mode in reversed(moved):
        if original.exists() or original.is_symlink():
            raise ValueError(f"Cannot restore {original}: a new file exists; original retained at {backup}")
        backup.rename(original)
        original.chmod(mode)


def backup_keystores(paths):
    parent = DIRECTORY / "keystore-backups"
    if parent.is_symlink() or parent.exists() and not parent.is_dir():
        raise ValueError(f"Expected a private keystore backup directory: {parent}")
    parent.mkdir(mode=0o700, exist_ok=True)
    parent.chmod(0o700)
    backup = Path(tempfile.mkdtemp(prefix="keystores-", dir=parent))
    moved = []
    try:
        for path in paths:
            mode = path.stat().st_mode & 0o777
            target = backup / path.name
            path.rename(target)
            moved.append((path, target, mode))
            target.chmod(0o600)
    except BaseException:
        restore_keystores(moved)
        raise
    return backup, moved


def prepare(options):
    state = DIRECTORY / "secrets.json"
    if state.is_symlink() or state.exists() and not state.is_file():
        raise ValueError("Development credential state must be a regular file")
    initialized = state.exists()
    existing_database = database_exists()
    explicit_regeneration = getattr(options, "regenerate", False)
    if (getattr(options, "interactive", False) and (initialized or existing_database)
            and not explicit_regeneration and not options.recreate_keystores):
        choose_existing_credentials(options, existing_database)
    regenerate = getattr(options, "regenerate", False)
    offer_reset = getattr(options, "offer_runtime_reset", False) and sys.stdin.isatty()
    reset_paths = []
    if regenerate:
        if (os.getenv("IN_DEV_CONTAINER") == "true"
                and (explicit_regeneration or not getattr(options, "interactive", False))):
            print("Stop all OpenECPDS services running in Eclipse on the host. "
                  "The development container cannot verify host IDE processes.")
        check_regeneration(options, allow_runtime_reset=offer_reset)
        if offer_reset:
            reset_paths = runtime_cleanup_paths()
            confirm_runtime_reset(reset_paths)
            if reset_paths:
                existing_database = False
    saved = None
    if initialized:
        state.chmod(0o600)
        saved = json.loads(state.read_text(encoding="utf-8"))
        if not isinstance(saved, dict):
            raise ValueError("Invalid development credential state")
    if initialized and not regenerate:
        values = dict(saved)
    else:
        if existing_database and not os.getenv("MYSQL_ROOT_PASSWORD"):
            raise ValueError("Existing database: set MYSQL_ROOT_PASSWORD to its current root password before setup")
        values = {name: (None if regenerate else os.getenv(name)) or secrets.token_hex(32) for name in NAMES}
        values["JOLOKIA_USER"] = os.getenv("JOLOKIA_USER") or (saved or {}).get("JOLOKIA_USER") or "jolokia"
        values["HAWTIO_USER"] = os.getenv("HAWTIO_USER") or (saved or {}).get("HAWTIO_USER") or "hawtio"

    validate_values(values)
    recreate = options.recreate_keystores or regenerate
    paths = existing_keystores() if not initialized or recreate else []
    if paths and not initialized and not recreate and not os.getenv("KEYSTORE_PASSWORD"):
        if not sys.stdin.isatty():
            raise ValueError("Existing keystore: set KEYSTORE_PASSWORD to its current password before setup, "
                             "or run make dev-secrets interactively")
        print("Existing development TLS keystores (relative to the project root):\n"
              + "\n".join(f"  {path.relative_to(ROOT)}" for path in paths))
        print("1. Keep keystores and enter their current password\n2. Back up and recreate keystores\n3. Cancel")
        choice = input("Choice [1]: ").strip()
        if choice in ("", "1"):
            with warnings.catch_warnings():
                warnings.simplefilter("error", getpass.GetPassWarning)
                try:
                    values["KEYSTORE_PASSWORD"] = getpass.getpass("Current keystore password: ")
                except getpass.GetPassWarning:
                    raise ValueError("Cannot read a password with terminal echo disabled") from None
            validate_values(values)
        elif choice == "2":
            recreate = True
        else:
            raise ValueError("Development keystore setup cancelled")
    if paths:
        if recreate:
            confirm_recreation(paths, options.services_stopped)
        elif not initialized:
            validate_keystores(paths, values["KEYSTORE_PASSWORD"])
    runtime = {name: values[name] for name in (*NAMES, "JOLOKIA_USER", "HAWTIO_USER")}
    accounts = values.get("INITIAL_ACCOUNTS")
    if accounts is None and not existing_database:
        accounts = generate_accounts()
        values["INITIAL_ACCOUNTS"] = accounts
    outputs = account_outputs(accounts)
    if initialized and values != saved:
        outputs[state] = json.dumps(values) + "\n"
    outputs[DIRECTORY / "compose.env"] = "".join(f"{name}='{value}'\n" for name, value in runtime.items())
    for service, port in (("master", 2062), ("monitor", 3062), ("mover", 4062)):
        arguments = [
            f"-Dkeystore.password={values['KEYSTORE_PASSWORD']}",
            f"-Drccsharedsecret.value={values['RCC_SHARED_SECRET']}",
            f"-Dclisharedsecret.value={values['CLI_SHARED_SECRET']}",
            f"-Ddevelopment.api.secret={values['DEVELOPMENT_API_SECRET']}",
            "-javaagent:lib/agents/jolokia-agent-jvm-javaagent.jar="
            f"port={port},host=127.0.0.1,user={values['JOLOKIA_USER']},password={values['JOLOKIA_PASSWORD']}",
        ]
        outputs[DIRECTORY / f"{service}.args"] = "\n".join(arguments) + "\n"
    if regenerate:
        database_password = ROOT / "run/etc/ecpds/master/development-database-password"
        if database_password.parent.is_symlink():
            raise ValueError("Development Master configuration directory must not be a symbolic link")
        database_password.parent.mkdir(parents=True, exist_ok=True)
        outputs[database_password] = secrets.token_hex(32)
    previous = {}
    for path in outputs:
        if path.is_symlink() or path.exists() and not path.is_file():
            raise ValueError(f"Expected a regular credential file: {path}")
        previous[path] = path.read_text(encoding="utf-8") if path.exists() else None
    moved, written, created_state = [], [], False
    backup = None
    cleanup_started = False
    try:
        ensure_development_rmi_tls(DIRECTORY)
        ensure_development_database_encryption(DIRECTORY)
        if reset_paths:
            check_regeneration(options, allow_runtime_reset=True)
        if (paths and recreate) or regenerate:
            backup, moved = backup_keystores(paths)
            if regenerate:
                for path, content in previous.items():
                    if content is not None:
                        write_private(backup / path.name, content)
        if reset_paths:
            cleanup_started = True
            cleanup_runtime_data(reset_paths)
            check_empty_database()
        if not initialized:
            descriptor = os.open(state, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
            created_state = True
            with os.fdopen(descriptor, "w", encoding="utf-8") as output:
                json.dump(values, output)
                output.write("\n")
        for path, content in outputs.items():
            write_private(path, content)
            written.append(path)
    except BaseException:
        if cleanup_started:
            print("WARNING: Runtime reset may already have deleted data and cannot be undone. "
                  "Keep services stopped until setup is repaired.", file=sys.stderr)
        try:
            for path in reversed(written):
                if previous[path] is None:
                    path.unlink()
                else:
                    write_private(path, previous[path])
        finally:
            try:
                if created_state:
                    state.unlink()
            finally:
                restore_keystores(moved)
        raise
    if backup is not None:
        print(f"Original development {'credentials and TLS material' if regenerate else 'TLS material'} "
              f"backed up in {backup.relative_to(ROOT)} (private; relative to the project root).")
        print("Replacement self-signed certificates will be generated on the next service start.")
    if reset_paths:
        print("Local runtime data reset. No images or build outputs were removed. "
              "Run make start-db before relaunching application services.")
    print(f"Development credentials ready in {DIRECTORY.relative_to(ROOT)} "
          f"(private; relative to the project root; "
          f"{'credentials regenerated' if regenerate else 'existing values preserved'}).")
    print("Database encryption key is preserved in "
          f"{(DIRECTORY / 'database-encryption').relative_to(ROOT)} (private; back it up separately).")
    if accounts is not None:
        print(f"Initial Monitor accounts (admin, monitor, operator) and Data Portal account (test): "
              f"{(DIRECTORY / 'initial-accounts').relative_to(ROOT)} "
              "(private; relative to the project root; first database initialization only).")
    if existing_database:
        print("WARNING: Existing development database detected. Account passwords are NOT changed; "
              "saved initial credentials may not match current passwords. Changing passwords does not "
              "require deleting the database. For a full disposable reset, stop all services and back up "
              "any data you need, then run make dev-secrets in a terminal, choose Regenerate, and explicitly "
              "confirm the runtime reset BEFORE starting the new database.")


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("--interactive", action="store_true",
                        help="offer preserving setup or confirmed regeneration/runtime reset when a terminal is available")
    parser.add_argument("--recreate-keystores", action="store_true",
                        help="back up development TLS keystores for regeneration on the next service start")
    parser.add_argument("--services-stopped", action="store_true",
                        help="acknowledge that affected IDE/container services have been stopped")
    parser.add_argument("--regenerate", action="store_true",
                        help="replace all managed development credentials; requires stopped services and an empty database")
    arguments = parser.parse_args()
    if arguments.services_stopped and not (arguments.recreate_keystores or arguments.regenerate):
        parser.error("--services-stopped requires --recreate-keystores or --regenerate")
    if DIRECTORY.is_symlink():
        raise ValueError("Development credential directory must not be a symbolic link")
    DIRECTORY.mkdir(parents=True, mode=0o700, exist_ok=True)
    DIRECTORY.chmod(0o700)
    lockpath = DIRECTORY / ".setup.lock"
    if lockpath.is_symlink() or lockpath.exists() and not lockpath.is_file():
        raise ValueError(f"Expected a regular setup lock: {lockpath}")
    descriptor = os.open(lockpath, os.O_CREAT | os.O_RDWR | getattr(os, "O_NOFOLLOW", 0), 0o600)
    with os.fdopen(descriptor, "r+") as lock:
        os.fchmod(lock.fileno(), 0o600)
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            raise ValueError("Development credential setup is already running") from None
        prepare(arguments)


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, json.JSONDecodeError) as error:
        print(f"Cannot prepare development credentials: {error}", file=sys.stderr)
        sys.exit(1)
    except (EOFError, KeyboardInterrupt):
        print("Development credential setup cancelled.", file=sys.stderr)
        sys.exit(1)
