# ECauth (SSH/Telnet) Transfer Module

!!! info
    The **ECauth** module transfers files over an interactive **SSH** or **Telnet** session to a remote system that runs `ecauth`, ECMWF's authentication and file-transfer service. The Data Mover opens the session with a shared ECauth service account (`ecauth.user` and `ecauth.pass`) and proves the identity of the Host *Login* with a token issued by the Master. All options use the `ecauth.` prefix and are written one `key=value` pair per line in the Host's option editor (see [Option syntax](index.md#option-syntax) for the notation of durations and booleans). The module also accepts the [ECtrans common options](ectrans.md) (`ectrans.*`). Defaults marked *from config* come from the `[ECauthModule]` section of the Mover configuration (see [Mover configuration](../configuration/mover.md)).

## Minimal configuration

**Required:** the Host *Hostname/IP* of the remote system and the Host *Login* (the identity that the Master vouches
for with a token). The Host's **Transfer Method** must use the `ecauth` module, which you must first register
(see [Transfer Methods and Modules](../monitor-ui/transfer-methods-modules.md)). The service account comes from the
`[ECauthModule]` section of the Mover configuration, so no `ecauth.*` option is required for SSH. For Telnet, set
`ecauth.protocol = "telnet"` and `ecauth.pass`.

## Connection

### Basic connection

| Option | Default | Description |
| --- | --- | --- |
| `ecauth.protocol` | `ssh` | Transport protocol: `ssh` (port 22) or `telnet` (port 23) |
| `ecauth.port` | `22` / `23` | Remote port. Defaults to 22 for SSH, 23 for Telnet. Override here if non-standard. |
| `ecauth.user` | *from config* (`ecauth` when the configuration has no value) | ECauth service username used to open the interactive session |
| `ecauth.pass` | *from config* | ECauth service password. It is required for Telnet |
| `ecauth.hostList` | *none* | Target host names to use instead of the Host's *Host* field. Either a comma-separated list (a range such as `node-[001-004].example.com` is expanded), or one or more rules per line in the form `(== key) host1,host2`, where `key` is the Host's host name and the operators `==`, `!=`, `.=` (starts with) and `=.` (ends with) are as in `ectrans.hostSelector`; the first matching rule is used. One host of the list is chosen at random for each session. A list can also start with `[server:file]` (or `[server:file:refresh]`): the host names are then read from the file `file` on the ECauth server `server`, and the text after the closing bracket is used when that file gives no host. In that file, each line holds a host name, optionally followed by `:on` or `:off` (a host marked `off` is not used); text after `#` is a comment. When nothing matches, the Host's own host name is used |
| `ecauth.resolveIP` | `true` | Resolve the Host's host name to an address and back to its main DNS name before connecting (so an alias is replaced by the main name) |
| `ecauth.proxyList` | *none* | Address `hostname:port` that the remote system must use to reach the Data Mover's data channel (for example a proxy in front of the Data Mover). Same list and rule format as `ecauth.hostList` |
| `ecauth.listenAddress` | *none* | Local IP address of the Data Mover to bind the SSH connection to. When unset, the operating system chooses it |
| `ecauth.cwd` | *from host* | Remote directory prepended to every file name. When unset, the Host *Directory* field is used |
| `ecauth.connectTimeOut` | `30s` | Maximum time to open the SSH connection |
| `ecauth.sessionTimeOut` | *none* | Maximum time to wait for data from the remote system on the session (socket read timeout). When unset, no timeout is applied |
| `ecauth.keepAlive` | `0` | How long an idle session is kept in a cache for reuse by the next transfer (for example `30s`, `1m`). `0` disables caching |
| `ecauth.useNoop` | `0` | Interval at which NOOP commands are sent on a cached idle session to keep it open (for example `30s`). `0` disables it. Only useful together with `ecauth.keepAlive` |

## SSH / Auth

### SSH authentication

Only relevant when `ecauth.protocol=ssh`.

| Option | Default | Description |
| --- | --- | --- |
| `ecauth.privateKeyFile` | *none* | Path to a PEM private key file on the Data Mover for public-key authentication |
| `ecauth.privateKey` | *none* | Inline PEM private key (alternative to `privateKeyFile`) |
| `ecauth.passPhrase` | *none* | Passphrase for the private key if it is encrypted |
| `ecauth.fingerPrint` | *none* | Expected fingerprint of the SSH host key. The connection is refused if the server key does not match. When unset, any host key is accepted |
| `ecauth.cipher` | `none` | SSH cipher algorithm(s) to negotiate (for example `aes128-ctr`). `none` lets the SSH library (JSch) choose |
| `ecauth.compression` | `none` | SSH compression algorithm (e.g. `zlib`). `none` disables compression. |
| `ecauth.serverAliveInterval` | *none* | Interval at which an SSH keep-alive message is sent on an idle connection (for example `60s`). When unset, none is sent |
| `ecauth.serverAliveCountMax` | *none* | Number of unanswered keep-alive messages after which the session is considered dead. Used with `ecauth.serverAliveInterval` |

## Transfer

### File transfer behaviour

| Option | Default | Description |
| --- | --- | --- |
| `ecauth.usetmp` | `false` | Upload to a temporary name (the file name with `ecauth.prefix` and `ecauth.suffix` added) and rename it to the final name when the upload is complete |
| `ecauth.mkdirs` | `false` | Create the remote directories that do not exist yet |
| `ecauth.prefix` | *empty* | Text added before the file name to build the temporary name (used when `ecauth.usetmp` is `true`) |
| `ecauth.suffix` | *empty* | Text added after the file name to build the temporary name (used when `ecauth.usetmp` is `true`). When both `ecauth.prefix` and `ecauth.suffix` are empty, the suffix `.tmp` is used |
| `ecauth.mksuffix` | `false` | Use a temporary suffix made of a dot and three random characters instead of `ecauth.suffix` |
| `ecauth.ignoreCheck` | `true` | When `true`, the size of the uploaded file is not verified. When `false`, the size on the remote system is compared with the number of bytes sent after the upload |
| `ecauth.usemget` | `false` | Retrieve the files of an index with one `mget` command instead of one `get` per file (see `ectrans.usemget`) |
| `ecauth.listOptions` | *none* | Options of the remote directory listing command. Only the letters `a`, `L`, `t` and `r` are accepted (for example `aL`); any other value is ignored and the plain listing is used |
| `ecauth.copyCmd` | *none* | Shell command run on the remote system for a copy done on the remote system itself (used with `ectrans.putHandler`). `$uid` (the login), `$source`, `$temp` (temporary file) and `$target` are replaced. Example: `sudo ecpds-cp $uid $source $temp $target 600`. When unset, the `ecauth` copy, move and chmod commands are used |
| `ecauth.chmodOnCopy` | `640` | Octal permission mode applied to a file after a copy on the remote system (only when `ecauth.copyCmd` is not set) |

### Retrieval by chunks

With the `retrieval.chunkSize` option (see
[Retrieval by Chunks](../use-cases/acquisition-options.md#retrieval-by-chunks)) a large file can be
retrieved in several pieces. This needs `ecauth` **5.7.0 or later** on the remote system: it adds the
`getrange` command (a `get` limited to a number of bytes, answered with the number of bytes sent). The
version is read from the banner (`ecauth-v5.7.0_...`) announced at login. With an `ecauth` older than 5.7.0 the file
is retrieved in one piece. This is not available with `ecauth.usemget`, and requires an SSH
connection (the default): over Telnet the version is not known.

With `ecauth` 5.7.0 or later, a data connection that the Data Mover closes before the end of the file does not
stop `ecauth`; the `get` or `getrange` ends with an error reply.

### Exec hook

| Option | Default | Description |
| --- | --- | --- |
| `ecauth.execCmd` | *none* | Shell command executed on the remote host after each successful upload. `$filepath` is replaced by the remote path of the file (with the working directory) and `$filename` by its name |
| `ecauth.execCode` | `0` | Expected exit code of `execCmd`. Any other exit code is treated as an error. |

## Advanced

### Directory creation hooks

| Option | Default | Description |
| --- | --- | --- |
| `ecauth.mkdirsCmdIndex` | `0` | Selects the path components for which the pre and post mkdirs commands run. A positive value N selects the first N components, a negative value -N selects the last N components, `0` (the default) runs the commands for none |
| `ecauth.preMkdirsCmd` | *none* | Shell command(s) executed before creating directories |
| `ecauth.postMkdirsCmd` | *none* | Shell command(s) executed after creating directories |
| `ecauth.ignoreMkdirsCmdErrors` | `false` | Continue even if pre/post mkdir commands return a non-zero exit code |

### Example

```properties
ecauth.protocol = "ssh"
ecauth.port = "22"
ecauth.usetmp = "true"
ecauth.mkdirs = "true"
ecauth.ignoreCheck = "false"
ecauth.serverAliveInterval = "60s"
ecauth.serverAliveCountMax = "3"
ecauth.chmodOnCopy = "644"
```

## Delivery trace

Each failed attempt records a bounded **delivery trace** (host option
`ectrans.trace`: `failures` by default, `all`, `off`): the protocol, the remote
host selected (and whether it came from `ecauth.hostList`), whether a cached
session was reused or a new one opened (with the time it took and the ecauth
server version), then each command sent to the ecauth server with its verb
(`put`, `get`, `mkdir`, `move`, `size`...) and file name, the reply (`OK` or `KO`
with the remote message), the time it took, the data channel address, and a
timeout or a missing `OK`/`KO`. The arguments of a command are never recorded
(they hold the data channel ticket, and for `exec` the command text), nor is the
ECauth service login, password or token. It is stored for 14 days, shown on the
Monitor data transfer page and read with the MCP tool `ecpds_get_delivery_trace`.

## Related

- [Transfer Modules overview](index.md)
