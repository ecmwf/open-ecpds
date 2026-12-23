# FDB transfer module

The `fdb` module archives and retrieves GRIB fields using the FDB remote
protocol. It is not general file storage. Configure the destination/host location
as `fdb://host[:port]` or `host[:port]` (bracket IPv6 addresses). Host options
`fdb.port`, `fdb.connections` (1 or 2), and `fdb.timeout` override the
`[FdbModule]` defaults of the Mover configuration (see the [option reference](#option-reference)); timeout must be positive and at most five minutes.
Timeout values use the usual ECtrans duration syntax (for example `30s`). Each FDB Host must also
set a positive `fdb.maxStagingSize`; this per-transfer limit is not a shared
disk quota. Use a dedicated temporary filesystem with an enforced quota and
capacity monitoring; concurrent transfers can consume their combined limits.
The Java temporary directory must be a trusted, non-symlink Unix directory
supporting POSIX permissions and secure directory streams. It must not be
writable by other users without the sticky bit.

Automatic GRIB metadata extraction uses the independent `ecmwf.common.grib`
API. Its [definition overrides](../configuration/mover.md#grib-definition-overrides)
also apply to FDB archive preflight and reading; validate custom labels against
the target FDB schema before use. Destination index generation is independent
of this module: the storage Mover attempts inline indexing with bounded
streaming and a parser-wait budget, retains the immutable source via a
same-volume hardlink and its
index sidecar in private `.grib-index` storage through expiry, and supports
local background preparation for eligible existing files and recovery. It
requires local POSIX same-volume hardlinks; otherwise index publication fails
without failing the ordinary acquisition. The
Master stores metadata and jobs only; portal ranges
stream directly from the owning Mover over a ticketed data channel. If that
Mover or the same immutable artifact is unavailable, access fails closed
rather than substituting a replica or another generation.

This client connects to a remote FDB server and its advertised stores; it does
not load a filesystem-backed FDB configuration or connect to MARS servers.
The remote protocol has no
authentication or TLS: protect all catalogue and store connections using an
isolated network that only trusted systems can reach.

The shared `ectrans.socketStatistics` switch and TCP-tuning properties apply
to catalogue and store sockets in both connection modes, including auxiliary
retrieval and selection-verification connections. These use the usual
`SocketConfig` settings, with optional `[FDBSocketConfig]` overrides.
`ectrans.tcpNoDelay` can override the enabled default; keepalive, congestion
control, pacing, segment/window, timestamps, quick acknowledgements, linger
and TCP timeout settings use the shared socket hooks. Advanced tuning and
socket statistics depend on the Mover's native socket-options support and
the operating system. Statistics are refreshed during collection and before
orderly shutdown; aborted connections retain any previously collected values
without delaying cancellation. FDB protocol deadlines remain controlled by
`fdb.timeout`, alongside the generic ECtrans operation timeouts.

## Delivery trace

Each failed attempt records a bounded **delivery trace** (host option
`ectrans.trace`: `failures` by default, `all`, `off`): the connection settings
(endpoint, connections, timeout, retrieval threads, staging and field limits),
then each step of the attempt with its timing and counts (the selection
inspection with the number of fields, the staged size, the retrieval, and for an
archive the validation with its number of GRIB fields, the archive and the
flush) and, for a failure, the cause chain with the step that failed (for
example a refused connection, a selection that does not match the expected keys
or exceeds the staging size). The selection itself is not recorded. It is stored
for 14 days, shown on the Monitor data transfer page and read with the MCP tool
`ecpds_get_delivery_trace`.

## Option reference

All options use the `fdb.` prefix and are written one `key=value` pair per line in the Host's option editor. The module
also accepts the [ECtrans common options](ectrans.md) (`ectrans.*`). FDB (Fields DataBase) is ECMWF's store for
meteorological fields.

| Option | Type | Default | Description |
|---|---|---|---|
| `fdb.port` | Integer | `9000` | TCP port of the FDB catalogue server. The default can be changed with `port` in the `[FdbModule]` section of the Mover configuration |
| `fdb.connections` | Integer | `2` | Connection mode: `1` or `2` connections to the server. The default can be changed with `connections` in `[FdbModule]` |
| `fdb.timeout` | Duration | `30s` | Deadline of the FDB protocol operations. Must be positive and at most 5 minutes. The default can be changed with `timeoutSeconds` in `[FdbModule]` |
| `fdb.maxStagingSize` | ByteSize | *none* | Largest amount of data staged in the Mover's temporary directory for one transfer. **Required**: it must be set to a positive value on every FDB Host |
| `fdb.maxFields` | Integer | `10000` | Largest number of fields one selection may return (counted before duplicates are removed). Range 1 to 1,000,000 |
| `fdb.retrievalThreads` | Integer | `1` | Number of independent FDB clients that download the fields of one selection (1 to 8) |
| `fdb.requests` | String | *none* | JSON object that maps names to complete selection texts (see [Long and named selections](#long-and-named-selections)) |
| `fdb.expectedKeys` | String | *none* | JSON array of the complete field keys that every selection of the Host must return (see [Optional completeness checks](#optional-completeness-checks)) |
| `fdb.expectedKeysBySelection` | String | *none* | JSON object that maps a selection to its own array of expected keys. It overrides `fdb.expectedKeys` for that selection |

## Dissemination

For example, to archive GRIB data to a private FDB server:

1. Ensure the `fdb` Transfer Module is available and enabled. Create a Transfer
   Method using that module and set its **Value** to `$msuser[host]`.
2. Create a **Dissemination** Host using that method. Set its host address to
   `fdb-test.example.internal` and its Directory to `/`. In **Properties**, for
   example, use:

   ```properties
   fdb.port = "9000"
   fdb.connections = "2"
   fdb.timeout = "30s"
   fdb.maxStagingSize = "10GB"
   ```

   Use the actual catalogue address and port, and choose a connection mode
   supported by the server. Movers must also reach the advertised stores.
   Set a positive staging limit that is at least as large as the largest
   transfer and smaller than the free disk space of the temporary filesystem.
3. Associate the Host with the Destination and submit a supported GRIB file to
   that Destination for dissemination. Do not configure compression of the
   input sent to FDB.

The Directory and transfer target provide an OpenECPDS target name, not an FDB
directory or key. The module derives FDB keys from the GRIB fields, stages the
input on the Mover and archives it on stream close, followed by an explicit
flush. It does not interpret the target name as an FDB selection. Allow sufficient
local temporary disk space. The input size must be known and must match the
staged GRIB data; transformations that change its size are not supported.
Resume, remote directory creation and file rename/delete are not supported.

The client accepts GRIB edition 1 and edition 2 messages and determines the
edition from each message, not its filename. Automatic key extraction supports
only a subset of ECMWF metadata, product templates and parameter concepts;
unsupported messages are rejected. GRIB1 large-block length encoding is
supported within the archive frame limit. GRIB2 multi-field messages with
distinct keys are split into standalone fields before archive, so their
retrieved bytes can differ from the original physical message. Messages with
identical metadata sections and keys remain together. Ambiguous duplicate
keys and unsupported bitmap reuse are rejected. A physical GRIB2 message
is limited to 256 fields and 32 MiB of reconstructed fields. Each archive
request, including its metadata and field, must fit the client's 32 MiB frame limit.

Supported metadata includes ECMWF ensemble and seasonal
local encodings, pressure/model/height levels, selected layer and potential
temperature encodings, and ocean two-dimensional fields. Recognized IFS Open
Data forecast metadata includes the complete zero-hour GRIB2 product used in
the [standalone FDB demonstration](../getting-started/standalone.md#ecmwf-open-data-and-local-fdb).
GRIB2 product templates
0, 1, 2, 8, 11 and 12 are supported for their recognized product combinations.
Templates 40 and 41 support selected modern chemical model-level fields:
constituents mapping to `chem=4/24/57/59/231` with parameters `400000` or `402000`.
Selected statistical surface products support average, accumulation, maximum,
minimum and standard deviation metadata. These are not blanket support for
every combination of parameter tables, local definitions, surfaces and templates;
unrecognized or conflicting metadata is rejected before archive.

The module checks the staged length and validates GRIB metadata against the
connected schema before sending fields. This does not guarantee server acceptance.
An archive or flush failure may leave fields partially
archived or their outcome uncertain. OpenECPDS dissemination retry policies
can retry a failed transfer automatically. Do not use unattended writes where
a duplicate or partial archive would be unacceptable. Before retrying, confirm
the original writer has stopped and reconcile the FDB result. Rollback and
duplicate-free retries are not guaranteed.

## Acquisition

Select the FDB transfer method on an Acquisition Host and put one FDB selection
per line in its **Directory** field, without a `retrieve,` verb:

```text
class=ea,expver=1,stream=oper,date=$date,time=00,domain=g,type=fc,levtype=sfc,step=0,param=167
class=ea,expver=1,stream=oper,date=$date,time=00,domain=g,type=fc,levtype=sfc,step=6,param=167
```

The usual acquisition `$date` substitution applies. JavaScript and Python
Directory scripts can instead return newline-separated request lines, in the same way
as for other acquisition Hosts. For example, in JavaScript mode:

```javascript
var date = new Date().toISOString().slice(0, 10).replace(/-/g, "");
var base = "class=ea,expver=1,stream=oper,date=" + date +
    ",time=00,domain=g,type=fc,levtype=sfc,param=167,step=";
return base + "0\n" + base + "6";
```

Adapt the selections to the server's schema and available data. Each nonempty
selection is inspected and produces one scheduled GRIB file when FDB returns
fields; an empty result produces no file unless it fails an expected-key check.
Use `acquisition.action = "queue"` and do not enable source deletion.
`fdb.maxFields` limits the raw number of fields returned by one selection,
before duplicate filtering. Its default is 10,000 and its supported range is
1 to 1,000,000. Larger values require sufficient memory for field descriptors
as well as sufficient staging capacity.

Selection text also accepts canonical `chem`, `quantile`, `timespan` and
Climate-DT metadata keys (`dataset`, `activity`, `experiment`, `generation`,
`model`, `realization`, `resolution`). Use the canonical values present in the
server's fields. These metadata values support literal scalars and lists, not
additional range or scientific-processing syntax. The client does not perform
interpolation or regridding.

### Optional completeness checks

The **Directory** selection tells FDB **which fields to retrieve**.
`fdb.expectedKeys` independently specifies **which complete field keys must be
present in the result**. It does not select fields or change the request.
For ordinary acquisition, leave this property unset unless you know the exact
field set required by the product.

Without an expected-key check, available fields can be acquired even when other
requested fields are missing; an empty listing produces no file. With the check,
missing, additional or duplicate field keys cause a failure instead of an accepted
incomplete result. Define the expected set from the product's requirements, not
from whatever fields happen to be returned: deriving it from those results would
not detect missing fields.

For example, suppose your product requires IFS Open Data surface
2-metre-temperature fields at **both steps 0 and 6** from the
2026-12-05 00 UTC cycle. Put this **single line** in the Host's **Directory**:

```text
class=od,expver=0001,stream=oper,date=20261205,time=0000,domain=g,type=fc,levtype=sfc,step=0/6,param=167
```

This requests both forecast steps as one acquisition. To require exactly those
two fields, set this Host property alongside your connection and staging settings:

```properties
fdb.expectedKeys = "[{"class":"od","expver":"0001","stream":"oper","date":"20261205","time":"0000","domain":"g","type":"fc","levtype":"sfc","step":"0","param":"167"},{"class":"od","expver":"0001","stream":"oper","date":"20261205","time":"0000","domain":"g","type":"fc","levtype":"sfc","step":"6","param":"167"}]"
```

If only step 0 is available, the check rejects the one-field result because
step 6 is missing. If both are available exactly once, the result passes the
check and the acquired GRIB file contains both fields. The Directory describes
the selection using `step=0/6`; the JSON enumerates the two required complete
keys rather than repeating that selection syntax.

Use a cycle actually archived in your FDB and update the date in the Directory
and **both** expected keys. Each JSON object must contain every field keyword
returned by the server; all keys and values must be strings in their canonical
form, including `expver="0001"` and `time="0000"` in this example. Adapt the
complete keys to your server's schema and data, not just the filter keywords.

The same expected set applies to every selection on the Host; an unset or empty
`fdb.expectedKeys` disables the Host-wide check. Each expected-key array accepts
up to 10,000 entries. Per-selection requirements can still enable a check, as
described below.

Use literal JSON structural quotes inside the Host property; escape quotes and
backslashes within JSON string values using normal JSON escaping.

For different completeness requirements on the same Host, use
`fdb.expectedKeysBySelection`. This JSON object maps exact Directory selection
text, or a named selection such as `@cycle`, to its array of expected keys.
An entry overrides `fdb.expectedKeys` for that selection; selections without an
entry use the Host-wide setting. Arrays must be nonempty and contain complete
canonical string-valued keys, like `fdb.expectedKeys`. To acquire steps
0 and 6 separately, configure the named selections and their complete expected
keys together:

```properties
fdb.requests = "{"step0":"class=od,expver=0001,stream=oper,date=20261205,time=0000,domain=g,type=fc,levtype=sfc,step=0,param=167","step6":"class=od,expver=0001,stream=oper,date=20261205,time=0000,domain=g,type=fc,levtype=sfc,step=6,param=167"}"
fdb.expectedKeysBySelection = "{"@step0":[{"class":"od","expver":"0001","stream":"oper","date":"20261205","time":"0000","domain":"g","type":"fc","levtype":"sfc","step":"0","param":"167"}],"@step6":[{"class":"od","expver":"0001","stream":"oper","date":"20261205","time":"0000","domain":"g","type":"fc","levtype":"sfc","step":"6","param":"167"}]}"
```

Set **Directory** to these two lines, and update every date when selecting
another archived cycle:

```text
@step0
@step6
```

### Long and named selections

Longer request text is compressed automatically into the generated source name
when necessary. The name remains reversible without local lookup files.
Request text is limited to 65,536 UTF-8 bytes, and its encoded source must fit
the acquisition identity limit. If compression cannot fit a request, configure
a named selection using `fdb.requests`, a JSON object mapping names to literal
request strings:

```properties
fdb.requests = "{"cycle":"class=ea,expver=1,stream=oper,date=20261205,time=00,domain=g,type=fc,levtype=sfc,step=0/6,param=167"}"
```

Put `@cycle` on a Directory line. Directory scripts can also return `@cycle`
and other named selections. Names have 1 to 64 letters, digits, underscores or
hyphens and start with a letter or digit. Up to 1,000 named selections can be
configured, within a JSON configuration limit of 4,000,000 characters.
Named request values are literal: the normal Directory `$date`
substitution does not expand their contents. For changing dates, use ordinary
Directory selections or a Directory script returning complete request text.

Generated named-source identities include a digest of the request text.
Changing a named request produces a different source identity; retrieval of an
already queued source fails if its configured request has changed. Keep a named
request unchanged while its acquisitions are pending.

The source and default target names are generated from the request, rather than
being FDB filenames. The generated source name ends in `.grib` regardless of
whether the returned fields are GRIB1 or GRIB2; a selection may return fields
of both editions. The suffix does not identify or convert the data. Names are
stable for identical request text.
The normal `acquisition.target` option can choose a different target name;
use a `.grib2` target only when the selection is known to return GRIB2 data,
and ensure distinct requests do not collide. Listing size is the sum of the
returned fields and its timestamp is the newest returned FDB field timestamp,
rounded to the listing format's precision, or a fixed placeholder when no
timestamp is available. These are not a
completeness guarantee or a snapshot: fields can change between listing,
size checking and retrieval. Normal acquisition duplicate and requeue rules
apply. Retrieval fails on a detected size mismatch; equal-sized changes
between listing and retrieval are not necessarily detected. The client also
compares field descriptors before and after retrieval using a fresh connection
and fails if they differ. This is not a snapshot and may miss changes,
including changed content at the same location.

Use the default UNIX listing parser. Listing filters apply to the generated
source name, not to FDB metadata or the target name; a filter expecting
`.grib2` will not match the generated `.grib` source. Age filters use the
listing timestamp.
Set `fdb.retrievalThreads` from 1 to 8 to download a selection's fields using
independent FDB clients. The default is 1. Parallel downloads assemble the same
fields in their original Inspect order, retain field-length and fresh-descriptor
checks, and use the same per-transfer staging limit. A failure discards the
staged result; it does not return a successful partial acquisition.
Additional clients increase catalogue and store connections, so choose a value
that the server and the Mover can serve (start with 2 and increase gradually).

Parallel downloads transfer the returned fields without splitting the selection
into separate requests.
Independent request lines can be acquired concurrently under the usual Host,
Destination and download scheduler limits. Divide selections deliberately
only when their coverage and output semantics are understood.

GET and SIZE accept FDB selection text without a `retrieve,` verb.
SIZE sums returned field lengths.
Without a Host-wide or per-selection expected-key requirement, neither SIZE nor
GET checks an expected field set.
Empty selections return zero bytes unless they fail an expected-key check.
Resume and file manipulation operations are unsupported.

Staging uses private directories and delete-on-close files;
crashes can leave empty directories, and file cleanup depends on the filesystem
and Java runtime. Review any leftovers only after confirming that the owning
processes have stopped. Cancellation is best effort, not proof that the remote
writer has stopped.

When the Master connection is lost or reset, the Mover requests cancellation
of active FDB uploads. Cancellation does not undo fields already archived.

The FDB client is implemented in Java and has no native runtime dependency.
