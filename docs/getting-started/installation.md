# Installation

This page covers downloading the OpenECPDS distribution, creating the development
container, and building & configuring the application. Make sure you have met the
[System Requirements](requirements.md) first.

## Download the distribution

To download the latest distribution, run:

```bash
curl -L -o master.zip https://github.com/ecmwf/open-ecpds/archive/refs/heads/master.zip && unzip master.zip
cd open-ecpds-master
```

Run every command of this page from this directory, which is the repository root.

The `Makefile` in this directory is used to create the
development container that installs all the necessary tools for building the
application. The Java classes are compiled, packaged into RPM files, and used to build
Docker images for each OpenECPDS component.

## Create and log into the development container

The development container includes all tools for compiling source code, building RPM
files, creating container images, and deploying the application.

```bash
make dev
```

If successful, you should be logged into the development container.

If a container already exists, `make dev` offers to reuse it (starting it if
stopped), replace it with a locally-built image, or cancel. Reusing skips the build.
Replacement builds successfully before removing the existing container; bind-mounted
host files are preserved, but files stored only inside that container are lost.

By default, the container targets your host's native architecture. To build/run a
second, side-by-side dev container for another architecture (e.g. for multi-arch
image testing), pass `ARCH`:

```bash
make dev ARCH=arm64   # or ARCH=amd64
```

Each `ARCH` gets its own image (`open-ecpds/dev:<arch>`) and container
(`open-ecpds-dev-<arch>`), so both can coexist and run at the same time.
The docs-preview port is also kept separate automatically: the native-arch
container publishes it on the usual `8000`, while any other `ARCH` is offset to
`8001` (override with `HOST_DOCS_PORT=...` if you need a different port).
Cross-arch builds/runs require QEMU/binfmt emulation (or Docker Desktop's built-in
support) when `ARCH` differs from the host's native architecture.

### Download the dev image instead of building it

When a dev image has been published, you can pull it from GHCR and use it without
running the image build. From the repository root on your host:

```bash
make dev-pull
```

This host-only target detects your native architecture, pulls and tags the image
locally, starts the container, and opens a shell. Docker or Podman is selected
automatically. Override the architecture with `make dev-pull ARCH=amd64` or
`make dev-pull ARCH=arm64` if needed.

If the container already exists, you are prompted to reuse it (starting it if
stopped), delete it and download a fresh image, or cancel. Replacement discards
files stored only inside the container, but preserves bind-mounted host directories.
The new image is downloaded successfully before the existing container is removed.
Do not use `make dev` for this workflow: it builds the image before starting it.

The source distribution is still required: it is mounted into the container.
AWS credentials are mounted from the host's `~/.aws`, not supplied by the image.
If `~/.aws/credentials` is missing, `make .run` initializes it with the repository's
local test credentials without overwriting an existing file.

`make rm-dev`, run on the host, removes a running or stopped dev container and its
local image. `make clean`, run in the development
container, leaves the dev image untouched. It removes the local OpenECPDS service images for the selected `ARCH`
(images in use by a container are skipped), the built JARs and RPMs and the
generated documentation site. It permanently deletes application runtime data
and the selected development Compose project's named volumes, including FDB archives and **OpenBao vault
contents and secrets**. Stop IDE JVMs first and back up anything you need.
Configuration, TLS identities, saved development credentials and unrelated
volumes are preserved; external volumes cause cleanup to abort. OpenBao must
be initialized, unsealed and bootstrapped again after its vault is deleted.

`make start-backend` builds or starts all local backend dependencies: the
database, OpenTelemetry Collector, OpenBao, Hawtio and FDB. Individual
`start-db`, `start-otel`, `start-openbao`, `start-hawtio` and `start-fdb` targets
remain available. `make stop-backend` stops all five while preserving persistent
data; it does not stop application JVMs running in your IDE.

From `run/bin/ecpds`, `make up` starts every Compose service, including OpenBao,
OpenTelemetry and FDB, using available service images. It prepares credentials
and OpenBao TLS material without replacing existing identities. `make up svc=fdb`
and other explicit selections remain scoped. Status, logs, configuration and
shutdown commands include all service profiles. Runtime `make clean` performs
the same permanent service-data reset as root `make clean`, without deleting
images or build outputs.

Public GHCR images can be pulled without authentication. For a private package,
log in on the host with `docker login ghcr.io` using a token with `read:packages`
and access to the package. Registry credentials are not included in the image.
If the requested architecture tag has not been published yet, use `make dev`
to build locally instead.

## Build and configure OpenECPDS

Once inside the development container, compile the Java classes, package the RPM files,
and build the OpenECPDS Docker images:

```bash
make build
```

This build skips Maven test execution. Run `mvn test` separately when the
services required by the tests are available.

Local images are tagged `open-ecpds/<service>:<version>-<build>`; the shared Java
base is `open-ecpds/java:graalvm`. Standalone, CLI and Hawtio images use the same
namespace. Registry images are published under `ghcr.io/ecmwf/open-ecpds/*`.

Component images contain no default database root password, keystore password or
control-channel shared secret. Supply credentials at runtime through protected
configuration files, environment files or Kubernetes Secrets, never image build
arguments. Monitor and Mover containers refuse to start without `KEYSTORE_PASSWORD`.
`CLI_SHARED_SECRET` (read by the Master, Monitor and Mover) and `RCC_SHARED_SECRET`
(read by the Mover) are empty by default; while one is empty, the matching
authentication (CLI challenge, REST control channel) is switched off, and the Mover
logs a warning. Set both in production, each to the same value on every component
that uses it. Jolokia (a JMX-over-HTTP agent),
when enabled with `JOLOKIA_PORT`, requires both `JOLOKIA_USER` and `JOLOKIA_PASSWORD`.
The database accepts the MariaDB image's runtime root-password settings, including
`MYSQL_ROOT_PASSWORD_FILE`.
The database component also requires its application's current password through
`ECPDS_DATABASE_PASSWORD` or `ECPDS_DATABASE_PASSWORD_FILE`; local Compose supplies
the private development password mount instead. Startup refuses a missing or
empty application password before database initialization.

Development container creation (`make dev`, `make dev-pull` and VS Code Dev
Containers) and the local Compose workflow prepare private credentials
automatically through `scripts/dev-secrets.py`, also available as
`make dev-secrets`. Container creation runs the helper inside the container,
after mounting the checkout, without interactive prompts or regeneration.
If existing credentials need to be imported, complete `make dev-secrets`
interactively before launching IDE services; automatic setup fails rather than
replacing passwords or TLS material.
The helper saves credentials under
`run/etc/ecpds/development-secrets/`, which is excluded from Git, using a private
directory and owner-readable files. On first setup it creates credentials.
When credentials already exist, an interactive `make dev-secrets` offers
**Keep current credentials** (the default), **Regenerate all managed credentials**
or **Cancel**. Noninteractive runs and automatic Compose preparation preserve
saved credentials without prompting; they never select regeneration implicitly.
Do not publish that directory or the resolved output of `make config`, which
contains runtime credentials.

The helper also creates an AES-256 database encryption keystore under
`run/etc/ecpds/development-secrets/database-encryption/`. The development Master
uses it when no database encryption keystore is explicitly configured, and it is
preserved even when other credentials are regenerated.
Back up the development-secrets directory securely, including its fingerprint:
losing or replacing the key makes encrypted values unreadable.

For a new development database, the helper also generates independent passwords
for the Monitor accounts `admin`, `monitor` and `operator`, and the Data Portal
account `test`. Read them locally from the private
`run/etc/ecpds/development-secrets/initial-accounts` file. Only password hashes
are passed to database initialization. Existing databases are never updated:
the helper prints a warning, and saved initial passwords may no longer match
passwords subsequently changed through the application.

The development container includes the password-hashing dependency. On an existing
development container or a host running the helper directly, install it first:

```bash
python3 -m pip install -r .devcontainer/requirements-dev-secrets.txt
```

The helper checks the hashing dependency before asking for regeneration or
runtime-reset confirmation. Keeping existing credentials does not require it.

### Regenerate all development credentials

Stopping or restarting the database does not rotate credentials. To deliberately
replace all managed development credentials,
stop the database, all application containers and all OpenECPDS services running
in Eclipse, and back up any data you need. In the development container, run:

```bash
make dev-secrets
```

Select **Regenerate all managed credentials** and type `REGENERATE` to acknowledge
that all OpenECPDS services in Eclipse and the application/database containers
are stopped. The helper checks running Docker/Podman containers and the local
database port. It refuses regeneration if a managed container is running or
the container engine cannot be checked. When run directly on the host, it also
checks recorded PIDs and application JVMs using the JDK's `jps`.

The development container cannot verify Eclipse processes or the database port
on the host. Stop all Eclipse services yourself before confirming; the command
never stops services for you. The checks do not cover services on other hosts.

If local runtime data remains, a separate warning lists the directories and
requires typing `RESET`. **This permanently deletes the local database, including
configuration and file/transfer records, Master/Mover stored data, logs and
temporary files. Runtime data is not backed up by this command.** Anything other
than `RESET` cancels without deleting data or changing credentials.
Images, build outputs, local configuration files, registration/encryption
credentials and `.gitignore` placeholders are preserved. Cleanup is restricted
to the listed checkout-local runtime directories and refuses symlinked roots or
ancestors. Contained symbolic links are removed without following their targets.
Custom storage outside those directories is not cleaned automatically.
Default setup, container creation and noninteractive runs never select this reset.
Explicit command-line regeneration still requires an already empty database.

Regeneration replaces the managed runtime secrets, application database password
and initial account passwords. Previous credential files and incompatible
Monitor/Mover TLS keystores, including pending keys, are retained in a private
backup under `run/etc/ecpds/development-secrets/keystore-backups/` before cleanup.
New self-signed certificates are generated when services next start. Unset stale
credential overrides in your shell or IDE, then run `make start-db` to initialize
the new database before relaunching the application services. Database encryption
keys and service registration credentials are not regenerated by this command.
If cleanup or subsequent credential writing fails, runtime deletion cannot be
undone; keep services stopped and resolve the reported error before restarting.

Changing an existing user's password does not require rebuilding the database.
Use the application's account-management workflow instead; the regeneration
choice is only for deliberately resetting a disposable development setup.

### Preserve existing development credentials and TLS material

For an existing development database, provide its current root password through
`MYSQL_ROOT_PASSWORD` before the first setup. For existing Monitor/Mover TLS keystores,
interactive `make dev-secrets` offers to keep them and securely enter their current
password, back them up for recreation, or cancel. Keeping them validates the password
with the JDK's `keytool` before saving credentials. Noninteractive setup requires the
current `KEYSTORE_PASSWORD` instead of prompting. If their keystore passwords differ, use
separate runtime overrides for the affected services rather than a shared local
development configuration.

Stop the affected IDE/container services before choosing recreation. Confirming
`RECREATE` acknowledges they are stopped; the helper does not stop services for you
and refuses recreation when a recorded service PID is still alive. Original TLS
keystores and any pending TLS keys are moved into a private directory under
`run/etc/ecpds/development-secrets/keystore-backups/`. Replacement self-signed
certificates are generated on the next service start, changing the TLS identity
and potentially requiring clients to trust the new certificates. Database data,
other encryption keys and previously saved development credentials are preserved.

For explicitly acknowledged, noninteractive recreation, run:

```bash
python3 scripts/dev-secrets.py --recreate-keystores --services-stopped
```

Imported development credentials must use letters, digits or `._~!@%+/=-` so they
can be shared safely between Compose and JVM argument files. Other credential
formats require a deployment-specific runtime configuration.

Image builds reject RPMs containing SSH keys or private-key/keystore file paths.
Mount deployment-specific key material at runtime, or let the configured services
generate their own local keys.

!!! warning "Exposed credentials"
    Use unique, privately generated credentials and SSH host keys. If any are
    exposed, rotate them, update authorized clients and revoke the exposed
    credentials. Remove exposed private material from images and registry storage
    according to your security policy.

Once the build process is complete, navigate to the directory where another `Makefile`
is available:

```bash
cd run/bin/ecpds
```

The services are started using **Docker Compose**. The `docker-compose.yml` file
contains all the necessary configurations to launch and manage the different components
of OpenECPDS. You can find this file in the appropriate directory for your OS:

- `run/bin/ecpds/Darwin-ecpds/docker-compose.yml` — macOS
- `run/bin/ecpds/Linux-ecpds/docker-compose.yml` — Linux and Windows

Both files use container and service names such as `master`, `mover` and `monitor`;
use them in commands such as `make up svc=master`. The macOS network is
`ecpds-backbone`.
Internal hostnames use names such as `ecpds-master`; data and configuration are
bind-mounted from the project's `run/` directory.
To use registry images, override `ECPDS_REPOSITORY`, for example:

```bash
make up ECPDS_REPOSITORY=ghcr.io/ecmwf/open-ecpds
```

!!! warning
    Do not run multiple database containers against the same data directory.
    Applications sharing a host must use distinct host ports; Linux services use
    host networking. Avoid volume deletion or pruning commands when preserving data.

To verify the configuration and understand how Docker Compose interprets the settings
before running the services:

```bash
make config
```

For advanced configurations, you can fine-tune the options by modifying the default
values in the Compose file. Each parameter is documented within the file itself to
provide a better understanding of its function and how it impacts the system's
behaviour. By reviewing the Compose file, you can tailor the setup to your environment's
specific requirements.

For application-level settings, see the dedicated `ecmwf.properties` references
for the [Master](../configuration/master.md),
[Monitor](../configuration/monitor.md) and [Data Mover](../configuration/mover.md).
They distinguish shipped assignments from the implementation defaults used when
an option is omitted.

## Optional local OpenTelemetry Collector

The development Compose files also provide an `otel` service for testing
operational events, traces and metrics. From the repository root, on the host
or inside the development container with access to Docker/Podman:

```bash
make start-otel
make logs-otel
make stop-otel
```

No OpenECPDS image build is needed. The Collector accepts OTLP HTTP/protobuf
on the Docker host at `http://127.0.0.1:4318` and prints decoded telemetry to
container logs. It is started by `make start-otel`, `make start-backend` or
default `make up` in `run/bin/ecpds`, but not by `make start-db`.

This is a diagnostic sink, not durable storage: acknowledgements allow the
Master to remove delivered journal rows, and removing the container discards
its logs. Never connect a production journal to it.
See [Local OpenTelemetry and journal testing](ide-setup.md#local-opentelemetry-and-journal-testing)
for application settings, IDE startup and container endpoint selection.

## Next steps

Continue to [First Run](first-run.md) to start the services and access the interfaces.
For working inside an IDE, see [IDE Setup](ide-setup.md).
