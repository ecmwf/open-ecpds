# Automated Data Acquisition with MQTT Client

OpenECPDS includes an embedded **MQTT client** within its
[HTTP transfer module](../transfer-modules/http.md), enabling seamless integration with
remote data providers. When enabled on an [acquisition host](../concepts/entities.md#dissemination-and-acquisition-hosts),
this client can be configured to subscribe to specific topics on a remote MQTT broker,
allowing OpenECPDS to receive real-time notifications when new data becomes available.

The default `http.mqttProfile = "script"` selects script-based extraction.
The optional [WIS2 profile](wmo-wis2.md#optional-wis2-acquisition-profile) interprets
WIS2 notifications using the shared MQTT transport.

## Retrieval options

Upon receiving an MQTT message, OpenECPDS offers two configurable options for data
retrieval:

- **Link Extraction for Scheduled Download** — The system can extract a link from the
  received MQTT message and register it for later download, triggered by the
  [acquisition scheduler](../use-cases/acquisition.md), ensuring efficient and automated
  data retrieval.
- **Inline Data Extraction** — Alternatively, the system can extract the data content
  directly from the MQTT message itself, allowing immediate processing without requiring a
  separate download step.

Both retrieval paths use the shared acquisition engine. The optional WIS2 profile
supplies built-in WIS2 field interpretation and producer-advertised digest checks,
in addition to OpenECPDS integrity controls.

## How an MQTT acquisition cycle works

On each acquisition cycle of the Host, the HTTP transfer module:

1. Connects to the remote MQTT broker. The broker address is built from the Host's **Host** field (the broker name), `http.mqttScheme` and `http.mqttPort`, or taken as is from `http.mqttUrl`. The Host's **Login** and **Password** are sent as the MQTT user name and password.
2. Subscribes to the topic filter written in the Host's **Directory** field (for example `cache/+/data/core/weather/#`) with the quality of service (QoS: 0 = at most once, 1 = at least once, 2 = exactly once) set in `http.mqttQos`.
3. Listens for `http.mqttAwait` (default 60 seconds), or until `http.mqttMaxFiles` messages have arrived, and then disconnects.
4. Turns each message into a file entry, using the extraction script (or the selected profile), and gives the entries to the acquisition scheduler like any other directory listing.

Messages that arrive while the Host is disconnected are only received if the broker keeps the session. For that, set `http.mqttCleanStart = "no"` (the default), give the Host a fixed `http.mqttSubscriberId` and subscribe with `http.mqttQos` 1 or 2. Without a fixed `http.mqttSubscriberId`, a new random identifier is used at each connection and the broker cannot resume the previous session.

## Setting up an MQTT acquisition Host

1. Create a Host of type **Acquisition** (see [Entities](../concepts/entities.md#dissemination-and-acquisition-hosts)) and select the **http** transfer method.
2. Set **Host** to the name of the broker, and **Login** and **Password** to the credentials given by the data provider.
3. Set the **Directory** field to the topic filter, for example `cache/+/data/core/weather/#`. A `+` matches one topic level and a `#` matches all the remaining levels (see [MQTT overview](mqtt-overview.md)).
4. In **Options > Properties**, add at least:

    ```properties
    http.mqttMode = "yes"
    http.mqttScheme = "ssl"
    http.mqttPort = "8883"
    http.mqttSubscriberId = "my-site-subscriber"
    http.mqttAwait = "PT30S"
    acquisition.useSymlink = "yes"
    ```

    Use `http.mqttScheme = "tcp"` for a broker without TLS. `acquisition.useSymlink = "yes"` records each notification as a link to be downloaded later; it is the usual setting for MQTT.
5. In the **JavaScript** section of the Host, write the extraction script (see below). Skip this step when you use the WIS2 profile.
6. Save the Host and make sure the Destination has acquisition enabled. The Host is then scanned on every acquisition cycle.

## Extracting the download link from a message

With the default profile (`http.mqttProfile = "script"`), the notification payload must be a JSON document. The Host's JavaScript receives two variables:

- `mqttPayload`: the JSON document, already parsed into an object.
- `mqttTopic`: the topic the message was published on.

The script returns an object whose `http` entry holds the extracted values. A message for which no `mqttHref` is found is ignored.

| Property returned | Meaning |
|---|---|
| `mqttHref` | URL of the file to download (the link extraction option). Required. |
| `mqttSize` | Size of the file in bytes, when the message states it. |
| `mqttTime` | Time of the file in milliseconds since 1 January 1970 (epoch), when the message states it. |
| `mqttAlternativeName` | File name to use instead of the last part of the URL. |
| `mqttBody` | Data content carried by the message itself (the inline data option). |
| `mqttAddPayload` | `yes` to also store the raw message payload as a separate file (see `acquisition.payloadExtension`). |

Example for a notification that contains a `links` list and a `properties` object:

```javascript
const link = mqttPayload.links.find(l => l.rel === 'canonical');
if (link) {
  return { http: {
    mqttHref:            link.href,
    mqttSize:            link.length,
    mqttTime:            Date.parse(mqttPayload.properties.pubtime),
    mqttAlternativeName: mqttPayload.properties.data_id.split('/').pop()
  }};
}
```

The same `http.*` properties can also be written as fixed values in **Options > Properties** (for example `http.mqttAddPayload = "yes"`). When `http.mqttAddPayload` is `yes`, the raw message is stored as an extra file named after the target file plus the extension set by `acquisition.payloadExtension` (default `.payload`).

## Options

All the `http.mqtt*` options (broker address, TLS, session, persistence, timeouts) are listed with their defaults in the [MQTT listing table of the HTTP/HTTPS transfer module](../transfer-modules/http.md#mqtt-listing). The `acquisition.*` options that control scheduling and de-duplication are in [Acquisition Directory](../host-directory/acquisition.md).

## Related

- [MQTT Overview](mqtt-overview.md)
- [Real-Time Data Dissemination with MQTT Broker](mqtt-dissemination.md)
- [WMO WIS2 Integration](wmo-wis2.md)
- [Acquisition](../use-cases/acquisition.md)
- [HTTP/HTTPS Transfer Module](../transfer-modules/http.md)
