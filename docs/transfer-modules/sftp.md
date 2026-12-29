# SFTP Transfer Module

!!! info
    All options use the `sftp.` prefix. The Host *Login* and *Password* fields provide default credentials but can be overridden with `sftp.login` and `sftp.password`. Key-based authentication is also supported via `sftp.privateKey` or `sftp.privateKeyFile`.
    The module uses the JSch library (a Java implementation of SSH), so algorithm names are JSch names (for example `aes256-ctr`).
    Options are written one `key=value` pair per line in the Host's option editor (see [Option syntax](index.md#option-syntax) for the notation of durations, byte sizes and booleans).
    The module also accepts the [ECtrans common options](ectrans.md) (`ectrans.*`).

## Delivery trace

Each failed attempt records a bounded **delivery trace** (host option
`ectrans.trace`: `failures` by default, `all`, `off`): the host and port the
module connected to, the messages the SSH library reports during the handshake
(the SSH version strings of both sides, the algorithms that were negotiated, the
authentication methods the server offered, the ones the module tried and the one
that succeeded), the steps of the module with their timing, the cause of a failed
connection, how the attempt ended and the socket statistics. Passwords,
passphrases, tokens and private keys are never recorded. It is stored for 14 days,
shown on the Monitor data transfer page and read with the MCP tool
`ecpds_get_delivery_trace`. Connections used for password rotation checks are
never traced.

## Minimal configuration

**Required (set in the Host form, not in the Properties):** *Hostname/IP* (the SSH server), *Login*, and either a
*Password* or a private key (`sftp.privateKey` or `sftp.privateKeyFile`), plus a *Directory*. The Host's
**Transfer Method** must use the `sftp` module. No `sftp.*` option is required: every option has a default.

Password authentication needs no option at all. For key authentication, add to **Options → Properties**:

```properties
sftp.privateKeyFile = "/etc/ecpds/keys/feed_ed25519"
sftp.fingerPrint = "SHA256:abc...your-server-key-fingerprint"
```

`sftp.fingerPrint` pins the server's host key (see [Host key verification](#host-key-verification)); without it the
module does not check the identity of the server.

## Connection

### Basic connection

| Option | Default | Description |
|---|---|---|
| `sftp.port` | `22` | Remote SSH/SFTP port |
| `sftp.login` | *from host* | SSH username |
| `sftp.password` | *from host* | SSH password (used if no private key is set) |
| `sftp.listenAddress` | *none* | Local IP address of the Data Mover to bind the outgoing connection to. When unset, the operating system chooses the address |

### Timeouts & keep-alive

| Option | Default | Description |
|---|---|---|
| `sftp.sessionTimeOut` | `1m` | Maximum time to wait for data from the server on the SSH connection. When it elapses, the operation fails |
| `sftp.connectTimeOut` | `30s` | Maximum time to open the connection and complete the SSH handshake |
| `sftp.serverAliveInterval` | *none* | Interval at which an SSH keep-alive message is sent when the connection is idle (for example `30s`). When unset, no keep-alive messages are sent |
| `sftp.serverAliveCountMax` | *none* | Number of unanswered keep-alive messages after which the connection is closed. When unset, the JSch default applies. Only used with `sftp.serverAliveInterval` |

### Crypto & algorithm negotiation

| Option | Default | Description |
|---|---|---|
| `sftp.kex` | `default` | Key-exchange algorithms, as a comma-separated list of JSch names (for example `ecdh-sha2-nistp256`). `default` keeps the JSch list |
| `sftp.cipher` | `none` | Encryption algorithms, as a comma-separated list (for example `aes128-ctr,aes256-ctr`), used in both directions. `none` keeps the JSch list |
| `sftp.mac` | `none` | Message authentication code (MAC) algorithms, as a comma-separated list (for example `hmac-sha2-256`), used in both directions. `none` keeps the JSch list |
| `sftp.compression` | `none` | SSH compression algorithms, as a comma-separated list (for example `none`, `zlib@openssh.com`) used in both directions. The default `none` disables compression |
| `sftp.serverHostKey` | `default` | Accepted server host key types, as a comma-separated list (for example `ssh-ed25519`). `default` keeps the JSch list |
| `sftp.clientVersion` | `default` | Custom SSH client version string announced to the server. `default` keeps the JSch value |

### JSch properties & options

| Option | Default | Description |
|---|---|---|
| `sftp.options` | `default` | Raw JSch configuration entries, one `name=value` per line (for example `StrictHostKeyChecking=yes`). They are applied last and override the options above. `default` adds nothing |

### Dynamic host allocation

These options delegate hostname resolution to an external web service, enabling load-balanced transfers where the target host is chosen per-file.

| Option | Default | Description |
|---|---|---|
| `sftp.allocate` | *none* | When set, the host name from the Host record is ignored and the target is chosen by a web service. Semicolon-separated parameters, both required: `url` (the web service address, sent a GET request; `$filename` and `$filesize` are replaced) and `req` (a JavaScript expression evaluated on the JSON answer, available as `json`). The expression must return `host:/directory/filename`: the Data Mover connects to that host and stores the file in that directory under that name. Example: `url=http://host/service?file=$filename&length=$filesize;req=json.host[0]`. The file name returned by the web service must be the name of the file being sent, otherwise the transfer fails |
| `sftp.commit` | *none* | Used with `sftp.allocate`. After a successful transfer the Data Mover sends a POST request to the web service; its body is the JSON answer that `sftp.allocate` received. Semicolon-separated parameters: `url` (required, the address that receives the request) and `req` (the expected HTTP status code, default `200`). If the web service answers with another status code, the transfer fails and can be queued again |
| `sftp.properties` | *none* | Settings for the HTTP calls made for `sftp.allocate` and `sftp.commit`, as semicolon-separated `key=value` pairs: `connectTimeout` (milliseconds, applied to the connection and to the `sftp.allocate` request; an `sftp.allocate` answer with a status outside `2xx` fails the transfer), `proxyHost` and `proxyPort` (both needed to use an HTTP proxy), and `bypassHostnameVerification` (`true` accepts any certificate of an HTTPS service) |

### Quick-start examples

```properties
sftp.port = "22"
sftp.sessionTimeOut = "5m"
sftp.serverAliveInterval = "30s"
sftp.serverAliveCountMax = "3"
```

```properties
sftp.kex = "ecdh-sha2-nistp521,ecdh-sha2-nistp384"
sftp.cipher = "aes256-ctr"
sftp.mac = "hmac-sha2-256"
```

## Auth & Keys

### Key-based authentication

Provide either a file path or the inline key. When both are set, `sftp.privateKeyFile` is used and `sftp.privateKey` is ignored. The key must be in PEM (OpenSSH or RSA) format.

| Option | Default | Description |
|---|---|---|
| `sftp.privateKey` | *empty* | Inline PEM private key (paste the full key block) |
| `sftp.privateKeyFile` | *empty* | Path of a PEM private key file on the Data Mover. The Data Mover process must be able to read it |
| `sftp.passPhrase` | *none* | Passphrase of the private key, if the key is encrypted |

### Host key verification

| Option | Default | Description |
|---|---|---|
| `sftp.fingerPrint` | *none* | Expected fingerprint of the server host key, written as JSch reports it (for example `SHA256:` followed by the base64 value, or the colon-separated MD5 form). If set, the connection fails unless the server key matches. If unset, any host key is accepted |

!!! warning
    If `sftp.fingerPrint` is not set, the module accepts any server host key, so the identity of the server is not verified. Set `sftp.fingerPrint` for production environments.

### Authentication methods

| Option | Default | Description |
|---|---|---|
| `sftp.preferredAuthentications` | `default` | Ordered, comma-separated list of authentication methods to try (for example `publickey,password`; `keyboard-interactive` is also available and answers every prompt with the password). `default` keeps the JSch order |

### Quick-start examples

```properties
sftp.privateKeyFile = "/opt/ecpds/.ssh/id_ed25519"
sftp.preferredAuthentications = "publickey"
```

```properties
sftp.privateKey = "-----BEGIN OPENSSH PRIVATE KEY-----
b3Blb...
-----END OPENSSH PRIVATE KEY-----"
sftp.fingerPrint = "SHA256:abc123..."
```

## Transfer

### Temporary & suffix handling

| Option | Default | Description |
|---|---|---|
| `sftp.usetmp` | `true` | Upload to a temporary name and rename the file to its final name when the upload is complete. The temporary name is the final name with `sftp.prefix` and `sftp.suffix` added; when both are empty (and `sftp.mksuffix` is `false`) the suffix `.tmp` is used |
| `sftp.prefix` | *empty* | Text added before the file name to build the temporary name. Only used when `sftp.usetmp` is `true` |
| `sftp.suffix` | *empty* | Text added after the file name to build the temporary name. Only used when `sftp.usetmp` is `true` |
| `sftp.mksuffix` | `false` | Use a temporary suffix made of a dot and three random characters (for example `.k3x`), so that each upload has its own temporary name. Replaces `sftp.suffix` |
| `sftp.chmod` | *none* | Octal permission mode to set on the uploaded file (and on its checksum file) after the upload, for example `644`. When unset, the permissions are left to the server |

### Performance & integrity

| Option | Default | Description |
|---|---|---|
| `sftp.bulkRequestNumber` | `64` | Number of SFTP read or write requests that can be in flight at the same time. A higher value can speed up transfers on high-latency links. A value of `0` or less keeps the JSch default |
| `sftp.useWriteFlush` | `false` | Enable the JSch write-flush workaround for servers that do not handle several outstanding write requests correctly |
| `sftp.ignoreCheck` | `false` | When `true`, the size of the uploaded file is not verified. When `false`, the Data Mover reads the remote size after the upload and fails the transfer if it differs from the number of bytes sent |
| `sftp.md5Ext` | `.md5` | Extension used for the checksum sidecar file when `ectrans.checksumAlgorithm` is `MD5` (default) and `ectrans.checksumExt` is not set. For other algorithms, or to override regardless of algorithm, use `ectrans.checksumExt` (see [ECtrans Common Options](ectrans.md)) |

### Post-upload command

Run a shell command on the remote server after the upload completes. The command is run through an SSH `exec` channel.

| Option | Default | Description |
|---|---|---|
| `sftp.execCmd` | *none* | Remote shell command to run after a successful upload. `$filename` is replaced by the name of the uploaded file |
| `sftp.execCode` | `0` | Expected exit code of `sftp.execCmd`. Any other exit code makes the transfer fail |

### Quick-start examples

```properties
sftp.usetmp = "yes"
sftp.chmod = "644"
sftp.bulkRequestNumber = "128"
```

```properties
sftp.execCmd = "/opt/scripts/notify.sh $filename"
sftp.execCode = "0"
```

## Directory & Listing

### Working directory

| Option | Default | Description |
|---|---|---|
| `sftp.cwd` | *from host path* | Remote directory to change to after login. When unset, the Host *Directory* field is used |
| `sftp.usecleanpath` | `false` | Clean the remote path of each directory the Data Mover creates: backslashes become `/`, repeated slashes are collapsed and a trailing slash is removed |

### Directory creation (mkdirs)

| Option | Default | Description |
|---|---|---|
| `sftp.mkdirs` | `true` | Create the remote directories that do not exist yet |
| `sftp.mkdirsCmdIndex` | `0` | Selects the path components for which `sftp.preMkdirsCmd` and `sftp.postMkdirsCmd` run. A positive value N selects the first N components, a negative value -N selects the last N components, `0` (the default) runs the commands for none |
| `sftp.ignoreMkdirsCmdErrors` | `false` | Ignore errors returned by `sftp.preMkdirsCmd` and `sftp.postMkdirsCmd` |
| `sftp.preMkdirsCmd` | *empty* | Remote shell command(s), separated by `;`, run through an SSH `exec` channel before each selected directory is created. `$dirname` is replaced by the directory path and `$uid` by the login |
| `sftp.postMkdirsCmd` | *empty* | Same as `sftp.preMkdirsCmd`, run after each selected directory is created |

### Listing / acquisition

These options control how the SFTP module traverses remote directories during an acquisition (listing) run.

| Option | Default | Description |
|---|---|---|
| `sftp.listRecursive` | `true` | List subdirectories recursively. When `false`, only the requested directory is listed |
| `sftp.listMaxThreads` | `10` | Maximum number of directories listed at the same time |
| `sftp.listMaxWaiting` | `100` | Maximum number of directories waiting in the queue to be listed |
| `sftp.listMaxDirs` | `50000` | Maximum nesting depth of the subdirectories that are listed. Directories deeper than this are skipped |

### Quick-start examples

```properties
sftp.listRecursive = "yes"
sftp.listMaxThreads = "20"
sftp.listMaxWaiting = "500"
sftp.listMaxDirs = "100000"
```

```properties
sftp.mkdirs = "yes"
sftp.ignoreMkdirsCmdErrors = "yes"
sftp.cwd = "/data/incoming"
```

## Retrieval by chunks

A large file can be retrieved in several parallel pieces with the `retrieval.chunkSize` option (see
[Retrieval by Chunks](../use-cases/acquisition-options.md#retrieval-by-chunks)). It is only used when the Master
retrieves (acquires) files, never when the Host is used to send files.

## Related

- [Transfer Modules overview](index.md)
- [Hosts & Transfer Methods](../concepts/entities.md)
