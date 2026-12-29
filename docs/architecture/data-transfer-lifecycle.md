# Lifecycle of a Data Transfer

![Lifecycle of a Data Transfer](../img/Figure16.svg){ width="400" }

Each data transfer in OpenECPDS follows a well-defined lifecycle, transitioning through
different statuses from initiation to completion — including successful deliveries,
retries, and failure handling. Understanding these transitions helps in diagnosing
issues, optimising performance, and ensuring reliable data distribution across the
system.

## Submission

This phase involves submitting a data file to the OpenECPDS Data Store and registering a
data transfer request for it. There are two submission modes, each with its associated
statuses.

### Push Mode

Both the metadata and the file content are pushed directly.

- **Arriving** — The metadata has been registered, and the file content is currently
  being uploaded to the Data Store.

### Fetch Mode

The metadata is submitted first, and the file content is retrieved asynchronously.

- **Preset** — The metadata has been registered, and the data retrieval has been
  scheduled, awaiting processing by the **Data Retrieval Scheduler**.
- **Fetching** — The **Data Retrieval Scheduler** is actively retrieving the file
  content into the Data Store.

## Processing

Once a data transfer request has been registered, it is processed by the Master's
[schedulers](components.md#master-schedulers) and transitions through several statuses. The associated data file can either be
downloaded through the Data Portal or disseminated to a remote site. Each mode has its
own set of statuses.

### Data Portal

The file is in the destination queue, waiting to be retrieved.

- **StandBy** — The data transfer request was submitted with the standby option, causing
  it to be ignored by the **Data Transfer Scheduler**.
- **Done** — The data file has been successfully downloaded.

### Dissemination to a Remote Site

The data transfer request is in the queue, waiting for the scheduled time to pass.

- **Queued** — The data transfer request is waiting to be picked up by the **Data
  Transfer Scheduler**. Views for restricted users show **Planned** instead while the
  scheduled time has not been reached.
- **Transferring** — The data is currently being disseminated to the remote site.
- **Done** — The data transmission has been successfully completed.

## Status names with a user name

When a user changes the status of a transfer or of a destination in the Monitor (for example
stops or requeues it), the status can be shown with that user's name added after a dash, such as
`Stopped-jsmith`. The part before the dash is the status described on this page.

## Failure Handling

At every stage of processing, an error can occur. When an error occurs, the data
transfer request is assigned a specific status depending on the nature of the error.
Once the error has been recorded, the transfer scheduler has two options: either retry
the request or remain in the error state, depending on the destination or host
configuration (e.g., maximum number of retries, unrecoverable error).

### Error State

The file has failed to complete the processing phase successfully.

- **Failed** — The dissemination to the remote site has failed.
- **Interrupted** — The processing has been interrupted (e.g., destination or OpenECPDS
  restart).
- **Stopped** — The processing was stopped either manually through the monitoring
  interface, due to an unrecoverable error, or because the maximum number of retries was
  reached.

### Retry The Request

Automatic or manual.

- **ReQueued** — The file has entered an error state but was requeued because the error
  was not considered unrecoverable. A file can also be manually requeued by a user
  through the monitoring interface. In the case of an automatic retry, the file can be
  rescheduled for a later time to prevent retries from occurring too frequently. A
  maximum number of retries can also be configured, with settings available at both the
  destination and host levels.

## Destination statuses

A destination has its own status, shown in the Monitor, which is separate from
the status of its transfers. It describes what the destination's transfer
scheduler is doing:

| Status | Meaning |
|--------|---------|
| **Initialized** | The destination has just been created and its scheduler has not run yet. |
| **Running** | The scheduler is running and processing transfers. |
| **Sleeping** | The scheduler is running but has nothing to process and is waiting for new transfers. |
| **Idle** | The scheduler is not running and no transfer is pending. |
| **Waiting** | The scheduler is not running but transfers are pending. It starts when the destination is started or its schedule allows it. |
| **Resending** | The scheduler is running again after a transfer that was in progress was interrupted, and is sending it again. |
| **Retrying** | The scheduler is being restarted after an error. |
| **Restarting** | The scheduler is being restarted after it was idle. |
| **Interrupted** | Processing was interrupted, for example by a restart of OpenECPDS. |
| **NoHosts** | No dissemination host is available, so the scheduler cannot start. |
| **Failed** | The destination is on hold after reaching its retry threshold and needs operator intervention. See [Destination retry controls](failover.md#destination-retry-controls). |
| **Stopped** | The destination was stopped by an operator. |

## Related

- [Failover Mechanism](failover.md)
- [Event Logging](../event-logging/overview.md) — records the outcomes of these
  transitions.
- [OpenECPDS Entities](../concepts/entities.md)
