# WebDAV Transfer Module

The `webdav` module transfers files to and from remote WebDAV servers (RFC 4918). It supports HTTPS and HTTP, optional write locking, automatic parent-directory creation, and configurable TLS versions. All options use the `webdav.` prefix and are written one `key=value` pair per line in the Host's option editor (see [Option syntax](index.md#option-syntax) for the notation of durations and booleans).

## Delivery trace

Each failed attempt records a bounded **delivery trace** (host option
`ectrans.trace`: `failures` by default, `all`, `off`): every request the module
sends, (PUT, MKCOL, PROPFIND, LOCK...), including each redirect and authentication round, with the method,
the target (the query string is replaced by `?...` because it can carry a token),
the status, the time it took and the response headers that help to diagnose
(`server`, the redirect `location` without its query, `retry-after`,
`content-length`, request identifiers such as `x-request-id`, and only the
**scheme** of a `www-authenticate` challenge). It also records the connection
endpoints and, for HTTPS, the TLS protocol, cipher suite and server certificate
subject, and the cause of a request that failed before an answer (connection
refused, timeout, handshake failure). No request header, credential or cookie is
recorded. It is stored for 14 days, shown on the Monitor data transfer page and
read with the MCP tool `ecpds_get_delivery_trace`.

## Connection

```properties
webdav.scheme = "https"          # https (default) or http
webdav.port = "443"              # remote port (default 443, also for http)
webdav.username = "myuser"       # login for HTTP Basic authentication
webdav.password = "secret"       # password for HTTP Basic authentication
webdav.path = "/webdav/data"     # base path prepended to every resource URL
webdav.sslValidation = "false"   # set true to enforce certificate validation (default: false)
webdav.proxy = "proxy.example.com:3128"  # optional HTTP proxy
```

## Timeouts

```properties
webdav.connectTimeout = "30s"     # connection timeout (default 30 s)
webdav.socketTimeout = "300s"    # maximum wait for a server response (default 300 s)
```

## TLS protocols

```properties
webdav.supportedProtocols = "TLSv1.2,TLSv1.3"   # restrict accepted TLS versions (default: TLSv1 to TLSv1.3)
```

## Write locking (RFC 4918)

When `useLock` is enabled, the module sends a `LOCK` request before each upload and `UNLOCK` after, preventing concurrent writes from other clients.

```properties
webdav.useLock = "true"          # enable exclusive write locking
webdav.lockTimeout = "300"       # lock duration in seconds (0 = infinite)
webdav.lockOwner = "ecpds"       # owner string recorded in the lock
```

## Directory creation

```properties
webdav.mkdirs = "true"           # create missing parent directories after an HTTP 409 answer (default: true)
```

## Full option reference

| Option | Type | Default | Description |
|--------|------|---------|-------------|
| `webdav.scheme` | String | `https` | URL scheme: `https` or `http` |
| `webdav.port` | Integer | `443` | Remote TCP port. The default does not change with the scheme: set `80` (or the server's port) explicitly when `webdav.scheme` is `http` |
| `webdav.username` | String | *none* | Login for HTTP Basic authentication. This is the only source of the login: when it is not set, no credentials are sent |
| `webdav.password` | String | *none* | Password for HTTP Basic authentication. This is the only source of the password |
| `webdav.path` | String | `/` | Base path prepended to every resource URL |
| `webdav.sslValidation` | Boolean | `false` | `true` = validate the server certificate and check that it matches the host name. `false` = accept any certificate |
| `webdav.supportedProtocols` | List | `TLSv1,TLSv1.1,TLSv1.2,TLSv1.3` | Comma-separated TLS versions that may be negotiated, for example `TLSv1.2,TLSv1.3` |
| `webdav.proxy` | String | *none* | HTTP proxy in `host:port` format, for example `proxy.example.com:3128`. When unset, the module connects directly |
| `webdav.connectTimeout` | Duration | `30s` | Maximum time to open the connection (for example `30s` or `PT30S`) |
| `webdav.socketTimeout` | Duration | `300s` | Maximum time to wait for a response from the server |
| `webdav.useLock` | Boolean | `false` | Request an exclusive write lock (RFC 4918) before each upload and release it afterwards |
| `webdav.lockTimeout` | Long | `300` | Lock duration in seconds. `0` or less asks the server for an infinite lock. Only used when `webdav.useLock` is `true` |
| `webdav.lockOwner` | String | `ecpds` | Owner name recorded in the lock request |
| `webdav.mkdirs` | Boolean | `true` | When an upload is refused with HTTP status 409 (a parent directory is missing), create the missing parent directories with `MKCOL` and try the upload once more |

The host name is the part of the Transfer Method result before the first `/` (the template `$msuser[host]` gives the
Host's *Host* field). Because the credentials are read only from `webdav.username` and `webdav.password`, set both
options on the Host when the server requires authentication. The module also accepts the
[ECtrans common options](ectrans.md) (`ectrans.*`).

## Complete example

```properties
webdav.scheme = "https"
webdav.port = "443"
webdav.username = "feed"
webdav.password = "change-me"
webdav.path = "/remote.php/dav/files/feed"
webdav.sslValidation = "true"
webdav.supportedProtocols = "TLSv1.2,TLSv1.3"
webdav.connectTimeout = "30s"
webdav.socketTimeout = "5m"
webdav.useLock = "true"
webdav.lockTimeout = "300"
webdav.mkdirs = "true"
```
