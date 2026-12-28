# IDE Setup for OpenECPDS Development

OpenECPDS includes configuration files for both **Visual Studio Code** and **Eclipse**,
so you can choose the development environment you are most comfortable with. Select
your preferred IDE below to find its ready-to-use settings.

## Prerequisite: start the database

Before following the guidelines to start OpenECPDS in your IDE, ensure that an
instance of the OpenECPDS database is running (the Docker network is created with it
on macOS). This can be done either outside or inside the development container if it
already exists. To set it up, run:

```bash
make start-db
```

This command builds and starts only the database service (on macOS, Docker Compose
also creates the `ecpds-backbone` Docker network), while the Master, Monitor, and Mover
services can be launched directly from the IDE.

Creating a development container with `make dev`, `make dev-pull` or VS Code
automatically prepares credentials in the mounted checkout. This step preserves
saved credentials without prompting and never selects regeneration. It runs
before the Make workflow opens its shell, or as VS Code's post-create command.
If existing database data or keystores require importing their current passwords,
setup fails with instructions rather than replacing them automatically; complete
`make dev-secrets` inside the container before launching IDE services.
For an existing container or development without a container, run `make dev-secrets`
before the first IDE launch; `make start-db` also prepares these credentials.
The Eclipse and VS Code configurations read private, generated
argument files from `run/etc/ecpds/development-secrets/`. These supply the local
keystore password, CLI/RCC secrets, development API key and authenticated Jolokia
connections. No fixed service-login password is needed: the services retain their
normal generated registration credentials. Run IDE launches with the checkout
root as the working directory so the shared paths resolve on both host and
container.

The development Master also uses the private database encryption keystore in
`run/etc/ecpds/development-secrets/database-encryption/`. The helper creates it
once and preserves it when other credentials are regenerated; keep a secure backup.
An explicitly configured database encryption keystore takes precedence.

The same preparation creates a shared development-only internal RMI identity and
trust store in `run/etc/ecpds/development-secrets/internal-rmi/`. Eclipse and
VS Code resolve their absolute paths from the current workspace for authenticated
TLS without hostname matching.
It is preserved on subsequent setup runs. Keep it private and do not use it in
production; production services require administrator-provided identity and trust
material as described in the [Data Portal guide](../use-cases/data-portal.md#direct-upload-data-path).

The helper also creates distinct development-only signing and delivery identities
in `run/etc/ecpds/development-secrets/password-rotation/` for credential rotation.
It requires OpenSSL and preserves these identities on subsequent runs, including
credential regeneration. Keep a secure backup; missing or changed identities must
be restored rather than silently replaced.

For a newly initialized development database, the helper also prepares random
passwords for the Monitor accounts `admin`, `monitor` and `operator`, and the
Data Portal account `test`. They are saved in
`run/etc/ecpds/development-secrets/initial-accounts`, not printed to the terminal.
Existing databases retain their account passwords and produce a warning.
When credentials already exist, `make dev-secrets` offers to keep them (the
default), regenerate them, or cancel. Regeneration requires stopped services and
explicit confirmation. If runtime data remains, it offers a separately confirmed
`RESET` that permanently deletes the database, Master/Mover data, logs and
temporary files, but keeps images and builds. Back up any data you need first; see
[Installation](installation.md#regenerate-all-development-credentials) before
selecting it. The helper does not stop services for you, and automatic setup never
selects regeneration or runtime reset.

The shared Mover IDE argument file sets `ecaccess.hostName=ecpds-mover`,
matching its `[Login] hostName` in `run/etc/ecpds/mover/ecmwf.properties`.
If you change the Mover's login `hostName` or `root`, also set
`ecaccess.hostName` to that identity; the Master uses it to check registration.

Generated secrets persist across launches and are excluded from Git. For existing
database data or keystores, follow the current-password import instructions in
[Installation](installation.md#build-and-configure-openecpds). IDE Jolokia and
Prometheus agents bind to loopback; use an authenticated tunnel or an explicit
deployment configuration for remote access.

On first initialization, `make start-db` creates a private development password
file at `run/etc/ecpds/master/development-database-password`. Both the database
and the shared Eclipse/VS Code Master launch configuration use it; no IDE
environment setup is needed. Keep this file with the database data. If it is
missing for an existing database, supply the current `master` password at the
prompt or set `ECPDS_DATABASE_PASSWORD` before starting the database. A nonempty
`ECPDS_DATABASE_PASSWORD` also overrides the file for the Master process; set it
in the IDE's launch environment if an override is needed there.

To reset a disposable development database, stop all IDE-launched Masters first,
then run `make start-db` and confirm reinitialization. The target stops the
database container before deleting its data, and also detects incomplete
initialization. Merely restarting a container does not rerun the
initialization SQL. Resetting deletes all development database data.

## Visual Studio Code

When working with OpenECPDS in Visual Studio Code, the **Dev Containers extension** is
required and will automatically detect the presence of a `.devcontainer` directory
within the project folder. This directory contains key configuration files, such as
`.devcontainer/devcontainer.json` and a `.devcontainer/Dockerfile`, which collectively
define the development environment for OpenECPDS.

Before opening the project, make sure to edit `.devcontainer/devcontainer.json` to
update the `DOCKER_HOST_OS` environment parameter according to your Docker host
operating system (the default is set to `Darwin` for macOS).

Once you open the OpenECPDS folder, VS Code will prompt you to reopen the project within
a container: **Reopen in Container**. If this option is selected, VS Code uses the
`.devcontainer/Dockerfile` to build the container image, adding necessary tools and
dependencies specified for OpenECPDS. The `.devcontainer/devcontainer.json` file
configures additional settings, such as environment variables and workspace mounting,
ensuring the container is fully tailored to the project. This setup provides a consistent
and fully-equipped development environment from the start.

!!! warning
    The VS Code development container joins the `ecpds-backbone` Docker network
    (`--network=ecpds-backbone` in `.devcontainer/devcontainer.json`). If that
    network does not exist, creating the container fails. On macOS, running
    `make start-db` in the project's home directory creates it.

For more information on working with development containers in Visual Studio Code, please
visit the [Visual Studio Code website](https://code.visualstudio.com/docs/devcontainers/containers).

### Run and Debug configurations

To access the Debug and Run configurations:

- Open the **Command Palette** by pressing ++ctrl+shift+p++ (Windows/Linux) or
  ++cmd+shift+p++ (Mac).
- Type **Run and Debug** in the **Command Palette** to find the **Run and Debug** view.
- Select **Run and Debug** in the sidebar or access it through the **Debug icon** in the
  Activity Bar on the left side of VS Code.

This view displays the available **Run and Debug** configurations:

- **OpenECPDS Master Server**
- **OpenECPDS Mover Server**
- **OpenECPDS Monitor Server**
- **OpenECPDS Stack** — to start them all at once.

To build the OpenECPDS Docker images, open a terminal in the development container by
selecting **Terminal → New Terminal** from the top menu, and follow the instructions in
[Installation](installation.md).

## Eclipse

To open the OpenECPDS project in Eclipse:

- Go to **File → Import...**
- In the import dialog, select **Existing Maven Projects** under the **Maven** category
  and click **Next**.
- Browse to the location of your OpenECPDS project folder on your system and select it.
  Eclipse will automatically detect the project files.
- Once the project is detected, click **Finish** to complete the import.

The **OpenECPDS Monitor Server** launch selects `open-ecpds`, like the Master and
Mover launches. Its automatically activated `eclipse-m2e` profile includes the
Spring Monitor sources from `ecpds-monitor/src/main/java`, the JSP resources and
the Spring/Jakarta dependencies. A separately imported Monitor project is not
required for this launch. If the Monitor classes or resources are missing, run
**Maven → Update Project...** on `open-ecpds` and **Project → Clean...** to rebuild
the Monitor classes and copy its resources.
The Monitor launch passes `-Dmcp.enabled=true` and
`-Dmcp.publicUrl=https://localhost:3443`, and the Master launch passes
`-Dmonitor.publicUrl=https://localhost:3443`, so the [MCP service](../mcp.md) is
always on in Eclipse and **Access tokens (AI & API)** appears in the user menu. The
`eclipse-m2e` profile adds the `ecpds-mcp` module. If you browse the Monitor under
another address, change the value in both launches.
Keep `src/main/resources` on the root project's Java build path: it supplies the
Monitor message bundle and transfer-option definitions. A missing message bundle
can break the authenticated landing page even when login itself succeeds.
The Monitor launch includes the project's classes and Maven dependencies. If the
launch fails because Spring classes are missing, use **Restore Default Entries**
on its **Classpath** tab; do not configure an empty custom classpath.
The Eclipse Monitor launch sets `ecpds.monitor.webResources` to
`ecpds-monitor/src/main/webapp` in the checkout so JSPs are read directly from
source, without relying on Eclipse resource copying. Packaged deployments leave
this property unset and use the web resources embedded in the Monitor JAR.
The development Monitor argfile also points inspector assets to the shared Mover
source directory; packaged deployments use the assets embedded in the Monitor JAR.
It also sets `ecaccess.hostName=ecpds-monitor` so the generated registration
credential matches the local Monitor service identity. If you override
`[Login] hostName` or `root`, keep the registered identity consistent with
`ecaccess.hostName`; otherwise the Master rejects registration.
For local IDE use, `run/etc/ecpds/monitor/ecmwf.properties` sets
`[MonitorPlugin] listenAddress=127.0.0.1`; keep that value. The registration identity is not a local
bind address; Docker service names such as `ecpds-monitor` need not resolve on
the IDE host. The Monitor then listens on `https://localhost:3443` with the
default IDE port.

After dependency changes, select the root project (and `ecpds-core` or
`ecpds-monitor` if imported separately), then choose
**Maven → Update Project...** (++alt+f5++). The root project's automatically
activated `eclipse-m2e` profile supplies its IDE dependencies; `ecpds-core` uses
its own dependency list. If unresolved imports remain after the update, use
**Project → Clean...**. Do not add individual JARs manually to the build path.

When adding a Java dependency, update both `ecpds-core/pom.xml` and the
`eclipse-m2e` dependency list in the root `pom.xml`. The root Eclipse project
compiles the shared sources too, so updating only the core module can leave
unresolved imports there even when command-line Maven compilation succeeds.

To build the application from the source:

- Select the `pom.xml` file in the **Project Explorer** view.
- In the contextual menu, choose **Run As → OpenECPDS Clean Compile**.

For NetCDF-4/HDF5 inspection in the IDE Mover, also run
`mvn -pl ecpds-netcdf-inspector -am package` from the checkout. The Mover
launch uses the isolated worker in `ecpds-netcdf-inspector/target/runtime`;
rebuild that module after cleaning its output.

The application can be started within Eclipse using the preconfigured Debug and Run
options available: **OpenECPDS Master Server**, **OpenECPDS Mover Server**, and
**OpenECPDS Monitor Server**. These configurations are accessible under
**Run → Run Configurations...** and **Run → Debug Configurations...**

After completing these steps, the OpenECPDS project should be ready to work with in
Eclipse, with access to any required dependencies and configurations.

Eclipse does not natively support development containers, and this is not required for
running and debugging OpenECPDS within Eclipse. To build the OpenECPDS Docker
images, the development container can be manually created as outlined in
[Installation](installation.md).

### Local FDB testing

Run a local FDB catalogue and store independently of the database and Java
services:

```sh
make start-fdb
make logs-fdb      # Ctrl-C stops following logs only.
make stop-fdb      # Archived data remains available on the next start.
```

`start-fdb` builds the pinned native FDB image and waits for protocol readiness.
`make start-backend` starts all local backend dependencies: the database,
OpenTelemetry Collector, OpenBao, Hawtio and FDB. Use individual `start-*`
targets when only selected dependencies are needed. `make stop-backend` stops
all five without deleting their persistent data.
Catalogue and store data persist in the Compose `fdb-data` volume; stopping
FDB does not remove that volume or expire archived fields. **`make clean`
permanently deletes application runtime data and this project's named volumes,
including FDB archives and OpenBao vault contents and secrets.** Stop IDE JVMs
first and back up anything you need. Configuration, TLS identities, saved
development credentials and unrelated volumes are preserved; external volumes
cause cleanup to abort. OpenBao needs initialization, unsealing and bootstrap
again after this reset.

In `run/bin/ecpds`, default `make up` starts all services, including OpenBao,
OpenTelemetry and FDB, from available images and prepares OpenBao TLS material.
Use `svc=...` to start only selected services. Runtime `make clean` resets all
service data without removing images or build outputs; shutdown completes
before deletion, including with parallel Make.

For a Mover running in Eclipse on the Docker host, configure an FDB Host with
location `127.0.0.1` and these properties:

```properties
fdb.port = "19100"
fdb.connections = "1"
fdb.timeout = "PT2M"
fdb.maxStagingSize = "134217728"
```

Both connection modes are supported. The catalogue uses port 19100 and the
store uses 19101; dual connections use the bounded range 19110-19173.
All published ports bind to host loopback. This unauthenticated
service is for local development, not public network access.

Use the [FDB transfer-module guide](../transfer-modules/fdb.md) for GRIB
dissemination and acquisition selections.

### Local OpenTelemetry and journal testing

An optional test Collector accepts OTLP HTTP/protobuf on
`http://127.0.0.1:4318` and prints every decoded log record, trace and metric to
its container logs. It requires Docker/Compose or Podman/Compose, but no local
Collector installation or image build:

```sh
make start-otel
make logs-otel      # Follow captured telemetry; Ctrl-C stops following only.
make stop-otel      # Stop/remove the container and discard its captured logs.
```

The pinned Collector image and service are defined in the development Compose
files; its configuration is `run/etc/ecpds/otel/config.yaml`. It is started by
`start-otel`, `start-backend` or default `make up` in `run/bin/ecpds`, not by
`start-db`. Direct Compose commands still require the `otel` profile or explicit
service selection.
The published port is bound to the Docker host's loopback interface. A process
inside another container cannot use its own `127.0.0.1` to reach it; on the
macOS development `ecpds-backbone` network, use `http://otel:4318` instead.

For Eclipse, start the Collector manually in a terminal, then use the ordinary
**OpenECPDS Master Server** Run/Debug configuration. This also avoids requiring
Docker on Eclipse's own `PATH`. The launch uses
`run/etc/ecpds/master/argfile`, which supplies the local endpoint:

```text
-Dotel.exporter.otlp.endpoint=http://127.0.0.1:4318
-Dotel.exporter.otlp.protocol=http/protobuf
```

All three signals inherit these settings and append their HTTP paths
(`/v1/logs`, `/v1/traces`, `/v1/metrics`). Remove or override any signal-specific
OTLP endpoint, protocol or authentication settings in your environment if they
would otherwise redirect telemetry or send unwanted credentials to the test
Collector.

The development overrides in `run/etc/ecpds/master/ecmwf.properties` enable
`openTelemetryEnabled=yes` and `journalEnabled=yes` in `[OperationalEvents]`.
Traces and metrics are separately controlled by the Master settings.

Start the development database first using the supplied installation schema.
Start only one Master for the development
configuration; start the Monitor separately to inspect
**Operations → OpenTelemetry Journal**.

Stopping the IDE session does not stop the Collector. Use `make stop-otel`
when finished; Ctrl-C in the log terminal only stops following its logs.

!!! warning
    This is a non-production diagnostic sink, not durable telemetry storage.
    It acknowledges records after printing them, allowing the Master to delete
    journal rows. Captured output contains operational data. Do not point a
    production Master or a production journal database at this test sink.

To exercise recovery, stop the Collector with `make stop-otel`, generate
normal operational events, and watch the journal's pending count grow.
Run `make start-otel` again and confirm that queued events appear in
`make logs-otel` and the queue drains. Collection and delivery can also be
paused independently in the Monitor. See
[Durable database journal](../event-logging/overview.md#durable-database-journal)
for event-generation gates and delivery limits.
