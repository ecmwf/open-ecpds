# SSH Host Keys

This directory holds the SSH server host key pairs used by the **SshPlugin** SFTP service.

## Automatic generation

If this directory contains **no private key files** when the DataMover starts, three key pairs
are generated automatically and written here:

| File | Algorithm | Notes |
|---|---|---|
| `id_ecdsa` / `id_ecdsa.pub` | ECDSA P-521 | 256-bit security |
| `id_ed25519` / `id_ed25519.pub` | Ed25519 | Preferred modern algorithm |
| `id_rsa` / `id_rsa.pub` | RSA 4096-bit | For clients requiring RSA |

Private key files are written in **OpenSSH format** with `600` permissions (owner read/write only).

## Manual key placement

You can place your own keys here before starting the service. Use the standard SSHD
identity filenames, such as `id_rsa`, `id_ecdsa` and `id_ed25519`; arbitrary
`id_*` filenames are not automatically discovered by the identity loader.
The auto-generation check skips generation when any `id_*` entry exists, excluding
`.pub` and `.tmp` entries. Ensure that a supported, readable private identity is
present rather than relying on this filename check to validate it.

## Notes

- Key files are excluded from version control via `.gitignore`; they must be provisioned on
  each host independently.
- Regeneration changes the server's public identity and requires clients to verify
  the replacement fingerprints. Preserve a protected backup of existing identities
  and perform replacement only as an explicitly approved maintenance operation.