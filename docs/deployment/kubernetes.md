# Deploying OpenECPDS on Kubernetes

The checked-in manifests under `deploy/kubernetes` are the source of truth.
Use `kubectl` with Kustomize, GNU Make and Python 3 with PyYAML. Use a
`kubectl` version within the supported skew of your cluster. The manifests
use stable StatefulSet PVC retention policies (Kubernetes 1.32 or newer).
Build or publish the [OpenECPDS images](../getting-started/installation.md)
before deploying.

## Container images

The manifests use these images. `TAG` is the release tag (for example
`8.6.0-21122026`, the `revision` and `build.number` values of `pom.xml` joined
by a dash) and `ECPDS_REPOSITORY` is the registry path, for example
`ghcr.io/ecmwf/open-ecpds`. Without `ECPDS_REPOSITORY`, images are named
`open-ecpds/<role>`.

| Image | Used by | How to create it |
|---|---|---|
| `<ECPDS_REPOSITORY>/database:<TAG>` | MariaDB StatefulSet `ecpds-database` | `make build`, then `make push` |
| `<ECPDS_REPOSITORY>/master:<TAG>` | StatefulSet `ecpds-master` | `make build`, then `make push` |
| `<ECPDS_REPOSITORY>/monitor:<TAG>` | StatefulSet `ecpds-monitor` | `make build`, then `make push` |
| `<ECPDS_REPOSITORY>/mover:<TAG>` | StatefulSet `ecpds-mover` | `make build`, then `make push` |
| `<ECPDS_REPOSITORY>/hawtio:<TAG>` | Deployment `hawtio` (JMX web console) | `make -C docker build-hawtio` in the development container, then tag and push it yourself. `make push` does not publish it. |
| `open-ecpds/openbao:2.7.2` (override with `OPENBAO_IMAGE`) | StatefulSet `openbao` (credential vault) | `make -C docker build-openbao`, then push it yourself |

See [Releasing to a Container Registry](release.md) for the `make push`
commands and registry login.

## Select and render a profile

```bash
cd deploy/kubernetes
make check PROFILE=cluster
make render PROFILE=cluster TAG=<release-tag> ECPDS_REPOSITORY=<registry-path> > /path/to/review.yaml
```

Run `make help` to list all operations. The `TAG`, `ECPDS_REPOSITORY`,
`OPENBAO_IMAGE`, `STORAGE_CLASS` and `LOCAL_NODE` settings must be given on
every command that renders the profile (`check`, `diff`, `validate`, `apply`,
`status` ...), so that all commands see the same resources.

`check` and `render` work offline (they need only `kubectl kustomize`, not a
cluster connection) and do not need `CONTEXT` or `NAMESPACE`.

| Profile | Storage and service exposure |
|---|---|
| `cluster` (default) | Fresh installation with dynamically provisioned claims. Services are internal by default. |
| `local` | Single-node development using retained static local volumes. Only Monitor HTTPS has a NodePort by default. |
| `existing` | Reuses bound claims and exposes the four core services through NodePorts. Review or explicitly pin existing NodePort assignments. |

These profiles include Hawtio and OpenBao. Append `-agent` to
add the OpenBao Agent sidecar, or maintain a site overlay under `overlays/`
to select different add-ons and settings. If omitting Hawtio or OpenBao,
omit any matching storage declaration too. OpenECPDS service images default to
the release tag from `pom.xml`; set `TAG` and `ECPDS_REPOSITORY` to select
your published images. OpenBao uses a separate `OPENBAO_IMAGE` override.

## Prepare storage and configuration

Every cluster operation requires an explicit `CONTEXT` and `NAMESPACE`.
The namespace must already exist. Create it with
`kubectl --context="$CONTEXT" create namespace "$NAMESPACE"` if needed. The examples below assume
you have set `CONTEXT` and `NAMESPACE` in your shell:

```bash
export CONTEXT=my-context NAMESPACE=ecpds
export STORAGE_CLASS=my-storage-class
make storage PROFILE=cluster
```

For dynamic storage, select a StorageClass or omit `STORAGE_CLASS`
only if you intend to use the cluster default. Keep the same class selected for
`apply`, which also configures the OpenBao claim template. Verify reclaim policies, capacity
and compatible placement for claims that the same Pod mounts. For the `local`
profile, unset `STORAGE_CLASS` and supply `LOCAL_NODE` as the node's `kubernetes.io/hostname` label. Create the
`/mnt/data/<claim-name>` directories on that node and set permissions that allow the
application's user to write to them before running `make storage PROFILE=local LOCAL_NODE=...`.
Local PV names are cluster-scoped; use only one installation with those names
per cluster.

The application expects writable configuration at the mount paths
used by the container images. Provision site configuration on the relevant claims before starting:
MariaDB configuration must listen on 3309; Monitor and Mover configuration
must preserve their logical `[Login] hostName` and any `[Login] root` overrides.
For example, the development configuration uses `ecpds-mover`, not its
StatefulSet ordinal or Pod IP. The native workloads bind Monitor and Mover
listeners to their Pod IP and use stable per-Pod DNS for callback addresses.
Check site-specific bind/advertise overrides, Master identity, registration
records and TLS SANs against those addresses. Replace
loopback `java.rmi.server.hostname` overrides in mounted Java argfiles.

If importing fresh data or configuration from local directories, run
`make bootstrap PROFILE=cluster CLAIM=<claim-name> SOURCE=<directory>` for
each required claim. The import never overwrites a nonempty volume; after
an interrupted import, inspect its partial contents before retrying.
Do not import local `run/` data over production storage.

The storage declarations create these claims (sizes are the defaults of the
manifests): `etc-ecpds-<service>` (50Mi, configuration) for `database`,
`master`, `monitor`, `mover` and `hawtio`; `var-lib-ecpds-database` (8Gi),
`var-lib-ecpds-master` (1Gi), `var-lib-ecpds-mover` (10Gi);
`var-log-ecpds-master`, `-monitor`, `-mover` (5Gi each);
`var-tmp-ecpds-master`, `-monitor`, `-mover` (50Mi each); and
`data-openbao-0` (1Gi, created by the OpenBao StatefulSet on cluster profiles).
Size the Mover data claim for the files you expect it to hold.

Create these Secrets using your normal secret-management mechanism, in the
same namespace. Keys are case-sensitive and must match the configured
services. `make apply` and `make validate` stop with an error when a Secret or
key is missing. `openbao-tls` is needed only when OpenBao is part of the
profile (all provided profiles include it).

| Secret | Required keys |
|---|---|
| `ecpds-database-credentials` | `MYSQL_ROOT_PASSWORD`, `ECPDS_DATABASE_PASSWORD` (shared by database initialization and Master) |
| `ecpds-master-credentials` | `CLI_SHARED_SECRET`, `JOLOKIA_USER`, `JOLOKIA_PASSWORD` |
| `ecpds-monitor-credentials` | `KEYSTORE_PASSWORD`, `JOLOKIA_USER`, `JOLOKIA_PASSWORD` |
| `ecpds-mover-credentials` | `KEYSTORE_PASSWORD`, `RCC_SHARED_SECRET`, `JOLOKIA_USER`, `JOLOKIA_PASSWORD` |
| `hawtio-credentials` | `HAWTIO_USER`, `HAWTIO_PASSWORD` |
| `openbao-tls` | `tls.crt`, `tls.key` |

Set the `MONITOR_PUBLIC_URL` environment variable (the Monitor's public HTTPS
origin as users type it, for example `https://monitor.example:3443`, with no
path) to the same value on the Master and Monitor workloads, for example with a
patch in a site overlay under `overlays/` that sets the `MONITOR_PUBLIC_URL`
environment variable of both StatefulSets. The base manifests
define it with an empty value. It enables the [MCP service](../mcp.md) with
personal access tokens; while it is empty, MCP is not started.

Use the same Jolokia authentication across the configured Hawtio connections.
Jolokia is exposed via separate internal Services, not via a NodePort.

## Deploy and verify

After provisioning storage, configuration and Secrets:

```bash
make diff PROFILE=cluster
make validate PROFILE=cluster
make apply PROFILE=cluster
make status PROFILE=cluster
make wait PROFILE=cluster
```

`diff` returns a nonzero status when differences exist. `apply` does not
create or modify the declared application PVs/PVCs; on a fresh cluster
profile OpenBao's StatefulSet creates its own claim. OpenBao intentionally
remains unready until initialized and unsealed. The controller checks detect
listener and database initialization failures. Set workload resources and expose
required TCP
protocols explicitly in a site overlay.

## OpenBao credential vault

OpenBao is a native single-replica StatefulSet with a headless Service.
The vault runs in the Master's namespace
with a persistent claim (`data-openbao-0`). It prefers the Master's
node but can use another node if resources or volume placement require it. It
has no NodePort or ingress. Use a cluster network plugin that enforces
NetworkPolicy: the policy permits application traffic to port 8200 only from
Master pods in the same namespace. The Monitor and Movers do not need access.
A Host without a rotated credential uses the password stored in its Host
configuration and does not need OpenBao. A Host whose active credential is
stored in the vault keeps needing the vault: switching OpenBao off does not
move that credential back into the Host configuration.

Build the image from the repository root with `make -C docker build-openbao`.
Make it available to the cluster, or publish it to your registry and set
`OPENBAO_IMAGE` to that reference. The vault needs a TLS Secret named
`openbao-tls` in the deployment namespace. Use a certificate
with `openbao` in its DNS SAN and provide the full certificate chain in
`tls.crt`:

```bash
kubectl --context="$CONTEXT" --namespace="$NAMESPACE" create secret tls openbao-tls \
  --cert=/path/to/tls.crt --key=/path/to/tls.key
```

The vault starts sealed and will not be ready until it is initialized and
unsealed. An authorized operator can use
`kubectl --context="$CONTEXT" --namespace="$NAMESPACE" port-forward pod/openbao-0 8200:8200`
for bootstrap and recovery; configure the CLI to trust the issuing CA and
verify the TLS server name `openbao` (set `BAO_TLS_SERVER_NAME=openbao`
when using `BAO_ADDR=https://127.0.0.1:8200`). From `deploy/kubernetes`, enable
KV v2 and install the Master policy:

```bash
bao secrets enable -path=ecpds -version=2 kv
bao policy write ecpds-host-passwords openbao/ecpds-host-passwords.hcl
```

To run OpenBao Agent alongside the Master, first [configure Kubernetes
authentication in OpenBao](https://openbao.org/docs/auth/kubernetes/), including
access to Kubernetes TokenReview. Configure the `ecpds-master` auth role at
`auth/kubernetes` for service account `ecpds-master-openbao` in the deployment
namespace only, audience `openbao`, and policy `ecpds-host-passwords`. Use a
short renewable service token and do not grant the role the default policy;
`ecpds-host-passwords` includes self-renewal for the Agent.
Then provide the OpenBao CA and apply the matching `-agent` profile:

```bash
kubectl --context="$CONTEXT" --namespace="$NAMESPACE" create configmap openbao-ca \
  --from-file=ca.crt=/path/to/issuing-ca.pem
make apply PROFILE=cluster-agent
```

Adding or removing the sidecar rolls the Master StatefulSet; schedule this
during a maintenance window. The projected service account
token is mounted only in the Agent. The Agent writes its token to a Pod-local,
memory-backed volume that the Master mounts read-only.

Configure the Master JVM to trust the vault certificate's issuing CA and set
the following in the Master's `ecmwf.properties`:

```ini
[OpenBao]
enabled=true
address=https://openbao:8200
mount=ecpds
tokenFile=/run/ecpds/openbao/token
```

The Master reads the file on every vault request so it sees token replacements
without a restart. Credential rotation requires the rotation tables included
in the supplied `docker/ecpds/database/ecpds.sql` initialization schema.
The journal stores references and staging state, not passwords. The Master
retains a pending discard until OpenBao confirms that the password version
was permanently destroyed. The scoped policy allows reading version metadata
for this confirmation but not listing keys or deleting their metadata.
Staging cannot change the credential used by a transfer. The self-service
workflow requires endpoint approval and user grants. The deployment does not configure the vault's
Kubernetes auth backend or role automatically.

When a Data Mover registers, the Master inspects the RMI callback stub and
logs a warning if it has no TLS socket factory or uses an unrecognized one.
Registration still proceeds. The warning checks the factory on the stub,
not the negotiated TLS session or the peer certificate.

For mutual TLS on the existing callback listener and registry, configure
participating processes with:

```ini
[CallBack]
requireTrustedTls=no
requireMutualTls=true
clientFactory=ecmwf.common.rmi.StrictRmiTlsSocketFactory
serverFactory=ecmwf.common.rmi.StrictRmiTlsSocketFactory
```

Provide the process identity and trusted internal issuers through the JSSE
key and trust stores (`javax.net.ssl.keyStore` and `javax.net.ssl.trustStore`).
The RMI-advertised address must match the server certificate SAN. The flag
also enables mutual TLS for registry lookups and prevents a plaintext
registry fallback. Enable it on both ends; existing plaintext peers will
not interoperate on that listener. This does not enable password rotation.

For deployments that cannot match the internal addresses to certificate
names, use the [trusted callback TLS configuration](../use-cases/data-portal.md#direct-upload-data-path)
instead. It verifies certificate trust but does not check hostnames and does
not restrict a peer to a particular hostname. Credential rotation supports
either mutual-TLS policy. In trusted mode, any peer certificate
issued by a trusted CA can authenticate, so restrict the internal trust store to authorized
services. The plaintext alternative and its risks are described
under [credential rotation enablement](#credential-rotation-enablement).

For credential rotation, Host credentials must not be assigned to a
fixed Mover. The Master selects an eligible Mover for each transfer attempt.
If it assigns a retry to a different Mover, the replacement must be able to
use the active Host credential through its approved delivery route. Fleet membership
alone does not authorize password retrieval: the Master must authorize the
specific attempt and its current assignment. OpenBao access remains on the
Master.

Credential handoffs are bound to the Mover, Host, purpose, transport route and
short-lived attempt. They rely on the configured transport for confidentiality
and peer authentication; use mutual TLS when these protections are required.

[Continental Movers](../architecture/continental-data-movers.md) can deliver
rotated credentials. Their HTTPS control relay requires verified HTTPS and
[control-channel signing](../administration/mover-control-channel-security.md).
The relay handles the credential and must be trusted. It does not have OpenBao access.

Probe endpoints require explicitly approved Hosts and the prerequisites below.
With static approvals, only
explicitly listed Hosts can be probed. Each entry starts with the module
implementation class, followed by its approved endpoint configuration.
For example, a pinned-SSH password endpoint is configured as:

```ini
[PasswordProbe]
enabled=true

[PasswordProbeHosts]
42=ecmwf.common.ectrans.module.JSftpModule sftp.example.org 22 feed SHA256:<base64-fingerprint> /ecpds-probe
```

For Continental delivery, on a direct Mover acting as a relay, `[PasswordProbe] relayEnabled=true`
requires the configured rotation callback transport on RMI. In `[PasswordProbeRelayOrigins]`, map each
approved Proxy Host ID to one HTTPS origin. The relay also requires
`[MoverProxy] trustAllCerts=false` and control-channel signing.

On the Master, `[PasswordProbe] dispatchEnabled=true` permits internal probe
dispatch. Static approvals require matching `[PasswordProbeHosts]` entries on
the Master and the selected local Mover; delivery Movers need matching entries
too. Differences in the approved module, archive, address, port, account,
server identity or resource configuration cause rejection before the Mover
connects. A successful probe records the
tested endpoint fingerprint, live Host configuration fingerprint, and timestamp
against the exact staged password reference. Before dispatch and again before
recording a pass, the Master requires an active dissemination Host linked to
one active destination, with a matching address/account and method, port and
Host options accepted by its rotation capability. Automatic location is
excluded. See [supported modules and credential formats](../transfer-modules/index.md#password-rotation-capability).
A pass does not activate the credential. Activation requires
Monitor **Destination Operations** access for the exact destination and a
separate, revocable per-user rotation grant for that destination. Both
[reauthentication policies](../administration/openid-connect.md#credential-rotation-and-fresh-mfa)
bind the challenge to the exact pending reference.
Manage separate grants in Monitor under **Access Control → Rotation Grants**
or through the [Client REST API](../rest-api.md#host-password-rotation-grants).
The Monitor administrator needs the dedicated `/do/user/rotationGrants/`
resource, assigned through a Web Category. It is not assigned automatically.
Grant administrators can grant their own account access. A rotation grant does
not add Operations access. New grants require an eligible dedicated SFTP Host;
shared Hosts cannot be rotated. A destination with both shared and eligible
dedicated Hosts can be granted, but only the dedicated Hosts can be rotated.
Self-service approval requires the SFTP module, an active, unrestricted,
resolved SFTP method and an active dissemination Host without automatic
location. The selected Mover loads the configured module and uses the Host's
connection settings for the probe. Password rotation does not support dynamic
SFTP allocation, overridden Host login or password, or private-key authentication.
The probe writes only in the approved probe directory; it does not create or
verify the delivery working directory.
Bulk granting covers only currently visible and eligible destinations. Removing either permission blocks subsequent
requests and promotion. The pending-password dialog cannot grant itself access.
The database promotion transaction checks the current probe proof, Operations
access and explicit grant under lock. It consumes the pending reference,
records a password-free audit entry and retains the previous secret reference
until retirement. Monitor invokes it only through the gated, reauthenticated
activation RPC.
Activation requires the Host's unique eligible destination to be stopped and
its scheduler shutdown to have completed. A STOP request alone is not enough.
Scheduler shutdown and restart coordination is local to the Master; it assumes
that this Master is the only active transfer scheduler for the database.
The activation transaction rechecks STOP, the current proof, configuration and
permissions, and blocks a local restart until it commits. The Master blocks new
configured-credential dispatches after activation, but existing or pooled
connections may continue using the old credential. Plan remote credential
revocation accordingly.

The database limits probes to three attempts
per Host per rolling hour, even if a pending password is replaced.

### Credential rotation enablement

Credential rotation settings default to enabled. Complete these prerequisites:

1. Use the supplied database installation schema. Select `openbao` or `database`
   as the Master secret store. For OpenBao, configure Master-only vault access,
   backup, unseal and application-token replacement procedures. Database storage
   follows the ordinary Host password policy and stores the password in plaintext.
2. Configure the rotation callback transport between Monitor, Master and direct
   Movers. Mutual TLS is recommended; the plaintext alternative below is insecure.
   For Continental routes, additionally configure verified HTTPS and control-channel signing.
3. Configure identical static module/endpoint approvals on the Master and final
   Movers, or enable self-service approvals.
4. Configure relay routing where Continental Movers are used.
5. Verify the exact Destination Operations permission and destination-specific
   rotation grant. Configure local reauthentication or fresh IdP MFA as required.
6. Confirm the Master, Monitor and Mover settings shown below and an approved
   callback transport. Explicit settings can disable rotation.

For a plaintext configuration, set the following on the Monitor, Master and
every participating Mover:

```ini
[CallBack]
requireMutualTls=no
requireTrustedTls=no
clientFactory=ecmwf.common.rmi.RMIClientSocketFactory
serverFactory=ecmwf.common.rmi.RMIServerSocketFactory

[HostPasswordRotation]
allowPlaintextCallbacks=yes
```

`allowPlaintextCallbacks` defaults to `yes` for rotation and is independent of
the Data Portal's direct upload setting. Set it to `no` to prohibit plaintext
rotation callbacks. It does not override an enabled TLS policy or allow an unknown
callback factory. **Plaintext RMI does not authenticate peers or protect traffic.**
Passwords, activation credentials, session tokens and other control data can be
observed or modified, and an attacker with network access can impersonate a
service. Use it only when you have accepted these risks and the network is
isolated from untrusted hosts. Credentials are also exposed on plaintext Master-to-Mover
callbacks. Continental relays require verified HTTPS and control-channel signing,
but can read the credentials. The Monitor web page itself still requires HTTPS.

```ini
[HostPasswordRotation]
secretStore=database
monitorEnabled=true
deliveryEnabled=true
activationEnabled=true
retirementEnabled=true
reauthentication=LOCAL_PASSWORD
```

The default database storage does not require OpenBao or a database-encryption
key. To use the vault instead, set `secretStore=openbao` and configure `[OpenBao]`.
The active credential remains in the rotation store, not the configured Host
password field. Database backups and transaction logs may retain plaintext
passwords after retirement; protect them and their access. Deleting a database
value is not secure erasure.

The selected backend must remain available for all pending, active and previous
credentials. Changing it does not copy secrets to the new backend; a reference unavailable in
the selected backend fails closed. Do not change the backend for enrolled Hosts
unless you first copy their secrets to the new backend and check that every Host still works.

Changing configuration or module approvals invalidates existing probe evidence.
Use **Stage** and **Test**, stop the destination and wait for shutdown to
complete, then **Activate** for an enrolled Host.
Verify the scheduled transfer reaches its intended endpoint and that its final
Mover reports confirmed closure; only that delivery evidence starts the grace
period. Exercise the configured delivery routes before enrolling
additional Hosts. Enabling the vault alone does not enable these actions.

`[HostPasswordRotation] monitorEnabled=true` enables
the HTTPS pending-password API at
`/do/transfer/destination/passwordRotation/<destination>/<Host-ID>`. This
requires the configured Monitor-to-Master callback transport, the selected secret store on the Master, and a
new Monitor login after enabling the API. Each request requires both the
exact Destination Operations ACL and an active rotation grant. Set the same
flag in the Monitor process to show **Rotate credential** beside active
dissemination Hosts in the HTTPS Destination view. The dialog supports staging,
testing, discard, reconciliation and guarded
activation. Activation additionally requires `deliveryEnabled`,
`activationEnabled` and `retirementEnabled` on the Master;
all default to true. The Master
automatically selects a direct probe Mover using the Host's transfer group and
the dissemination Mover selection rules. Since a probe has no DataFile, it
cannot apply file-specific placement or retry preferences, and the Mover used
for a later transfer can differ. The selected Mover needs network access to the approved endpoint.
Endpoint approval and transport checks remain mandatory.

Tests run only on a directly connected local Mover; they do not use Continental
routes or require relay configuration.

Self-service approval mutation defaults to enabled. The Master requires
`[HostPasswordRotation] selfServiceApprovalEnabled=true`, a fresh authenticated
Monitor session and a current destination rotation grant. The final Mover's
`[PasswordProbe] dynamicApprovals=true` (enabled by default)
accepts independently verified approvals over the configured transport; it
does not replace the rotation transport policy. Hosts whose IDs are listed in
the Mover's `[PasswordProbeHosts]` section (static approvals) are accepted as well.
An approval does not revoke already issued in-flight requests.

The Host editor rejects password changes while a rotation is pending or active,
and when its rotation state cannot be checked. Other Host configuration changes
can invalidate the bound configuration and block rotated delivery.

An authenticated `GET` returns the pending reference and state, along
with an `X-ECPDS-Rotation-CSRF` response header. For `POST`, send that
header and `Content-Type: application/json`. Use `operation: "STAGE"`
with a `password` field and optional integral `retirementGraceHours`
(1–720, default 24), or `operation: "PROBE"`, `"DISCARD"`,
or `"RECONCILE"` with the current `reference`. Keep passwords out of URLs,
command lines and request-body logs. Reconcile only confirms an existing
staged secret or retries destruction already in progress. A missing
or unconfirmed secret leaves the journal intact for operator
investigation.

`BEGIN_ACTIVATION` creates a one-use challenge bound to the current Monitor
session, origin, account, destination, Host, immutable reference and endpoint/
Host configuration. `ACTIVATE` completes the challenge with fresh local
password re-entry by default. Optional `FRESH_MFA` uses the HTTPS
`/do/transfer/destination/passwordRotationCallback` callback and retains only
the short-lived authorization code in the browser's server session, never a
local password. IdP-only accounts do not require a fabricated local password;
accounts that have one must still re-enter it. Register the exact callback URI
with the configured identity provider. Standalone uses `LOCAL_PASSWORD`,
without an IdP or MFA requirement.

The internal scheduled-delivery path is gated by
`[HostPasswordRotation] deliveryEnabled` on the Master and
`[PasswordDelivery] enabled` on the final Mover. Both default to true.
The Master maps an assigned Continental Proxy Host ID to the final Mover
root in `[PasswordDeliveryRelayMovers]`; the relay still uses
`[PasswordProbeRelayOrigins]` for the verified HTTPS origin. The final
Mover uses a fresh, module-owned encrypted connection for each size check and upload.
Every upload is durably bound to its final Mover, credential reference and
complete delivery context before dispatch. An unconfirmed upload stops;
the journal also blocks subsequent attempts for that transfer, including
reassignment after a Master restart, until a verified final-Mover terminal
receipt resolves it. Ordinary transfer status or dispatch acknowledgement is
insufficient. A confirmed, closed failure permits a new attempt but does not
start retirement. Timeouts and uncertain disconnection produce no terminal
receipt. Non-empty resume targets are rejected instead of overwritten.

The staging user chooses the previous credential's destruction grace in
whole hours, from 1 to 720, default 24. The grace starts at the Master's first
verified successful-delivery receipt, after confirmed transfer-session closure,
not at staging, probing, activation or dispatch. A retrying worker durably
records destruction intent, destroys the previous secret in the selected backend,
and clears its pointer only after confirmed destruction. Database storage clears
the stored password value and
retains a destruction marker; older database backups and logs may still contain it.
Unavailable or unverifiable evidence never starts grace; ambiguous
destruction retains both the previous pointer and intent for recovery.
A further rotation is blocked until the preceding credential has been
retired. The first cutover from a configured credential has no stored version to
retire; activation does not overwrite the Host password field.

Credential rotation uses the `TransferModule.passwordRotation()` capability.
The module defines its approved endpoint, credential format, probe, isolated
connection and confirmed-close behavior. Modules without the complete
capability are not eligible. Supported encrypted adapters include SFTP, FTPS,
HTTPS, WebDAV, S3, Azure and GCS; see the
[module reference](../transfer-modules/index.md#password-rotation-capability)
for supported modes and restrictions.

Keep the bootstrap token and unseal material out of the cluster deployment. Back
up the vault separately and test restores; destroying a record does not erase
historical snapshots. This single-node deployment disables memory locking, so
protect the node against swapping vault process memory.

To stop the vault without deleting the claim, use
`kubectl --context="$CONTEXT" --namespace="$NAMESPACE" scale statefulset/openbao --replicas=0`. Unseal it again after
restarting it.

## Find the application ports

Use `make ports PROFILE=<profile>` to see the selected Services and ports
(it needs `CONTEXT` and `NAMESPACE`). In
`local`, Monitor HTTPS is on the NodePort of `ecpds-monitor-public`. For
internal-only Services, use a site-approved exposure mechanism or, for
administrative access to Monitor, forward the port from a trusted workstation:

```bash
kubectl --context="$CONTEXT" --namespace="$NAMESPACE" port-forward service/ecpds-monitor 3443:3443
```

| Service | Ports |
|---|---|
| `ecpds-master` | `2021` FTP, `2640` command-line tool (`cli`), `2600` RMI callback, `60000-60009` FTP passive |
| `ecpds-monitor` | `3443` HTTPS, `3600` RMI callback |
| `ecpds-mover` | `4080` HTTP, `4443` HTTPS, `4183` MQTT, `4883` MQTT over TLS, `4021` FTP, `4022` SFTP, `4640` ECproxy, `4600` RMI callback, `60010-60019` FTP passive |
| `ecpds-database` | `3309` MariaDB |
| `ecpds-master-jolokia`, `ecpds-monitor-jolokia`, `ecpds-mover-jolokia` | `2062`, `3062`, `4062` (JMX over HTTP, internal only) |
| `hawtio` | `8080` (JMX web console) |
| `openbao` | `8200` (HTTPS, Master only) |

Master and Mover Services expose the FTP passive ports (`60000–60009` and
`60010–60019`). Set each application's `[FTPPassiveSocket]` configuration
(`privilegedLocalPort=yes`, `minPrivilegedPort` and `maxPrivilegedPort`) to
match; local `run/` files may specify a different range. External FTP requires a TCP exposure mechanism that maps
the advertised passive address and ports correctly; HTTP ingress or random
NodePort translation by itself is not sufficient. Confirm callback routing
and TLS identities separately for any off-cluster RMI clients.

## Reuse persistent storage

Use the `existing` or `existing-agent` profile to attach the workloads to
claims that already exist and are bound. Do not run `make storage` for these
profiles. They expect all claims listed under
[Prepare storage and configuration](#prepare-storage-and-configuration),
including `etc-ecpds-hawtio` and `data-openbao-0`; create any missing claim
yourself without replacing bound claims. Pin site-specific ports and settings
in an overlay where necessary. `make apply` stops when a required claim is not
bound.

Recreating a workload controller:

1. Back up the database, the vault, and the configuration and state claims.
2. Stop new work and wait until no transfer is running.
3. Scale the controller to zero and wait until its Pods have terminated. A
   standalone Pod with the same name as a managed workload must also be
   removed, by its exact name.
4. Delete only the controller. Keep the Services, Secrets and claims. Do not
   remove OpenBao's NetworkPolicy while its Pod is running.
5. Run `make validate` and `make apply` with the selected profile.
6. Check that the claims and Service ports are unchanged, unseal OpenBao if it
   is deployed, and run a test transfer before resuming work.

Controller selectors are immutable, so `make apply` fails when an existing
controller has a different selector; recreate the controller as described
above. Never run two writers against the same claim. Do not replace a Mover
while a credential cutover or delivery is unresolved: a restart does not
recover the session evidence.

## Remove workloads or data

`make delete-workloads PROFILE=<profile>` removes the selected controllers
but retains Services, policies, Secrets and storage. `make delete` is an
alias for this operation, and `make build` and `make start` are aliases for
`make apply`.

To delete one unused claim deliberately after backing it up, use
`make purge-data PROFILE=<profile> CLAIM=<claim> CONFIRM_DATA=<context>/<namespace>/<claim>`.
A dynamically provisioned volume with a `Delete` reclaim policy may be
destroyed by this operation. It never directly deletes PVs or Namespaces.

## Related

- [Illustrative Physical Infrastructure](infrastructure.md)
- [Releasing to a Container Registry](release.md)
