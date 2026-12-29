# HTTP / HTTPS Transfer Module

!!! info
    **Two-phase flow:** The acquisition engine runs **1 LIST** to discover files at the URL in the *Directory* field, then **2 GET** to fetch each one. The sections below cover both phases.
    All module options use the `http.` prefix and are written one `key=value` pair per line in the Host's option editor (see [Option syntax](index.md#option-syntax) for the notation of durations, byte sizes and booleans).
    Options with other prefixes (`acquisition.*`, `retrieval.*`) are described in [Acquisition options](../use-cases/acquisition-options.md). The module also accepts the [ECtrans common options](ectrans.md) (`ectrans.*`).
    The [Option reference](#option-reference) at the end of this page lists every `http.*` option with its type and default.
    The module can also upload files (PUT or POST) for dissemination; see [Upload settings](#upload-settings-dissemination-put).

## Minimal configuration

**Required (set in the Host form, not in the Properties):** *Hostname/IP* and a *Directory*. For an acquisition, the
Directory holds the URL to list or download (see [Listing](#listing)); for a dissemination, it holds the target path.
The Host's **Transfer Method** must use the `http` module. No `http.*` option is strictly required: every option has a
default, but the default scheme is `http` and the default port is `80`, so for an HTTPS server set both:

```properties
http.scheme = "https"
http.port = "443"
http.sslValidation = "yes"
```

For a server that lists its files in an HTML page, set the Directory to the page URL (for example
`https://data.example.com/products/`). The default listing parser (`html`) then collects every link of the page.

## Delivery trace

Each failed attempt records a bounded **delivery trace** (host option
`ectrans.trace`: `failures` by default, `all`, `off`): every request the module
sends, including each redirect, authentication round and retry, with the method,
the target (the query string is replaced by `?...` because it can carry a token),
the status, the time it took and the response headers that help to diagnose
(`server`, the redirect `location` without its query, `retry-after`,
`content-length`, request identifiers such as `x-request-id`, and only the
**scheme** of a `www-authenticate` challenge). It also records the connection
endpoints and, for HTTPS, the TLS protocol, cipher suite and server certificate
subject, and the cause of a request that failed before an answer (connection
refused, timeout, handshake failure). No request header, credential or cookie is
recorded. It is stored for 14 days, shown on the Monitor data transfer page and
read with the MCP tool `ecpds_get_delivery_trace`.

## Listing

The **Directory** field holds the URL (or MQTT topic). Choose the mode that matches how the remote server exposes its data.

### OpenECPDS destination replication with Aviso

Use `http.avisoMode=yes` for native inventory plus bounded Aviso replay, with
Master-owned durable progress and version-pinned HTTPS downloads. See
[one-way Aviso replication](../notifications/aviso-acquisition.md) for account
permissions and complete Host configuration.

### HTML directory listing

URL returns an HTML page. OpenECPDS fetches it and extracts links using a CSS selector (evaluated by Jsoup, a Java HTML parser). Sub-directories are optionally followed recursively.

```properties
# Only override what differs from the defaults shown
http.dodir = "yes"             # fetch & parse the URL (default: yes)
http.select = "a[href]"        # CSS selector for link elements
http.attribute = "href"        # element attribute to extract (empty = element text)
http.listRecursive = "yes"     # follow sub-directory links
http.listMaxThreads = "10"     # parallel listing threads (default: 10)
http.listMaxWaiting = "100"    # max queued listing jobs (default: 100)
http.listMaxFiles = "500000"   # stop collecting after this many files
http.listMaxDirs = "50000"     # max nesting depth of sub-directories to follow
http.maxSize = "10MB"          # reject HTTP responses larger than this
http.useHead = "yes"           # HEAD per entry to get size & date (faster)
http.ftpLike = "yes"           # parse response as FTP-style lines
http.ftpuser = "myuser"        # owner user name in FTP-style listing entries
http.ftpgroup = "mygroup"      # owner group name in FTP-style listing entries
```

!!! info
    `http.dodir` defaults to `"yes"` — no need to set it explicitly for this mode.

### Structured data — CSV / JSON / XML / STAC

URL returns a machine-readable manifest (e.g. a NASA CMR CSV, an S3 inventory, a STAC catalog). Set `http.parser` and map columns/fields via `http.parserOptions`.

#### CSV

```properties
http.dodir = "yes"
http.parser = "csv"
# parserOptions keys (comma-separated key=value):
#   nameCol   -> file name column                         (default: 0)
#   urlCol    -> download URL column                      (default: 2)
#   timeCol   -> timestamp column                         (default: 1)
#   sizeCol   -> size column                              (default: disabled)
# Columns accept 0-based indexes or exact header names; -1 disables a column.
#   sizeUnit  -> size unit                                (default: B)
#   delimiter -> field separator (first character only)   (default: ,)
#   header    -> skip the first (header) row             (default: true)
#   trim      -> remove blanks around each value         (default: true)
http.parserOptions = "nameCol=0,urlCol=2,timeCol=1,sizeCol=3"

# Example - NASA CMR granules.csv:
# Granule UR | Producer ID | Start Time | End Time | Online Access URLs | ... | Size
#  col 0        col 1         col 2        col 3       col 4                   col 8
# Use nameCol=1,urlCol=4,timeCol=2.
# Only add sizeCol=8 with sizeUnit set to the catalogue's documented unit.
# For a feed reporting binary megabytes, add: ,sizeCol=8,sizeUnit=MiB
```

#### JSON

```properties
http.parser = "json"
# Defaults: arrayPath=items, nameField=name, urlField=url, timeField=time, sizeField=size
http.parserOptions = "arrayPath=results,nameField=filename,urlField=downloadUrl,timeField=updatedAt,sizeField=bytes"
```

#### STAC (SpatioTemporal Asset Catalog)

```properties
http.parser = "stac"
# Defaults: arrayPath=features, nameField=id
#           urlField=assets.data.href, timeField=properties.start_datetime
# Size defaults to file:size on the selected asset (assets.data.file:size here).
http.parserOptions = "arrayPath=features,nameField=id,urlField=assets.data.href,timeField=properties.start_datetime"
```

#### XML

```properties
http.parser = "xml"
# Defaults: arrayPath=items.item, nameField=name, urlField=url, timeField=time, sizeField=size
http.parserOptions = "arrayPath=catalog.file,nameField=name,urlField=href,sizeField=length"
```

#### S3 inventory CSV

For an inventory available over HTTP, use `s3` and provide an HTTP base URL for
the objects. The inventory must be uncompressed CSV.

```properties
http.parser = "s3"
# Defaults: keyCol=key, bucketCol=bucket, sizeCol=size, timeCol=last_modified
http.parserOptions = "keyCol=key,sizeCol=size,timeCol=last_modified,baseUrl=https://storage.example.com/bucket"
```

Columns accept exact header names or zero-based indexes. For a headerless inventory,
set `header=false` and map the indexes to its configured column order.

#### Sizes, timestamps and metadata requests

Use **Test on Server → Preview File Content → Parse Preview** to verify extraction
against the current **Options → Properties**, including unsaved edits. Each parsed
record shows its name, URL, byte size, UTC timestamp and missing-metadata warnings.
This parses only the loaded sample; it does not download linked files or apply
acquisition filters.

CSV, JSON, XML, STAC and S3 inventory use the same `sizeUnit` option. The default
is `B` (bytes); `bytes` is also accepted. Units match ECtrans byte-size options:
`KB`, `MB`, `GB`, `TB`, `PB`, `EB` and their explicit binary aliases
`KiB`, `MiB`, `GiB`, `TiB`, `PiB`, `EiB` all use powers of 1,024.
For example, `MB` and `MiB` both mean 1,048,576 bytes, not 1,000,000 bytes.
Unit names are case-insensitive. Fractional catalogue values are converted to bytes and rounded
to the nearest byte, with halves rounded up. Zero is a valid size for an empty file.
Choose the unit documented by the source; it is not inferred from the numeric value.
For a source reporting decimal megabytes, convert its sizes to bytes before using
them; `sizeUnit=MB` does not select decimal units. ECtrans byte-size properties
accept whole numbers (for example, `http.maxSize="10MiB"`); fractional values are
supported only for catalogue metadata conversion.

For JSON and XML, `sizeField` accepts a dot-separated field path, like the other
field mappings. For STAC, it defaults to `file:size` on the asset identified by
`urlField`; override `sizeField` when the catalogue uses another field.

Timestamps accept ISO-8601 instants, dates (`YYYY-MM-DD`, interpreted at midnight UTC)
or epoch milliseconds. Missing or invalid sizes and timestamps remain unknown;
invalid values are logged. Unsupported size units fail the listing explicitly.
If both a valid size and timestamp are available, HTTP acquisition uses them without
an additional per-file metadata request. Otherwise it uses HEAD (or GET when
`http.useHead=no`) to obtain the missing information.

FTP-style listings already provide sizes in bytes and retain their native timestamp
parsing. HTML listings do not have structured size fields and continue to obtain
metadata per file. MQTT uses its existing `http.mqttSize` (bytes) and
`http.mqttTime` (epoch milliseconds) mappings.

!!! info
    For REST API URLs containing `?` parameters, set `http.urldir = "no"` to prevent a trailing slash from being appended automatically.

### Single file URL

The Directory URL *is* the file to download. One HEAD (or GET) is issued to obtain size and modification time; the result is a single listing entry.

```properties
http.urlIsFile = "yes"
http.urlIsFileName = "data.nc"   # optional: override the stored file name
http.useHead = "yes"             # HEAD to get size & date (recommended)
```

!!! tip
    Combine with a JavaScript Directory that builds a date-based URL dynamically.

### ECMWF GRIB index

For an ECMWF-style JSON Lines `.index` and its same-basename `.grib2`, set the
Host Directory to the absolute index URL on the configured HTTP Host origin:

```properties
http.gribIndexMode = "yes"
http.gribIndexSelect = "{"param":["2t","10u"],"levtype":"sfc","stream":"oper","type":"fc"}"
http.scheme = "https"
http.port = "443"
http.sslValidation = "yes"
http.strict = "yes"
```

For example, with the Master JVM timezone set to UTC, this Directory selects
the previous UTC day's 00z cycle, forecast step 6:

```text
https://data.ecmwf.int/forecasts/$date/00z/ifs/0p25/oper/$date000000-6h-oper-fc.index
```

Set `acquisition.datedelta = "-1d"`; `acquisition.dateformat` defaults to
`yyyyMMdd`. The scheduler expands `$date` using the Master JVM's default
timezone, not `acquisition.serverTimeZoneId`.

The selection is a JSON object; each key must match a string metadata value
exactly, and an array provides alternatives. `{}` selects all records. It
does not interpret ranges, aliases or meteorological semantics. At most 32
criteria and 256 alternatives per criterion are accepted. `http.ftpLike`
must be enabled; MQTT and Aviso modes must be disabled. Index mode replaces
normal directory and `urlIsFile` listing. URLs must use HTTP(S) and a plain
ASCII path ending in `.index`, without userinfo, query, fragment, percent
encoding or dot path segments. The data URL is the same URL with `.grib2`
substituted for `.index`.

The index is limited by `http.maxSize` and an absolute 16 MiB ceiling, and to
100,000 records. `http.listMaxFiles` limits selected records; exceeding a limit,
invalid JSON, duplicate keys, invalid bounds or overlapping records fails the
listing. LIST obtains the size from the index without per-field HEAD requests.
Each regular file's source is `/grib-index/z<path>/<param>-<sha256>.grib2`
(or `field` when `param` is unsuitable); its default target is the final path
component. The path is raw DEFLATE of the ASCII index path, encoded as
unpadded URL-safe Base64. The SHA-256 input is the configured HTTP origin
(scheme, host, port) plus that index path in UTF-8, a zero byte, and compact
JSON of the entire record with top-level keys sorted lexicographically.
Source identities are limited to 232 characters and paths to 4096 bytes;
an index whose encoded identity cannot fit fails the listing. They resolve
without a cache and retain their original date after later listings.
The listing timestamp is a fixed historical placeholder, not the product time;
do not use age filters for these entries.

SIZE and GET each re-fetch the index identified by the queued source on the
configured origin and require the identical canonical record. SIZE returns its
`_length` without a HEAD or data-file request; GET streams its byte range.
An index can change between SIZE and GET, so both validate independently.
Changing the configured origin or any selected record invalidates already queued
identities. For a source that publishes one fixed index URL, set the optional
`http.gribIndexUrl`; it must exactly equal the Directory. Changing it, or
switching between fixed and rolling modes, invalidates queued identities.
Leave it empty for rolling directories.
The server must return unencoded HTTP
206, exact Content-Range and Content-Length; truncation fails the download.
Resumption is not supported. Redirects and credentials follow the normal HTTP
Host settings, but compression is disabled for this mode. Since the index has
no content digest or data-file version, an origin that changes GRIB bytes
without changing the corresponding index record cannot be detected; publish
immutable, consistently paired index and data files.

### URL as-is — no listing fetch

Adds the URL directly to the listing without fetching its content during the LIST phase. The URL is downloaded during the subsequent GET phase.

```properties
http.dodir = "no"    # add URL to listing without fetching content
http.useHead = "no"  # no HEAD request during listing
```

!!! info
    Commonly used with a JavaScript Directory that generates multiple URL lines — each line becomes one listing entry.

### MQTT broker — real-time notifications

Subscribes to an MQTT broker. The **Directory** field is the *topic filter* (e.g. `cache/+/data/core/weather/#`). With the default `script` profile, each received message is processed by the configured extraction script. Selecting the optional [WIS2 profile](../notifications/wmo-wis2.md#optional-wis2-acquisition-profile) or an installed profile replaces that script's interpretation, not the MQTT transport.

```properties
http.mqttMode = "yes"
http.mqttProfile = "script"                # script (default) | wis2 | installed profile ID
http.mqttScheme = "ssl"                    # ssl | tcp  (default: ssl)
http.mqttPort = "8883"                     # broker port (default: 8883)
http.mqttUrl = "ssl://broker.example.com:8883"  # alternative URL, overrides mqttScheme+mqttPort+hostname
http.mqttAwait = "PT30M"                   # how long to listen per cycle
http.mqttCleanStart = "yes"                # fresh session (no backlog on reconnect)
http.mqttKeepAliveInterval = "PT30S"       # PING interval
http.mqttConnectionTimeout = "PT30S"       # connect timeout
http.mqttMaxFiles = "2000000"              # max notifications per cycle
http.mqttSubscriberId = "my-client-id"     # MQTT client ID (auto-generated if absent)
http.mqttQos = "1"                         # QoS level: 0, 1 or 2

# Durable subscriptions (messages buffered across restarts):
http.mqttPersistence = "yes"
http.mqttPersistenceMode = "file"          # file | memory
http.mqttPersistenceDirectory = "/var/tmp/mqtt"  # default: the Java temporary directory
http.mqttSessionExpiryInterval = "1d"      # how long broker retains the session
```

#### Fields extracted from each MQTT message (script profile)

```properties
http.mqttHref = "..."            # download URL
http.mqttSize = "..."            # file size in bytes
http.mqttTime = "..."            # timestamp (epoch ms)
http.mqttBody = "..."            # inline payload (stored as file content)
http.mqttAddPayload = "yes"      # attach raw MQTT payload bytes as the file
http.mqttAlternativeName = "..." # override the stored file name
```

#### JavaScript editor example (WIS2 / Global Broker)

```javascript
// mqttPayload (parsed JSON) and mqttTopic are injected automatically
const link = mqttPayload.links.find(l => l.rel === 'canonical');
if (link) {
  return { http: {
    mqttHref:            link.href,
    mqttSize:            link.length,
    mqttTime:            Date.parse(mqttPayload.properties.pubtime),
    mqttAlternativeName: mqttPayload.properties.data_id.split('/').pop()
  }};
}
```

### Trailing slash handling

A `/` is auto-appended to the URL unless it contains `?` or ends with `.html` / `.htm` / `.txt`. Override with:

```properties
http.urldir = "yes"   # always append /
http.urldir = "no"    # never append /  (required for REST API URLs with ?params)
```

## Auth

### 1. Static Bearer / API token

Inject a fixed token via `http.headers`. Multiple headers are separated by `\n`.

```properties
http.headers = "Authorization: Bearer <token>"
http.authheader = "no"    # disable HTTP Basic auth header (not needed with Bearer)
http.credentials = "no"   # disable credential provider

# Multiple headers - use \n as the line separator:
http.headers = "Authorization: Bearer <token>\nX-Api-Key: <key>"
```

!!! warning
    Tokens stored here persist in the database. Use **dynamic token refresh** (below) for tokens that expire.

### 2. HTTP Basic Authentication

Set **Login** and **Password** in the Host *Identity* card. There are two ways to send them:

```properties
# Way 1 (default): send the Authorization: Basic header with every request.
http.authheader = "yes"

# Way 2: wait for the server's 401 challenge and answer it.
http.authheader = "no"
http.credentials = "yes"  # answer the challenge with the Login and Password (default: yes)
http.authcache = "yes"    # optional: send the credentials immediately and skip the 401 round-trip
```

`http.credentials` and `http.authcache` are only used when `http.authheader` is `no`.

### 3. Dynamic token refresh (JavaScript)

For tokens with limited lifetimes (OAuth 2, NASA Earthdata, etc.). Define a function in the **JavaScript** editor; the engine calls it automatically when the cached token is near expiry.

```properties
# In the Properties editor:
http.tokenFunction = "getAuthToken"   # JS function to call  (default: getAuthToken)
http.tokenHeader = "Authorization"    # which header to update with the new token
http.tokenLookahead = "60"            # refresh N seconds before the token expires
# The following two are managed automatically - do not set them manually:
# http.tokenValue  = ""              # current token value (written back after refresh)
# http.tokenExpiry = "-1"            # token expiry epoch-ms (written back after refresh)
```

#### In the JavaScript editor

```javascript
function getAuthToken() {
  // Available helpers:
  //   setup.get("http.login")     -> host Login field value
  //   setup.get("http.password")  -> host Password field value
  //   setup.get("http.basicAuth") -> "Basic <base64(login:password)>"
  //   http.get(url, headers)      -> { status: 200, body: "..." }
  //   http.post(url, headers, body) -> { status: 200, body: "..." }

  var resp = http.post(
    "https://auth.example.com/oauth/token",
    { "Content-Type": "application/x-www-form-urlencoded" },
    "grant_type=client_credentials&client_id=X&client_secret=Y"
  );
  var data = JSON.parse(resp.body);
  return { http: {
    tokenValue:  "Bearer " + data.access_token,
    tokenExpiry: Date.now() + data.expires_in * 1000   // epoch ms
  }};
}
```

!!! info
    The function must return a nested object `{ http: { tokenValue: "...", tokenExpiry: <epoch ms> } }`. `tokenValue` is the full header value (for example `Bearer ...`). The returned token replaces the matching header line in `http.headers` and is persisted automatically. When `tokenExpiry` is missing or zero, the token is used for the current transfer only and a new one is requested at the next transfer. The function is called only when the JavaScript editor contains the function name. If the call fails, a warning is logged and the transfer continues with the headers already stored.

## Connection

### Scheme, host & port

```properties
http.scheme = "https"   # http | https  (default: http)
http.port = "443"       # port (default: 80)
```

### SSL / TLS

```properties
http.sslValidation = "no"              # no = accept any server certificate (default); yes = validate it
http.protocol = "TLS"                  # SSL context protocol: TLS | TLSv1.2 | TLSv1.3 (default: TLS)
http.supportedProtocols = "TLSv1.2"   # comma-separated protocols allowed on the connection
                                       # (default: TLSv1,TLSv1.1,TLSv1.2,TLSv1.3)
http.strict = "no"                     # yes = verify that the certificate matches the host name (default: no)
```

!!! warning
    With the default settings (`http.sslValidation=no`, `http.strict=no`) an HTTPS server certificate is not
    checked. For production Hosts set both options to `yes`.

### Proxy

```properties
# Semicolon-separated key=value pairs: host (required), protocol (default: http), port (default: 8080)
http.proxy = "host=proxy.example.com;protocol=http;port=8080"
# Leave unset to connect directly
```

### Redirects & compression

```properties
http.maxRedirects = "5"                      # max redirects to follow (default: 5)
http.allowCircularRedirects = "no"           # allow repeated redirects to the same URL
http.allowCrossAuthorityAuthRedirect = "yes" # keep following a redirect to a different host/scheme/port
                                              # even with an Authorization/Cookie header set (default: yes)
http.enableContentCompression = "yes"        # accept gzip / deflate responses
```

`http.allowCrossAuthorityAuthRedirect` allows redirects to a different scheme, host
or port even when the request carries an `Authorization` or `Cookie` header.
This is enabled by default for providers such as NASA Earthdata that redirect
authenticated requests to a different host, such as a presigned storage URL.
Set it to `"no"` on a Host to block these redirects when credentials are present,
reducing the risk of credential exposure to an unintended authority.

### Rate limiting & overload protection

Slow or rate-limiting sites can be overwhelmed by too many concurrent/rapid requests — and may respond by banning the
source IP. These options pace outgoing requests and cooperate with server-side throttling:

```properties
# Cap the request rate: never start two requests less than this far apart,
# across all requests (including concurrent listing threads). Disabled by default.
http.minRequestInterval = "500ms"

# On "429 Too Many Requests" / "503 Service Unavailable", wait and retry automatically
# instead of failing immediately (up to "http.rateLimitRetryCount" times).
http.honorRetryAfter = "yes"       # honor the server's "Retry-After" header, if present (default: yes)
http.maxRetryAfter = "5m"          # cap on how long any single wait may be (default: 5m)
http.rateLimitRetryCount = "5"     # max automatic retries for a single request (default: 5)

# When no "Retry-After" header is present, back off exponentially instead (with jitter):
# attempt 1 = ~2s, attempt 2 = ~4s, attempt 3 = ~8s, ... capped by "http.maxRetryAfter".
http.rateLimitBackoff = "2s"
```

!!! note
    `http.rateLimitRetryCount` retries a single HTTP request in place; it is independent from — and applied before —
    the generic `ectrans.retryCount` / `ectrans.retryFrequency`, which retry the whole transfer after it has failed.
    A request with a body (PUT/POST) is only auto-retried if its content is repeatable (e.g. backed by a file or byte
    array rather than a single-use stream); otherwise the error is surfaced immediately so the outer retry mechanism
    can re-open the transfer from scratch.

### URL encoding & path handling

```properties
http.encodeURL = "no"       # percent-encode special characters in the URL path
http.hasParameters = "no"   # treat the URL query string as part of the file path
                            # (use "yes" when query params must survive normalisation)
```

### Upload settings (dissemination / PUT)

```properties
http.uploadEndPoint = "/upload"     # alternative PUT / POST endpoint path
http.usePost = "no"                 # use POST instead of PUT for uploads
http.useMultipart = "no"            # use multipart/form-data encoding
http.multipartMode = "LEGACY"       # LEGACY | STRICT | EXTENDED (default: LEGACY)
http.filenameAttribute = "filename" # multipart field name for the filename
```

## Registration

After the LIST phase each discovered URL is evaluated by the acquisition engine. These options control which files are queued and how they are stored.

### File age filter

A JavaScript boolean expression. Variables: `$age` (ms since modification), `$time1` / `$time2` (remote / local timestamps).

```properties
acquisition.fileage = "$age < 7d"
# Accept files modified within the last 7 days

acquisition.fileage = "$age > (5*60*1000) && $age < (20*24*60*60*1000)"
# Accept files between 5 minutes and 20 days old
```

### Lifetime & metadata

```properties
acquisition.lifetime = "PT168H"
# How long to retain the file in OpenECPDS (ISO-8601 duration = 7 days)

acquisition.metadata = "targetname=$destination/data/$target[11]"
# Compute the target path/name.
# Supported tokens: $target[start..end], $date[dateformat=...],
#                   $destination, $link

acquisition.target = "$link"
# Use the listing URL as the file's target name (useful with MQTT)
```

### Requeue behaviour

```properties
acquisition.requeueonupdate = "yes"         # requeue if remote file has changed
acquisition.requeueonsamesize = "no"        # requeue even if size is identical
acquisition.requeueOnFailure = "yes"        # requeue after a retrieval failure
acquisition.requeueon = "$time2 > $time1"  # custom requeue condition expression
```

### Queue control

```properties
acquisition.standby = "no"           # queue immediately (yes = only on explicit demand)
acquisition.listSynchronous = "no"   # run listing async (yes = wait for full list)
acquisition.maximumDuration = "PT24H" # max wall-clock time for one acquisition cycle
acquisition.priority = "99"          # transfer queue priority (lower = earlier)
acquisition.uniqueByTargetOnly = "yes" # deduplicate by target name only (ignore URL)
```

### Retrieval tuning

```properties
retrieval.minimumRate = "100B"          # abort if transfer rate drops below this
retrieval.maximumDuration = "PT1H40M"   # abort if a single file takes longer
retrieval.interruptSlow = "yes"         # enable the slow-transfer kill switch
```

A large file can also be retrieved in several parallel pieces with the `retrieval.chunkSize` option
(see [Retrieval by Chunks](../use-cases/acquisition-options.md#retrieval-by-chunks)). This requires a server that
answers HTTP `Range` requests; otherwise the file is retrieved in one piece.

### Symlinks & inline payload (MQTT)

```properties
acquisition.useSymlink = "yes"         # record as symlink (typical for MQTT flows)
acquisition.payloadExtension = ".json" # append extension to inline payload files
http.mqttAddPayload = "yes"            # use MQTT message body as the file content
http.isSymlink = "yes"                 # force the symlink detector to always return this value
http.failOnEmptySymlink = "yes"        # fail listing if a symlink has no Content-Disposition filename
```

`http.multipartMode` selects the multipart encoding when `http.useMultipart` is `yes`. The values are the modes of
the Apache HttpClient library: `LEGACY` (the default; the form that most servers accept), `STRICT` (follows the MIME
standards strictly) and `EXTENDED` (allows UTF-8 characters in file names). A file is uploaded as a single form field
named by `http.filenameAttribute`.

## Option reference

Booleans accept `yes`/`true` and `no`/`false`. *none* means that the option has no value and the feature it controls is off.

### Listing and URL handling

| Option | Type | Default | Description |
|---|---|---|---|
| `http.dodir` | Boolean | `true` | `true` = fetch the Directory URL and parse the response to build the listing. `false` = add the URL to the listing without fetching it |
| `http.urlIsFile` | Boolean | `false` | `true` = the Directory URL is the file itself and the listing has a single entry |
| `http.urlIsFileName` | String | *none* | With `http.urlIsFile`, the file name to store instead of the name taken from the URL |
| `http.urldir` | Boolean | *automatic* | `true` = always end the Directory URL with `/`; `false` = never. When unset, `/` is added unless the URL contains `?` or ends with `.html`, `.htm` or `.txt` |
| `http.parser` | String | `html` | How the response is parsed: `html`, `csv`, `json`, `xml`, `stac`, `s3` or `script`. With `script` no built-in parsing is applied to the response |
| `http.parserOptions` | String | *none* | Comma-separated `key=value` pairs for the `csv`, `json`, `xml`, `stac` and `s3` parsers (see the sections above) |
| `http.select` | String | `a[href]` | CSS selector for the HTML elements that give the file names. An empty value processes the page text line by line |
| `http.attribute` | String | *empty* | Attribute of the selected elements that holds the link. When empty, the text of the element is used |
| `http.listRecursive` | Boolean | `false` | Follow the sub-directory links found in an HTML listing |
| `http.listMaxThreads` | Integer | `10` | Number of listing threads and maximum number of simultaneous HTTP connections |
| `http.listMaxWaiting` | Integer | `100` | Maximum number of directories waiting in the queue to be listed |
| `http.listMaxFiles` | Integer | `500000` | Stop collecting entries after this many files |
| `http.listMaxDirs` | Integer | `50000` | Maximum nesting depth of the sub-directories followed during a recursive listing. Sub-directories deeper than this are skipped (a warning is logged) |
| `http.maxSize` | ByteSize | `10MB` | A listing response whose declared `Content-Length` is this size or larger is rejected (also limits the GRIB index) |
| `http.useHead` | Boolean | `false` | Use `HEAD` requests to read the size and date of each entry. When `false`, `GET` is used. When a `HEAD` request is not answered with `200`, a `GET` request is sent for that entry |
| `http.ftpLike` | Boolean | `true` | Use the FTP-style listing mode, which processes directories with several threads (`http.listMaxThreads`, `http.listMaxWaiting`) and produces FTP-style entries. It is required for MQTT notification profiles, Aviso replication and the GRIB index mode |
| `http.ftpuser` | String | *none* | Owner user name shown in FTP-style listing entries. When unset, the Host Login is used (`nouser` when the Host has no Login) |
| `http.ftpgroup` | String | *none* | Owner group name shown in FTP-style listing entries. When unset, the Host Login is used (`nogroup` when the Host has no Login) |
| `http.isSymlink` | Boolean | *none* | `true` or `false` forces how entries are treated as symbolic links (the file name is then read from the `Content-Disposition` header). When unset, the module decides for each entry |
| `http.failOnEmptySymlink` | Boolean | `false` | Fail the listing when a symbolic-link entry has no file name in its `Content-Disposition` header |
| `http.encodeURL` | Boolean | `false` | Percent-encode special characters in the URL path |
| `http.hasParameters` | Boolean | `false` | Keep the query string as part of the file path |
| `http.gribIndexMode` | Boolean | `false` | Acquire single messages from an ECMWF GRIB index (see [ECMWF GRIB index](#ecmwf-grib-index)) |
| `http.gribIndexUrl` | String | *empty* | Optional fixed index URL; when set it must equal the Directory |
| `http.gribIndexSelect` | String | `{}` | JSON object selecting the index records by exact metadata values. `{}` selects all records |

### Connection, TLS and authentication

| Option | Type | Default | Description |
|---|---|---|---|
| `http.scheme` | String | `http` | `http` or `https` |
| `http.port` | Integer | `80` | Server TCP port (use `443` with `https`) |
| `http.sslValidation` | Boolean | `false` | `true` = validate the server certificate; `false` = accept any certificate. With `http.avisoMode`, an unset value counts as `true` |
| `http.strict` | Boolean | `false` | `true` = check that the certificate matches the host name. With `http.avisoMode`, an unset value counts as `true` |
| `http.protocol` | String | `TLS` | Java SSL context protocol name (for example `TLS`, `TLSv1.2`) |
| `http.supportedProtocols` | List | `TLSv1,TLSv1.1,TLSv1.2,TLSv1.3` | Comma-separated TLS versions that may be negotiated |
| `http.proxy` | String | *none* | HTTP proxy: `host=...;protocol=http;port=8080` (`host` is required) |
| `http.maxRedirects` | Integer | `5` | Maximum number of redirects followed for one request |
| `http.allowCircularRedirects` | Boolean | `false` | Allow a redirect to a URL that was already visited |
| `http.allowCrossAuthorityAuthRedirect` | Boolean | `true` | Follow a redirect to another scheme, host or port even when the request carries an `Authorization` or `Cookie` header |
| `http.enableContentCompression` | Boolean | `true` | Ask for and decompress `gzip`/`deflate` responses |
| `http.headers` | String | *empty* | Extra request headers, one `Name: value` per line (`\n` separates lines in a one-line value) |
| `http.authheader` | Boolean | `true` | Send the `Authorization: Basic` header built from the Login and Password |
| `http.credentials` | Boolean | `true` | When `http.authheader` is `false`, answer authentication challenges with the Login and Password |
| `http.authcache` | Boolean | `false` | With `http.credentials`, send the credentials before the server asks for them |
| `http.tokenFunction` | String | `getAuthToken` | Name of the JavaScript function that returns a fresh token |
| `http.tokenHeader` | String | `Authorization` | Header that receives the token |
| `http.tokenLookahead` | Integer | `60` | Seconds before the expiry at which the token is renewed. `0` renews it only after it has expired |
| `http.tokenValue` | String | *empty* | Current token. Written by the module; do not set it |
| `http.tokenExpiry` | Long | `-1` | Expiry time of the current token in epoch milliseconds. Written by the module; do not set it |

### Rate limiting

| Option | Type | Default | Description |
|---|---|---|---|
| `http.minRequestInterval` | Duration | *none* | Minimum time between the starts of two requests. When unset, requests are not paced |
| `http.honorRetryAfter` | Boolean | `true` | `true` = after a `429` or `503` answer, wait for the time given by the `Retry-After` header (seconds or HTTP date) when it is present. `false` = ignore that header and always use the backoff of `http.rateLimitBackoff`. The request is retried in both cases, up to `http.rateLimitRetryCount` times |
| `http.maxRetryAfter` | Duration | `5m` | Longest wait for one retry |
| `http.rateLimitRetryCount` | Integer | `5` | Maximum number of automatic retries of one request after a `429` or `503` answer. `0` disables the retries |
| `http.rateLimitBackoff` | Duration | `2s` | First wait when there is no `Retry-After` header; it doubles at each retry (plus up to 20% random jitter) |

### Upload (dissemination)

| Option | Type | Default | Description |
|---|---|---|---|
| `http.uploadEndPoint` | String | *empty* | Path to send uploads to instead of the file path |
| `http.usePost` | Boolean | `false` | Use `POST` instead of `PUT`. In both cases the upload succeeds only when the server answers `200` or `201`; an upload cannot be appended to an existing file |
| `http.useMultipart` | Boolean | `false` | Send the file as `multipart/form-data`. The whole file is read into memory before it is sent, so avoid it for very large files |
| `http.multipartMode` | String | `LEGACY` | `LEGACY`, `STRICT` or `EXTENDED` (see above) |
| `http.filenameAttribute` | String | `filename` | Name of the multipart form field that carries the file |

### MQTT listing

| Option | Type | Default | Description |
|---|---|---|---|
| `http.mqttMode` | Boolean | `false` | Subscribe to an MQTT broker instead of fetching a URL; the Directory is the topic filter |
| `http.mqttProfile` | String | `script` | How notifications are interpreted: `script`, `wis2` or an installed profile name |
| `http.mqttUrl` | String | *none* | Broker URL (for example `ssl://broker.example.com:8883`). When unset, it is built from `http.mqttScheme`, the Host name and `http.mqttPort` |
| `http.mqttScheme` | String | `ssl` | `ssl` (TLS) or `tcp` |
| `http.mqttPort` | Integer | `8883` | Broker port |
| `http.mqttAwait` | Duration | `60s` | How long the module listens for messages in each listing cycle |
| `http.mqttMaxFiles` | Integer | `1000000` | Stop listening after this many messages |
| `http.mqttQos` | Integer | `1` | Subscription quality of service: `0`, `1` or `2` |
| `http.mqttCleanStart` | Boolean | `false` | `true` = start a fresh session at each connection and do not receive messages sent while disconnected |
| `http.mqttSessionExpiryInterval` | Duration | `1d` | How long the broker keeps the session after a disconnection |
| `http.mqttConnectionTimeout` | Duration | `30s` | Maximum time to connect to the broker |
| `http.mqttKeepAliveInterval` | Duration | `60s` | Interval of the keep-alive messages sent to the broker |
| `http.mqttSubscriberId` | String | *random* | MQTT client identifier. When unset, a random identifier is generated for each connection |
| `http.mqttPersistence` | Boolean | `false` | Store in-flight messages on disk or in memory (see `http.mqttPersistenceMode`) |
| `http.mqttPersistenceMode` | String | `file` | `file` or `memory`. Only used when `http.mqttPersistence` is `true` |
| `http.mqttPersistenceDirectory` | String | *Java temporary directory* | Directory used by the `file` persistence mode |
| `http.mqttHref` | String | *none* | Download URL of a message (set by the extraction script) |
| `http.mqttSize` | ByteSize | *none* | File size of a message in bytes (set by the extraction script) |
| `http.mqttTime` | Integer | `-1` | Timestamp of a message in epoch milliseconds (set by the extraction script). `-1` = unknown |
| `http.mqttBody` | String | *none* | Inline content of a message, stored as the file content (set by the extraction script) |
| `http.mqttAddPayload` | Boolean | `false` | Attach the raw MQTT payload to the entry |
| `http.mqttAlternativeName` | String | *none* | File name to store instead of the name taken from the URL (set by the extraction script) |

### Aviso replication

These options select one-way replication from another OpenECPDS installation. They are described in
[one-way Aviso replication](../notifications/aviso-acquisition.md).

| Option | Type | Default | Description |
|---|---|---|---|
| `http.avisoMode` | Boolean | `false` | Enable Aviso replication |
| `http.avisoUrl` | String | *none* | Address of the source Aviso service |
| `http.avisoDestination` | String | *none* | Name of the Destination on the source installation |
| `http.avisoSourceId` | String | *none* | Stable identifier of the source installation |
| `http.avisoReconcile` | Duration | `1d` | How often a complete inventory is read again |
| `http.avisoMaxEvents` | Integer | `1000` | Maximum number of events read in one discovery cycle |
| `http.avisoCursor` | String | *empty* | Progress marker. Set by the Master; do not set it |
| `http.avisoInventoryAt` | String | `0` | Time of the last complete inventory. Set by the Master; do not set it |

## Related

- [Transfer Modules overview](index.md)
- [MQTT Notification System](../notifications/mqtt-overview.md)
- [Acquisition options](../use-cases/acquisition-options.md)
