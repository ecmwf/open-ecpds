"""Create and preserve a private shared identity for local development RMI."""

import os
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


def run_keytool(*arguments):
    try:
        result = subprocess.run(["keytool", "-J-Xmx128m", "-J-XX:ActiveProcessorCount=2",
                                 *map(str, arguments)], stdout=subprocess.DEVNULL,
                                stderr=subprocess.DEVNULL, timeout=60, check=False)
    except (FileNotFoundError, subprocess.TimeoutExpired) as error:
        raise ValueError("A working JDK keytool is required for development RMI TLS") from error
    if result.returncode:
        raise ValueError("Unable to create or open the development RMI TLS stores")
