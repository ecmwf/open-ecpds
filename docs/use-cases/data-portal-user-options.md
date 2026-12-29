# Data User Options

!!! info
    These options configure the behaviour of the **Data Portal** for a specific Data User
    (IncomingUser). Administrators configure them in that user's **Properties** field in
    the monitoring interface: Monitor → Access Control → Data Users, select the user, click the edit (pencil) button, and open the **Properties** section (`/do/user/incoming/edit/update_form/<login>`). Every option starts with `portal.`; values are written between quotes, for example `portal.maxConnections = "10"`.

## Authentication & Access

!!! info "Portal Service mode"
    The overall access mode (Standard Login, Open Access, Self-Service) is **not** configured
    here — it is a first-class field on the Data User record set in the monitoring interface
    or via the REST API. See [Data Users — Portal Service modes](data-users.md#portal-service-modes).

| Option | Type | Default | Description |
|---|---|---|---|
| `portal.accessGuide` | Boolean | `true` | Show the Access Guide button (connection instructions) in the portal UI. Set to `false` to hide it |
| `portal.inspectorGuide` | Boolean | `true` | Show the Inspector Guide button. This is independent of whether the Inspector feature is enabled |
| `portal.inspectorButton` | Boolean | `true` | Enable the file Inspector buttons and requests. Set to `false` to disable inspection for this Data User |
| `portal.loginButton` | Boolean | `true` | Show the Login button in the portal UI. Set to `false` to hide it |
| `portal.disabledProtocols` | String | *none* | Disable comma-separated protocols: `https`, `s3`, `ftp` (FTP and FTPS), `ftps` (TLS FTP only), `sftp` (SFTP/SCP), or `dav`. Also hides their Access Guide instructions |
| `portal.excludeProtocols` | String | *none* | Reject sessions whose protocol exactly matches a comma-separated entry. Excluding `ftp` also rejects `ftps`; this backend check is separate from `portal.disabledProtocols` |
| `portal.geoblocking` | String | *none* | Comma-separated list of continents, ISO country codes, and/or city names to restrict portal access by location (e.g. `Europe` or `FR,Paris`). If the source IP cannot be geolocated, access is denied |
| `portal.closeAfterLastChannel` | Duration | `[SshPlugin] closeAfterLastChannel`, or disabled if unset | Closes this user's SFTP/SCP SSH session that long after its last channel closed, unless the client opened a new channel meanwhile (e.g. `30s`; `0s` disables). Frees the connection slot of clients that close their SFTP channel but never disconnect the SSH session |
| `portal.idleTimeout` | Duration | SFTP/SCP: `[SshPlugin] idleTimeout`, or `10m` if unset. FTP/FTPS: `[FtpPlugin] soTimeOut` (`10m`) | Closes this user's SFTP/SCP SSH session, or FTP/FTPS control connection, after that long without traffic (minimum `10s`; client keepalives such as `NOOP` count as traffic; a transfer in progress is not interrupted). An invalid value is ignored for FTP/FTPS |
| `portal.maxConnections` | Integer | `[Server] maxIncomingConnections`, or `10` if unset | Maximum number of concurrent connections allowed for this user |
| `portal.maxConnectionsSchedule` | String | *none* | Time-based connection limit, overriding `portal.maxConnections` for given UTC time windows. Comma-separated entries in the format `HH:MM-HH:MM=N`. Example: `00:00-08:00=200,08:00-20:00=50,20:00-24:00=100`. The `maxConnections` value is used as fallback when no range matches |

#### Why does a user keep all its connection slots?

Every SFTP/SCP session holds one connection slot until the SSH session ends.
Some clients close their SFTP channel after each file but never disconnect, and
others keep one channel open in a pool. To see which case you have, look in the
Data Mover log for the session id (`Authenticated … session: <id>`). The SSH
plugin writes these lines for each session:

| Log line | Meaning |
|----------|---------|
| `channel N closed, X channel(s) still open, session kept` | A channel closed but others are open, so the session stays. `portal.closeAfterLastChannel` cannot help; use `portal.idleTimeout`. |
| `last channel closed, closing in 10s unless a channel opens` | The last channel closed and the timer started. The session is closed when it expires. |
| `last channel closed, closeAfterLastChannel not set, session kept until the client disconnects or the idle timeout` | The option is not set for this user, so only the client or the idle timeout ends the session. |
| `Closing SSH session <id> of <user>: no channel open for 10s` | The timer expired and the session was closed. |
| `Session closed for <user>@<ip> (session: <id>, open for N s, X channel(s) still open)` | The session ended. A non-zero channel count means it was closed by the idle timeout or the client while channels were open. |

Channel open events (`channel N opened (X open)`) appear at debug level.

### Quick-start example

```properties
portal.maxConnections = "10"
portal.maxConnectionsSchedule = "00:00-08:00=50,08:00-18:00=10,18:00-24:00=50"
portal.geoblocking = "Europe,US"
```

## Upload & Download Quotas

| Option | Type | Default | Description |
|---|---|---|---|
| `portal.maxUploadBytes` | ByteSize | *none* | Maximum bytes the user may upload within the rolling window defined by `portal.uploadPeriod`. New connections are refused once the limit is reached. Disabled when unset |
| `portal.uploadPeriod` | Duration | *none* | Rolling window for the upload quota. Both this and `portal.maxUploadBytes` must be set to activate the quota |
| `portal.maxDownloadBytes` | ByteSize | *none* | Maximum bytes the user may download within the rolling window defined by `portal.downloadPeriod`. New connections are refused once the limit is reached. Disabled when unset |
| `portal.downloadPeriod` | Duration | *none* | Rolling window for the download quota. Both this and `portal.maxDownloadBytes` must be set to activate the quota |
| `portal.maxRangesAllowed` | Integer | `128` | Maximum number of byte ranges permitted in a single HTTP `multipart/byteranges` request |

Download byte quota accounting requires `portal.triggerEvent` to be enabled.

### Quick-start example

```properties
portal.maxDownloadBytes = "100GB"
portal.downloadPeriod = "24h"
portal.maxRangesAllowed = "16"
```

## File Inspection

These settings limit each server-side inspection request. Reaching a limit
produces a partial result; it does not affect ordinary downloads.

| Option | Type | Default | Description |
|---|---|---|---|
| `portal.inspectionMaxMessages` | Integer | `0` | Maximum scanner records inspected per request, including physical GRIB or BUFR messages; `0` means no record limit |
| `portal.inspectionMaxDuration` | Duration | *none* | Maximum duration per inspection request; unset means no time limit |

Configured durations must be positive; invalid settings cause inspection to fail.
The record limit counts physical messages for GRIB and BUFR, rows for CSV,
and one dataset or container record for NetCDF, image and video inspection.
It does not limit the number of variables or tracks within a record, or stop
parsing before that record is emitted; individual scanner bounds still apply.
The duration applies to the scan after authentication, not to authentication or
blocked response writes. A stalled remote ticket operation can retain an
inspection slot until it returns.

```properties
portal.inspectionMaxMessages = "1000"
portal.inspectionMaxDuration = "PT30S"
```

## Appearance & Branding

| Option | Type | Default | Description |
|---|---|---|---|
| `portal.color` | String | *none* | Colour for the portal header and footer (e.g. `black` or `#1a2b3c`) |
| `portal.title` | String | *none* | Title displayed at the top of the portal page (e.g. `Personal Data Store`) |
| `portal.tab` | String | *none* | Browser tab title (`<title>` HTML tag) |
| `portal.footer` | String | *none* | Text displayed in the portal footer (e.g. `Copyright ECMWF`) |
| `portal.warning` | String | *none* | Warning banner displayed below the page header (e.g. `Maintenance scheduled Saturday 02:00 UTC`) |
| `portal.welcome` | String | *none* | FTP welcome banner shown to the user on connect |
| `portal.msgTop` | String | *none* | Message displayed immediately before the file listing |
| `portal.msgDown` | String | *none* | Message displayed immediately after the file listing |
| `portal.sort` | String | *none* | Sort the listing by `size`, `target`, or `time` |
| `portal.order` | String | *none* | Sort direction when `portal.sort` is set: `asc` or `desc` |
| `portal.simpleList` | Boolean | `false` | Serve the directory listing as a plain text file list instead of an HTML page. Useful for command-line access (`curl`, `wget`) |
| `portal.trafficStats` | Boolean | `true` | Show the traffic statistics panel (connection count, quota usage). Automatically hidden when no connection limit is configured |

## Navigation & Path

| Option | Type | Default | Description |
|---|---|---|---|
| `portal.destination` | String | *none* | Default destination, removing the `DATA/DESNAME` path prefix from listings. The destination must be active and associated with this user |
| `portal.domain` | String | *none* | Default domain, removing the `DATA` path prefix. Ignored when `portal.destination` is also set |

## HTTP Headers & CORS

| Option | Type | Default | Description |
|---|---|---|---|
| `portal.headerRegistry` | String | *none* | Response header rules matched against the requested filename. Multi-line; each line follows the format `({operator} {value}) header=value;...`. Operators: `==`, `!=`, `.=` (starts-with), `=.` (ends-with); braces with `==` indicate a Java regex. Example: `(=. .grib) Content-Type=application/grib`. The headers `Accept-Ranges`, `Content-Disposition`, `ETag`, and `Last-Modified` cannot be overridden |
| `portal.corsAllowOrigin` | String | *none* | Sets `Access-Control-Allow-Origin` on HTTP GET/HEAD responses for the DNS-mapped portal path of this user. Use `*` for fully public datasets or a specific origin such as `https://app.example.com`. When set, the following headers are also added automatically: `Access-Control-Allow-Methods` (`GET, HEAD, OPTIONS`), `Access-Control-Allow-Headers` (`Range, Content-Type, Authorization`), `Access-Control-Expose-Headers` (`Content-Range, Content-Length, Accept-Ranges, ETag, Last-Modified`). OPTIONS preflight requests are answered with `204 No Content`. Leave empty (default) to fall back to the global `corsAllowOrigin` value in the `HttpPlugin` configuration |

### Quick-start example — CORS for a public open-data endpoint

```properties
portal.corsAllowOrigin = "*"
```

### Quick-start example — custom MIME types

```properties
portal.headerRegistry = "
(=. .grib) Content-Type=application/grib
(=. .nc) Content-Type=application/x-netcdf
(=. .zarr) Content-Type=application/octet-stream
"
```

## Operation Permissions

Each option takes a Java regex applied to the **full path** (including domain name). The operation is permitted only when the path matches. Leave unset to allow the operation unconditionally.

| Option | Type | Default | Description |
|---|---|---|---|
| `portal.getPathPermRegex` | Regex | *none* | Restrict file download (`get`) to matching paths |
| `portal.putPathPermRegex` | Regex | *none* | Restrict file upload (`put`) to matching paths |
| `portal.deletePathPermRegex` | Regex | *none* | Restrict file deletion to matching paths |
| `portal.dirPathPermRegex` | Regex | *none* | Restrict directory listing to matching paths |
| `portal.mkdirPathPermRegex` | Regex | *none* | Restrict directory creation to matching paths |
| `portal.rmdirPathPermRegex` | Regex | *none* | Restrict directory removal to matching paths |
| `portal.renamePathPermRegex` | Regex | *none* | Restrict file rename/move to matching paths |
| `portal.sizePathPermRegex` | Regex | *none* | Restrict file size queries to matching paths |
| `portal.mtimePathPermRegex` | Regex | *none* | Restrict modification-time queries to matching paths |

HTTP HEAD on a file is permitted when the user has `get`, `size`, or `mtime` permission for that file,
or `dir` permission for its parent directory. The corresponding path regex must match. A transfer-ID
alias is checked against the resolved file path, not the alias. Upload-only users therefore cannot
use HEAD to inspect existing files; grant one of these permissions if metadata access is needed.
HEAD on a directory requires `dir` permission.

### Quick-start example — allow uploads only under `/incoming`

```properties
portal.putPathPermRegex = "(.*):/data/incoming/(.*)"
```

## MQTT

| Option | Type | Default | Description |
|---|---|---|---|
| `portal.mqttPermission` | String | *none* | Comma-separated list of MQTT topic patterns this user may subscribe to. `+` matches one level; `#` (end only) matches multiple levels. Example: `ecpds/data/#,ecpds/status/+/report` |

## Auditing & History

| Option | Type | Default | Description |
|---|---|---|---|
| `portal.recordHistory` | Boolean | `true` | Record each upload/download in the data transfer history list. Disable for anonymous users that generate high request volumes |
| `portal.recordSplunk` | Boolean | `true` | Emit an INH (Incoming History) event for each upload/download to the enabled [operational event outputs](../event-logging/overview.md#choosing-event-outputs): Splunk file and/or OpenTelemetry |
| `portal.triggerEvent` | Boolean | `true` | Allow transfer history or operational event recording to be initiated. When `false`, this recording is suppressed regardless of `portal.recordHistory` or `portal.recordSplunk` |
| `portal.triggerLastRangeOnly` | Boolean | `true` | For HTTP `multipart/byteranges` requests, emit one aggregate event rather than one per range. If the download is interrupted, the event records bytes written before the interruption |
| `portal.updateLastLoginInformation` | Boolean | `true` | Record the last-login timestamp for this user. Consider disabling for anonymous/high-frequency users to avoid database flooding |

## Self-Service Registration

These options only apply when the Data User's **Portal Service** is set to **Self-Service**.
They control how subscriber self-registration and admin notifications work.

| Option | Type | Default | Description |
|---|---|---|---|
| `portal.registrationAutoApprove` | Boolean | `false` | When `true`, subscriber accounts are activated automatically as soon as the subscriber verifies their email, and login credentials are emailed to them immediately. When `false`, a new registration enters *Awaiting Approval* state and must be manually activated by an administrator via the Portal Subscribers page |
| `portal.registrationAdminEmail` | String | *none* | Email address to notify when a new registration is submitted, when a subscriber verifies their email and is awaiting approval, or when a subscriber is auto-activated. If empty, no admin notifications are sent |
| `portal.registrationEmailExtraVerify` | String | *none* | Optional extra text (plain text or HTML) appended at the bottom of the *Verify your data portal registration* email. Use this to include organisation-specific instructions, terms of use, or contact information for new registrants |
| `portal.registrationEmailExtraAccess` | String | *none* | Optional extra text (plain text or HTML) appended at the bottom of the *Your data portal access is ready* email. Use this to include onboarding instructions, usage guidelines, or support contact details |

**Example:**

```properties
portal.registrationAutoApprove = "true"
portal.registrationAdminEmail = "dataadmin@example.com"
portal.registrationEmailExtraVerify = "<p>By registering you agree to our <a href=\"https://example.com/terms\">Terms of Use</a>.</p>"
portal.registrationEmailExtraAccess = "<p>For help getting started, see our <a href=\"https://example.com/docs\">documentation</a> or contact <a href=\"mailto:support@example.com\">support@example.com</a>.</p>"
```

!!! tip "Global admin email fallback"
    `portal.registrationAdminEmail` can also be set globally in the Data Mover's
    `ecmwf.properties` (`[DataPortal]` section) as `registrationAdminEmail=you@org.com`. The per-user
    property takes precedence when set. Both `portal.registrationAutoApprove` and
    `portal.registrationAdminEmail` can differ independently across Data Users.

## Related

- [Data Portal use case](../use-cases/data-portal.md)
- [ECtrans Common Options](../transfer-modules/ectrans.md) — options that apply to every transfer module
- [Notifications (MQTT)](../notifications/mqtt-overview.md)
- [INH event fields](../event-logging/inh-fields.md)
- [DEA event fields](../event-logging/dea-fields.md)
