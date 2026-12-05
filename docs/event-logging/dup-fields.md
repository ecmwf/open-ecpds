# DUP (Duplicate Acquisition) Fields

The **DUP** event records a discovered acquisition file that the Master ignores
because it is already registered. Enable it explicitly in each acquisition
Host's properties:

```properties
acquisition.recordDUP = "yes"
```

The option defaults to **off** for all Hosts and is independent of
`acquisition.event`. **System Configuration / Operational Event Routing**
selects Splunk and OpenTelemetry independently for DUP, subject to global
output settings. Both routing switches are permitted by default; the Host
option is still required.

One event is emitted for each ignored discovery, including when registration
reports a duplicate submitted between the scheduler's lookup and submission.
Repeated listings can therefore report the same duplicate again. Files
requeued because of a changed timestamp/size or a failed retrieval, files
outside the configured selection, and unrelated registration errors do not
produce DUP. Recording does not change duplicate or requeue decisions.

## Example

=== "Splunk (splunk.log)"

    ```text
    DUP;TimeStamp=2026-11-05 16:00:00.0;HostName=7;HostNickname=source-host;DestinationName=example;Original=/source/file.dat;Target=file.dat;FieldEncoding=percent-record-separators;FileSize=42;FileTime=1762358400000;DataFileId=123;Reason=existing
    ```

=== "OpenTelemetry"

    Simplified Collector/backend representation, not the raw OTLP payload.
    See [Reading the examples](overview.md#reading-the-examples).

    ```json
    {
      "timestamp": "2026-11-05T16:00:00Z",
      "severityText": "INFO",
      "eventName": "ecpds.DUP",
      "body": "DUP",
      "attributes": {
        "ecpds.event.category": "DUP",
        "HostName": "7",
        "HostNickname": "source-host",
        "DestinationName": "example",
        "Original": "/source/file.dat",
        "Target": "file.dat",
        "FieldEncoding": "percent-record-separators",
        "FileSize": 42,
        "FileTime": 1762358400000,
        "DataFileId": 123,
        "Reason": "existing"
      }
    }
    ```

## Fields

| Field | Type | Meaning |
|-------|------|---------|
| **TimeStamp** | Timestamp | Time the Master records the skip, formatted in its JVM timezone. |
| **HostName** | String | Acquisition Host identity. |
| **HostNickname** | String | Acquisition Host's display name; `"null"` if unavailable. |
| **DestinationName** | String | Destination being acquired for. |
| **Original** | String | Discovered source path. HTTP URL credentials, query and fragment are omitted. |
| **Target** | String | Effective target filename. For HTTP sources, query and fragment are omitted here too. |
| **FieldEncoding** | String | `percent-record-separators`: `%`, `;`, CR and LF in Host, destination and path strings are encoded as `%25`, `%3B`, `%0D` and `%0A` in both outputs. Decode once. |
| **FileSize** | Integer | Discovered size in bytes; `-1` when unknown. |
| **FileTime** | Integer | Discovered modification time as epoch milliseconds; `-1` when unknown. |
| **DataFileId** | Integer or null | Existing file identity, or `null` for a concurrent duplicate without a known identity. Telemetry represents the unavailable value as the string `"null"`. |
| **Reason** | String | `existing` for a duplicate lookup; `concurrent-registration` for a duplicate reported during submission. |
