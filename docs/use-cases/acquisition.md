# Acquisition

The **Acquisition System** is designed to connect to data providers to first discover the
available data, then select the relevant data, and finally retrieve it in a second phase.
Each phase occurs asynchronously: first, the **Discovery** phase, followed by the
**Retrieval** phase.

Acquisition is configured through [acquisition hosts](../concepts/entities.md#dissemination-and-acquisition-hosts)
attached to a [destination](../concepts/entities.md#destinations-and-aliases). The
selection of files at the source is controlled by the
[Acquisition Directory](../host-directory/acquisition.md) field.

## Discovery

The **Acquisition Scheduler** checks each acquisition host and triggers a discovery of
remote files based on a timeline configured at the destination and host level.

![Acquisition - Discovery](../img/Figure13.svg){ width="450" }

When a discovery is triggered, the following steps occur:

1. The Master allocates a Data Mover and connects to it to initiate a connection to the
   remote host and request a file listing.
2. The Data Mover selects the appropriate [transfer module](../transfer-modules/index.md)
   based on the protocol defined in the host configuration, and using the selected
   module, connects to the remote site and issues a listing request.
3. The listing output is sent back to the Master Server, which registers the selected
   data transfers.

## Retrieval

The **Retrieval Scheduler** processes all files registered in OpenECPDS during the
Discovery phase and triggers the retrieval of their content from the Data Providers.

![Acquisition - Retrieval](../img/Figure14.svg){ width="450" }

When a retrieval is triggered, the following steps occur:

1. The **Master Server** allocates a **User Data Mover** to connect to the remote site
   and forwards the **Data File ID** and the address of the **Target Data Mover**, which
   was allocated for storing the data file.
2. The **User Data Mover** connects to the **Target Data Mover**, forwards the Data File
   ID, and requests a stream for storing the file's content.
3. The User Data Mover locates the transfer module configured for the remote site,
   initiates a connection, and requests the file content.
4. The file content is streamed from the remote site to the Target Data Mover.

## Set up an acquisition: step by step

This walk-through sets up the automatic retrieval of files from a remote server. You need a Monitor
account that may create Destinations and Hosts (see [Web Users](web-users.md)), and the connection
details of the remote server (protocol, address, login and password or key, directory).

### 1. Create the Destination

A [Destination](../concepts/entities.md#destinations-and-aliases) is the queue where the retrieved
files are registered.

1. Open Monitor → Transmission → Destinations and click **Create**.
2. In the **Identity** card, fill in **Name** (letters and digits, with single `-` or `_` between them, 32
   characters at most), **Type**, **Comment**, **Transfer Group** (the Data Movers that store the files),
   **Country** and **Owner**.
3. In the **Flags** card, tick **Acquisition** and **Enabled**. Acquisition does nothing unless a Host of type
   Acquisition is also associated with the Destination (step 3).
4. If the files must also be sent to a remote site, add a Dissemination Host as described in
   [Dissemination](dissemination.md). If users will download the files from the
   [Data Portal](data-portal.md), no Dissemination Host is needed: the files stay in the Destination.
5. Save the form.

The **Limits** card has **Max Connections**: it limits the number of retrievals that run at the same time
for this Destination (1 to 150). The limit for outgoing transfers is separate.

### 2. Create the Acquisition Host

An Acquisition Host describes the remote server to read from.

1. Open Monitor → Transmission → Transfer Hosts and click **Create**.
2. Set **Type** to **Acquisition**.
3. Choose the **Transfer Protocol** (for example SFTP, FTP, HTTP or S3), then enter **Hostname/IP**,
   a **Nickname** (the name shown on the Destination page), and the **Login** and **Password**.
4. In **Directory**, write the listing specification: one remote directory per line, with optional
   filters. A first example that retrieves every `.grib2` file of the current day:

   ```text
   /data/ecmwf/$date/{.*\.grib2}
   ```

   The syntax, date tokens and scripts are described in [Acquisition Directory](../host-directory/acquisition.md).
   Use **Test on Server** to see what the listing returns before you save.
5. In **Monitoring**, set **Acquisition Frequency**: the time between two listings of the remote server.
6. Optionally set the `acquisition.*` options in **Properties**. The most useful ones are:

    | Option | Default | Effect |
    |---|---|---|
    | `acquisition.action` | `queue` | `queue` registers the selected files for retrieval; `delete` deletes the selected files on the remote server. |
    | `acquisition.filesize`, `acquisition.fileage` | not set | Select files by size or by age, for example `>10kb` or `<2d`. |
    | `acquisition.target` | `$target` | Name given to the file in OpenECPDS. |
    | `acquisition.lifetime` | `2d` | How long the retrieved file is kept available. |
    | `acquisition.priority` | `99` | Priority of the resulting transfers. |
    | `acquisition.standby` | `false` | Register the transfers in the StandBy state instead of sending them. |
    | `acquisition.deleteoriginal` | `false` | Delete the file on the remote server once it is retrieved. |
    | `acquisition.requeueonupdate` | `false` | Retrieve a file again when its time and size changed on the remote server. |
    | `acquisition.event` | `false` | Send a notification (for example MQTT) once the file is available. |

   Every `acquisition.*` option is listed in [Acquisition Directory](../host-directory/acquisition.md) and in the
   Properties Reference of the Host form.
7. Tick **Enabled** and save.

### 3. Associate the Host with the Destination

1. Open the Destination (Monitor → Transmission → Destinations, click its name), then its edit page.
2. In the **Acquisition Hosts** card, click **Add**, and choose the Host.
3. Save. Several Acquisition Hosts can be associated with one Destination; they are processed independently.

### 4. Run a first discovery and check the result

1. Open the Host page (Monitor → Transmission → Transfer Hosts) and look at its **Acquisition Console**.
2. Click **Run Now** to start a discovery without waiting for the next scheduled one. The button is disabled
   when the acquisition scheduler cannot work, for example when no associated Destination is enabled.
3. Read the **process output** (connection and listing messages) and the **listing output** (each file found,
   and whether it was selected). A connection or login error appears here.
4. Open Monitor → Transmission → Data Transfers (or the Destination page) and look for the new transfers.
   They pass through **Preset** and **Fetching** before they reach their final status. See the
   [Lifecycle of a Data Transfer](../architecture/data-transfer-lifecycle.md).

### Check that acquisition keeps working

- **Operations > Acquisition** (Monitor → Operations) shows the acquisition events across all Destinations.
- Set **Check**, **Check Frequency** and **Mail on Error** on the Host to be notified when the remote server
  cannot be reached.
- With an AI client, ask *"Is X still acquiring files from its source?"*; see
  [Daily operations with an AI client](ai-operations.md#check-an-acquisition).

### Troubleshooting

| Symptom | What to check |
|---|---|
| The Acquisition Console is empty | The Host is not **Enabled**, is not associated with a Destination, or the Destination has no **Acquisition** flag or is not **Enabled**. |
| The listing shows files but nothing is queued | The Directory line has a `{regex}` or `acquisition.filesize` / `acquisition.fileage` filter that rejects them. The listing output says *not-selected*. |
| A file already retrieved is not retrieved again | OpenECPDS recognises a file it has already registered and does not register it twice. To retrieve it again when it changes on the remote server, set `acquisition.requeueonupdate` or `acquisition.requeueon`. |
| Transfers stay **Preset** | The retrieval limit is reached (Max Connections of the Host or of the Destination), or no Data Mover of the Transfer Group is available. |
| Connection or login errors | Use the host [network report](../monitor-ui/hosts.md#network-report), and read the delivery trace of the transfer ([Data transfers](../monitor-ui/data-transfers.md)). |

## Automated acquisition via MQTT

OpenECPDS includes an embedded MQTT client within its HTTP transfer module, enabling
automated acquisition triggered by real-time notifications from remote providers. See
[Automated Data Acquisition with MQTT Client](../notifications/mqtt-acquisition.md).

## Related

- [One-way destination replication with Aviso](../notifications/aviso-acquisition.md)

- [Dissemination](dissemination.md)
- [Acquisition Directory](../host-directory/acquisition.md)
- [RET event fields](../event-logging/ret-fields.md) — retrieval records
- [HTTP/HTTPS Transfer Module](../transfer-modules/http.md)
