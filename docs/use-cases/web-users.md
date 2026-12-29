# Web Users

A **Web User** (internally `ECUser`) is an account that grants access to the **Monitoring Interface** — the browser-based management console at the root URL of the Monitor. Web Users are independent of Data Users (Data Portal accounts) and are managed under Monitor → Access Control → Web Users (`/do/user/user`).

---

## Core concepts

### What a Web User controls

| Attribute | Purpose |
|---|---|
| **Web Login** | Unique identifier used as the username when logging in (e.g. `jsmith`) |
| **Password** | Local password used for sign-in when no external provider is active, and for operations requiring local reauthentication |
| **Enabled** | Whether the account is active. Disabled users cannot log in |
| **Comment** | Free-text description to identify the account (e.g. full name or team) |
| **Categories** | Access-control groups that determine which Destinations and UI pages the user can access |
| **Properties** | Fine-grained `monitor.*` options — see [Web User Options](../concepts/web-user-options.md) |

### Categories

**Web Categories** are the access-control mechanism for Web Users. A Web Category is a named group of
**Web Resources**. Each Web Resource is a URL path of the Monitor (for example `/do/transfer/destination/MYDEST`).
A Web User can open a page only if one of the user's Web Categories contains a Resource that covers that page.

A Web User can belong to several categories. Permissions are **additive**: the user can open the union of all
Resources of all their categories. A user with no category cannot open any page.

Two kinds of categories exist:

- **General categories** (for example `monitoring`, `transfers`, `mstate`, `operations`, `administrator`) give access to
  groups of pages.
- **Destination categories**, named `<destination name> operations`. OpenECPDS creates one automatically when a
  Destination is created and removes it when the Destination is deleted. It gives access to the pages of that single
  Destination (details, operations, metadata and host status). Assign it to a Web User to let that user see and manage
  that Destination only.

### Resources

A **Web Resource** is a URL path pattern of the Monitor. Resources are assigned to Web Categories. For example, a
Resource can permit `/do/admin/` (all administration pages) or only `/do/monitoring/` (the monitoring pages).
Resources are listed under Monitor → Access Control → Web Resources.

---

## Managing Web Users

### Listing users (`/do/user/user`)

The user list shows all Web Users with their Enabled status, category memberships, and comment. Click any user to view their detail page.

### Creating a user

Open Monitor → Access Control → Web Users and click the **Create** (plus) button. The form asks for:

1. **Web Login** — unique identifier, letters and digits, with single dots allowed between them, at most 32 characters.
2. **Password** — use the *Generate* button for a secure random local password.
3. **Comment** — optional free text.
4. **Enabled** — tick it to allow the user to sign in.

Save the form. The page then shows the **Associated Web Categories** card, where you give the user access
(see [Giving access](#giving-access)). A user with no Web Category cannot open any page.

### Giving access

On the **Associated Web Categories** card of the user:

- Use the **Add** button, search for a category and click it to add it.
- Use the drop-down arrow next to **Add** to apply a preset: the *Admin Users* group (full administration) or
  the *Monitor Users* group (monitoring pages). A preset replaces the user's current categories by the preset ones.
  For a Monitor user, also add at least one `<destination> operations` category; the page warns you if none is assigned.
- Click the cross on a category chip to remove it.

### Editing a user

Navigate to `/do/user/user/edit/update_form/<login>`. Changes are saved on clicking **Save**. The page shows:

- The external-authentication state below the password field
- The **Associated Web Categories** card
- The **AI & API access** section (limits of the user's access tokens)
- The **Properties** section (`monitor.*` options)

### Viewing a user

The read-only view at `/do/user/user/<login>` shows the user's current configuration and category memberships.

---

## Authentication

### Password authentication

When no external authentication provider is configured, Web Users authenticate
with their **Web Login** and local password. New and changed passwords are stored
as salted hashes; see [Local account passwords](../administration/local-passwords.md).

The password can be set manually or generated using the *Generate* button. An
existing password cannot be displayed; leave the field blank to keep it unchanged.

### TOTP (Two-Factor Authentication)

When a Master authentication provider is configured, it validates credentials for
**all** Web Users and local passwords are not a login fallback. With no explicit
provider, `TOTP.active=true` selects the bundled ECMWF provider; an explicitly
configured provider can be active regardless of that flag.

The bundled ECMWF provider **auto-detects the credential type**:

- A credential of **exactly 6 or 8 digits** is treated as a **TOTP passcode** (one-time code from an authenticator app)
- Any other credential is treated as a **password**

| Configuration | Behaviour |
|---|---|
| No provider, `TOTP.active=false` | Web Users use local passwords |
| No explicit provider, `TOTP.active=true` | Web Users authenticate via the ECMWF provider |
| Explicit provider configured | Web Users authenticate via that provider, regardless of `TOTP.active` |

!!! warning "Global effect"
    A configured provider applies to **all** Web Users. Each user must be accepted
    by the provider as well as have an active local Web User record and permissions.

!!! info "Local passwords with external authentication"
    The **Password** field remains available and can be used for operations
    requiring local reauthentication. It does not provide a login fallback while
    the external provider is active.

For configuration details, see the [TOTP Authentication](../administration/totp.md) administration page.

---

## Web User Options

Web Users support a small set of `monitor.*` properties that customise their experience in the Monitoring UI and set the limits of their access tokens. These are set in the **Properties** section of the user's edit page; the limits of the access tokens also have fields in the **AI & API access** section of the edit page.

| Option | Default | Description |
|---|---|---|
| `monitor.shareFeedback` | `true` | Show or hide the **Share Feedback** button in the portal header for this user |
| `monitor.apiEnabled`, `monitor.apiMaxConcurrent`, `monitor.apiMaxActiveTokens`, `monitor.apiMaxTokenDays` | see reference | Allow access tokens (AI CLI and REST API) for this user and set its limits |

See [Web User Options](../concepts/web-user-options.md) for the full reference.

---

## Access Control Reference

### How permissions are resolved

1. The logged-in user's **Web Categories** are looked up.
2. The **Web Resources** of all these categories are combined.
3. The user can open every page whose URL is covered by one of these Resources.
4. If the URL of a request is not covered by any Resource of any of the user's categories, access is **denied**.

### Typical setup

| User role | Web Categories to assign |
|---|---|
| Read-only operator for some Destinations | The *Monitor Users* preset, plus one `<destination> operations` category per Destination |
| Operator of some Destinations | The `<destination> operations` categories of these Destinations, plus the general categories your site uses for the pages they need |
| Administrator | The *Admin Users* preset |

---

## Related

- [Users & Access Control](../monitor-ui/users.md) — UI overview of users, categories, policies, and resources
- [Web User Options](../concepts/web-user-options.md) — `monitor.*` property reference
- [TOTP Authentication](../administration/totp.md) — configuring TOTP for Web Users and Data Users
- [Data Users](data-users.md) — the Data Portal counterpart to Web Users
