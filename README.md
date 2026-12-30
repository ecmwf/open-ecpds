<img src="img/OpenECPDS.svg" alt="OpenECPDS" width="500">

> **Our mission with OpenECPDS is to keep data moving.**  
> Acquire from anywhere. Deliver everywhere. Connect with confidence. Share without limits.

OpenECPDS is an open-source data management platform developed at
[ECMWF](https://www.ecmwf.int/). Built for demanding meteorological operations, it
works with files from any domain: automate provider ingestion, distribute data to
partners, and offer self-service access across on-premises and cloud environments.

| Service | What it does |
|---|---|
| **Data Acquisition** | Discovers and retrieves data from remote providers |
| **Data Dissemination** | Distributes data products to remote sites |
| **Data Portal** | Provides client-initiated upload and download access |

OpenECPDS scales from a laptop to large deployments and supports protocols including
FTP/FTPS, SFTP, HTTPS, WebDAV, S3, cloud object storage and MQTT.

Operators run these services from the
[Monitor web interface](https://ecmwf.github.io/open-ecpds/monitor-ui/overview/) and can
ask an [AI client](https://ecmwf.github.io/open-ecpds/mcp/) questions such as *"Which
destinations have bad transfers?"* or *"Why is this destination late?"*, read-only.
On the move, the [OpenECPDS iPhone application](https://ecmwf.github.io/open-ecpds/mobile-app/)
shows the same view of destinations, hosts (with a map) and their settings, and has
an assistant of its own.

[Watch the introduction](https://www.youtube.com/watch?v=GQj0Q0Nd9to) ·
[Why OpenECPDS?](https://ecmwf.github.io/open-ecpds/why-openecpds/) ·
[Documentation](https://ecmwf.github.io/open-ecpds/)

### OpenECPDS in ten minutes

A narrated introduction to the standalone environment, transfer controls, MQTT
notifications, S3 access and the Monitor UI.

https://github.com/user-attachments/assets/951b8fcf-59a8-4de8-b876-d73c2c99aec6

---

### Operate it by asking questions, from your terminal or your phone

Connect an AI command-line client, such as Claude Code, to the read-only
[MCP service](https://ecmwf.github.io/open-ecpds/mcp/) and ask in plain language:

- *Which destinations have bad transfers or stuck transfers today?*
- *Why is destination X late?* The client reads the status, the queue, the hosts
  and the recent failures, and on request the failures by host, error text and
  hour and the delivery trace of the failed attempts.
- *Was this file delivered to X? What changed on X in the last 30 days?*
- *Which data users downloaded the most in the last 3 days?* The event logs are included, for the users who may open them in the Monitor.

The service never changes anything and needs no model provider. A personal access
token gives exactly the view its owner has in the Monitor, and every call that reads
operational data is audited.
The same observations are available to scripts as read-only HTTP routes under
`/api/operations/v1/`, described by an OpenAPI file.

### In your pocket: the mobile application

The [OpenECPDS iPhone application](https://ecmwf.github.io/open-ecpds/mobile-app/) is a
read-only window on your servers: the overview, destinations and their queues, bad
transfers, hosts on a list or a map, the settings of a destination or a host, and an
assistant that answers questions in plain language. It can follow several servers.
A Web User pairs the phone with their account in a few taps, and sees exactly what
they see in the Monitor (pairing is off by default and on in the standalone image; see
[pairing](https://ecmwf.github.io/open-ecpds/mcp/#pairing-a-mobile-application)).

[What you can ask and how to start in five minutes](https://ecmwf.github.io/open-ecpds/mcp/) ·
[Daily operations with an AI client](https://ecmwf.github.io/open-ecpds/use-cases/ai-operations/)

---

## 🚀 Try it now — no build required

The standalone image bundles the Master, Data Mover, Monitor, MariaDB, FDB and OpenBao
in one container. It is intended for **evaluation, demos and local exploration**,
not production.

**Requirements:** Docker 20.10+, 4 GB RAM recommended, 7 GB for the image and
10 GB or more recommended for data. See the
[standalone guide](https://ecmwf.github.io/open-ecpds/getting-started/standalone/)
for minimum requirements and deployment details.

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

Start with an **empty** `./ecpds-data` directory. The database and embedded vault
initialize automatically. Preserve
`./ecpds-data` and back up the image used with it. See
[backup and recovery](https://ecmwf.github.io/open-ecpds/getting-started/standalone/#backup-and-recovery).

### Check startup

`docker run -d` returns before initialization finishes. Check the container's
state and health:

```bash
docker inspect -f 'state={{.State.Status}} health={{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' standalone
```

Wait until it reports `state=running health=healthy`; initialization may take
longer than 30 seconds. `health=none` means the image has no Docker health
check. If it has exited or remains unhealthy, inspect its logs:

```bash
docker logs --tail 100 standalone
```

An unmarked or incompatible data directory is rejected without deleting its data.
Preserve that directory; for a fresh environment, start a new container with an
empty directory. See
[startup checks](https://ecmwf.github.io/open-ecpds/getting-started/standalone/#check-startup)
for details.

### Access

Retrieve the generated initial credentials as the container administrator:

```bash
docker exec standalone cat /data/lib/standalone/initial-accounts
```

This root-only file contains sensitive credentials: record them securely and
remove it afterwards. It does not reflect later password changes. The REST API
secret is stored separately; see
[access instructions](https://ecmwf.github.io/open-ecpds/getting-started/standalone/#access).

Open **[the Monitor](https://localhost:8443)** and sign in as `admin` using its
generated password. The **[Data Portal](https://localhost:7443)** uses the `test`
account; S3 has a separate generated secret.

> The initial TLS certificates are self-signed, so your browser will show a
> warning. For connections beyond a trusted test environment, configure clients
> to verify a trusted certificate and hostname. See
> [HTTPS certificate guidance](https://ecmwf.github.io/open-ecpds/getting-started/standalone-security/#trusting-or-replacing-the-https-certificate)
> and [SFTP host-key verification](https://ecmwf.github.io/open-ecpds/getting-started/sftp-host-keys/).

The command publishes the portal, SFTP, Monitor and MQTT ports on all host
interfaces. Restrict their exposure as appropriate. FTPS control/passive data,
CLI, Hawtio and unauthenticated
metrics ports are bound to localhost; keep them off untrusted networks. CLI
connections are unencrypted: use an encrypted tunnel for remote access. See the
[CLI guide](https://ecmwf.github.io/open-ecpds/getting-started/ecpds-cli/#using-the-cli-against-the-standalone-container).

### Generate traffic and sample files

The acquisition demos are stopped by default. To populate the portal and see
transfer activity, sign in to the Monitor as `admin`, open **Transmission →
Destinations**, select `hourly_aq` and click **Start Destination** (▶). The
destination retrieves public air-quality files for the Data Portal. Outbound
Internet access is required. Stop the destination when you no longer want it
to acquire data.

### Try the protocols

Use the generated `test` password from `initial-accounts` when prompted. These
examples assume the container is running locally. The `-k` and
`--no-verify-ssl` options bypass certificate verification **only for a trusted
local evaluation**; use verified TLS for other connections.

**HTTPS and WebDAV** — list destinations or browse the portal at
[`https://localhost:7443`](https://localhost:7443):

```bash
curl -k -u test -H "Accept: application/json" \
  https://localhost:7443/ecpds/data/list/
curl -k -u test -X PROPFIND https://localhost:7443/webdav/
```

**SFTP** — [verify the SSH host key](https://ecmwf.github.io/open-ecpds/getting-started/sftp-host-keys/),
then connect and list the sample destination:

```bash
sftp -P 7022 test@localhost
```

At the SFTP prompt, enter `ls /hourly_aq` and `bye`. Files appear after the
destination has acquired data.

**FTPS** — list destinations and files using explicit TLS and passive mode:

```bash
curl --ssl-reqd -k -u test ftp://localhost:7021/
curl --ssl-reqd -k -u test ftp://localhost:7021/hourly_aq/
```

The server rejects plaintext login and requires encrypted data connections.
`ftp://` with `--ssl-reqd` selects explicit FTPS; `ftps://` selects implicit
FTPS, which is not enabled here. The localhost passive range is published by
the start command. For verified TLS, save the Mover's public certificate with
`openssl s_client -connect localhost:7443 -servername localhost </dev/null 2>/dev/null | openssl x509 -out mover.crt`
and replace `-k` with `--cacert mover.crt`;
see [FTPS networking](https://ecmwf.github.io/open-ecpds/getting-started/standalone/#ftpftps-with-container-port-mapping)
for certificate and remote/PASV configuration.

**S3** — with the [AWS CLI](https://docs.aws.amazon.com/cli/latest/userguide/getting-started-install.html),
configure a separate profile with access key `test` and the generated `test_s3`
secret, then list the portal:

```bash
aws configure --profile openecpds-demo
aws --profile openecpds-demo s3 ls s3:// \
  --endpoint-url https://localhost:7443/s3 --no-verify-ssl
```

AWS CLI stores the profile credentials locally; protect that file and remove
the profile when no longer needed.

### Try MQTT upload notifications

The `mqtt_demo` destination demonstrates notifications without an external
provider. **Leave it stopped** in the Monitor: uploads remain available in
HOLD and trigger notification publication.

In one terminal, subscribe with [mqttx CLI](https://mqttx.app/cli). Enter the
generated `test` password when prompted:

```bash
read -rs -p 'Test password: ' TEST_PASSWORD; echo
mqttx sub -h localhost -p 8883 -l mqtts \
  -u test -P "$TEST_PASSWORD" --insecure -t 'openecpds/demo/#'
```

Wait for the subscription to connect and leave it running. The password may
still be visible in the process arguments; use this only on a trusted host.
`--insecure` is for the self-signed certificate in this local evaluation.

In another terminal, create and upload a file:

```bash
printf 'Hello from the standalone MQTT demo!\n' > mqtt-demo.txt
sftp -P 7022 test@localhost
```

After entering the password and verifying the host key, run at the SFTP prompt:

```text
put mqtt-demo.txt /mqtt_demo/mqtt-demo.txt
bye
```

Allow roughly a minute for asynchronous publication. The subscriber receives a
JSON notification with download links. Check the file over HTTPS:

```bash
curl --fail -k -u test \
  https://localhost:7443/ecpds/data/file/mqtt_demo/mqtt-demo.txt
```

In the Monitor, **Operations → MQTT Activity** shows publication outcomes.
See the [full MQTT walkthrough](https://ecmwf.github.io/open-ecpds/getting-started/standalone/#try-mqtt-upload-notifications)
for troubleshooting and remote access.

### See inside your files: inspector and map viewer

OpenECPDS moves any kind of file. The Data Portal can also look **inside** many of
them before you download: an eye icon shows a file's structure, and files that carry
a position get a map icon. The inspector reads meteorological and scientific data
(GRIB, BUFR, NetCDF, Zarr...), tables (CSV, Parquet, SQLite...), JSON and XML,
geospatial files, images, archives and documents (PDF, Office). The demo files below
are only examples, you do not need to know these formats.

1. In the Monitor, start `demo_noaa_cpc` and `demo_columnar` (a few MB in total).
2. Open [`https://localhost:7443`](https://localhost:7443), log in as `test` and open
   the `demo_noaa_cpc` destination.
3. Click the eye beside `accum_001day.tif`, then the map icon.

![Map viewer showing a global precipitation raster](docs/img/standalone-map-viewer.png)

See the [full walkthrough and the list of supported formats](https://ecmwf.github.io/open-ecpds/getting-started/standalone/#open-data-demo-destinations).

### Try the AI client access with a personal token

The standalone Monitor includes the read-only [MCP service](https://ecmwf.github.io/open-ecpds/mcp/)
that lets an AI client read destinations (status, queues, transfers, hosts,
traffic, changes) and search the documentation of the running version. Sign in to the Monitor
([`https://localhost:8443`](https://localhost:8443)), open the user menu →
**Access tokens (AI & API)**, create a token, then:

```bash
read -rs -p 'MCP token: ' TOKEN; echo
curl -sk -H "Authorization: Bearer $TOKEN" \
  https://localhost:8443/api/operations/v1/destinations/hourly_aq
claude mcp add --transport http ecpds https://localhost:8443/mcp/ \
  --header "Authorization: Bearer $TOKEN"
```

The [walkthrough](https://ecmwf.github.io/open-ecpds/getting-started/standalone/#try-mcp)
shows how to call the tools directly with curl.

Explore more in the **[standalone guide](https://ecmwf.github.io/open-ecpds/getting-started/standalone/)**:
FDB, REST API and Aviso examples, logs, backup and recovery. To submit files from
the command line, see the [ECPDS CLI guide](https://ecmwf.github.io/open-ecpds/getting-started/ecpds-cli/#using-the-cli-against-the-standalone-container).

---

## 📖 Documentation

The guides and references describe the current OpenECPDS release.

Browse the [documentation guide](https://ecmwf.github.io/open-ecpds/documentation-guide/)
or jump to a common task:

| I want to… | Start here |
|---|---|
| Try OpenECPDS or understand how it works | [Standalone container](https://ecmwf.github.io/open-ecpds/getting-started/standalone/) · [Architecture overview](https://ecmwf.github.io/open-ecpds/architecture/overview/) |
| Install and configure a deployment | [Installation](https://ecmwf.github.io/open-ecpds/getting-started/installation/) · [Kubernetes](https://ecmwf.github.io/open-ecpds/deployment/kubernetes/) · [Service configuration](https://ecmwf.github.io/open-ecpds/configuration/master/) |
| Set up data exchange | [Acquisition](https://ecmwf.github.io/open-ecpds/use-cases/acquisition/) · [Dissemination](https://ecmwf.github.io/open-ecpds/use-cases/dissemination/) · [Data Portal](https://ecmwf.github.io/open-ecpds/use-cases/data-portal/) · [Transfer modules](https://ecmwf.github.io/open-ecpds/transfer-modules/) |
| Inspect files or use the optional operator assistant | [File Inspector](https://ecmwf.github.io/open-ecpds/monitor-ui/data-files/#file-inspector) · [Model and Chat Assistant](https://ecmwf.github.io/open-ecpds/assistant/) |
| Notify consumers or replicate a destination | [MQTT](https://ecmwf.github.io/open-ecpds/notifications/mqtt-overview/) · [Notification history and Aviso](https://ecmwf.github.io/open-ecpds/notifications/history/) · [Aviso replication](https://ecmwf.github.io/open-ecpds/notifications/aviso-acquisition/) |
| Operate or troubleshoot the service | [Operate with an AI client](https://ecmwf.github.io/open-ecpds/mcp/) · [Monitor UI](https://ecmwf.github.io/open-ecpds/monitor-ui/overview/) · [TLS certificates](https://ecmwf.github.io/open-ecpds/administration/certificates/) · [Monitoring](https://ecmwf.github.io/open-ecpds/monitoring/jmx-export/) · [Event logging](https://ecmwf.github.io/open-ecpds/event-logging/overview/) |
| Automate, integrate or contribute | [CLI](https://ecmwf.github.io/open-ecpds/getting-started/ecpds-cli/) · [REST API](https://ecmwf.github.io/open-ecpds/rest-api/) · [Java API](https://ecmwf.github.io/open-ecpds/api-reference/) · [Contributing](https://ecmwf.github.io/open-ecpds/contributing/) |

[Changelog](https://ecmwf.github.io/open-ecpds/changelog/) ·
[Glossary](https://ecmwf.github.io/open-ecpds/glossary/) ·
[Support](https://ecmwf.github.io/open-ecpds/support/)

---

## 🛠 Build from source

From the repository root, with Docker available:

```bash
make dev
```

Inside the development container:

```bash
make build
cd run/bin/ecpds && make up
```

The Monitor is available at `https://localhost:3443` and the Data Portal at
`https://localhost:4443`. To build the standalone image instead, run `make build-sa`
inside the development container. Use `make help` to list available targets.

See the [installation guide](https://ecmwf.github.io/open-ecpds/getting-started/installation/)
for the complete development workflow, including `make dev-pull` and its
requirements. For optional local services, see
[OpenBao setup](https://ecmwf.github.io/open-ecpds/deployment/kubernetes/#openbao-credential-vault)
and [OpenTelemetry testing](https://ecmwf.github.io/open-ecpds/getting-started/ide-setup/#local-opentelemetry-and-journal-testing).
For FDB testing from an IDE, use `make start-fdb`, `make logs-fdb` and
`make stop-fdb`; see the [IDE setup guide](https://ecmwf.github.io/open-ecpds/getting-started/ide-setup/#local-fdb-testing).

---

## 📜 License

Copyright 2022–2026 ECMWF. Licensed under the [Apache License 2.0](LICENSE.txt).

---

## Try ECMWF Open Data with FDB

This example shows how OpenECPDS's
[transfer modules](https://ecmwf.github.io/open-ecpds/transfer-modules/)
connect to a specialized backend. FDB is one integration, not a requirement for
general file transfer: OpenECPDS can move files in any format and from any domain.
GRIB2 itself also represents [hydrological, land-surface, oceanographic and other
scientific products](https://www.nco.ncep.noaa.gov/pmb/docs/grib2/grib2_doc/grib2_table0-0.shtml),
although the [FDB module](https://ecmwf.github.io/open-ecpds/transfer-modules/fdb/)
supports a defined subset of GRIB metadata and products.

The standalone container starts a local **FDB** catalogue and store. Three
stopped destinations demonstrate archiving and retrieving GRIB2 fields:

| Destination | What it does |
|---|---|
| `ecmwf_indexed_to_fdb` | Downloads the six-hour temperature field using the ECMWF Open Data index and HTTP byte ranges, then archives it in FDB. |
| `ecmwf_whole_to_fdb` | Downloads the complete zero-hour GRIB2 product and archives its fields in FDB. |
| `fdb_to_portal` | Retrieves the corresponding temperature fields from FDB as GRIB2 files for the Data Portal. |

1. In **Transmission → Destinations**, open and start either or both FDB feed
   destinations. The whole-product download is typically about 100 MB.
2. Open and start `fdb_to_portal`. Each field appears after its feed has
   archived it; missing fields are checked again on later scans.
3. Sign in to the Data Portal as `test` and open `fdb_to_portal` to download
   the GRIB2 files. You can also list them from a terminal:

   ```bash
   curl -k -u test -H "Accept: application/json" \
     https://localhost:7443/ecpds/data/list/fdb_to_portal
   ```

The demos use yesterday's 00z UTC forecast cycle and scan every ten minutes.
No provider data is downloaded while the feed destinations are stopped.
The [standalone FDB walkthrough](https://ecmwf.github.io/open-ecpds/getting-started/standalone/#ecmwf-open-data-and-local-fdb)
explains file names, storage and retention. Forecast data is provided by ECMWF
under [CC BY 4.0 and the ECMWF Open Data terms](https://apps.ecmwf.int/datasets/licences/general/);
retain ECMWF attribution when sharing it.
