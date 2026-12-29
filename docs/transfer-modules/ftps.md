# FTPS Transfer Module

!!! info
    All options use the `ftps.` prefix. The module supports plain **FTP**, implicit **FTPS** (TLS from the start) and explicit **FTPES** (STARTTLS). Choose the mode with `ftps.connectionType`. Options are written one `key=value` pair per line in the Host's option editor (see [Option syntax](index.md#option-syntax) for the notation of durations, byte sizes and booleans). The module also accepts the [ECtrans common options](ectrans.md) (`ectrans.*`). The Host *Login* and *Password* provide the default credentials but can be overridden with `ftps.login` / `ftps.password`.

## Minimal configuration

**Required (set in the Host form, not in the Properties):** *Hostname/IP*, *Login*, *Password* and a *Directory*. The
Host's **Transfer Method** must use the `ftps` module. Set `ftps.connectionType` to `FTPES` (explicit TLS) or `FTPS`
(implicit TLS, usually port 990); the default `FTP` sends data without encryption. For implicit TLS:

```properties
ftps.connectionType = "FTPS"
ftps.port = "990"
ftps.passive = "true"
```

## Connection

### Basic connection

| Option | Default | Description |
|---|---|---|
| `ftps.port` | `21` | Remote TCP port. Servers usually listen on 21 for `FTP` and `FTPES`, and on 990 for `FTPS` (implicit TLS) |
| `ftps.login` | *from host* | FTP username |
| `ftps.password` | *from host* | FTP password |
| `ftps.connectionType` | `FTP` | Protocol variant: `FTP` (plain), `FTPS` (implicit TLS), `FTPES` (explicit TLS / STARTTLS) |
| `ftps.passive` | `false` | `true` = passive mode (the Data Mover opens the data connection to the server). `false` = active mode (the server connects back to the Data Mover) |
| `ftps.listenAddress` | *none* | IP address that the Data Mover announces to the server for active-mode data connections. When it is `0.0.0.0` or `::`, the local address of the control connection is announced. Not used in passive mode. When unset, the client library chooses the address |
| `ftps.cwd` | *from host path* | Remote directory to change to after login. When unset, the Host *Directory* field is used |
| `ftps.connectionTimeOut` | `1m` | Maximum time to open the TCP connection to the server |
| `ftps.readTimeOut` | `1m` | Maximum time to wait for data on the control and data connections |
| `ftps.closeTimeOut` | `1m` | Maximum time to wait while closing the connection |
| `ftps.keepAlive` | `0` | How long an idle connection is kept in a cache for reuse by the next transfer (for example `30s`, `1m`). `0` disables caching |
| `ftps.useNoop` | `0` | Interval at which NOOP commands are sent on a cached idle connection to keep it open (for example `30s`). `0` disables it. Only useful together with `ftps.keepAlive` |
| `ftps.sendBuffSize` | *OS default* | TCP send buffer size (for example `256KB`). When unset, the operating system default is used |
| `ftps.receiveBuffSize` | *OS default* | TCP receive buffer size (for example `256KB`). When unset, the operating system default is used |

## TLS / Security

### Delivery trace

Each failed attempt records a bounded **delivery trace** (host option
`ectrans.trace`: `failures` by default, `all`, `off`): the control commands in
order (`PASS` and `ACCT` masked), each reply with its time, the data mode and the
control connection, the **TLS protocol, cipher suite and server certificate**
(subject, issuer, validity) once the secure channel is up, the steps, how the
attempt ended and the socket statistics. A failed handshake keeps its cause, for
example `PKIX path building failed` for a certificate the Mover does not trust.
It is stored for 14 days, shown on the Monitor data transfer page and read with
the MCP tool `ecpds_get_delivery_trace`.

### TLS settings

Only relevant when `ftps.connectionType` is `FTPS` or `FTPES`.

FTPS requests a private data channel (`PROT P`). The connection fails if the
server does not accept it; there is no automatic clear-data fallback.

| Option | Default | Description |
|---|---|---|
| `ftps.protocol` | `TLS` | Java SSL/TLS protocol name (for example `TLS`, `TLSv1.2`, `TLSv1.3`). Only used when `ftps.strict` is `false`; with `ftps.strict=true` the Java default TLS settings are used |
| `ftps.strict` | `false` | When `false`, any server certificate is accepted (no validation). When `true`, the certificate chain must be trusted by the Java default trust store of the Data Mover |

!!! warning
    Leaving `ftps.strict=false` (the default) disables certificate validation.
    Set it to `true` to validate the certificate chain. Ordinary transfers do
    not verify the server hostname, so chain validation alone does not prevent
    all man-in-the-middle attacks.

## Transfer

### File transfer behaviour

| Option | Default | Description |
|---|---|---|
| `ftps.usetmp` | `true` | Upload to a temporary name and rename the file to its final name when the upload is complete. The temporary name is the final name with `ftps.prefix` and `ftps.suffix` added; when both are empty (and `ftps.mksuffix` is `false`) the suffix `.tmp` is used |
| `ftps.useAppend` | `false` | Use `APPE` (append) instead of `STOR` for uploads |
| `ftps.mkdirs` | `true` | Create the remote directories (with `MKD`, one path component at a time) when they do not exist |
| `ftps.prefix` | *empty* | Text added before the file name to build the temporary name. Only used when `ftps.usetmp` is `true` |
| `ftps.suffix` | *empty* | Text added after the file name to build the temporary name. Only used when `ftps.usetmp` is `true` |
| `ftps.mksuffix` | `false` | Use a temporary suffix made of a dot and three random characters (for example `.k3x`), so that each upload has its own temporary name. Replaces `ftps.suffix`, unless `ftps.usesuffix` is `true` |
| `ftps.usesuffix` | `false` | Only used with `ftps.mksuffix`. When `true`, the value of `ftps.suffix` is added after the random suffix |
| `ftps.usecleanpath` | `false` | Clean the remote path of each directory the Data Mover creates: backslashes become `/`, repeated slashes are collapsed and a trailing slash is removed |
| `ftps.deleteOnRename` | `true` | Delete an existing file with the final name before renaming the temporary file to it (avoids rename failures when the target exists) |
| `ftps.ignoreCheck` | `true` | When `true`, the size of the uploaded file is not verified. When `false`, the Data Mover asks the server for the file size after the upload and fails the transfer if it differs from the number of bytes sent |
| `ftps.ignoreDelete` | `true` | When `true`, nothing is deleted before an upload. When `false`, an existing file with the temporary name, and an existing checksum sidecar file, are deleted first (errors from these deletions are ignored) |
| `ftps.md5Ext` | `.md5` | Extension used for the checksum sidecar file when `ectrans.checksumAlgorithm` is `MD5` (default) and `ectrans.checksumExt` is not set. For other algorithms, or to override regardless of algorithm, use `ectrans.checksumExt` (see [ECtrans Common Options](ectrans.md)) |

## Paths

### Directory creation

| Option | Default | Description |
|---|---|---|
| `ftps.mkdirsCmdIndex` | `0` | Selects the path components for which `ftps.preMkdirsCmd` and `ftps.postMkdirsCmd` run. A positive value N selects the first N components, a negative value -N selects the last N components, `0` (the default) runs the commands for none |
| `ftps.preMkdirsCmd` | *empty* | FTP command(s) sent before creating each selected directory (separated by `;`). `$dirname` is replaced by the directory path and `$uid` by the FTP login |
| `ftps.postMkdirsCmd` | *empty* | FTP command(s) sent after creating each selected directory (separated by `;`). Same placeholders as `ftps.preMkdirsCmd` |
| `ftps.ignoreMkdirsCmdErrors` | `false` | Continue even if the pre or post mkdirs commands return an error |

## Hooks

### FTP command hooks

Each option accepts one or more raw FTP commands separated by `;`. Commands are sent over the control channel at the indicated point. In the file hooks (`prePutCmd`, `postPutCmd`, `preGetCmd`, `postGetCmd`) the text `$filename` is replaced by the name of the remote file. Hook commands are sent as raw FTP commands, so a syntax error can abort the transfer.

| Option | When |
|---|---|
| `ftps.postConnectCmd` | Immediately after login |
| `ftps.preCloseCmd` | Before closing the control connection |
| `ftps.prePutCmd` | Before each file upload |
| `ftps.postPutCmd` | After each successful upload |
| `ftps.preGetCmd` | Before each file download |
| `ftps.postGetCmd` | After each successful download |

### Example

```properties
ftps.connectionType = "FTPES"
ftps.passive = "true"
ftps.usetmp = "true"
ftps.mkdirs = "true"
ftps.postConnectCmd = "OPTS UTF8 ON"
```

## Related

- [Transfer Modules overview](index.md)
- [Hosts & Transfer Methods](../concepts/entities.md)
