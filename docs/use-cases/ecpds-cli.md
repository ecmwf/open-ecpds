# ECPDS command-line Tool

The `ecpds` command-line is designed to submit local data files to a specified
[destination](../concepts/entities.md#destinations-and-aliases) on OpenECPDS. It provides
several options to fine-tune transfer requests, monitor transfer statuses, and manage
scheduled transfers. This page examines the workflow for submitting a local file in both
synchronous and asynchronous modes.

## A first submission

1. Get the `ecpds` command: see [Getting the ecpds CLI](../getting-started/ecpds-cli.md). Run `ecpds -v` to check
   that it starts; it prints the version and exits with status `1`, which is normal for this option.
2. Ask the OpenECPDS administrator for: the address of the Master Server, the **name of the Destination**, and a
   [Data User](data-users.md) (login and password) that may write to that Destination.
3. Submit a file:

   ```bash
   ecpds -echost master.example.com -user mylogin -pass mypassword \
         -destination MY_DESTINATION -source /path/to/myfile.dat
   ```

4. On success the command prints a message that contains the **Data File ID**, and its exit status is `0`.
   On failure it prints `error: ...` on the standard error and the exit status is not `0`.
5. Check the result in the Monitor: Monitor → Transmission → Data Transfers (or the Destination page) lists the
   transfer, and its detail page shows the history. See [Data transfers](../monitor-ui/data-transfers.md).

If the command cannot reach the Master Server it retries (6 attempts, 10 seconds apart, 10 seconds connection
timeout by default; see `-tryCount`, `-tryDelaySec` and `-connectTimeoutSec` below). Add `-verbose` to see the
connection steps.

### More examples

```bash
# Read the content from the standard input; -target is then required
tar cf - mydir | ecpds -echost master.example.com -user mylogin -pass mypassword \
    -destination MY_DESTINATION -target mydir.tar

# Send the file in 2 hours, with priority 50, and keep it for 6 hours
ecpds ... -destination MY_DESTINATION -source file.dat -delay 2h -priority 50 -lifetime 6h

# Send the file at a given time (format yyyyMMddHHmmss)
ecpds ... -destination MY_DESTINATION -source file.dat -at 20300101120000

# Put the file in the Destination without sending it (StandBy), with metadata
ecpds ... -destination MY_DESTINATION -source file.dat -standby -metadata stream=oper,type=fc

# Register a group of files to be retrieved later by the Data Movers (asynchronous push),
# then wait until the whole group is retrieved
ecpds ... -destination MY_DESTINATION -source /data/a.grib -groupby batch42
ecpds ... -destination MY_DESTINATION -source /data/b.grib -groupby batch42
ecpds ... -waitfor batch42

# Submit the same file again: the Master refuses a duplicate unless -requeue, -force or -purge is given
ecpds ... -destination MY_DESTINATION -source file.dat -requeue

# Remove a file and its transfers, using the Data File ID that was returned
ecpds ... -destination MY_DESTINATION -purge -reqid 123456
```

!!! note "How the asynchronous groups work"
    With `-groupby <name>` the command only registers the file; the content is retrieved afterwards from the
    source host by the Data Movers. `-waitfor <name>` blocks until every file of the group is retrieved and exits with
    status `0`. `-scheduler -start|-stop` starts or stops the retrieval of the preset files for the whole Master,
    or for one Destination when `-destination` is given; `-scheduler -check [-streams <n>]` checks the retrieval
    scheduler; `-streams` gives the maximum number of retrieval streams.

## Synchronous Push

This is the default mode for submitting data files to OpenECPDS. It allows both file
transfer and metadata registration in a single execution of the `ecpds` command-line.
Once OpenECPDS has successfully processed the file, it returns a **Data File ID**, which
can be used to track the file via the OpenECPDS monitoring interface. The returned Data
File ID guarantees that the file has been correctly registered and stored in the Data
Store.

![ECPDS command-line - Synchronous Push](../img/Figure07.svg){ width="450" }

Workflow steps:

1. The `ecpds` command connects to the [Master Server](../architecture/components.md#master-server),
   authenticates, and sends metadata (e.g., source hostname, user ID, filename, location,
   size).
2. The Master Server allocates a **Data File ID** for the file and assigns a
   [Data Mover](../architecture/components.md#mover-server-data-mover) to receive its
   content. It then returns the hostname and port of the selected Data Mover, along with
   the Data File ID, to the `ecpds` command.
3. The `ecpds` command connects to the Data Mover using the provided hostname and port
   and transfers the file content.
4. The Data Mover sends an acknowledgment of file reception to the Master Server.
5. The Master Server sends the acknowledgment to the `ecpds` command, including the Data
   File ID.

## Asynchronous Push

The asynchronous mode is recommended when handling a large number of data files or high
data volumes. In the first phase, metadata — including the file location and the source
host for retrieval — is registered in OpenECPDS. In the second phase, OpenECPDS initiates
the file downloads from the Data Movers. Typically, multiple files are registered at
once, organised into groups, and retrieved in parallel streams managed by OpenECPDS. This
approach enhances performance by using a load-balancing mechanism to distribute the
workload across Data Movers and source hosts.

![ECPDS command-line - Asynchronous Push](../img/Figure08.svg){ width="450" }

### Submitting the request

1. The `ecpds` command connects to the Master Server, authenticates, and sends metadata
   (e.g., source hostname, user ID, filename, location, size).
2. The Master Server allocates a **Data File ID** for the file and assigns a Data Mover
   to receive its content. It then sends an acknowledgment to the `ecpds` command,
   including the Data File ID.

### Retrieving the file content

Triggered by the **Transfer Scheduler**:

1. The Master Server contacts the allocated Data Mover and requests that the data file be
   retrieved.
2. Using the provided metadata, the Data Mover connects to the source host with the user
   ID and retrieves the content of the file based on its filename and location.
3. After the retrieval is successfully completed, the Data Mover sends an acknowledgment
   to the Master Server.

After submitting the request with the `ecpds` command, the retrieval can be followed in the
Monitor (Monitor → Transmission → Data Transfers), or from the command line with
`ecpds -waitfor <group>`, which returns when all the files of the group are retrieved.

## Retrieval mechanism at ECMWF

At ECMWF, the forecast is produced and stored on the supercomputer (HPC) across multiple
data nodes. Some submission tasks register these files with the OpenECPDS Master. The
Master Server then records the requests, and the **Transfer Scheduler** asynchronously
load-balances the data file retrievals across multiple Data Movers in each hall. This
enables high parallelism between the HPC data nodes and the OpenECPDS Data Movers,
maximising the use of the local network. The maximum number of simultaneous data
retrievals is configurable in OpenECPDS.

![ECPDS command-line - Asynchronous Push at ECMWF](../img/Figure15.svg){ width="500" }

Data submission requests to OpenECPDS are grouped under a specific name. At the end of a
batch submission, an `ecpds` command is executed to track the retrieval of all files in
the group. Once all files have been successfully retrieved, the `ecpds` command returns.

## Authentication

The `ecpds` CLI supports two authentication modes.

### IncomingUser authentication (recommended)

Use the `-user` and `-pass` options to authenticate as an [IncomingUser](data-users.md)
(also called a *data user*). The server:

1. Validates the credentials against the OpenECPDS user database.
2. Checks that the user is allowed to write to the requested **destination**.
3. Checks that the user has the required **permission** for the target path, applying any
   path-regex filters configured in the user's properties:
    - **`put`** permission for a normal submission or requeue (`-source`).
    - **`delete`** permission when purging a DataFile (`-purge`).

```bash
ecpds \
  -echost master.example.com \
  -user mylogin -pass mypassword \
  -destination MY_DESTINATION \
  -source /path/to/myfile.dat
```

This mode does **not** require a privileged (< 1024) source port, making it suitable for
use from containers, CI pipelines, or any unprivileged environment.

!!! warning "Password security"
    Passing a password directly on the command line may expose it in shell history or
    process listings. Consider setting it via an environment variable or reading from a
    secrets manager and passing it programmatically.

### ECUSER / privileged-port authentication

When `-user`/`-pass` are **not** provided, the CLI uses ECUSER authentication: the
server identifies the caller by their Unix username (obtained from `getpwuid`) and
verifies that the connection originated from a **privileged port** (< 1024). This mode
is only available to privileged processes (typically those running as `root` on a trusted
host). It requires no password.

```bash
# Must be run as root or with CAP_NET_BIND_SERVICE on a trusted host
ecpds \
  -echost master.example.com \
  -destination MY_DESTINATION \
  -source /path/to/myfile.dat
```

The privileged-port check is controlled server-side by `checkPort` in the `[ECpdsPlugin]`
section of the Master's `ecmwf.properties` (built-in default `true`; the shipped
configuration sets `checkPort=no`, so the check is off unless you enable it).

### Shared-secret challenge-response (transport-level, optional)

Independently of the `-user`/`-pass` or ECUSER checks above, the connection between the
`ecpds` binary and the Master Server can be protected by an additional, transport-level
HMAC challenge-response. This runs **before** any application-level authentication and
guards against a completely different threat: a network peer that can reach the Master
Server's `ecpds` command port but does not hold the shared secret cannot open a session
at all, regardless of which user account it claims to be.

This is the same challenge-response code path used by every plain-socket `ecpds`/`ecproxy`
connection, not just the CLI binary's. In particular, the Master Server itself acts as a
*client* of it whenever it pushes an acquired/notified file straight to a Data Mover (the
internal `ECpdsClient` used by the Acquisition scheduler) - so a Data Mover must be
configured with the **same** `cliSharedSecret`/`CLI_SHARED_SECRET` value as the Master
Server whenever one is set, or those pushes will fail: the Master Server will sit waiting
for a challenge the Mover never sends, until its socket read timeout
(`[ECpdsClient] soTimeOut`, default 60s) fires and aborts the transfer. See
[Data Mover configuration](#data-mover-configuration-for-master-initiated-pushes) below.

The protocol is symmetric with the one used to secure the
[mover/master REST control channel](../administration/mover-control-channel-security.md):

1. On connection, the Master Server sends the client a random 32-byte challenge.
2. The client computes an HMAC-SHA256 of the challenge using the shared secret and
   returns the 32-byte response.
3. The server computes the expected response the same way and compares it in constant
   time. On mismatch, the connection is closed before any command is processed.

This mechanism is **disabled by default**: if no shared
secret is configured on the Master Server, the challenge-response step is skipped
entirely and the connection proceeds straight to the IncomingUser/ECUSER checks above.

!!! note "A separate secret from the mover control channel"
    This channel is configured with its own `[Security] cliSharedSecret` option, distinct
    from the `[Security] rccSharedSecret` option used by the
    [mover/master REST control channel](../administration/mover-control-channel-security.md).
    The two protect unrelated connections (this one is a plain socket challenge-response,
    used both by the `ecpds` CLI binary talking to the Master Server and by the Master
    Server talking to a Data Mover; the other is an HTTPS/JSON relay between
    Proxy/Continental Data Movers and a regular Data Mover) and do **not** need to share
    the same value.

**Server-side configuration** (Master Server, `ecmwf.properties`):

```properties
[Security]
cliSharedSecret=${clisharedsecret.value}
```

As with the mover control channel, `clisharedsecret.value` is resolved from a JVM system
property populated by the `master` startup script from the `CLI_SHARED_SECRET` environment
variable (set in `master.cnf`, or via the `CLI_SHARED_SECRET` container environment
variable in the Docker/Kubernetes deployments). See
[Mover Control Channel Security](../administration/mover-control-channel-security.md#configuration)
for the full rationale behind this indirection.

**Client-side configuration** (`ecpds` CLI binary):

The `ecpds` binary reads the shared secret from the same `CLI_SHARED_SECRET` environment
variable name (though it is read directly by the C binary at runtime, not via the JVM
indirection used server-side):

```bash
export CLI_SHARED_SECRET="<your-runtime-cli-shared-secret>"
ecpds \
  -echost master.example.com \
  -user mylogin -pass mypassword \
  -destination MY_DESTINATION \
  -source /path/to/myfile.dat
```

!!! warning "Secret must match exactly"
    The value of `CLI_SHARED_SECRET` on every machine invoking `ecpds` must be
    identical to the Master Server's `[Security] cliSharedSecret`. A mismatch causes the
    connection to be rejected immediately, before the IncomingUser/ECUSER checks are
    even attempted.

### Data Mover configuration (for Master-initiated pushes)

Whenever `cliSharedSecret` is set on the Master Server, every Data Mover it can push files
to directly (e.g. for an Acquisition Host configured to submit the retrieved content
inline, rather than scheduling it for later retrieval) must be given the **same** value,
since the Master Server goes through this exact challenge-response as a client of the
Mover's `ecproxy` port:

```properties
# etc/mover/conf/ecmwf.properties
[Security]
cliSharedSecret=${clisharedsecret.value}
```

```bash
# mover.cnf, or the CLI_SHARED_SECRET container/environment variable
export CLI_SHARED_SECRET="<your-runtime-cli-shared-secret>"
```

!!! danger "An unconfigured Mover fails silently, not immediately"
    Unlike a genuine value **mismatch** (rejected immediately, as above), a Data Mover
    that has **no** `cliSharedSecret` configured at all does not reject the connection -
    it simply never writes a challenge, because it does not know one is expected. The
    Master Server then sits waiting for challenge bytes that will never arrive, until its
    own socket read timeout (`[ECpdsClient] soTimeOut`, default 60s) fires. Symptoms are a
    `SocketTimeoutException` / `"Communicating with ecproxy: ..."` on the Master Server,
    a `"Read error" - java.io.IOException: Connection closed` on the Mover once the Master
    gives up and closes its side, and the affected DataTransfer(s) stuck in `Arriving`
    until they are `-requeue`d, `force`d or `purge`d - so always configure this secret on
    every Data Mover the Master Server can push to, not just on the Master Server itself.

## Command-line reference

Run `ecpds -help` for the full option list. The most commonly used options are:

| Option | Description |
|--------|-------------|
| `-echost <host>` | DNS name or IP of the Master Server. If not given, the `ECHOST` environment variable is used, then `localhost,host.docker.internal` |
| `-ecport <port>` | Master Server port. If not given, the `ECPORT` environment variable is used, then `2640` |
| `-user <login>` | IncomingUser login for authentication |
| `-pass <password>` | IncomingUser password for authentication |
| `-destination <name>` | Target destination name (**required** for file push) |
| `-source <file>` | Local file to submit (default: stdin) |
| `-target <name>` | Remote filename or directory (default: source filename) |
| `-priority <0–99>` | Transmission priority (default: `99`) |
| `-lifetime <duration>` | Lifetime of the data file (default: `2d`; e.g. `6h`) |
| `-delay <duration>` | Transmission delay before the file is dispatched |
| `-at <datetime>` | Scheduled dispatch time, in the format given by `-format` |
| `-format <pattern>` | Java date format used by `-at` (default: `yyyyMMddHHmmss`) |
| `-metadata <k=v,...>` | Metadata key/value pairs |
| `-groupby <name>` | Organise transfers into a named group |
| `-standby` (or `-dontsend`) | Spool the file only (do not trigger dispatch) |
| `-asap` | Send as soon as all files in the group are retrieved |
| `-force` | Force a requeue when a duplicate DataFile is found |
| `-requeue` | Requeue a DataFile and reset related transfers |
| `-purge` | Remove a DataFile and all related transfers |
| `-identity <name>` | Identity of the product (default: target filename) |
| `-version <arg>` | Optional version associated with the DataFile (uniqueness is based on target, destination, version and standby flag) |
| `-group <name>` | Transfer group (default: random) |
| `-reqid <id>` | DataFile ID for `-requeue` / `-purge` |
| `-index` | In `-groupby` mode, the source file is an index of source files |
| `-noretrieval` | In `-groupby` mode, the file is not retrieved (it is taken from the source) |
| `-event` | Trigger a notification (e.g. MQTT) once the data is available |
| `-remove` | Remove the source file when the transfer is successful |
| `-waitfor <groupby>` | Wait for a group of preset files to be retrieved |
| `-scheduler [-start\|-stop\|-check] [-destination <name>] [-streams <n>]` | Start, stop or check the download of preset files; `-streams` sets the maximum number of retrieval streams |
| `-buffsize <bytes>` | Buffer size for reading and writing (default: `65536`) |
| `-connectTimeoutSec <n>` | Timeout when connecting to the Master or a Data Mover, in seconds (default: `10`) |
| `-tryCount <n>` | Number of connection attempts (default: `6`) |
| `-tryDelaySec <n>` | Pause between two connection attempts, in seconds (default: `10`) |
| `-s <size>` / `-M <size>` | Check the size of the source file before sending: `-s` requires exactly this size, `-M` accepts at most this size. A `k` or `m` suffix means kilobytes or megabytes. They cannot be combined |
| `-buffer <duration>` | Used with `-expected`, `-started`, `-completed` or `-reset`: duration recorded with the product status in the monitoring (`0` or more, same format as `-lifetime`) |
| `-caller <text>` | Free text sent to the Master to identify the calling job. If not given, the `EC_job_stdout` environment variable is used |
| `-original <name>` | Original name of the file recorded by the Master (default: the source file) |
| `-debug` | Print debug information (includes `-verbose`) |
| `-expected`, `-started`, `-completed`, `-reset` | Notify the monitoring module that the task identified by `-metadata` (and optionally `-at`) is expected, started or completed, or reset it. No file is sent |
| `-opts <options>` | Send debug options to the Master Server; use it only when asked by the support team |
| `-verbose` | Print verbose connection and transfer information |
| `-v` | Print the version of the `ecpds` command and exit (exit status `1`) |
| `-help` | Print the full list of options |

Option rules checked by the command: `-noretrieval` and `-index` need `-groupby`; `-groupby` cannot be
combined with `-remove`; `-force` and `-requeue` cannot be combined, and neither can be combined with `-purge`;
`-scheduler` needs exactly one of `-start`, `-stop` or `-check`; `-streams` is only valid with `-scheduler -check`.
When no `-source` is given the file is read from standard input, and `-target` is then required.
Durations such as `-lifetime` and `-delay` are written in weeks, days, hours, minutes or seconds (for example `1w` or `2d`).
The exit status is `0` when the request succeeded and non-zero otherwise (the message is on the standard error).

## Related

- [Data Portal](data-portal.md)
- [Dissemination](dissemination.md)
- [Lifecycle of a Data Transfer](../architecture/data-transfer-lifecycle.md)
- [PRS event fields](../event-logging/prs-fields.md) — product status updates from `ecpds`
