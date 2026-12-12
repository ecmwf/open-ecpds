"""Create and preserve a private shared identity for local development RMI."""

import os
import hashlib
from pathlib import Path
import secrets
import subprocess
import tempfile


def ensure_development_rmi_tls(directory):
    target = directory / "internal-rmi"
    if target.is_symlink() or target.exists() and not target.is_dir():
        raise ValueError(f"Expected a private RMI identity directory: {target}")
    if not target.exists():
        with tempfile.TemporaryDirectory(prefix=".internal-rmi-", dir=directory) as temporary:
            path = Path(temporary)
            password = path / "password"
            password.write_text(secrets.token_hex(32) + "\n", encoding="ascii")
            password.chmod(0o600)
            identity = path / "identity.p12"
            certificate = path / "certificate.pem"
            trust = path / "trust.p12"
            run_keytool("-genkeypair", "-alias", "development", "-keyalg", "RSA", "-keysize", "3072",
                        "-dname", "CN=OpenECPDS development RMI", "-validity", "3650",
                        "-ext", "EKU=serverAuth,clientAuth", "-storetype", "PKCS12",
                        "-keystore", identity, "-storepass:file", password, "-noprompt")
            run_keytool("-exportcert", "-rfc", "-alias", "development", "-keystore", identity,
                        "-storepass:file", password, "-file", certificate)
            run_keytool("-importcert", "-noprompt", "-alias", "development", "-file", certificate,
                        "-storetype", "PKCS12", "-keystore", trust, "-storepass:file", password)
            certificate.unlink()
            identity.chmod(0o600)
            trust.chmod(0o600)
            os.rename(path, target)
    target.chmod(0o700)
    for name in ("identity.p12", "trust.p12", "password"):
        path = target / name
        if path.is_symlink() or not path.is_file():
            raise ValueError(f"Incomplete development RMI identity: {path}")
        path.chmod(0o600)
    for name in ("identity.p12", "trust.p12"):
        run_keytool("-list", "-keystore", target / name, "-storepass:file", target / "password")
    return target


def ensure_development_database_encryption(directory):
    target = directory / "database-encryption"
    marker = directory / "database-encryption.sha256"
    if marker.is_symlink() or marker.exists() and not marker.is_file():
        raise ValueError(f"Invalid development database encryption fingerprint: {marker}")
    if target.is_symlink() or target.exists() and not target.is_dir():
        raise ValueError(f"Expected a private database encryption directory: {target}")
    if not target.exists():
        if marker.exists():
            raise ValueError("Development database encryption keystore is missing; restore it from backup")
        with tempfile.TemporaryDirectory(prefix=".database-encryption-", dir=directory) as temporary:
            path = Path(temporary)
            password = secrets.token_hex(32)
            password_file = path / "password"
            password_file.write_text(password + "\n", encoding="ascii")
            password_file.chmod(0o600)
            key = path / "key.p12"
            run_keytool("-genseckey", "-alias", "database-encryption", "-keyalg", "AES", "-keysize", "256",
                        "-storetype", "PKCS12", "-keystore", key, "-storepass:file", password_file,
                        "-keypass:file", password_file)
            key.chmod(0o600)
            (path / "sha256").write_text(hashlib.sha256(key.read_bytes()).hexdigest() + "\n", encoding="ascii")
            (path / "ecmwf.properties").write_text(
                "[DevelopmentDatabaseEncryption]\n"
                "keyStore=run/etc/ecpds/development-secrets/database-encryption/key.p12\n"
                f"keyStorePassword={password}\n"
                "keyAlias=database-encryption\n", encoding="ascii")
            for name in ("sha256", "ecmwf.properties"):
                (path / name).chmod(0o600)
            os.rename(path, target)
    target.chmod(0o700)
    for name in ("key.p12", "password", "sha256", "ecmwf.properties"):
        path = target / name
        if path.is_symlink() or not path.is_file():
            raise ValueError(f"Incomplete development database encryption material: {path}")
        path.chmod(0o600)
    key = target / "key.p12"
    fingerprint = hashlib.sha256(key.read_bytes()).hexdigest()
    if (target / "sha256").read_text(encoding="ascii").strip() != fingerprint:
        raise ValueError("Development database encryption keystore changed; restore the original from backup")
    if marker.exists() and marker.read_text(encoding="ascii") != fingerprint + "\n":
        raise ValueError("Development database encryption fingerprint changed; restore it from backup")
    run_keytool("-list", "-alias", "database-encryption", "-keystore", key,
                "-storepass:file", target / "password")
    password = (target / "password").read_text(encoding="ascii").strip()
    expected = ("[DevelopmentDatabaseEncryption]\n"
                "keyStore=run/etc/ecpds/development-secrets/database-encryption/key.p12\n"
                f"keyStorePassword={password}\n"
                "keyAlias=database-encryption\n")
    if (target / "ecmwf.properties").read_text(encoding="ascii") != expected:
        raise ValueError("Development database encryption configuration is inconsistent")
    if not marker.exists():
        descriptor = os.open(marker, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        with os.fdopen(descriptor, "w", encoding="ascii") as output:
            output.write(fingerprint + "\n")
    marker.chmod(0o600)
    return target


def run_keytool(*arguments):
    try:
        result = subprocess.run(["keytool", "-J-Xmx128m", "-J-XX:ActiveProcessorCount=2",
                                 *map(str, arguments)], stdout=subprocess.DEVNULL,
                                stderr=subprocess.DEVNULL, timeout=60, check=False)
    except (FileNotFoundError, subprocess.TimeoutExpired) as error:
        raise ValueError("A working JDK keytool is required for development credential stores") from error
    if result.returncode:
        raise ValueError("Unable to create or open a development credential store")
