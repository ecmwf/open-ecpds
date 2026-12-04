# Experimental FDB transfer module

The `fdb` module is for quick testing with the copied pure-Java FDB remote
client. It is not general file storage. Configure the destination/host location
as `fdb://host[:port]` or `host[:port]` (bracket IPv6 addresses). Host options
`fdb.port`, `fdb.connections` (1 or 2), and `fdb.timeout` override the
`[FdbModule]` defaults; timeout must be positive and at most five minutes.
Timeout values use the usual ECtrans duration syntax.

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
   ```

   Use the actual catalogue address and port, and choose a connection mode
   supported by the server. Movers must also reach the advertised stores.
3. Associate the Host with the Destination and submit a supported GRIB file to
   that Destination for dissemination. Do not configure compression of the
   input sent to FDB.

The Directory and transfer target provide an OpenECPDS target name, not an FDB
directory or key. The module derives FDB keys from the GRIB fields, stages the
input on the Mover and archives it on stream close, followed by an explicit
flush. It does not interpret the target name as a MARS request. Allow sufficient
local temporary disk space. Resume, remote directory creation and file
rename/delete are not supported.

The client accepts GRIB edition 1 and edition 2 messages and determines the
edition from each message, not its filename. Automatic key extraction supports
only a subset of ECMWF metadata, product templates and parameter concepts;
unsupported messages are rejected. For example, GRIB1 large-block length
encoding and GRIB2 multi-field messages are not supported.

This path is experimental: an interrupted input or failed archive/flush may
leave fields partially archived or their outcome uncertain. OpenECPDS
dissemination retry policies can retry a failed transfer; reconcile the FDB
result before retrying because rollback and duplicate-free retries are not
guaranteed.

## Acquisition

Select the FDB transfer method on an Acquisition Host and put one MARS
selection per line in its **Directory** field, without a `retrieve,` verb:

```text
class=ea,expver=1,stream=oper,date=$date,time=00,domain=g,type=fc,levtype=sfc,step=0,param=167
class=ea,expver=1,stream=oper,date=$date,time=00,domain=g,type=fc,levtype=sfc,step=6,param=167
```

The usual acquisition `$date` substitution applies. JavaScript and Python
Directory scripts can instead return newline-separated request lines, just as
for other acquisition Hosts. For example, in JavaScript mode:

```javascript
var date = new Date().toISOString().slice(0, 10).replace(/-/g, "");
var base = "class=ea,expver=1,stream=oper,date=" + date +
    ",time=00,domain=g,type=fc,levtype=sfc,param=167,step=";
return base + "0\n" + base + "6";
```

Adapt the selections to the server's schema and available data. Each nonempty
selection is inspected and produces one scheduled GRIB file when FDB returns
fields; an empty result produces no file. Use `acquisition.action = "queue"`
and do not enable source deletion.

The source and default target names are generated from the request, rather than
being FDB filenames. The synthetic source name ends in `.grib` regardless of
whether the returned fields are GRIB1 or GRIB2; a selection may return fields
of both editions. The suffix does not identify or convert the data. Names are
stable for identical request text. Requests are limited to 165 UTF-8 bytes so
generated names fit the normal acquisition identity; longer requests are rejected.
The normal `acquisition.target` option can choose a different target name;
use a `.grib2` target only when the selection is known to return GRIB2 data,
and ensure distinct requests do not collide. Listing size is the sum of the
returned fields and its timestamp is the newest returned FDB field timestamp,
rounded to the listing format's precision, or a fixed placeholder when no
timestamp is available. These are not a
completeness guarantee or a snapshot: fields can change between listing,
size checking and retrieval. Normal acquisition duplicate and requeue rules
apply. Retrieval fails on a detected size mismatch; equal-sized changes
are not detected.

Use the default UNIX listing parser. Listing filters apply to the generated
source name, not to MARS metadata or the target name; a filter expecting
`.grib2` will not match the synthetic `.grib` source. Age filters use the
listing timestamp.
Automatic splitting and parallel assembly of one request are not implemented.
Independent request lines can be acquired concurrently under the usual Host,
Destination and download scheduler limits. Divide selections deliberately
only when their coverage and output semantics are understood.

GET and SIZE interpret the name as MARS selection text accepted by
`Request.parse` (without a `retrieve,` verb). SIZE sums returned field lengths;
neither SIZE nor GET establishes selection completeness. Empty selections
return zero bytes. Resume and file manipulation operations are unsupported.

There is no rollback: archive/flush errors may leave a partial or uncertain
result, and a valid prefix can be archived if a source fails before the output
is closed. Reconcile before retrying. Closing the client does not flush; client
close reports unconfirmed archives but its
transport implementation suppresses socket-close errors. Temporary files need
adequate local disk space. This protocol has no authentication or TLS; use only
an appropriately protected network.

The runtime sources under `src/main/java/ecmwf/fdb` are copied from the
standalone `fdb-java-client` Java source tree, with no native runtime dependency.
