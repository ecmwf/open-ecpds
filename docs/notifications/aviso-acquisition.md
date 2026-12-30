# One-way destination replication with Aviso

An HTTP acquisition Host can replicate files from a remote OpenECPDS destination
without an MQTT broker. It uses Aviso, a notification protocol
that lets a client list the files of a destination and then follow new file events
(see [notification history](history.md#aviso-client-api)). The receiving Master owns the
durable progress; Movers perform bounded inventory/replay discovery and ordinary HTTPS
retrieval. This is one-way replication that only adds files: it is not bidirectional
synchronization and it does not delete files at the receiver when they are deleted at
the source. Do not configure two installations to replicate from each other, because
each file would be copied back and forth.

The receiving Master durably saves acquisition progress so discovery can resume
after a restart.

## Setup at a glance

1. **On the source installation**, create a read-only Data Portal account for the
   replication and enable `notification.aviso` and `incoming.event` on the
   Destination (see [Source destination](#source-destination)).
2. **On the receiving installation**, create a Destination with acquisition enabled and add
   an Acquisition Host of transfer method **http**. Set its Host field to the source
   name, its Login and Password to the read-only account, and its Directory to
   `/REMOTE/` (see [Receiving acquisition Host](#receiving-acquisition-host)).
3. Paste the Host properties shown below into **Options > Properties**.
4. Save. The next acquisition cycle walks the source inventory, queues every
   file, and then follows new events.
5. Watch the progress in the Host's acquisition progress panel; the files appear as
   normal transfers of the Destination.

## Source destination

Enable the remote destination:

```properties
notification.aviso = "yes"
notification.captureMode = "strict"
incoming.event = "yes"
```

For files acquired at the source, enable its acquisition Host's
`acquisition.event` instead of relying on `incoming.event`. The source Master's
notification history, revision fencing and event repository must be enabled.
See [notification history](history.md).

Use a dedicated **read-only Data Portal account** with list/get access restricted
to the source destination and required paths. Configure its credentials on the
receiving HTTP Host; never put credentials in the URL. The source endpoint must
be a directly connected, authenticated HTTPS Mover. Use a certificate trusted
by the receiver and enable `http.sslValidation`.

Aviso history and cursor control requests can be relayed via a delegate Mover
when `[Security] rccSharedSecret` is configured on every hop. This option sets a
shared secret that signs (HMAC-SHA256) the REST control requests exchanged between
the Master and the Movers; it must have the same value on every Data Mover, Proxy
Host and Master Server. If it is empty, the relay request is refused with HTTP 403
("Aviso relay requires authenticated control-channel signing"). This relay does
not add Data Portal authentication or file access to REST-only Movers, so it
does not replace the directly connected source endpoint requirement above.

## Receiving acquisition Host

For a remote destination `REMOTE`, configure the Host address as `source.example`,
its Data Portal login/password, and its Directory as `/REMOTE/`. If that account
has `REMOTE` as its default destination, use `/` instead. This is the destination's
portal root, not an arbitrary subdirectory. A date-grouped source is supported;
its original logical target paths, rather than its date-directory presentation,
are retained.

```properties
http.scheme = "https"
http.port = "443"
http.sslValidation = "yes"
http.strict = "yes"
http.ftpLike = "yes"
http.mqttMode = "no"
http.avisoMode = "yes"
http.avisoUrl = "https://source.example/ecpds/aviso/"
http.avisoDestination = "REMOTE"
http.avisoSourceId = "source-installation"
http.avisoReconcile = "1d"
http.avisoMaxEvents = "1000"

acquisition.useSymlink = "yes"
acquisition.action = "queue"
acquisition.noretrieval = "no"
acquisition.deleteoriginal = "no"
acquisition.target = "$target"
```

| Option | Default | Meaning |
|---|---|---|
| `http.avisoMode` | `no` | Turns Aviso replication on for the Host. |
| `http.avisoUrl` | *none* | Base URL of the Aviso service of the source Mover, ending with `/ecpds/aviso/`. |
| `http.avisoDestination` | *none* | Name of the Destination to replicate at the source. |
| `http.avisoSourceId` | the value of `http.avisoUrl` | Name that identifies the source installation in the saved progress. Keep it stable (see [Recovery and guarantees](#recovery-and-guarantees)). |
| `http.avisoReconcile` | `1d` | How often a complete inventory of the source is rerun. |
| `http.avisoMaxEvents` | `1000` | Maximum number of events read in one discovery cycle. |
| `http.listMaxFiles` | `500000` | Hard limit on the number of files of one inventory. |
| `http.listMaxDirs` | `50000` | Hard limit on the number of directories of one inventory. |

Aviso mode requires `http.ftpLike = "yes"`, `http.mqttMode = "no"`, `acquisition.useSymlink = "yes"`, `acquisition.action = "queue"`, `acquisition.noretrieval = "no"` and `acquisition.deleteoriginal = "no"`. The acquisition fails with an error naming the missing setting otherwise.

Certificate-chain validation (`http.sslValidation`) and hostname verification
(`http.strict`) are independent. Both default to enabled in Aviso mode when
unset; explicit Host or global settings are honored. `http.strict = "no"` accepts
a certificate whose hostname does not match the source, without disabling
certificate-chain validation. `http.sslValidation = "no"` accepts an untrusted
certificate, without disabling hostname verification. Disabling either check is
insecure: an attacker may impersonate the source and intercept credentials or
alter files. Prefer a trusted certificate matching the source hostname.
HTTPS remains required even when either check is disabled.

Aviso selects the `Accept` header for each API request; a custom
`http.headers` entry is not needed for it. HTTP content compression can remain
enabled. File size checks request identity encoding so the reported size refers
to the original file, while discovery and downloads can use compression.

The Host Properties editor reports missing or conflicting Aviso prerequisites on
both the view and edit pages, with the same errors reflected in Host badges and
the Properties error filter. Checks use configured global defaults and built-in
defaults; safe default values need not be repeated explicitly. The dependency
checks flag script- or placeholder-driven values as requiring runtime verification.
These diagnostics do not prevent saving the Host.

Keep the normal acquisition schedule enabled. Each discovery is a finite replay,
not a permanently open watch: subsequent cycles consume remaining/new events.
The retrieval queue performs the downloads independently of discovery.
Aviso processing on the Master is serial even if parallel listing processing is
configured. Nested names and spaces within names are supported; unsafe paths,
control characters, leading/trailing whitespace and ambiguous ` -> ` names fail
discovery rather than being renamed silently.

The standard acquisition target templates and size/age/name filters still apply.
Changing selection settings creates a new subscription checkpoint where necessary;
periodic reconciliation also rechecks the current inventory. Keep the Directory
and logical source identity stable. Internal `http.avisoCursor` and
`http.avisoInventoryAt` options are supplied by the Master, not by the operator.

## Recovery and guarantees

On first use, the receiver captures an authorized source sequence **before**
walking its recursive inventory. It queues that inventory, then replays events
after the watermark, covering arrivals during the scan. Normal cycles replay from
the durable cursor. A complete inventory runs on the next cycle after
`avisoReconcile` elapses;
HTTP 410 history expiry triggers an immediate inventory and a visible warning.
This recovers the current files, not historical versions already removed.

Inventory JSON and event payloads include `dataFileId`,
`fileInstance` (null instances represented as zero), and `etag`.
Events also capture the portal download path. Version metadata is captured at
publication, not looked up when an old event is replayed. Deduplication uses the
logical source, remote destination, original target and ETag (entity tag, a string identifying one version of a file), independent of event
timestamp or selected Mover URL. Reupload/requeue versions are distinct; an ETag
is a version identifier, **not a content checksum**.

Downloads carry `?etag=<version>` and check the actual opened DataFile generation
before committing HTTP headers. `If-Match` is also supported. Version-pinned
downloads never refill missing bytes from an unversioned upstream original.
A superseded or unavailable version fails instead of substituting newer bytes.
A file stream that is already open may finish normally even if the source file is replaced.

The Master acknowledges a complete discovery only after all selected entries
have been durably queued or recognized as duplicates, or deliberately excluded
by selection filters. Malformed metadata, failed registration, interruption and
incomplete replay leave the checkpoint unchanged. A crash after queueing but
before acknowledgment causes duplicate-safe replay. Compare-and-set checkpoint
updates prevent stale discovery results from rolling progress backward.
Acknowledgment means **queued**, not successfully downloaded.

`http.listMaxFiles` and `http.listMaxDirs` are hard inventory limits. Exceeding them fails
the cycle without advancing progress; it does not truncate inventory. Each JSON
directory response is limited to 32 MiB and each SSE frame to 1 MiB. Increase the
normal acquisition duration for inventories requiring more time.

The source history and stored bytes must outlive the receiver's discovery and
retrieval delays. Notifications do not pin bytes. Reconciliation cannot recover
an overwritten intermediate version or a file deleted at the source before it
was retrieved. Local retention and normal acquisition retry policies still apply.

Use the same `avisoSourceId` across source Mover failover. If the source sequence
moves backward after a database restore/reset, discovery fails visibly; use a new
logical source ID to bootstrap that replacement installation. Always change the
identity after a source database reset that can reuse file IDs, even if its
sequence has already caught up and the backward move was not observed.

## Aviso cursor formats

The `from_id` and `to_id` fields accept positive decimal strings (for example
`"41"`), positive JSON integers, and prefixed cursors such as `"file_available@41"`.
Emitted CloudEvent IDs use `file_available@<sequence>`. Invalid, negative,
zero, fractional and overflowing cursor values are rejected.

Event payloads include the file-version fields.
`replay_completed.last_sequence` reports the final scanned
position, including sequence gaps. The authenticated
`GET /ecpds/aviso/api/v1/cursor/{destination}` endpoint supplies the bootstrap
watermark; it does not create a remote subscription checkpoint.
