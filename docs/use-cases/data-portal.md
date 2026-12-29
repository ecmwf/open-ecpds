# Data Portal

The FTP/FTPS, `sftp`, `scp`, `s3`, and `wget`/`curl` command-line tools can be used to
transfer data to and from OpenECPDS. These standard tools facilitate connections and file
transfers via the OpenECPDS [Data Portal](../architecture/components.md#data-portal). This
page examines the workflow for uploading and downloading files using these methods.

!!! note "Cancelled HTTPS downloads"
    If a client or intermediary closes a connection during a download, the Mover records
    Jetty's connection EOF as a short debug message. This does not mean the download
    completed; the client must retry or resume it.
    Frequent cancellations warrant checking client/proxy timeouts and network stability.
    Other streaming I/O failures are reported normally.

## Data Mover roles

In these workflows:

- The **User Data Mover** is the server where the customer connects using FTP, SFTP, SCP,
  FTPS, HTTPS, WebDAV or S3 to upload or download a file.
- The **Target Data Mover** is the server where the file is stored.

In a multi-mover setup:

- The **User Data Mover** is selected by a Load Balancer, which distributes requests
  across available Data Movers.
- The **Target Data Mover** is allocated by the [Master Server](../architecture/components.md#master-server),
  considering available storage and system load.

Thus, the User Data Mover and Target Data Mover may not be the same.

## Set up and use the Data Portal: step by step

### For the administrator

1. **Create the Destination.** Open Monitor → Transmission → Destinations and click **Create**. Fill in
   **Name**, **Type**, **Transfer Group**, **Country** and **Owner**, tick **Enabled**, and save. A Destination
   that users read from the Data Portal needs no Dissemination Host: its files stay in the queue until they
   expire (see [Destinations](../concepts/entities.md#destinations-and-aliases)).
2. **Create the Data User.** Open Monitor → Access Control → Data Users and click **Create**. Enter a
   **Data Login** (letters, digits, `.` and `_`), choose the **Portal Service**
   ([Standard Login, Open Access or Self-Service](data-users.md#portal-service-modes)), use **Generate** to
   create the password, tick **Enabled**, and save.
3. **Give the Data User access to the Destination.** In the **Destinations** card, add the Destination. To give
   the same access to many users, add a **Data Policy** instead (Monitor → Access Control → Data Policies).
4. **Give the Data User permissions.** In the **Permissions** card, open the **Presets** menu and choose
   **Read Only** (`dir`, `get`, `mtime`, `size`: list and download) or **Add All** (also `put`, `delete`,
   `mkdir`, `rmdir`, `rename`: upload and change). A user with no permission cannot log in.
5. **Optional settings.** Add **Authorized SSH Keys** for key-based SFTP, set an S3 secret for S3 clients, and
   set `portal.*` limits and appearance in **Properties** ([Data User Options](data-portal-user-options.md)).
6. **Send the user** the address of the portal, the login and the password (through separate channels). The
   **Access Guide** in the portal shows the user the exact commands for each protocol that is enabled.

### For the user

The examples use `portal.example.org` for the portal address and `DESTINATION` for the Destination name. Ask the
administrator for the real address and for the port of each protocol. Use `-u LOGIN` and enter the password when
the tool asks; do not write it on the command line.

| Task | Command or action |
|---|---|
| Browse in a browser | Open `https://portal.example.org/`, sign in, open the Destination and its directories. The page lists the files and lets you download them, and upload them when you have the `put` permission. |
| List with HTTPS | `curl -u LOGIN -H "Accept: application/json" https://portal.example.org/ecpds/data/list/DESTINATION/` |
| Download with HTTPS | `curl -u LOGIN -O https://portal.example.org/ecpds/data/file/DESTINATION/FILE` |
| Upload with HTTPS | `curl -u LOGIN -X POST --data-binary @FILE https://portal.example.org/ecpds/data/file/DESTINATION/FILE` |
| SFTP | `sftp -P PORT LOGIN@portal.example.org`, then `cd DESTINATION`, `ls`, `get FILE`, `put FILE` |
| FTPS | `curl --ssl-reqd --user LOGIN ftp://portal.example.org/DESTINATION/FILE --output FILE` |
| S3 | `aws s3 ls s3:// --endpoint-url https://portal.example.org/s3` with the Data Login as access key and the S3 secret |
| WebDAV | `curl -u LOGIN -X PROPFIND https://portal.example.org/webdav/` |

After an upload, the Master registers the file in the Destination. The administrator can see it in
Monitor → Transmission → Data Transfers. If a command fails, read [Troubleshooting](#troubleshooting-the-data-portal).

The full list of HTTPS routes, with their status codes, is in [Data Portal REST Routes](data-portal-rest-api.md).
Working commands for each protocol against the standalone container are in
[Run the standalone container](../getting-started/standalone.md).

### Troubleshooting the Data Portal

| Symptom | Cause and action |
|---|---|
| `401 Unauthorized` or login refused | The login or password is wrong, the Data User is not **Enabled**, or it has no permission. Check the Data User page in the Monitor, and the [DEA event fields](../event-logging/dea-fields.md) records of denied access. |
| The Destination is not listed | The Data User has no association with the Destination, directly or through a Data Policy (the user list flags such users **Unassigned**). |
| `403 Forbidden` on upload or delete | The user lacks the `put` or `delete` permission, or the path does not match `portal.putPathPermRegex` / `portal.deletePathPermRegex`. |
| `429 Too Many Requests` | A download quota or the number of connections is exceeded (`portal.maxDownloadBytes`, `portal.maxConnections`). |
| `503 Service Unavailable` on download | The file copy is not available yet or no Data Mover can serve it. Try again later and ask the administrator to check the Data Movers. |
| A protocol does not connect | The protocol may be disabled for the user (`portal.disabledProtocols`, `portal.excludeProtocols`) or by `portal.geoblocking`. |

## Inspecting files

The eye icon beside a recognized filename opens a server-side inspector. The
**Inspector Guide** explains the controls and is available independently of the
Access Guide. The file name helps select an inspector, and the server confirms
the file format. Unsupported formats and incomplete scans are identified;
ordinary downloads remain available.

The formats are grouped in families, as in the Inspector Guide.

### Meteorological and scientific data

- **GRIB:** GRIB1/2 framing and selected field metadata. Browse one physical
  message at a time; group field identities by parameter, level or forecast step.
  Common-code meanings are limited and may depend on the originating centre and
  table version. Packed values are not decoded. The map icon shows the grid extent of GRIB2
  latitude/longitude and Gaussian grids.
- **BUFR:** editions 3 and 4 identification: originating centre, data category,
  table versions, update sequence, date and time, number of subsets, the observed
  and compressed flags and the unexpanded descriptor list, with a consistency check
  of the message length. Observations are not decoded, so results are partial. An
  optional preview of the first values of simple uncompressed messages is switched
  off by default (`Inspection.bufrMaxPreviewValues`).
- **NetCDF / HDF5:** classic CDF-1, CDF-2 and CDF-5 headers, and NetCDF-4/HDF5
  structural metadata, including groups, dimensions, attributes and variables.
  HDF-EOS interpretation and some complex types are partial. The inspector does
  not request ordinary variable data, except the one- or two-dimensional latitude
  and longitude variables, read within small limits to place the file on the map
  (see Map viewer); the HDF5 reader may also read metadata stored in datasets
  while opening a file.
- **ODIM radar (HDF5):** for ODIM_H5 files, the object type (PVOL, SCAN, ...),
  source identifiers, nominal time, radar location, the `how` parameters and, for
  each dataset, the scan geometry, quantities and data arrays. Data values are
  never read. It is built on the NetCDF/HDF5 worker, so the same limits apply.
- **Zarr (version 2 and 3):** groups and arrays of a store, with their shape,
  chunks, data type, codecs, fill value, dimension names and attributes, the
  expected number of chunk files and the uncompressed size. Use the eye beside a
  `.zarr` folder (or beside `.zgroup`, `.zarray`, `.zattrs`, `.zmetadata` or
  `zarr.json` inside it). Only metadata files are read: the consolidated
  metadata when the store has it, otherwise the groups are walked and each child
  directory is probed for its metadata file. Chunks are not read, except a few
  chunks of the small latitude and longitude arrays used to place the store on
  the map (see Map viewer), and the
  directories of the arrays are never listed, because a store can have hundreds
  of thousands of chunk files. Every metadata file is read with your normal
  permissions. When the root attributes describe an Anemoi dataset, a short
  summary (dates, frequency, resolution, number of variables) is added, labelled
  as declared by the store. Very large stores, oversized attributes and deep
  hierarchies give partial results. The Monitor does not inspect Zarr stores.

### Tables and columnar data

- **CSV:** UTF-8, UTF-16 or ASCII comma, semicolon, tab or pipe delimited records,
  with a bounded preview of cell values. Delimiters are inferred from a sample;
  ambiguous detection and truncated previews are marked partial. The last record
  carries a profile of the file: encoding, header detection, line terminator,
  quoting, and for each column its type, null and empty counts, number of distinct
  values (up to 1000) and numeric range.
- **Parquet, ORC, Avro and Arrow (IPC/Feather):** the schema, the layout (row
  groups, stripes, blocks or record batches), the compression and the row
  count, read from the footer or header only. Parquet and ORC add column
  statistics; Avro and Arrow add their embedded metadata. Data pages are never
  read. ORC footers using a compression other than ZLIB cannot be read.
- **SQLite:** the schema only: tables, indexes, views and triggers with their
  columns and creation SQL, and the exact row count when a table is small.
  The file is read by the Data Mover itself, never opened with SQLite, and
  table rows are not scanned.

### Structured text

- **JSON and JSON Lines, XML (also GPX, KML, GML, XSD):** streamed structure
  summaries: key paths or element paths with counts, types, array lengths,
  numeric ranges, attribute names and up to three sample values. Sample values are
  content of the file and may be sensitive. DTDs and external entities of XML are
  never processed. Reading stops after 64 MiB with a partial result.

### Geospatial

- **GeoJSON:** geometry types, property keys, the declared and computed bounding
  box, the CRS name and a preview of feature extents.
- **GeoTIFF and Cloud Optimized GeoTIFF:** for each image and overview, the size,
  bands, bit depth, compression, tiling and photometric interpretation; for
  GeoTIFF the coordinate reference system, geotransform, extent and nodata value,
  and an assessment of the COG layout with its reasons. Pixels are never read.
- **GeoPackage:** layers with their extent, coordinate system, geometry type, tile
  matrices, extensions and spatial indexes.
- **Shapefile (.shp):** shape type, bounding box and the record count per shape
  type. The attributes (`.dbf`), projection (`.prj`) and index (`.shx`) are
  separate files and are not read.

### Map viewer

For GeoJSON, GeoTIFF, GeoPackage, Shapefile, GRIB, NetCDF, ODIM radar and Zarr files
a second icon (a map) appears beside the eye in the file listing. It opens a map
showing the geographic extent that the Inspector finds in the file: the extent of all
geometries (and, for a GeoJSON file of up to 2 MiB, the geometries themselves drawn from the file), the image
extent of a GeoTIFF (and, for a raster in EPSG:4326 or EPSG:3857, a low-resolution picture of it drawn on the map), the extent of each GeoPackage layer, the bounding box of a
Shapefile, the grid of each distinct GRIB2 latitude/longitude or Gaussian grid, the
radar site (and the corners of a composite) of an ODIM file, or the extent declared by
a NetCDF or Zarr file in its global attributes. Click an entry below the map to zoom
to it.

- GeoTIFF picture: the server decodes the smallest overview of at least 512 pixels (or
  the image itself if it is small enough) from uncompressed, Deflate, LZW, PackBits,
  Zstandard or JPEG tiles and strips with 8, 16 or 32 bit integer or 32 or 64 bit float
  samples, and sends a PNG of at most 512 pixels on a side. Rasters in other
  projections, with other compressions or with no overview small enough (at most 8 MiB
  of compressed tiles are read) are shown by their extent only. Values that are not 8
  bit are stretched between their 2nd and 98th percentiles.
- GRIB: GRIB2 regular latitude/longitude (template 0) and Gaussian (template 40)
  grids, from the first and last grid points. Other grids and GRIB1 are not placed.
- NetCDF and Zarr: the extent the file declares in its global attributes
  (`geospatial_lat_min`, `geospatial_lat_max`, `geospatial_lon_min`,
  `geospatial_lon_max`, or `westernmost_longitude` and its three siblings). Without
  one, the Inspector reads the one or two-dimensional latitude and longitude variables
  (recognised by `degrees_north`/`degrees_east` units, `standard_name`, or the names
  `lat`, `latitude`, `lon`, `longitude`) and draws the area they cover: the grid cells
  of a regular grid, otherwise the range of the values (for example the points of an
  Anemoi dataset). This reads a small amount of data, within limits: at most 2 MiB per
  variable for NetCDF, and a few chunks of one-dimensional arrays for Zarr (raw, gzip,
  zlib, Zstandard, and Blosc with LZ4, zlib or Zstandard). A file whose
  location cannot be found gets an explanation instead of an extent.
- ODIM: the radar site as a point, and for a composite the bounding box of its four
  corners (the true image edges curve slightly outside that box).

- The basemap is served by the Data Portal itself (country outlines derived from
  Natural Earth, public domain, about 150 KB). No external map service is
  contacted, so the viewer works on a closed network.
- The viewer reads the same inspection records as the Inspector and adds no
  server-side processing. It shows extents only: no feature geometry, attribute, pixel
  or data value is drawn.
- Extents in longitude/latitude (WGS 84 and similar geographic systems), in Web
  Mercator (EPSG:3857) and in UTM (WGS 84 EPSG:326xx/327xx, ETRS89 EPSG:258xx,
  NAD83 EPSG:269xx) are placed. Other projected coordinate systems cannot be
  placed without a reprojection library and are listed as such below the map. The
  Shapefile `.prj` file is not read, so its coordinates are assumed to be
  longitude/latitude when they fit that range.
- Extents that cross the antimeridian are drawn on both sides of the map.

### Images and video

- **Images:** PNG and JPEG structure and dimensions. Pixel data and EXIF are not
  decoded, and PNG checksums other than the header and end marker are not checked.
  Animated PNG is partial.
- **JPEG 2000:** the box structure and the codestream main header: dimensions,
  components and precision, tiles, resolution levels, wavelet transform,
  progression order, colour space and the presence of GeoJP2, XMP and Exif boxes.
- **Video:** compatible MP4-family container and track metadata, including
  duration, dimensions and an estimated average frame rate when available.
  Media samples are not decoded, and fragmented files are partial.

### Archives and compression

- **ZIP / JAR and TAR:** the entries with their size, compressed size, ratio,
  CRC32, method, date and type, read from the central directory (ZIP) or the
  headers (TAR). Nothing is extracted. Path traversal names and extreme
  compression ratios are flagged.
- **GZIP, BZIP2, XZ and Zstandard:** headers and trailers only; the data is never
  decompressed. GZIP shows the original name, date, CRC32 and the size modulo
  4 GiB; XZ the check type, streams and the total uncompressed size from its
  index; Zstandard the frames, window size, declared content size and checksum.

### Documents

- **PDF:** the structure without reading any page content: version, page count,
  first-page size, the document properties (title, author, dates...), encryption
  and permissions, and the presence of forms, layers, attachments and JavaScript.
  Text, images, fonts and XMP are not decoded. Properties may contain personal
  data and are not shown for encrypted files.
- **Office (docx, xlsx, pptx, odt, ods, odp):** the document properties,
  application, page, word and slide counts, sheet names, and whether the file
  has macros, embedded objects or encryption. The body of the document is never
  read.

While a scan runs, the window shows a spinner, the elapsed time and a moving
bar, and the summary is marked as not final. If no data arrives for 30 seconds a
warning is shown. When the scan ends, a badge reads **Complete**, **Incomplete**
(a limit was reached or part of the file is unsupported) or **Cancelled**.

The summary groups reported identities in a chart and searchable table. Choose
a group to filter the table and use the selector to navigate records or messages.
The number of retained identities and cached records is bounded; omitted identities
are marked partial. Selecting outside the cached window starts a new scan.
Inspection can be cancelled. There is no configured record-count or time limit
by default; Data User properties can set limits. Individual scanners may impose
additional parsing and preview bounds. A complete inspection means its supported
scan finished, not that every file byte or data value is valid.

NetCDF-4/HDF5 files with large or unsupported metadata can produce partial
results.

Inspection does not change the file. Metadata and CSV previews may contain
sensitive information, such as location or device details. Version checks do
not guarantee an immutable snapshot; use the original file and appropriate
tools for authoritative analysis.

Inspection uses the Data Portal's existing permissions and ticketed data
channel. Bytes fetched for inspection are included in configured download
accounting and quotas. An inspection already in progress can exceed the
remaining quota because its traffic is recorded when it ends. See
[Data User Options](data-portal-user-options.md#upload-download-quotas) for quota
requirements and [File Inspection](data-portal-user-options.md#file-inspection)
for inspection limits.

## Searching by metadata

Inside a destination the **Metadata search** button opens a panel that finds the files whose metadata
(`stream`, `type`, `time`, `step` and any other `key=value` the producer attached) match all the rules, over a
period of up to 31 days (the last seven by default). For example `meta.type=fc meta.step>=24 meta.step<=48`
finds the forecast files for steps 24 to 48.

Rules are `meta.<name>` followed by `=`, `!=`, `>`, `>=`, `<` or `<=` and a value; `*` and `?` are wildcards and
numbers compare as numbers (`24` matches `024`). The user needs the same permission as for listing the destination.
The same search is available from scripts through the `data/search` route, described with the other routes in
[Data Portal REST Routes](data-portal-rest-api.md#search-by-metadata).
`[DataFileAccess] searchMaxDays` and `searchMaxResults` bound the period and the number of files.

## Acquired GRIB index generations

Set `scheduler.gribIndex="yes"` in the destination editor's **Options** to index
acquired GRIB files. The default is `no`. This option reserves names ending in
`.index`. Enabling it is rejected if a transfer for that destination already
uses such a name, even if the transfer was deleted. The storage Mover verifies
the acquired file before publishing its index. An indexing failure does not
affect the ordinary GRIB.

If indexing cannot finish during acquisition, the Mover can prepare it later
from the completed local file. Keep that file available until preparation
finishes; recovery after a restart or missed request may take longer. The
ordinary transfer continues if indexing fails. Administrators can adjust the
inline wait in the [Mover configuration](../configuration/mover.md#gribindex).

When a generation is available, the HTTPS listing shows an `.index` entry beside
the GRIB, for example `forecast.index` for `forecast.grib2`. Its URL redirects
to the immutable plain-text index, which can be viewed or downloaded. Use the
final URL's sibling `source.grib2` for byte ranges described by that index; the
ordinary `forecast.grib2` URL can change independently. The alias is omitted
if a real `.index` file has that name or multiple GRIB files have the same stem.

The inspector window offers downloads for the immutable index and its paired
GRIB, plus **Inspect indexed metadata**. The
indexed view shows up to 100 messages; download the index for the complete
result. It describes the captured copy, which may differ from the current file.

The API endpoint `grib-pairs/<base64url-original-path>/latest` returns links to
the latest index and paired GRIB. Encode the portal-relative path as UTF-8
Base64URL; browser and open-access portals use the `home/<user>/` path prefix.
Both downloads require current permission to read the original path. A
generation remains available until its recorded expiry, even if the ordinary
file is renamed or removed. Keeping an index uses additional Mover storage, and a
download can fail if the Mover holding that generation is unavailable. Direct
pushes and files acquired before indexing was enabled are not indexed
automatically.

### Supported ECMWF GRIB2 products

For GRIB2 files, the inspector and the index name each field the same way
ecCodes does (the `class`, `type`, `stream`, `param`, `step`, `levtype` and
`levelist` keys). This was checked against ecCodes 2.50.2 on ECMWF open-data
forecasts. Only the products below are recognized; any other field is reported
as unsupported instead of being guessed.

| Model | Stream: types |
|-------|---------------|
| IFS (`class=od`) | `oper`: `fc`. `enfo`: `pf`, `em`, `es`, `ep`. `wave`: `fc`. `waef`: `pf`, `ep`. |
| AIFS single (`class=ai`) | `oper`: `fc`. `wave`: `fc` (domain `unknown`, as in ecCodes). |
| AIFS ensemble (`class=ai`) | `enfo`: `cf`, `pf`, `em`, `es`, `ep`. `waef`: `cf`, `pf`, `ep`. |

Types: `fc` forecast, `cf` control forecast, `pf` perturbed forecast, `em`
ensemble mean, `es` ensemble standard deviation, `ep` probability. The fields
must use CCSDS packing on a 0.25 or 0.1 degree regular grid, or on a reduced
Gaussian grid. `ep` fields take their parameter name from the probability type
and threshold, for example `tpg25` (total precipitation of at least 25 mm); a
probability over a time interval that starts at step 0 is reported as
unsupported. Accumulated, maximum, minimum and average fields are recognized
only with the time-increment settings these products use.

An index is available only when the file's metadata is supported and
unambiguous. Unsupported fields are not guessed, so an index may be incomplete
or unavailable even when the ordinary GRIB file is usable. The inspector
identifies partial results; it does not decode forecast values.

For administrator options that change GRIB metadata interpretation, see
[GRIB definition overrides](../configuration/mover.md#grib-definition-overrides).

## Synchronous Push

![Data Portal - Synchronous Push](../img/Figure10.svg){ width="450" }

Workflow steps:

1. The client connects to the **User Data Mover** via FTP, FTPS, SFTP, SCP, HTTPS, WebDAV or S3 and
   uploads a file.
2. The User Data Mover extracts the target path, filename, and metadata (e.g., user ID)
   and sends a request to the Master Server.
3. The Master Server determines the target destination based on the filename and user
   configuration. It then assigns a DataFileID and selects a **Target Data Mover**.
4. The User Data Mover forwards the content to the Target Data Mover, using direct
   streaming when enabled and eligible or relay streaming otherwise.
5. Once the transfer is complete, the Target Data Mover sends an acknowledgment to the
   Master Server.
6. The Master Server notifies the User Data Mover, which then closes the connection with
   the client.

### Direct upload data path

The client connects to the User Data Mover. When direct streaming is available,
that Mover sends the file to the Target Data Mover selected by the Master,
without sending the file data through the Master. The Master still handles
authorization, preflight and transfer accounting. Its preflight response supplies
the advertised ECpds control address, so the User Data Mover does not need a
separate Master address for direct uploads.

FTP, FTPS, SFTP, S3, HTTPS REST and WebDAV uploads can use direct streaming
when eligible. The `directPortalUpload` and `directRestUpload` options default
to enabled. Direct streaming requires mutual TLS, or explicit
`[DirectUpload] allowPlaintextCallbacks=yes` on the Master and User Data Mover
with both callback TLS policies disabled. Plaintext callbacks do not authenticate
peers or protect their traffic and should only be used on a trusted network.
Set `directPortalUpload=no` to use the relay for these uploads;
`directRestUpload=no` switches REST and WebDAV uploads to the relay. Requests
that append or resume data, or use unsupported offsets, also use the relay.

Mutual TLS protects callback messages, but does not encrypt the ECpds control
connection or file data between Movers. The file-data connection uses the Target Data Mover's ECproxy
listener. Allow the User Data Mover to reach it over TCP; the Kubernetes
default port is `4640`, but other deployments may use a different port. See
the [Mover configuration](../configuration/mover.md#ecproxyplugin).

The shipped configuration requires mutually authenticated callbacks without
matching internal hostnames to certificate names. Configure the Master,
Monitor and each Mover consistently:

```ini
[CallBack]
requireTrustedTls=yes
clientFactory=ecmwf.common.rmi.TrustedRmiTlsSocketFactory
serverFactory=ecmwf.common.rmi.TrustedRmiTlsSocketFactory
```

Provide a private key and certificate for each service, or use a shared
identity. Certificates must permit both client and server authentication.
Configure each JVM's key store and trust store with the service identity and
trusted issuers. For dedicated PKCS#12 stores protected by the same password,
set the following JVM properties on each service:

```
-Decpds.rmi.tls.keyStore=/path/to/identity.p12
-Decpds.rmi.tls.trustStore=/path/to/trusted-issuers.p12
-Decpds.rmi.tls.passwordFile=/path/to/private-password-file
```

The password file must be readable by the service account and contain only
the password. Alternatively, configure the JVM's standard JSSE key and trust
stores. The TLS handshake verifies certificate trust but not the hostname;
any peer with a certificate trusted for the required purpose can authenticate.
Credential rotation supports this same trusted policy, or
`requireMutualTls=yes` with the strict factories on every participant to
verify hostnames. The two policy settings cannot be combined. Plaintext
rotation callbacks are allowed by default when TLS is not required and expose
sensitive traffic; see [credential rotation](../deployment/kubernetes.md#credential-rotation-enablement).

If a direct upload fails after data transfer starts, it is not automatically
retried through the relay. If the connection or completion response is lost,
the result may be uncertain; check the destination before retrying. See the
[S3 upload integrity](#s3-upload-integrity) section for the separate limits on
S3 client checksums.

## Synchronous Pull

![Data Portal - Synchronous Pull](../img/Figure11.svg){ width="450" }

Workflow steps:

1. The client connects to the **User Data Mover** via FTP, FTPS, SFTP, SCP, HTTPS, WebDAV, or S3 and
   downloads a file.
2. The User Data Mover extracts the target path, filename, and metadata (e.g., user ID)
   and sends a request to the Master Server.
3. The Master Server determines the target destination and DataFileID based on the
   filename and user configuration, allowing it to locate the **Target Data Mover** where
   the data file is stored.
4. The User Data Mover connects to the Target Data Mover and requests the data file using
   its DataFileID.
5. The Target Data Mover streams the file content to the User Data Mover.
6. The User Data Mover streams the file content directly to the client.

## FTP and FTPS

The Mover embeds Apache FTPServer for FTP and FTP over TLS (FTPS). Authentication,
destination permissions and file streaming use the Data Portal's native backend.
FTPS is distinct from SFTP, which uses SSH.

Configure the Mover's `[FtpPlugin]` section:

```properties
[FtpPlugin]
tlsEnabled=yes
requireTls=yes
requirePrivateData=yes
passivePorts=50000-50100
# Set this to the public IPv4 address advertised in PASV replies behind NAT.
#passiveExternalAddress=192.0.2.10
```

Explicit FTPS uses the configured FTP port: the client negotiates `AUTH TLS`,
then `PBSZ 0` and `PROT P`. With `requireTls=yes`, credentials cannot be sent on
a clear control connection. With `requirePrivateData=yes` (default), TLS sessions
cannot use clear data connections, including directory listings.

The shipped Mover configuration sets `tlsEnabled=yes` and `requireTls=no`,
allowing plain FTP and explicit FTPS on the same port. Set `requireTls=yes`
for secure-only access. Set `tlsEnabled=no` to disable FTPS explicitly.
Without a configured `tlsEnabled` value, the plugin leaves TLS disabled.
TLS configuration errors prevent listener startup; there is no automatic
plaintext fallback.

`keyStore`, `keyStorePassword` and
`keyStoreType` can be set in `[FtpPlugin]`; otherwise the Mover HTTPS/Security
keystore settings are used. An explicitly configured FTP keystore must exist;
when inheriting the shared keystore, the Mover initializes a missing one with a
self-signed certificate. The default type is PKCS12. Supported protocols
are TLSv1.2 and TLSv1.3. Provision a certificate whose SAN covers the public
FTP hostname and whose chain clients trust.

Mover certificate deployment/reload refreshes TLS-enabled FTP listeners. This closes
active FTP/FTPS sessions; clients must reconnect. A separately configured FTP
keystore must be updated independently before requesting reload.

Publish the control port and the configured passive TCP port range through
the firewall/load balancer. By default, passive sockets bind to the control
connection's local address; `passiveAddress` overrides the bind address.
Set `passiveExternalAddress` for PASV behind NAT;
EPSV advertises only the port. Encrypted control traffic cannot rely on an
FTP-aware firewall rewriting commands. Active mode is controlled by
`activeEnabled` (default `yes`); data connections are restricted to the
control connection's client address.

Example with a certificate trusted by the client:

```sh
# curl prompts for the Data User password; both channels require TLS.
curl --ssl-reqd --user DATA_USER \
  ftp://portal.example.org:21/DESTINATION/DIR/FILE --output FILE
```

For an optional implicit-TLS listener, set `implicitTlsPort` to a separate
port, such as `990`; `0` disables it. Clients must select implicit FTPS:

```sh
curl --ssl-reqd --user DATA_USER \
  ftps://portal.example.org:990/DESTINATION/DIR/FILE --output FILE
```

The Access Guide selects explicit FTPS when available. `[DataPortal]`
`ftpsPublicHost` and `ftpsPublicPort` override its advertised address, falling
back to the FTP address; `ftpsEnabled=no` hides FTPS instructions.
`ftpEnabled=no` hides plain FTP instructions. These flags affect the guide,
not listener access. FTP/FTPS hints are hidden when the embedded listener is not running.

`portal.disabledProtocols=ftp` disables the entire FTP/FTPS family for a
Data User; `ftps` disables TLS access only. The same family rule applies
to `portal.excludeProtocols`. Permissions and connection/quota limits remain
authoritative on the native backend.

Interrupted transfers return a failure. The native backend may retain a partial
upload; verify or remove it before retrying.

Binary/ASCII transfers, restart offsets, append, directory listings and
native file operations are supported. `DOMAIN`, `ALIAS`, `UMASK`, `ACCT`
and `SET` retain their session controls, including their `SITE` forms.
`SET buffer=N` accepts 1–1048576 bytes. Upload-and-execute, generated temporary
upload names, local filesystem access and clear control-channel downgrade
are not exposed.

## S3 upload integrity

Some S3 clients send streamed uploads with signatures or checksums for
individual chunks. The Data Portal does not verify these chunk signatures or
trailer checksums. Direct streaming checks that the internal Mover-to-Mover
transfer completes, but it does not validate the S3 client's chunk checks.
These checks are separate from the user's permission to upload. Use HTTPS to
protect data in transit. A failed upload may leave a partial file; check the
destination before retrying.

## Related

- [ECPDS command-line Tool](ecpds-cli.md)
- [System Messages](../administration/system-messages.md) — service-wide banners shown on the Data Portal
- [Data Portal REST Routes](data-portal-rest-api.md) — list, search, download, upload and inspect from scripts
- [Data Users](data-users.md) — Portal Service modes, authentication, admin management
- [Data User Options](data-portal-user-options.md) — per-user `portal.*` configuration
- [Portal Transfer Module](../transfer-modules/portal.md)
- [INH event fields](../event-logging/inh-fields.md) — incoming history records
- [DEA event fields](../event-logging/dea-fields.md) — denied access records
