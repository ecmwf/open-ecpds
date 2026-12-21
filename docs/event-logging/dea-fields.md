# DEA (Denied Access) Fields

The **DEA** event records authentication and authorisation failures within OpenECPDS.
These events are generated whenever a data user attempts to access OpenECPDS but is denied
due to insufficient permissions, invalid credentials, or failed authentication mechanisms
such as TOTP (Time-Based One-Time Password).

## Example

=== "Splunk (splunk.log)"

    ```text
    DEA;TimeStamp=2025-02-12 11:00:00.0;UserId=uid;Message=Maximum number of connections exceeded (20);Context=Using https on DataMover=my.mover.name.it from uid@my.host.it
    ```

=== "OpenTelemetry"

    Simplified Collector/backend representation, not the raw OTLP payload.
    See [Reading the examples](overview.md#reading-the-examples).

    ```json
    {
      "resource": {
        "service.name": "open-ecpds-master",
        "service.instance.id": "master.example.org"
      },
      "scope": {
        "name": "ecmwf.ecpds.operational-events"
      },
      "timestamp": "2025-02-12T11:00:00Z",
      "severityText": "INFO",
      "eventName": "ecpds.DEA",
      "body": "DEA",
      "attributes": {
        "ecpds.event.id": "c589192c-9247-48bf-aeb3-08ae2032e102",
        "ecpds.event.category": "DEA",
        "TimeStamp": "2025-02-12 11:00:00.0",
        "UserId": "uid",
        "Message": "Maximum number of connections exceeded (20)",
        "Context": "Using https on DataMover=my.mover.name.it from uid@my.host.it"
      }
    }
    ```

## Fields

| Field | Description |
|-------|-------------|
| **TimeStamp** | Time the Master records the denial. |
| **UserId** | Holds the identifier of the underlying data user. |
| **Message** | Error message providing details of the failure (see possible errors below). |
| **Context** | Captures both the method (e.g. ftp, https, sftp, s3, mqtt) and the source (e.g. Data Mover and hostname). |

## Possible errors

| Error | Description |
|-------|-------------|
| **Not found** | The requested data user does not exist. The user identifier may be wrong or the data user may have been deleted. |
| **Geolocation restriction** | Access to the requested resource is blocked based on the user's geographical location. May be enforced due to compliance, licensing agreements, or security policies that limit access to specific regions or countries. |
| **Disabled** | The data user account has been deactivated, due to administrative action or security reasons. |
| **External authentication failed** | The configured authentication provider rejected the credentials or was unavailable. |
| **Password authentication failed** | The provided password is incorrect — due to a typo or an attempted unauthorised access. |
| **Subscriber password authentication failed** | No active Self-Service subscriber matched the provided password. |
| **Password not set** | The administrator has not set a password for the data user, preventing password-based login. May occur when an account has been created but not yet configured. |
| **Maximum number of connections exceeded** | The message is followed by the connection count and a `[confirmed=N,pending=N]` breakdown. The number of simultaneous connections has reached the system-defined limit. Additional connection attempts are denied until existing connections are closed or the limit is increased. An FTP or FTPS client receives the reply `421 Maximum number of connections exceeded` (without the counts) and the connection is closed; it is not counted as a failed login. Often used to prevent server overload. |
| **Upload quota exceeded** | The user's upload volume over the configured period has reached its limit. The message gives the volume used, the limit and the period, e.g. `Upload quota exceeded (X of Y in the last Z)`. |
| **Download quota exceeded** | Same as above for downloads. |
| **No associated Destinations** | The data user does not have any configured destinations. May indicate a misconfiguration or an incomplete setup. |
| **No associated Permissions** | The data user lacks the required permissions to perform any action once logged in. May indicate a misconfiguration or an incomplete setup. |

These logs can be used for security monitoring, auditing, and troubleshooting
access-related issues within OpenECPDS.

## Related

- [Event Logging overview](overview.md)
- [Data Portal](../use-cases/data-portal.md)
- [INH fields](inh-fields.md)
