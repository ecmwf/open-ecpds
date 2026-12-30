# FTP Transfer Module

!!! info
    All options use the `ftp.` prefix. The Host *Login* and *Password* fields provide the default credentials but can be overridden with `ftp.login` and `ftp.password`.
    Options are written one `key=value` pair per line in the Host's option editor (see [Option syntax](index.md#option-syntax) for the notation of durations, byte sizes and booleans).
    Options marked *DissFTPd extension* only work with a DissFTPd server, the FTP server shipped with OpenECPDS; other FTP servers refuse them.
    The module also accepts the [ECtrans common options](ectrans.md) (`ectrans.*`).

## Minimal configuration

**Required (set in the Host form, not in the Properties):** *Hostname/IP* (the FTP server), *Login* and *Password*
(leave the password empty only together with `ftp.nopassword = "yes"`), and a *Directory* (the remote target path
or, for an acquisition, the listing specification). No `ftp.*` option is required: every option has a default. The
Host's **Transfer Method** must use the `ftp` module.

Most servers behind a firewall need passive mode. A typical Host **Options → Properties** content is:

```properties
ftp.passive = "yes"
ftp.commTimeOut = "2m"
ftp.dataTimeOut = "5m"
```

## Connection

### Diagnosing stalled uploads

Enable `ectrans.debug = "yes"` on an affected Host (a Host whose uploads hang) and allow DEBUG logging for
`ecmwf.common.ftp.FtpClient` on its Mover. FTP diagnostics include command reply
codes and elapsed times, passive negotiation, control/data connection endpoints,
active-mode fallback, and stream readiness. Command timing records contain the
command verb, not credentials; the existing full dialogue can still contain
sensitive paths or server replies.

The `Ftp timeout on STOR` exception preserves the original socket timeout stack,
distinguishing passive negotiation,
data connection establishment, and command-reply waits.

The no-progress watchdog logs idle time, module status, progress bytes and
available input/output byte counters before cancellation. FTP connection tuples
are also logged without invoking external socket tools. Byte counters represent
application stream progress, not remote TCP acknowledgement.

Failure reporting uses the connected module and preserves statistics already
available before close. It does **not** wait for external diagnostics or guarantee
that late asynchronous close statistics reach the database. Use the passive
Mover-side collector for periodic TCP evidence and correlate by tuple and UTC
time. FTP diagnostics do not change commands, timeouts, retry or close policy.

### Delivery trace

Without any debug setting, the FTP module records a bounded **delivery trace** of
each failed attempt (host option `ectrans.trace`: `failures` by default, `all` for
a host under investigation, `off`). It holds the control commands in order (the
`PASS` and `AUTHKEY` values are masked and any 64-digit hexadecimal challenge is
replaced), the first lines of each reply, the time each command took, the control
connection addresses, the passive negotiation or the active-mode wait and the
data connection with its timing, the steps of the module, how the attempt ended
and the socket statistics. It is stored with the transfer for 14 days, shown on
the Monitor data transfer page and read with the MCP tool
`ecpds_get_delivery_trace`. Unlike `ectrans.debug`, it needs no log access on the
Mover. Only the first and the last lines are kept when it is long.

### Basic connection

The host name / IP and port are taken from the host record. Use the options below to override.

| Option | Default | Description |
|---|---|---|
| `ftp.port` | `21` | Remote FTP port |
| `ftp.login` | *from host* | FTP username |
| `ftp.password` | *from host* | FTP password |
| `ftp.sharedKey` | *none* | Additional per-account DissFTPd HMAC-SHA256 key (64 hexadecimal characters); requires the password as well |
| `ftp.nopassword` | `false` | When `true`, the `PASS` command is not sent after `USER`. Use it for servers that accept a login without a password |
| `ftp.listenAddress` | *none* | Local IP address of the Data Mover to bind sockets to. When unset, the operating system chooses the address |

### DissFTPd shared-key authentication

A DissFTPd server can require proof of a separate shared
key as well as its normal password. Generate a different key for each account
on the server, without printing it:

```bash
(umask 077; set -C; openssl rand -hex 32 > /secure/path/account.key)
```

In DissFTPd's `dissFTP.properties`, configure the account's key file:

```properties
sharedKeyFile.account=/secure/path/account.key
```

The file contains exactly 64 hexadecimal characters, optionally followed by a
newline. Relative paths resolve under the DissFTP configuration directory.
Keep the file readable only by the service account, outside its FTP root, and
not writable by FTP users. Keep a real, nonempty password for this account in
`dissFTP.accounts`; empty passwords and `*` are rejected for key-protected
accounts. Restart DissFTPd after changing its configuration. Key-file contents
are loaded at each new login; existing authenticated connections are not revoked
by changing a key.

Provision the same hexadecimal value securely in the OpenECPDS host's
`ftp.sharedKey` option. It is marked as a secured option, like `ftp.password`.
Do not use the RCC or CLI shared secret. `ftp.nopassword` must remain false.

The client requests a random, connection-bound challenge and returns an
HMAC-SHA256 proof covering the protocol version, account name and challenge.
Challenges expire after 60 seconds and each proof attempt consumes its challenge.
The key is never transmitted. The server requires key verification before
accepting the password, and the client repeats the exchange on reconnect.
Cached connections are not reused across different passwords or keys.

There is **no password-only fallback** when a key is configured: missing,
unreadable or invalid server key files deny login, as do missing or incorrect
client keys. Accounts without `sharedKeyFile.<account>` and hosts
without `ftp.sharedKey` use the password only. Ordinary FTP clients
cannot access key-protected accounts unless they implement this extension.

**This is authentication, not encryption or two-factor authentication.** Plain
FTP still exposes the password and file contents, and an active attacker can
relay the handshake. Use the `ftp` module over a trusted secure tunnel with
authenticated endpoints. The separate `ftps` module does not implement this
shared-key extension.

### DissFTPd container configuration overrides

The DissFTPd container accepts optional configuration files under
`/etc/ecpds/dissftpd/`. For example, bind-mount a local accounts file read-only:

```bash
--mount type=bind,src=/absolute/path/dissFTP.accounts,dst=/etc/ecpds/dissftpd/dissFTP.accounts,readonly
```

The filename is `dissFTP.accounts` (plural). You can also override
`dissFTP.properties` and `dissFTP.groups` in the same directory, or mount the
whole directory. Each supplied file **replaces** its packaged counterpart; it
is not merged. Files not supplied continue to use the packaged defaults under
`/usr/local/ecpds/dissftpd/conf/`. An empty accounts override allows no accounts;
an existing but unreadable or invalid override does not fall back to defaults.

Keep accounts files and shared keys accessible only to the service account.
Use absolute container paths for `sharedKeyFile.<account>` and mount those key
files read-only too. Relative key paths still resolve under the packaged
configuration directory. Restart the container after changing accounts, groups
or properties.

### Data channel mode

| Option | Default | Description |
|---|---|---|
| `ftp.passive` | `no` | `no` = active mode (the server connects back to the Data Mover), `yes` = passive mode (PASV, or EPSV when `ftp.extended` is `true`; the Data Mover connects to the server), `shared` = passive mode, and also asks a DissFTPd server to share its passive data port (DissFTPd extension) |
| `ftp.extended` | `false` | Use the extended commands EPSV and EPRT instead of PASV and PORT. They also work with IPv6 |
| `ftp.lowPort` | `false` | Use low port numbers (<1024) for active mode data connections |
| `ftp.dataAlive` | `false` | Ask a DissFTPd server to keep the data connection alive between transfers (DissFTPd extension) |

### Timeouts & keep-alive

| Option | Default | Description |
|---|---|---|
| `ftp.commTimeOut` | `1m` | Control connection command timeout |
| `ftp.dataTimeOut` | `1m` | Data connection read/write timeout |
| `ftp.portTimeOut` | `1m` | Timeout waiting for the data port to open |
| `ftp.keepAlive` | `0` | How long an idle FTP connection is kept in a cache for reuse by the next transfer (for example `30s`). `0` disables caching |
| `ftp.useNoop` | `0` | Interval at which NOOP commands are sent on idle connections to keep them open (for example `30s`). `0` disables it |
| `ftp.keepControlConnectionAlive` | `false` | Keep the control connection from timing out during long data transfers (it is checked with a NOOP when the transfer ends). That NOOP waits at most 5 seconds (or `ftp.commTimeOut` if shorter). If the server does not answer, the connection is not reused and is closed without a QUIT; the transfer still succeeds, unless commands follow on the same connection (`ftp.postGetCmd`, `ftp.postPutCmd`, the size check with `ftp.ignoreCheck=no`, the temporary name suffix or a checksum file), in which case it fails with a clear message |

### Buffer sizes

| Option | Default | Description |
|---|---|---|
| `ftp.sendBuffSize` | *OS default* | TCP send buffer size (for example `256k`). When unset, the operating system default is used |
| `ftp.receiveBuffSize` | *OS default* | TCP receive buffer size (for example `256k`). When unset, the operating system default is used |

### NOOP command customisation

| Option | Default | Description |
|---|---|---|
| `ftp.setNoop` | *none* | FTP command to send instead of `NOOP` when a keep-alive command is needed (for example `STAT`). When unset, `NOOP` is used |

### Quick-start examples

```properties
ftp.passive = "yes"
ftp.port = "21"
ftp.commTimeOut = "2m"
ftp.dataTimeOut = "5m"
```

```properties
ftp.keepAlive = "60s"
ftp.useNoop = "30s"
```

## Transfer

### Temporary & suffix handling

| Option | Default | Description |
|---|---|---|
| `ftp.usetmp` | `true` | Upload to a temporary name and rename the file to its final name when the upload is complete. The temporary name is the final name with `ftp.prefix` and `ftp.suffix` added; when both are empty (and `ftp.mksuffix` is `false`) the suffix `.tmp` is used |
| `ftp.prefix` | *empty* | Text added before the file name to build the temporary name. Only used when `ftp.usetmp` is `true` |
| `ftp.suffix` | *empty* | Text added after the file name to build the temporary name. Only used when `ftp.usetmp` is `true` |
| `ftp.mksuffix` | `false` | Use a temporary suffix made of a dot and three random characters (for example `.k3x`), so that each upload has its own temporary name. Replaces `ftp.suffix`, unless `ftp.usesuffix` is `true` |
| `ftp.usesuffix` | `false` | Only used with `ftp.mksuffix`. When `true`, the value of `ftp.suffix` is added after the random suffix |
| `ftp.useAppend` | `false` | Use `APPE` (append) instead of `STOR` for uploads |
| `ftp.deleteOnRename` | `true` | Delete an existing file with the final name before renaming the temporary file to it |

### Parallelism & integrity

| Option | Default | Description |
|---|---|---|
| `ftp.parallelStreams` | `0` | Number of parallel TCP data streams for a GET or a PUT (DissFTPd extension). `0` uses a single stream |
| `ftp.ignoreCheck` | `true` | When `true`, the size of the uploaded file is not verified. When `false`, the Data Mover sends `SIZE` after the upload and fails the transfer if the remote size differs from the number of bytes sent |
| `ftp.retryAfterTimeoutOnCheck` | `false` | When the server's final reply to a transfer times out, log in again and continue with the check instead of failing the transfer |
| `ftp.ignoreDelete` | `true` | When `true`, nothing is deleted before an upload. When `false`, an existing file with the temporary name, and an existing checksum sidecar file, are deleted first (errors from these deletions are ignored) |
| `ftp.md5Ext` | `.md5` | Extension used for the checksum sidecar file when `ectrans.checksumAlgorithm` is `MD5` (default) and `ectrans.checksumExt` is not set. For other algorithms, or to override regardless of algorithm, use `ectrans.checksumExt` (see [ECtrans Common Options](ectrans.md)) |

### Directory listing

| Option | Default | Description |
|---|---|---|
| `ftp.usenlist` | `false` | Use `NLST` instead of `LIST` for directory listing |
| `ftp.ftpLike` | `true` | When using `NLST`, present the entries in the format of a `LIST` reply (permissions, owner, size, date) |
| `ftp.ftpuser` | *from host login* | Owner user name shown in the generated listing lines |
| `ftp.ftpgroup` | *from host login* | Owner group name shown in the generated listing lines |

### Quick-start examples

```properties
ftp.usetmp = "yes"
ftp.ignoreCheck = "no"
ftp.deleteOnRename = "yes"
```

```properties
ftp.parallelStreams = "4"
ftp.passive = "yes"
```

## Directory & Paths

### Working directory

| Option | Default | Description |
|---|---|---|
| `ftp.cwd` | *from host path* | Remote directory to change to (`CWD`) after login. When unset, the Host *Directory* field is used |
| `ftp.usecleanpath` | `false` | Clean the remote path of each directory the Data Mover creates: backslashes become `/`, repeated slashes are collapsed and a trailing slash is removed |

### Directory creation (mkdirs)

| Option | Default | Description |
|---|---|---|
| `ftp.mkdirs` | `yes` | `yes` = the Data Mover creates missing directories itself, by sending `MKD` for each missing path component; `no` = never create directories; `remote` = ask a DissFTPd server to create them (DissFTPd extension, no `MKD` is sent) |
| `ftp.mkdirsCmdIndex` | `0` | Selects the path components for which `ftp.preMkdirsCmd` and `ftp.postMkdirsCmd` run. A positive value N selects the first N components, a negative value -N selects the last N components, `0` (the default) runs the commands for none |
| `ftp.ignoreMkdirsCmdErrors` | `false` | Ignore errors returned by `ftp.preMkdirsCmd` and `ftp.postMkdirsCmd` |

### Quick-start example

```properties
ftp.mkdirs = "remote"
ftp.ignoreMkdirsCmdErrors = "yes"
ftp.cwd = "/data/incoming"
```

## Hooks

!!! warning
    Hook commands are sent as raw FTP commands. Syntax errors may abort the transfer.

A hook option can hold several commands separated by `;`; they are sent one after the other. In the file hooks
(`prePutCmd`, `postPutCmd`, `preGetCmd`, `postGetCmd`) the text `$filename` is replaced by the name of the remote file.
In the mkdirs hooks `$dirname` is replaced by the directory path being created and `$uid` by the FTP login.

### Connection hooks

| Option | When | Description |
|---|---|---|
| `ftp.postConnectCmd` | after login | FTP command to run immediately after successful login |
| `ftp.preCloseCmd` | before logout | FTP command to run before closing the session |

### PUT hooks

| Option | When | Description |
|---|---|---|
| `ftp.prePutCmd` | before STOR | FTP command sent before uploading a file |
| `ftp.postPutCmd` | after STOR | FTP command sent after uploading a file |

### GET hooks

| Option | When | Description |
|---|---|---|
| `ftp.preGetCmd` | before RETR | FTP command sent before downloading a file |
| `ftp.postGetCmd` | after RETR | FTP command sent after downloading a file |

### Mkdirs hooks

| Option | When | Description |
|---|---|---|
| `ftp.preMkdirsCmd` | before MKD | FTP command sent before creating directories |
| `ftp.postMkdirsCmd` | after MKD | FTP command sent after creating directories |

### Quick-start example

```properties
ftp.postPutCmd = "SITE EXEC /opt/scripts/notify.sh"
```

## Related

- [Transfer Modules overview](index.md)
- [Hosts & Transfer Methods](../concepts/entities.md)
