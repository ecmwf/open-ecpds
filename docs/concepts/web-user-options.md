# Web User Options

!!! info
    These options customise the behaviour of the monitoring portal for individual **Web Users**.
    They are set in the user's **Properties** field in the monitoring interface
    (`/do/user/user/edit/update_form/<uid>`) using the `monitor.` prefix.

## Portal Appearance

| Option | Type | Default | Description |
|---|---|---|---|
| `monitor.shareFeedback` | Boolean | `true` | Control the visibility of the **Share Feedback** button in the portal header for this Web User. When set to `false`, the feedback button is hidden. The change takes effect on the user's next login |

## Access Tokens (AI CLI and REST API)

These options set the limits of the user's [access tokens](../mcp.md#limits-of-a-web-user). They apply
on the whole system, whichever Monitor the user comes through. `0` means that the Master default applies. Values
are written between quotes, like the other options. On the edit page of the Web User, the **AI & API access** fields
set the same four options and write them in the Properties for you; an empty field means the default.

| Option | Type | Default | Description |
|---|---|---|---|
| `monitor.apiEnabled` | Boolean | `true` | Set to `no` to refuse access tokens, the AI CLI and the REST API to this Web User: new tokens are refused and its existing tokens stop working (they are kept, and work again when set back to `yes`); the user can still revoke them on the Access tokens page |
| `monitor.apiMaxConcurrent` | Integer | `[OperationalApi] userMaxConcurrent` (`8`) | Calls of this user that run at the same time on the whole system, whichever Monitor and token they use. Over the limit a call waits a few seconds, then fails with `RATE_LIMITED` (HTTP `429`). At most `256` |
| `monitor.apiMaxActiveTokens` | Integer | `[OperationalApi] personalTokenMaxActive` (`10`) | Maximum active tokens of this user. At most `100` |
| `monitor.apiMaxTokenDays` | Integer | `[OperationalApi] personalTokenMaxDays` (`365`) | Longest lifetime of a token of this user, in days. At most `365` |

### Quick-start example

```properties
# Hide the feedback button for service accounts / automated users
monitor.shareFeedback = "no"

# A pipeline account that needs more parallel calls and year-long tokens
monitor.apiMaxConcurrent = "16"
monitor.apiMaxTokenDays = "365"
```

## Related

- [OpenECPDS Entities](entities.md) — Web Users, Categories, Resources
- [Data User Options](../use-cases/data-portal-user-options.md) — `portal.*` options for Data Portal users
