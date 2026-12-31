# Standalone Container

The standalone image packages the complete OpenECPDS stack — MariaDB 11.4, Master Server,
Data Mover, and Monitor — in a single Docker container that starts pre-configured and
ready to use. No build step, no manual database setup, no separate compose file required.

!!! tip "Purpose"
    The standalone image is designed for **evaluation, demos, and local exploration**.
    It is not intended for production use. For a full deployment, see
    [Installation](installation.md) and [First Run](first-run.md).

## Quick start

1. Install Docker (see [System Requirements](requirements.md)) and check that
   `docker version` works.
2. Run the command in [Start](#start). It creates the folder `ecpds-data` in the
   current directory to hold all data.
3. Wait about a minute, until the command in [Check startup](#check-startup)
   prints `state=running health=healthy`.
4. Read the generated passwords with
   `docker exec standalone cat /data/lib/standalone/initial-accounts`.
5. Open `https://localhost:8443` in a browser, accept the self-signed certificate
   warning and sign in as `admin` with the password from step 4.
6. Follow [Populate some data](#populate-some-data) to start a first Destination,
   then [Try the protocols](#try-the-protocols).
7. To submit a file from a terminal, install the command-line client with
   [Getting the ecpds CLI](ecpds-cli.md).

## Architecture at a glance

![Data flows from providers to the Data Mover for acquisition and from the Mover to customers for dissemination. The Mover includes the Data Portal. Users connect to one container holding the Master, Mover, Monitor, MariaDB and OpenBao, with /data mounted on persistent host storage.](../img/Figure28.png)

The Master schedules transfers, the Data Mover handles data protocols, and the
Monitor provides the UI and REST API. MariaDB stores the database; a local FDB
catalogue and store support the [FDB integration example](#ecmwf-open-data-and-local-fdb).
OpenBao is an optional credential vault and starts by default. Host password
rotation uses database storage by default, following the ordinary Host password
storage policy. OpenECPDS transfers
files from any domain; the FDB example illustrates one specialized backend, not
a requirement for general file transfer. The arrows show data flow, not which
side initiates a network connection.

A [read-only MCP service](../mcp.md) is included and on by default. Web users
read it with personal access tokens generated in the Monitor, without an
external identity or model provider. The image sets
`MONITOR_PUBLIC_URL=https://localhost:8443`; override it with
`-e MONITOR_PUBLIC_URL=https://<host>:8443` when you browse from another name
or port. Build with `MCP=false` to leave the runtime out.
[Pairing of the iPhone application](../mobile-app.md) is on in this image (`pairingEnabled=yes` in the Master's
`ecmwf.properties`), so a new user can try it with the address above; set it to `no` to switch it off.
An optional [local-model assistant](../assistant.md#standalone-with-a-local-model)
can connect the Monitor to an existing Ollama or other OpenAI-compatible server
on the container host. It runs in a separate JVM and is disabled by default;
no model is included or downloaded.

The services run together in one container; `/data` is mounted from the host.
Preserve and back up the host data directory to retain the environment across
container recreation. Externally supplied keys and secrets need their own
backups; see [backup and recovery](#backup-and-recovery).

## Requirements

| Resource | Minimum | Recommended |
|---|---|---|
| RAM | 2 GB | 4 GB |
| Disk (image) | 7 GB | — |
| Disk (data volume) | 1 GB | 10 GB+ |
| Docker | 20.10+ | latest |

## Start

```bash
docker run -d \
  --name standalone \
  --stop-timeout 180 \
  -v "$(pwd)/ecpds-data:/data" \
  -p 7443:7443 \
  -p 7022:7022 \
  -p 127.0.0.1:7021:7021 \
  -p 127.0.0.1:50000-50049:50000-50049 \
  -p 8443:8443 \
  -p 8883:8883 \
  -p 127.0.0.1:9640:9640 \
  -p 127.0.0.1:7640:7640 \
  -p 127.0.0.1:8080:8080 \
  -p 127.0.0.1:9404:9404 \
  -p 127.0.0.1:9405:9405 \
  -p 127.0.0.1:9406:9406 \
  ghcr.io/ecmwf/open-ecpds/standalone:latest
```

Start with an empty `/data` volume to initialise the database. The embedded
vault initializes and unseals automatically. The volume records a build-specific
marker and can be reused across restarts or recreation when it matches the image.
An unmarked or incompatible directory is rejected without deleting anything.
Keep the image as well as a backup of the data.

Standalone holds an advisory lock on `/data/.standalone.lock` while it runs.
A second standalone container using the same volume fails to start. Use storage
that supports shared file locks, and do not remove or replace the lock file
while a container is running. The lock does not protect against non-cooperating
programs or make a running database safe to copy.

!!! note "Self-signed certificate"
    The container initially uses self-signed TLS certificates, so your browser
    will show a warning. For connections beyond a trusted test environment,
    configure clients to verify a trusted certificate and hostname instead of
    bypassing certificate checks. See
    [standalone TLS guidance](standalone-security.md).

## Check startup

`docker run -d` returns a container ID before initialization finishes; this
does not mean the services are ready. Check the container's state and health:

```bash
docker inspect -f 'state={{.State.Status}} health={{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' standalone
```

Wait for `state=running health=healthy` before accessing the services. Health
initially reports `starting`; startup often takes about 30 seconds but can take
longer. `none` means the image has no Docker health check, so it cannot confirm
readiness this way.

If the container exits or remains unhealthy, inspect its startup messages:

```bash
docker logs --tail 100 standalone
```

An unmarked or incompatible data directory is rejected. Preserve the existing
directory, or create a fresh container using an empty data directory.
Do not delete or edit the build marker to bypass the check. `docker ps -a`
also shows stopped containers. If `docker run` itself reports an error, resolve
that error first; for example, an existing container may already use the name
`standalone`.

The health check covers service processes, database connectivity, local ports
(including SFTP) and the Hawtio web application; it does not verify transfers, external endpoints
or certificate validity. In manual OpenBao mode the container cannot become
healthy until the vault is unsealed and the Master token is ready; see
[standalone vault modes](../deployment/standalone-vault.md).

## Access

!!! info "Running on a remote machine?"
    All URLs below use `localhost`, which assumes the container is running on the same
    machine as your browser or terminal. If you started the container on a remote server,
    replace `localhost` with that server's hostname or IP address.

| Service | URL | Credentials |
|---|---|---|
| Monitoring UI | `https://localhost:8443` | `admin`, `monitor`, or `operator` / generated password |
| REST API | `https://localhost:8443/ecpds/v1/` | `api` / generated secret |
| Data Portal (HTTPS) | `https://localhost:7443` | `test` / generated password |
| Data Portal (S3) | `https://localhost:7443/s3` | `test` / separate generated S3 secret |
| Data Portal (WebDAV) | `https://localhost:7443/webdav` | `test` / generated password |
| Data Portal (SFTP) | `sftp://localhost:7022` | `test` / generated password |
| Data Portal (explicit FTPS) | `ftp://localhost:7021` with TLS required | `test` / generated password |
| MQTTS broker | `mqtts://localhost:8883` | `test` / generated password |
| Hawtio | `https://localhost:8080` | `hawtio` / generated password |

Retrieve the generated passwords and S3 secret as the container administrator with
`docker exec standalone cat /data/lib/standalone/initial-accounts`. The file is
root-only; store its contents securely and remove it after recording them. Password
changes in the UI do not update this initial file. The API secret is in the separate
root-only `/data/lib/standalone/api-client-secret` file.

Hawtio includes preset connections for the Master, Monitor, and Mover Jolokia agents.
When prompted by Hawtio, use `jolokia` and the generated Jolokia password.

<a id="trusting-or-replacing-the-https-certificate"></a>
<a id="internal-service-connections"></a>
For certificate replacement, Hawtio TLS configuration and internal service
certificate maintenance, see the optional
[standalone TLS guide](standalone-security.md). No certificate setup is needed
to start exploring locally.

## Service ports

These are container ports. The example publishes the CLI's Master and Mover
ports on localhost. To use the CLI from another machine, see
[using the CLI with standalone](ecpds-cli.md#using-the-cli-against-the-standalone-container).

| Port | Service |
|---|---|
| `7443` | Data Mover — HTTPS Data Portal |
| `7022` | Data Mover — SFTP |
| `7021` | Data Mover — explicit FTPS control (TLS required) |
| `50000–50049` | Data Mover — passive FTP/FTPS data connections |
| `8883` | Data Mover — MQTTS (MQTT over TLS) |
| `8443` | Monitor — HTTPS UI |
| `9640` | Master — ECpds CLI |
| `7640` | Data Mover — ECpds CLI file uploads |
| `8080` | Hawtio — authenticated JMX console (HTTPS, Monitor certificate) |
| `9404` | Prometheus JMX exporter — Master |
| `9405` | Prometheus JMX exporter — Mover |
| `9406` | Prometheus JMX exporter — Monitor |

### FTP/FTPS with container port mapping

The standalone Mover enables explicit FTPS on port `7021`, requires TLS before
login and encrypted data connections, and disables active mode. The Master's
FTP listener remains disabled. Implicit FTPS (TLS immediately on connection)
is not enabled. SFTP on port `7022` remains available.

The start command publishes FTPS on localhost, with passive data ports
`50000–50049`. Keep the passive port numbers identical inside and outside the
container. To verify the connection instead of skipping verification with `-k`,
first save the Mover's public certificate as `mover.crt`. It is not shipped as a
file: read it from the running Data Mover.

```sh
openssl s_client -connect localhost:7443 -servername localhost </dev/null 2>/dev/null \
  | openssl x509 -out mover.crt
```

The same self-signed certificate serves the HTTPS Data Portal (`7443`) and FTPS
(`7021`) and is valid for `localhost`; the Monitor on `8443` has its own. Fetching it
from your own local container is acceptable for this evaluation. For any other
connection, obtain the public certificate over a trusted channel as described in
[standalone TLS guidance](standalone-security.md#trusting-or-replacing-the-https-certificate),
and never copy the `.pfx` keystores under `/data/lib`, which hold private keys.
Then list accessible destinations:

```sh
curl --ssl-reqd --cacert mover.crt --user test ftp://localhost:7021/
```

The same file works for HTTPS, for example
`curl --cacert mover.crt -u test https://localhost:7443/ecpds/data/list/`.

Prefer EPSV (curl's default): it uses the control connection's address rather
than an advertised container address. For PASV clients, set the container
environment variable `FTP_PASSIVE_EXTERNAL_ADDRESS` to the host IPv4 address
reachable by the client, for example `-e FTP_PASSIVE_EXTERNAL_ADDRESS=127.0.0.1`
for clients on that host, or the host's reachable IPv4 address for remote clients.
Only IPv4 literals are accepted; leaving it unset relies on EPSV or clients
that reuse the control connection's address.

For remote clients, publish the control port and the same passive range on
the appropriate host interface and allow these TCP ports through the firewall.
Do not rely on FTP-aware NAT rewriting with encrypted
control connections. The port range bounds concurrent data connections; directory
listings also consume a data connection.

Passive mode avoids the server connecting back through the client's firewall.
Active mode requires client-side reachability and can fail the server's
client-address checks through NAT, so it is not recommended for this setup.
FTPS uses the existing HTTPS/MQTTS keystore; clients must trust its certificate
and verify the hostname. See the
[standalone TLS guide](standalone-security.md) for certificate handling.
Standalone startup enforces TLS-required, passive-only access; the ordinary
Mover configuration outside standalone still permits both plain FTP and FTPS.
See [FTP/FTPS configuration](../use-cases/data-portal.md#ftp-and-ftps).

!!! warning "Evaluation credentials and management ports"
    The standalone image exposes unauthenticated Prometheus exporter endpoints.
    The command above binds Hawtio, metrics and CLI ports to localhost only.
    The CLI ports use an unencrypted protocol; use an encrypted tunnel for
    remote access. Do not publish these ports on an untrusted network.

### Connect Grafana to Prometheus metrics

The JMX exporter endpoints are available at `http://localhost:9404/metrics` (Master),
`http://localhost:9405/metrics` (Mover), and `http://localhost:9406/metrics` (Monitor)
when using the localhost port mappings above. Add the endpoint(s) as Prometheus scrape
targets, then configure Grafana to use that Prometheus instance as a data source. If
Prometheus runs in another container, use a host address reachable from that container
instead of `localhost` (which would refer to the Prometheus container itself). These
endpoints have no authentication; keep them restricted to trusted clients.

## Populate some data

The standalone image ships with a few example destinations (e.g. `hourly_aq`), but they
start out empty and switched off. Before trying the protocols below, log into the
Monitoring UI and start one or two of them so there is some data to experiment with. This
requires the container to have outbound Internet access, as these destinations acquire
data from external providers:

1. Open `https://localhost:8443` and log in as `admin` with its generated password.
2. On the main page, in the **Transmission** section, select **Destinations**.
3. Click a destination's name (e.g. `hourly_aq`) in the table to open its **Data** page.
4. Click the green **Start Destination** (▶) button above the transfers table.

Once started, the destination retrieves files from its source host and makes them
available through the Data Portal, so the commands below have something to list and download.

## See inside your files: the Data Portal inspector and map viewer { #open-data-demo-destinations }

OpenECPDS moves **any kind of file**: text, spreadsheets, images, documents, archives,
databases, model output or anything else. You do not need to know any scientific
format to use it. The Data Portal can also look **inside** many file types before you
download them: the eye icon beside a file opens an *inspector* with its structure, and
files that carry a geographic position get a map icon that shows where on Earth they are.

The demo files below are **only examples**. They happen to be scientific formats
because public open data of that kind is easy to fetch for a demonstration. Your own
files can be of any type, and files the inspector does not recognise are listed and
downloaded as usual. The inspector currently understands these families:

- **Meteorological and scientific data:** GRIB, BUFR, NetCDF/HDF5, ODIM radar, Zarr
- **Tables and columnar data:** CSV, Parquet, ORC, Avro, Arrow/Feather, SQLite
- **Structured text:** JSON and JSON Lines, XML (also GPX, KML, GML, XSD)
- **Geospatial:** GeoJSON, GeoTIFF and Cloud Optimized GeoTIFF, GeoPackage, Shapefile
- **Images and video:** PNG, JPEG, JPEG 2000, MP4-family video
- **Archives and compression:** ZIP/JAR, TAR, GZIP, BZIP2, XZ, Zstandard
- **Documents:** PDF, Office files (docx, xlsx, pptx, odt, ods, odp)

The [Data Portal](../use-cases/data-portal.md#inspecting-files) page describes what
each inspector reports and its limits.

### Try it in three steps

These steps need outbound Internet access from the container, and take about two
minutes.

1. In the Monitor (`https://localhost:8443`, user `admin`), open **Transmission →
   Destinations** and start `demo_noaa_cpc` (three world precipitation maps, about
   3 MB) and `demo_columnar` (four small table files). The acquisition host scans
   every ten minutes; the lightning button on its row requests a scan at once.
2. Open the Data Portal at `https://localhost:7443` in your browser, log in as
   `test` with the generated password (accept the self-signed certificate warning) and
   open the `demo_noaa_cpc` destination.
3. Click the **eye** beside `accum_001day.tif` to inspect it, then the **map** icon
   beside it. Open `demo_columnar` and click the eye beside any file to see its
   schema.

![File inspector in the Data Portal](../img/standalone-inspector.png)

![Map viewer showing a global precipitation raster](../img/standalone-map-viewer.png)

Six destinations are available. They are stopped by default and download nothing
until you start them in the Monitor.

| Destination | Source | Files | Formats |
|---|---|---|---|
| `demo_dwd_opendata` | [DWD open data](https://opendata.dwd.de) | The synoptic BUFR reports and their GeoJSON form from the last two hours, the radiosonde BUFR reports of the current hour and the radar sweeps of the Boostedt site for the current hour (about 25 MB) | BUFR, GeoJSON, ODIM-HDF5 |
| `demo_noaa_oisst` | [NOAA OISST v2.1](https://www.ncei.noaa.gov/products/optimum-interpolation-sst) | Three daily sea surface temperature grids (1.6 MB each) | NetCDF-4 |
| `demo_natural_earth` | [Natural Earth](https://www.naturalearthdata.com) | The 110 m countries (215 KB) | Shapefile in a ZIP |
| `demo_geotiff` | [rasterio test data](https://github.com/rasterio/rasterio) | A small RGB image in UTM coordinates (1.7 MB) | GeoTIFF |
| `demo_noaa_cpc` | [NOAA Climate Prediction Center](https://ftp.cpc.ncep.noaa.gov/GIS/GRADS_GIS/GeoTIFF/) | The daily global precipitation of one and seven days and the one-day anomaly (about 1 MB each, EPSG:4326, float32); the map viewer draws a picture of them | GeoTIFF |
| `demo_columnar` | [Apache test data](https://github.com/apache) | One small file each of ORC, Avro, Parquet and Arrow IPC | ORC, Avro, Parquet, Arrow |

Stop a destination after its first retrieval if you do not want more files. The
eye inspects each file. The map icon appears only for files that carry a position
(GeoJSON, ODIM, NetCDF, Shapefile, GeoTIFF, GRIB, GeoPackage, Zarr); a GeoJSON file is
drawn from its geometries and a GeoTIFF in EPSG:4326 or EPSG:3857 as a low-resolution
picture. A file inside a ZIP, such as the Natural Earth shapefile, is inspected as an
archive and has no map icon.

The files expire after 48 hours. The destinations need Internet access from the
container. Each provider sets its own terms of use: read them before keeping or
sharing the data, and keep the attribution they require.

## Try the protocols

The examples use the `test` account. Enter its generated password when prompted.
For tools that require a command-line password, use a protected mechanism supported
by the tool; command-line arguments can be visible to other users on the host.
For the examples using shell variables, enter the generated `test` and `test_s3`
values without echo:

```bash
read -rs -p 'Test password: ' TEST_PASSWORD; echo
read -rs -p 'Test S3 secret: ' S3_SECRET; echo
```

### HTTPS — browser or curl

Open `https://localhost:7443` in a browser to access the Data Portal UI, or use curl:

```bash
# List available destinations as JSON
curl -k -u test -H "Accept: application/json" \
  https://localhost:7443/ecpds/data/list/
```

Example output:

```json
[{"name":"efas_iconeu_opendata","size":null,"time":"2025-09-29T13:56:23.598Z","directory":true},{"name":"hourly_aq","size":null,"time":"2025-09-29T14:02:53.465Z","directory":true},{"name":"wis2_sbo","size":null,"time":"2025-09-29T13:58:05.020Z","directory":true}]
```

```bash
# List files in a destination
curl -k -u test -H "Accept: application/json" \
  https://localhost:7443/ecpds/data/list/hourly_aq
```

Example output (trimmed):

```json
[{"name":"HourlyData_2026091600.dat","size":758823,"time":"2026-09-16T14:50:54.098Z","directory":false},{"name":"HourlyData_2026091601.dat","size":757791,"time":"2026-09-16T14:50:55.191Z","directory":false}, ... ,{"name":"HourlyData_2026091705.dat","size":746933,"time":"2026-09-17T08:15:20.546Z","directory":false}]
```

### SFTP

First, [verify and trust the server's SSH host key](sftp-host-keys.md).

```bash
sftp -P 7022 test@localhost
# Enter the generated test password when prompted.
```

### FTPS

Use explicit FTPS with curl. The server requires TLS before login and
encrypted passive data connections; plaintext FTP and active mode are disabled:

```bash
# List accessible destinations
curl --ssl-reqd -k -u test ftp://localhost:7021/

# List files in the sample destination after it has acquired data
curl --ssl-reqd -k -u test ftp://localhost:7021/hourly_aq/

# Download an existing file; replace FILE with a name from the listing
curl --ssl-reqd -k -u test ftp://localhost:7021/hourly_aq/FILE --output FILE
```

Curl prompts for the generated `test` password and uses EPSV by default.
`ftp://` with `--ssl-reqd` requests explicit TLS on the FTP control port.
Do not use `ftps://`, which selects implicit FTPS and a different listener.
`-k` is only for trusted local evaluation of the self-signed certificate;
replace it with `--cacert mover.crt` for verified TLS
(see [how to get `mover.crt`](#ftpftps-with-container-port-mapping)).
See [FTPS networking](#ftpftps-with-container-port-mapping) for port publishing,
PASV and remote-client configuration.

### S3

Using [AWS CLI](https://docs.aws.amazon.com/cli/latest/userguide/getting-started-install.html):

```bash
aws configure set aws_access_key_id test
aws configure
# Enter test as the access key ID and the generated test_s3 value as the secret.
aws s3 ls s3:// --endpoint-url https://localhost:7443/s3 --no-verify-ssl
```

Using [rclone](https://rclone.org/):

```bash
rclone lsd :s3: \
  --s3-provider=Other \
  --s3-endpoint=https://localhost:7443/s3 \
  --s3-access-key-id=test \
  --s3-secret-access-key="$S3_SECRET" \
  --s3-v2-auth \
  --no-check-certificate
```

> **Note:** `--s3-v2-auth` selects AWS Signature V2 authentication. Use this setting with the rclone example to avoid `SignatureDoesNotMatch` errors from incompatible V4 request signing.

### WebDAV

Using [curl](https://curl.se/):

```bash
# List root directory (PROPFIND)
curl -k -u test -X PROPFIND https://localhost:7443/webdav/
```

Using [rclone](https://rclone.org/):

```bash
rclone lsd :webdav: \
  --webdav-url=https://localhost:7443/webdav \
  --webdav-vendor=other \
  --webdav-user=test \
  --webdav-pass="$(rclone obscure "$TEST_PASSWORD")" \
  --no-check-certificate
```

Using [cadaver](https://notroj.github.io/cadaver/) (interactive WebDAV client):

```bash
# cadaver does not support self-signed certs natively — set SSL_CERT_FILE or
# configure ~/.cadaverrc: use-ssl-noverify=yes
cadaver https://localhost:7443/webdav
# Username: test; enter the generated test password.
dav:/webdav/> ls
```

Or mount directly from your OS file manager:

- **macOS Finder:** Go → **Connect to Server…** (⌘K), enter `https://localhost:7443/webdav`, click **Connect**, then log in as `test`.
- **Windows Explorer:** Right-click **This PC → Map network drive**, choose a drive letter, enter `https://localhost:7443/webdav` as the folder, check **Connect using different credentials** and log in as `test`.
- **Linux (GNOME Files / Nautilus):** Go → **Connect to Server…**, enter `davs://localhost:7443/webdav`, log in as `test`.
- **Linux (command-line):** mount with `davfs2`: `sudo mount -t davfs https://localhost:7443/webdav /mnt/webdav`

!!! note
    All OS file managers will warn about the self-signed certificate — accept it to proceed.
    The WebDAV share appears as a network drive alongside your local disks.

### MQTTS

Using [mqttx CLI](https://mqttx.app/cli) (recommended):

```bash
mqttx sub \
  -h localhost -p 8883 \
  -l mqtts \
  -u test -P "$TEST_PASSWORD" \
  --insecure \
  -t '#'
```

### REST API

The REST API is served by the Monitor on port `8443`. The initial `api` client has full
permissions and a randomly generated secret. Retrieve it as the container administrator
with `docker exec standalone cat /data/lib/standalone/api-client-secret`, and protect
it like a password. Each authenticated curl example prompts for the secret. Manage
or reset the client in the Monitor UI; resetting it does not update the initial secret file.
See the [REST API Reference](../rest-api.md) for the complete endpoint list.

```bash
# Check server version (no auth required)
curl -k https://localhost:8443/ecpds/v1/version
```

```json
{ "success": "yes", "version": "<version>-<build>" }
```

```bash
# List all destinations
curl -k -u api https://localhost:8443/ecpds/v1/destination/list
```

```bash
# Get details for a specific destination
curl -k -u api https://localhost:8443/ecpds/v1/destination/hourly_aq
```

```bash
# List all incoming (data) users
curl -k -u api https://localhost:8443/ecpds/v1/incoming/user/list
```

```bash
# Create a disposable example user with a generated password.
# The response contains the password; save it in a private file.
response_file=$(mktemp)
curl -k -u api -X POST -o "$response_file" \
  "https://localhost:8443/ecpds/v1/incoming/user/add2?id=newuser&email=newuser@example.com&iso=gb&portalService=standard-login&active=true"
```

The generated password is returned in the response's `pass` field, not in the
URL. Protect the response like a password, remove the file when no longer
needed, and do not reuse this example account or its password elsewhere.
Deactivate the example user after trying it. Unlike `add2`, the `add` endpoint
accepts `pass` only as a query parameter: URLs can be recorded in shell history,
access logs, proxies and diagnostics. Do not put a real or reusable password
in a URL.

```bash
# Associate a user with a destination
curl -k -u api -X POST \
  "https://localhost:8443/ecpds/v1/incoming/association/add?id=newuser&destination=hourly_aq"
```

```bash
# List a user's destination associations
curl -k -u api \
  "https://localhost:8443/ecpds/v1/incoming/association/list?id=newuser"
```

```bash
# Remove a user–destination association
curl -k -u api -X DELETE \
  "https://localhost:8443/ecpds/v1/incoming/association/del?id=newuser&destination=hourly_aq"
```

```bash
# Deactivate a user
curl -k -u api -X DELETE \
  https://localhost:8443/ecpds/v1/incoming/user/del/newuser
```

API JSON responses are indented by default. The [REST API Reference](../rest-api.md)
also shows how to filter responses with `jq`.

!!! note "Permission configuration"
    The `api` user is pre-configured in the standalone container with the `.*` permission
    pattern, granting access to all API operations. In production, restrict permissions
    per the [REST API Reference — Permission Configuration](../rest-api.md#permission-configuration).

## Try MQTT upload notifications

The pre-configured **`mqtt_demo`** destination lets you test notifications without
an external data provider. See
[MQTT destination configuration](../notifications/mqtt-dissemination.md#demo-upload-notifications-and-public-download-links)
for its settings.

### 1. Subscribe before uploading

In one terminal, use [mqttx CLI](https://mqttx.app/cli) to connect to the standalone
MQTTS broker and leave the subscription running. Enter the generated `test`
password without echoing it first; the expanded argument may still be visible
in process listings:

```bash
read -rs -p 'Test password: ' TEST_PASSWORD; echo
mqttx sub \
  -h localhost -p 8883 \
  -l mqtts \
  -u test -P "$TEST_PASSWORD" \
  --insecure \
  -t 'openecpds/demo/#'
```

Wait until MQTTX reports a successful connection/subscription before proceeding.
The demo uses non-retained messages: subscribing after publication will not replay
the notification. `--insecure` is for the evaluation container's self-signed certificate.

### 2. Upload a small file

In a second terminal, create a file:

```bash
printf 'Hello from the standalone MQTT demo!\n' > mqtt-demo.txt
sftp -P 7022 test@localhost
```

Enter the generated test password. If necessary, first
[verify the SSH host key](sftp-host-keys.md), then run these commands at the SFTP prompt:

```text
put mqtt-demo.txt /mqtt_demo/mqtt-demo.txt
bye
```

**Leave `mqtt_demo` stopped in the Monitor.** Its Properties include
`incoming.event = "yes"`, `mqtt.publish = "yes"` and
`scheduler.standby = "yes"`. The uploaded transfer enters **HOLD**, meaning the file
is available for download without scheduling outbound delivery. HOLD is expected
for this demo and triggers the notification.

### 3. Wait for the notification

Keep the first terminal open. Publication is asynchronous: allow roughly a minute
for the event repository and scheduler to process the upload; this is not a delivery
deadline. The topic is:

```text
openecpds/demo/mqtt-demo.txt
```

The JSON body includes file identity, destination, size, publication/expiry times,
and authenticated download links:

```text
https://localhost:7443/ecpds/data/file/mqtt_demo/mqtt-demo.txt
sftp://localhost:7022/mqtt_demo/mqtt-demo.txt
https://localhost:7443/s3/test/mqtt_demo/mqtt-demo.txt
```

The S3 link requires a signed request using the `test` bucket/account. Files up to
**16 KiB** also include `content` with `encoding: "base64"` and a `data` string.
Larger files keep the links but omit inline content. Base64 is not encryption:
any subscriber authorized for the topic can read embedded file content.

Verify the uploaded file through HTTPS:

```bash
curl --fail -k -u test \
  https://localhost:7443/ecpds/data/file/mqtt_demo/mqtt-demo.txt
```

### 4. Check the result in the Monitor

Log in at `https://localhost:8443` and open **Operations → MQTT Activity**
(`/do/monitoring/mqtt`). Filter on destination `mqtt_demo` to see publication
processing and per-Mover broker outcomes. The transfer's history also records the
publication ID and result counts. **ACCEPTED means broker acceptance, not proof
that a subscriber received the message.**

When enabled, Splunk and native OpenTelemetry also receive an **NTF** operational
event with the result, not the message body. The OpenTelemetry Journal is a
separate export queue: a stopped Collector does not prevent MQTT publication.

If nothing arrives, check that the subscription was active before upload, port
`8883` is published, and the file appears under `mqtt_demo`. A transfer stuck in
**WAIT** with no publication usually means `scheduler.standby` is missing from the
destination configuration. Inspect MQTT Activity for failures or unconfirmed
results; use a different filename for another test upload.

!!! note "Remote hosts and custom port mappings"
    Replace `localhost` in the commands with your container host. Also edit the
    destination's JavaScript public endpoint settings so notification links use
    the subscriber-reachable hostname and externally mapped HTTPS/SFTP ports.
    Docker cannot infer those public URLs. Standalone defaults are **7443** for
    HTTPS/S3, **7022** for SFTP and **8883** for MQTTS; the multi-container development setup uses other ports (see [First Run](first-run.md#logins)).

## Try Aviso watch and replay

The pre-configured **`aviso_demo`** destination demonstrates the read-only
[Aviso API](../notifications/history.md#aviso-client-api) independently of MQTT.
The `test` user has access through the `test_destinations` policy. Its Properties are:

```properties
incoming.event = "yes"
notification.aviso = "yes"
notification.captureMode = "strict"
scheduler.standby = "yes"
```

No MQTT subscription, MQTT options or JavaScript are needed. Strict capture stores
the transfer update and notification together. **Leave `aviso_demo` stopped in the
Monitor** so uploaded files are available in HOLD without outbound dissemination.

### 1. Start a watch

In one terminal, connect before uploading:

```bash
curl --fail-with-body -k -N -i --user test \
  -H 'Content-Type: application/json' \
  -d '{"event_type":"file_available","identifier":{"destination":"aviso_demo"}}' \
  https://localhost:7443/ecpds/aviso/api/v1/watch
```

Enter the generated Data Portal password. The `-i` flag shows the
response headers. Once you see **HTTP 200** with `Content-Type: text/event-stream`,
leave the watch running and continue to the upload. The stream normally starts
with a `live-notification` frame whose JSON `type` is `connection_established`,
but you don't need to wait for that housekeeping message. If file notifications
are already arriving, the watch is working even if you don't see it.

If you see neither response headers nor events, don't assume the watch is
connected. Try the standalone endpoint directly if you're going through a
reverse proxy, or continue with the upload and use `from_date` in step 3 to
verify it by replay instead. A watch without a cursor
receives new events only. `-k` is for the evaluation container's self-signed
certificate; use a trusted certificate in production.

### 2. Upload a file

In another terminal, note the UTC timestamp printed before uploading. You can
use it for replay if you don't receive a live event.

```bash
date -u +%Y-%m-%dT%H:%M:%SZ
printf 'Hello from the standalone Aviso demo!\n' > aviso-demo.txt
sftp -P 7022 test@localhost
```

Enter the generated test password. If necessary, first
[verify the SSH host key](sftp-host-keys.md), then upload:

```text
put aviso-demo.txt /aviso_demo/aviso-demo.txt
bye
```

The watch emits an SSE `live-notification` frame containing a CloudEvent with
type `int.ecmwf.aviso.file_available`, an ID such as `file_available@123`,
`data.identifier.destination` set to `aviso_demo`, and
`data.identifier.target` set to `aviso-demo.txt`. Transfer details, including
size and status, are in `data.payload`. Allow time for notification processing;
the watch closes after five minutes by default and can be reconnected.

### 3. Replay the notification

Copy the event ID received above into `from_id`:

```bash
curl --fail-with-body -k -N --user test \
  -H 'Content-Type: application/json' \
  -d '{
    "event_type": "file_available",
    "identifier": {"destination": "aviso_demo"},
    "from_id": "file_available@123"
  }' \
  https://localhost:7443/ecpds/aviso/api/v1/replay
```

Replay includes the starting event, emits `replay` frames, and closes when
complete. If you didn't receive a live event ID, replace the `from_id` field
with `from_date` and use the UTC timestamp you noted before uploading, in
`YYYY-MM-DDTHH:MM:SSZ` format. Access uses the Data Portal user's destination
and file permissions, not MQTT topic permissions.

Replace `localhost` with the standalone host reachable from your terminal; from
the development container this may be `ecpds-mover`. The demo is included in
the initial database configuration.

## Try the MCP service with a personal token { #try-mcp }

The standalone Monitor includes a [read-only MCP service](../mcp.md) at
`https://localhost:8443/mcp/`, on by default. An AI assistant or any MCP client can
use it to read destinations (status, queues, transfers, hosts, traffic, changes), and to search the
documentation and the transfer source code of the exact version you are running.
It cannot change anything. Access uses a **personal token** that carries your own
permissions and nobody else's.

### 1. Create a token

1. Sign in to the Monitor at `https://localhost:8443` (for example as `admin`).
2. Open the user menu (your name, top right) and choose **Access tokens (AI & API)**.
3. Enter a name such as `standalone-test`, keep the default expiry of seven days and
   click **Create token**.
4. Copy the token at once: it is shown only once. Revoke it on the same page when
   you have finished.

Treat the token like a password. Keep it out of shell history and shared files.

### 2. Try it with curl

The simplest check is the read-only REST adapter that uses the same token and the same
authorized operations as the MCP tools. Paste the token when prompted:

```bash
read -rs -p 'MCP token: ' TOKEN; echo
curl -sk -H "Authorization: Bearer $TOKEN" \
  https://localhost:8443/api/operations/v1/destinations/hourly_aq
```

The answer shows whether the destination is active and the scheduler status, plus the
version of the running build:

```json
{"destination":"hourly_aq","schedulerStatus":"WAIT","active":true,"observedAt":"2026-12-21T12:54:32Z","build":"8.6.0-21122026"}
```

Without the header the service answers `401`. `-k` skips verification of the
self-signed certificate and is for this local evaluation only.

To talk to the MCP endpoint itself, open a session, then call the tool that searches
the built-in documentation (`ecpds_search_documentation`):

```bash
H='Content-Type: application/json'; A='Accept: application/json, text/event-stream'
curl -sk -D hdr.txt -o /dev/null -H "Authorization: Bearer $TOKEN" -H "$H" -H "$A" \
  -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25","capabilities":{},"clientInfo":{"name":"curl","version":"1"}}}' \
  https://localhost:8443/mcp/
SID=$(grep -i '^mcp-session-id' hdr.txt | tr -d '\r' | awk '{print $2}')
curl -sk -o /dev/null -H "Authorization: Bearer $TOKEN" -H "$H" -H "$A" -H "Mcp-Session-Id: $SID" \
  -d '{"jsonrpc":"2.0","method":"notifications/initialized"}' https://localhost:8443/mcp/
curl -sk -H "Authorization: Bearer $TOKEN" -H "$H" -H "$A" -H "Mcp-Session-Id: $SID" \
  -d '{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"ecpds_search_documentation","arguments":{"query":"map viewer GeoTIFF","limit":2}}}' \
  https://localhost:8443/mcp/
```

The matches come from the documentation packaged in this image, for example the Data
Portal **Map viewer** section. A `tools/list` request lists all fifty-three tools:
`ecpds_list_destinations`, `ecpds_get_capabilities`, `ecpds_get_assistant_config`, `ecpds_get_overview`, `ecpds_get_destination_status`,
`ecpds_get_queue`, `ecpds_search_transfers`, `ecpds_get_transfer`,
`ecpds_get_hosts`, `ecpds_analyze_failures`, `ecpds_get_delivery_trace`,
`ecpds_get_destination_properties`,
`ecpds_get_host_properties`, `ecpds_get_destination_traffic`,
`ecpds_get_change_log`, `ecpds_get_acquisition`, `ecpds_get_portal_traffic`,
`ecpds_get_data_user`, `ecpds_get_global_traffic`, `ecpds_list_data_users`,
`ecpds_get_data_user_properties`, `ecpds_list_web_users`, `ecpds_get_web_user`,
`ecpds_list_api_clients`, `ecpds_get_api_client`, `ecpds_list_web_user_events`,
`ecpds_rank_web_user_events`, `ecpds_list_data_events`, `ecpds_rank_data_events`,
`ecpds_list_api_events`, `ecpds_rank_api_events`, `ecpds_get_product_summary`,
`ecpds_get_product_steps`, `ecpds_get_system_topology`, `ecpds_get_live_kpis`, `ecpds_list_hosts`, `ecpds_get_host_settings`, `ecpds_get_host_destinations`, `ecpds_get_option_help`, `ecpds_list_data_movers`, `ecpds_list_transfer_groups`, `ecpds_list_transfer_methods`, `ecpds_list_transfer_modules`,
`ecpds_list_policies`, `ecpds_list_categories`, `ecpds_get_destination_metadata`, `ecpds_get_data_file`, `ecpds_get_recent_failures`, `ecpds_diagnose_destination` and
the four documentation tools.

### 3. Connect an AI assistant

With Claude Code, add the server once, using the token you created:

```bash
claude mcp add --transport http ecpds https://localhost:8443/mcp/ \
  --header "Authorization: Bearer <personal-access-token>"
```

The client must trust the container's self-signed certificate; see
[standalone TLS guidance](standalone-security.md). Then ask questions such as:

- *"What is the status of the `hourly_aq` destination?"*
- *"Were there any transfer failures for `hourly_aq` in the last two hours?"*
- *"How do I make an FTP source keep its control connection alive?"*

The assistant answers from the tools above. Other clients need their own
configuration for a remote HTTP server with a header; see
[Connect a client](../mcp.md#connect-a-client).

## Troubleshooting

| Symptom | Likely cause and fix |
|---|---|
| `docker run` reports `port is already allocated` | Another program uses one of the published ports. Stop it, or change the left-hand number of the `-p` option (for example `-p 9443:8443`; then also set `-e MONITOR_PUBLIC_URL=https://localhost:9443`). |
| `docker run` reports that the name `standalone` is in use | A container with that name exists. Run `docker start standalone` to reuse it, or `docker rm standalone` to remove it (the data in `ecpds-data` is kept). |
| Health stays `starting` or becomes `unhealthy` | Wait a few minutes, then read `docker logs --tail 100 standalone`. Check that the host has at least 2 GB of free RAM and that `ecpds-data` is writable. |
| The container exits and the logs mention the data directory or build marker | The `/data` folder was created by a different image build. Start with the image that created it, or with a new empty folder. Never edit the marker. |
| The browser warns about the certificate | Expected: the certificate is self-signed. Accept it for a local test, or see [standalone TLS guidance](standalone-security.md). |
| The Monitor login is refused | Read the current generated passwords again with `docker exec standalone cat /data/lib/standalone/initial-accounts`. The file is not updated when you change a password in the Monitor. |
| A destination stays empty after you start it | The container needs outbound Internet access, and the first scan can take up to ten minutes. Check the destination's transfers in the Monitor and `docker exec standalone tail -f /data/log/master/master.log`. |
| The MCP or `/api/operations/` call answers `401` | The token is missing, expired or revoked. Create a new one as described in [Try the MCP service](#try-mcp). |

## Logs

!!! note "DEBUG logging"
    The standalone image runs with `DEBUG` logging enabled by default. This produces
    verbose output useful for exploring how OpenECPDS processes transfers, connects to
    data movers, and handles incoming requests. In production the log level is controlled
    via the `LOG_LEVEL` environment variable (e.g. `LOG_LEVEL=warn`).

```bash
# All services (supervisord output)
docker logs -f standalone

# Individual service logs
docker exec standalone tail -f /data/log/master/master.log
docker exec standalone tail -f /data/log/mover/mover.log
docker exec standalone tail -f /data/log/monitor/monitor.log
```

## Stop and remove

```bash
# Stop (data is preserved in ./ecpds-data)
docker stop standalone

# Restart later
docker start standalone

# Remove completely (keeps ./ecpds-data on disk)
docker rm standalone
```

## Known limitations

!!! warning "MTR / network path diagnostics on Docker Desktop (macOS/Windows)"
    The Host **Network Info** page in the Monitoring UI runs `mtr`/`traceroute` inside the
    container to chart the network path to a remote host. On **Docker Desktop for macOS
    or Windows**, this will typically only show the first hop (the `docker0` gateway)
    followed by all `* * *` timeouts, even though the same command works fine from a
    terminal on the host machine.

    This is a limitation of Docker Desktop's virtualized networking, not an OpenECPDS
    issue. On macOS/Windows, containers reach the outside world through a userspace VM
    networking layer (gVisor-tap-vsock) that performs NAT for outbound
    traffic but does not relay the ICMP "TTL Exceeded" replies sent back by intermediate
    routers for each traceroute probe. Only the local `docker0` bridge answers, because
    that hop never actually leaves the VM.

    On a native Linux Docker host (e.g. production data movers), containers sit on a
    real bridge with normal kernel routing, so `mtr` reports the full path correctly.
    There is no workaround for Docker Desktop itself — to validate MTR/traceroute
    behaviour, run the standalone container on a Linux host/VM instead.

<a id="optional-openbao-credential-rotation"></a>
## Embedded OpenBao

OpenBao starts and unseals automatically, without extra setup.

!!! warning "Evaluation only"
    The default stores vault unseal material on `/data` and is not suitable for
    production credentials. For an independently protected key or manual
    unsealing, see [Standalone vault modes](../deployment/standalone-vault.md).

### Host password rotation

The standalone Master and Monitor enable database-backed rotation, with private
Master signing and Mover delivery identities created once under `/data/lib`.
Self-service approval and the direct Mover route are enabled. No endpoint is
approved automatically, and rotation grants remain separate from Destination
Operations access. An operator must independently verify each SFTP fingerprint
and approve an existing probe directory before staging and testing.

Stop the destination and wait for scheduler shutdown before activation. Existing or pooled
connections may continue using the old password. The Master, Mover, and Monitor
need their existing mutual TLS.

The initial `admin` account can manage Rotation Grants. Administrators may
assign that resource to other trusted users and must give each operator the
destination's Operations access and rotation grant.
See the [credential rotation guide](../deployment/kubernetes.md#credential-rotation-enablement)
for endpoint formats, permissions, tracking, cutover and recovery requirements.
Back up `/data`, including both rotation identities and the database key. The
standalone configuration covers its one direct Mover, not additional Movers or
Continental routes.

## Database encryption key

Database encryption is disabled by default. A database-encryption key and its password are generated under
`/data/lib/master/database-encryption`. A backup of `/data` therefore contains
both the database and its key. Protect the entire backup as sensitive material.

To keep that key off the data volume, provision a PKCS#12 AES-256 key and its
configuration separately before the first start. For example, on a Linux host,
as root:

```bash
install -d -m 0750 -o root -g 12001 /secure/ecpds-database-key
umask 077
export ECPDS_DATABASE_KEY_PASSWORD="$(openssl rand -hex 24)"
keytool -genseckey -alias database-encryption -keyalg AES -keysize 256 \
  -storetype PKCS12 -keystore /secure/ecpds-database-key/key.p12 \
  -storepass:env ECPDS_DATABASE_KEY_PASSWORD -keypass:env ECPDS_DATABASE_KEY_PASSWORD
printf '[DatabaseEncryption]\nenabled=yes\nkeyStore=/run/ecpds/database-key/key.p12\nkeyStorePassword=%s\nkeyAlias=database-encryption\n' \
  "$ECPDS_DATABASE_KEY_PASSWORD" > /secure/ecpds-database-key/ecmwf.properties
unset ECPDS_DATABASE_KEY_PASSWORD
chown root:12001 /secure/ecpds-database-key/key.p12 /secure/ecpds-database-key/ecmwf.properties
chmod 0640 /secure/ecpds-database-key/key.p12 /secure/ecpds-database-key/ecmwf.properties
```

Add these arguments to the `docker run` command:

```bash
--mount type=bind,source=/secure/ecpds-database-key,target=/run/ecpds/database-key,readonly \
-e ECPDS_DATABASE_ENCRYPTION_DIR=/run/ecpds/database-key \
```

UID/GID `12001` is the container's Master identity; adapt host ownership or ACLs
if user namespaces remap it. The Master must be able to read `key.p12`, while
the other service identities must not be able to read either file. Both files
must be root-owned in the container, must not be symbolic links, group-writable
or world-accessible. The root-owned configuration contains
the keystore password. Protect and back up this directory separately from
`/data`, and mount the same key at the same path after every restart or restore.
Changing or losing it makes existing encrypted database values unreadable.
Standalone records a fingerprint of the PKCS#12 file and refuses to start if
it changes. Keep the original file byte-for-byte; key rotation is unsupported.

## Backup and recovery

Stop the container gracefully before copying `/data`, so MariaDB files and
OpenBao Raft data are consistent. Allow enough time for all services to stop;
if Docker forcibly kills the container, do not treat that stop as a clean backup.
Preserve numeric ownership and permissions, and protect
the backup: it includes service credentials, private keys and, unless configured
separately as above, the database-encryption key. Save the exact image used by
the container. For non-default vault modes, protect and back up the required
seal and recovery material separately; see [vault modes](../deployment/standalone-vault.md).

For the bind mount shown in the start command, an example is:

```bash
docker stop -t 180 standalone
sudo tar --numeric-owner --xattrs -cpf /secure/standalone-data.tar -C "$(pwd)/ecpds-data" .
docker image save -o /secure/standalone-image.tar "$(docker inspect -f '{{.Image}}' standalone)"
docker start standalone
```

The archives above are **not encrypted**. Store them in encrypted, access-controlled
backup storage. The default vault unseals automatically when restarted.
To restore, load the saved image, extract the trusted data archive into a new,
empty directory with numeric ownership preserved, and mount it as `/data` with
the same external secrets, if used. Follow the relevant
[vault recovery steps](../deployment/standalone-vault.md) and verify application
access. Rehearse this procedure on an isolated host.

The data marker must match the image; do not remove or edit the marker to bypass
this check.

Use the [startup check](#check-startup) to inspect Docker health, including after
a restore.

Configure an independent monitoring system to alert when the container stops,
stays unhealthy or cannot be inspected, or when host disk capacity is low.
Also monitor transfer failures and certificate expiry: Docker health does not
verify transfers, remote endpoints or certificate validity. Allow for manual
unsealing during planned restarts if using manual vault mode.

## Next steps

- Explore the [Monitoring UI](https://localhost:8443) to see destinations, hosts, and
  transfer history. Three accounts give different perspectives:
    - **`admin`** — full administrator view with access to all destinations,
      hosts, transfer queues, users, and system configuration.
    - **`monitor`** — restricted user view showing only a limited set of
      destinations and features, as a regular monitoring user would experience it.
    - **`operator`** — operator view: all destinations and the Operations
      section, without the administration pages.

  See [Monitor UI overview](../monitor-ui/overview.md) for how the three profiles differ.
- Read [Data Acquisition](../use-cases/acquisition.md) and [Data Dissemination](../use-cases/dissemination.md) to understand the two active services.
- Explore the [Data Portal](../use-cases/data-portal.md) for how remote users push and pull data.
- Ready for a real deployment? See [Installation](installation.md) → [First Run](first-run.md).

## Try ECMWF Open Data with FDB { #ecmwf-open-data-and-local-fdb }

This example shows how OpenECPDS's [transfer modules](../transfer-modules/index.md)
integrate a specialized backend. General file acquisition, dissemination and
Data Portal access work with files from any domain and do not require FDB.
GRIB2 can also represent [hydrological, land-surface, oceanographic and other
scientific products](https://www.nco.ncep.noaa.gov/pmb/docs/grib2/grib2_doc/grib2_table0-0.shtml);
the [FDB module](../transfer-modules/fdb.md) supports a defined subset of GRIB
metadata and products, not every GRIB2 field.

Three destinations demonstrate anonymous acquisition from
[ECMWF Open Data](https://data.ecmwf.int), GRIB archiving and field retrieval:

| Destination | Data flow |
|---|---|
| `ecmwf_indexed_to_fdb` | Reads the IFS 0.25-degree six-hour product index and downloads only its 2-metre-temperature GRIB2 field using an HTTP byte range, then archives it in the local FDB. |
| `ecmwf_whole_to_fdb` | Downloads the complete IFS 0.25-degree zero-hour GRIB2 product and archives all its fields in the local FDB. |
| `fdb_to_portal` | Retrieves the zero-hour and six-hour 2-metre-temperature fields as separate GRIB2 files for the Data Portal. |

All three destinations are stopped by default. The FDB services start with the
container; no environment switch or separate downloader is required.

1. Start either or both acquisition destinations in the Monitor.
2. Start `fdb_to_portal`. Each selection becomes available after its corresponding
   field has been archived; missing selections are checked again on later scans.
3. Log into `https://localhost:7443` as `test` and open `fdb_to_portal`.
   Files are named `ifs_YYYYMMDD_00z_2t_step0.grib2` and
   `ifs_YYYYMMDD_00z_2t_step6.grib2`.

The destinations use yesterday's 00z cycle in UTC and scan every ten minutes.
The two feeds use different forecast steps, so their archived field keys do not
overlap. Portal retrieval is enabled by starting its destination; its output
stays in dissemination standby. Stopping a feed prevents subsequent acquisition.
No provider data is downloaded while both feeds remain stopped.

The whole product is typically about 100 MB; its input and each FDB transfer's
staging are limited to 128 MiB. Acquisition files expire after 48 hours.
FDB data persists beneath `/data/lib/fdb`, independently of the portal cache.
Hourly native FDB retention removes demo cycles older than the current UTC date
and its two preceding dates, including their catalogue and store data.
This retention applies to the demo namespace
`class=od,expver=0001,stream=oper,time=0000,domain=g`.
Other data in that namespace has the same retention. Storage needs to accommodate
the archive, acquisition cache and simultaneous staging.

The FDB catalogue and store listen only on container loopback; do not publish
their ports. Their logs are under `/data/log/fdb`, and container health includes
both services and successful retention. See the
[FDB module](../transfer-modules/fdb.md) and
[indexed HTTP acquisition](../transfer-modules/http.md#ecmwf-grib-index)
for their configuration and supported operations.

Forecast data is provided by ECMWF under
[CC BY 4.0 and the ECMWF Open Data terms](https://apps.ecmwf.int/datasets/licences/general/).
Retain ECMWF attribution when sharing the data.
