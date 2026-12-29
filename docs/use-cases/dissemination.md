# Dissemination

After a file has been registered and stored in OpenECPDS — whether it was submitted and
pushed via the [`ecpds` command](ecpds-cli.md), uploaded through the
[Data Portal](data-portal.md), or acquired via the [Acquisition System](acquisition.md) —
it can then be disseminated to a remote site via the **Dissemination System**.

## Dissemination workflow

![Dissemination](../img/Figure12.svg){ width="450" }

When a request for disseminating a file is triggered, the following steps occur:

1. The **Master Server** allocates a **User Data Mover** to handle the dissemination of
   the selected file, providing the **Data File ID** and the address of the **Target Data
   Mover** where the file is stored.
2. The **User Data Mover** forwards a request to the **Target Data Mover** containing the
   Data File ID.
3. The **Target Data Mover** locates the file and returns a stream to allow the User Data
   Mover to download its content.
4. The **User Data Mover** connects to the remote site using the configured
   [transfer module](../transfer-modules/index.md) and uploads the file's content
   directly from the Target Data Mover.

## Set up a dissemination: step by step

This walk-through delivers files to one remote server. You need a Monitor account that may create
Destinations and Hosts (see [Web Users](web-users.md)) and the connection details of the remote server
(protocol, address, login and password or key, target directory).

### 1. Create the Destination

1. Open Monitor → Transmission → Destinations and click **Create**.
2. In **Identity**, fill in **Name** (letters and digits, with single `-` or `_` between them, 32 characters at
   most), **Type**, **Comment**, **Transfer Group** (the Data Movers that hold the files), **Country** and **Owner**.
3. In **Delivery**, choose how the Destination behaves:
    - **On Host Failure**: `Next and stay` or `Next and retry` (what to do when a Host fails and the next
      Host is tried; see [Failover](../architecture/failover.md)).
    - **If Target Exists**: `Overwrite` or `Resume` when the file already exists on the remote server.
    - **Delete From Spool**: `On expiration` or `On success`, that is when the file is removed from the
      Data Mover spool.
    - **Data Compression**: optional compression of the data while it is sent.
4. In **Limits**, set the delivery limits. The most important are **Max Connections** (parallel transfers, 1 to
   150), **Retry Count** (consecutive failures before the Destination is held until restarted; `-1` turns the limit
   off) and **Retry Frequency** (wait before the primary Host is tried again). The **Limits & Failover Guide**
   button explains each field.
5. In **Flags**, tick **Enabled** (the scheduler only processes enabled Destinations). Leave **Acquisition**
   unticked unless this Destination also retrieves files ([Acquisition](acquisition.md)).
6. In **Notifications**, enter **Mail Address** (several addresses separated by `;`) and tick the events that
   must send a message, for example **Mail on Error**.
7. Save the form.

### 2. Create the Dissemination Host

1. Open Monitor → Transmission → Transfer Hosts and click **Create**.
2. Set **Type** to **Dissemination**.
3. Choose the **Transfer Protocol**, then enter **Hostname/IP**, a **Nickname**, **Login** and **Password**
   (or the key settings of the protocol; see the [transfer modules](../transfer-modules/index.md)).
4. In **Directory**, enter the target-path template, for example `/incoming/$dataFile[original]`. When the path
   ends with `/`, the file name is added. See [Dissemination Directory](../host-directory/dissemination.md).
5. In **Throughput**, set **Max Connections**, **Retry Count** and **Retry Frequency** for this Host.
6. In **Monitoring**, optionally tick **Check** so that OpenECPDS tests the Host regularly with a temporary file.
7. Tick **Enabled** and save.

### 3. Associate the Host with the Destination

1. Open the edit page of the Destination.
2. In the **Dissemination Hosts** card, click **Add** and choose the Host. Add other Hosts as fall-back Hosts.
3. Use the arrows in the **Host Priority** column to order the Hosts. A lower priority number is tried first; the
   next Hosts are used when the first one fails.
4. Save.

### 4. Send a first file

Any of the following puts a file in the Destination. The transfer is then queued and sent by the scheduler.

- From a computer: `ecpds -destination MY_DESTINATION -source /path/to/file.dat`
  (see [ECPDS command-line tool](ecpds-cli.md#a-first-submission)).
- By upload to the [Data Portal](data-portal.md), when the Data User may write to the Destination.
- By [acquisition](acquisition.md) from another server.
- By an [alias](../concepts/entities.md#aliases) from another Destination.

### 5. Follow the delivery

1. Open the Destination page (Monitor → Transmission → Destinations, click its name). The table lists each
   transfer with its status.
2. Click the **Target** of a transfer to open its detail page. **Transfer History** lists each status change.
3. A transfer that waits for its scheduled time can be started with **Schedule Now**. A failed transfer can
   be retried with **Requeue**.
4. The statuses are explained in the [Lifecycle of a Data Transfer](../architecture/data-transfer-lifecycle.md).

### Troubleshooting

| Symptom | What to check |
|---|---|
| Transfers stay **Queued** | The Destination is not **Enabled** or was stopped, no Dissemination Host is **Enabled** and associated, or the scheduled time is in the future. |
| Transfers are **Failed** or **Stopped** | Open the transfer, read the **Comment** and the **Transfer History**, and the **Delivery trace**. See [Data transfers](../monitor-ui/data-transfers.md#task-find-out-why-a-transfer-failed). |
| The Destination is held after errors | **Retry Count** consecutive failures were reached. Fix the cause, then restart the Destination from its page. |
| The file arrives in the wrong directory | Check the **Directory** of the Host and use **Test on Server**. |
| The remote server is unreachable | Use the Host [network report](../monitor-ui/hosts.md#network-report). |

## Scheduling, failover & retries

Dissemination is driven by the destination's **transfer scheduler**, which controls
priorities, parallel transmissions, and a fully customisable retry mechanism. When a
primary host is unavailable, the [Failover Mechanism](../architecture/failover.md)
switches to fall-back hosts. The statuses a transfer passes through are described in the
[Lifecycle of a Data Transfer](../architecture/data-transfer-lifecycle.md).

For geographically distributed delivery, see
[Continental Data Movers](../architecture/continental-data-movers.md).

## Related

- [Acquisition](acquisition.md)
- [Dissemination Directory](../host-directory/dissemination.md)
- [UPH event fields](../event-logging/uph-fields.md) — upload history records
- [ERR event fields](../event-logging/err-fields.md) — dissemination errors
