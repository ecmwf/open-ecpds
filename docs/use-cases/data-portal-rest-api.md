---
title: Data Portal REST Routes
---

# Data Portal REST Routes

The User Data Mover serves the [Data Portal](data-portal.md) over HTTPS. The same routes
that the web pages use can be called from scripts, so a Data User can list, search,
download, upload, delete and inspect files with `curl` or any HTTP client.

!!! note "Not the management API"
    These routes are served by the **Mover** under `/ecpds/data/…` and are used with
    **Data User** credentials. The [REST API](../rest-api.md) is a different interface: it
    is served by the Monitor/Master under `/ecpds/v1/…` and manages users, destinations and
    data files with API client credentials.

## Base URL

```
https://<data-mover>/ecpds/
```

Every path below is relative to this base. In the standalone image the Data Mover listens
on `https://localhost:7443/ecpds/` (see [Standalone](../getting-started/standalone.md)).

Use HTTPS. By default the Mover also answers over plain HTTP; set
`[HttpPlugin] checkControlChannelIsSecure=true` to refuse such requests with
`403 Forbidden: SSL required` (see
[Mover control channel security](../administration/mover-control-channel-security.md)).

## Authentication

| Method | Used by | Notes |
|--------|---------|-------|
| HTTP Basic | scripts, `curl` | The Data User name and password. A request without valid credentials gets `401 Unauthorized` with `WWW-Authenticate: Basic realm="Data User Credentials"`. |
| Portal session | the Data Portal pages | The login page sets a cookie; the pages use it for the `data/…` and `file/…` calls. |
| Open access | `home/<user>/…` | For a Data User whose Portal Service is `open-access`, the `home/<user>/…` routes need no credentials. |

See [Data Users](data-users.md) for the Portal Service modes and
[Data User Options](data-portal-user-options.md) for the `portal.*` options that limit what a
user can do (for example `portal.putPathPermRegex` for uploads). A user only sees the
destinations that the Master associates with them.

## Paths

A path starts with the destination, followed by the path of the file inside it, exactly as
shown in the Data Portal:

```
<destination>/<directory>/<file>
```

A destination can show a different name (the `incoming.rootdir` option); use the name shown in
the listing. For a destination that groups its files by date, the first directory level is the
date (for example `<destination>/2026-12-20/<file>`).

## Route summary

| Method | Path | Purpose |
|--------|------|---------|
| `GET` | `data/list/{path}` | List a directory: HTML, JSON, CSV or plain text |
| `HEAD` | `data/list/{path}` | Last modification of a directory |
| `GET` | `data/search/{destination}` | [Search the files by their metadata](#search-by-metadata) |
| `GET`, `HEAD` | `data/file/{path}` | [Download a file](#download) (byte ranges and ETags) |
| `POST` | `data/file/{path}` | [Upload a file](#upload) |
| `DELETE` | `data/file/{path}` | [Delete a file](#delete) |
| `OPTIONS` | `data/file/{path}` | Preflight for browsers |
| `GET`, `HEAD` | `file/{path}` | Browser-oriented download or listing of a path |
| `GET`, `HEAD`, `OPTIONS` | `home/<user>/{path}` | The same for the home of an open-access user |
| `GET` | `inspect/{scanner}/{encoded}` | [Inspect a file](#inspect-a-file) (also `home/<user>/inspect/…`) |
| `GET`, `HEAD` | `grib-pairs/{encoded}/…` | [GRIB indexes and paired files](#grib-indexes) (also `home/<user>/grib-pairs/…`) |

`file/{path}` returns the file for a file and a listing for a directory (the Data Portal page,
or a plain text list when the user has `portal.simpleList`). Prefer `data/file` and `data/list`
in scripts: their behaviour does not depend on a browser session.

The Mover serves other routes (`mover/…`, `master/…`, `aviso/…`, `register`, `login`). They are
not part of this interface: the first two are the internal
[control channel](../administration/mover-control-channel-security.md) between the Master and
the Movers, `aviso/…` is described under [Notifications](../notifications/aviso-acquisition.md).

## List

```bash
curl -u "$USER" -H "Accept: application/json" "https://<data-mover>/ecpds/data/list/"
curl -u "$USER" -H "Accept: application/json" "https://<data-mover>/ecpds/data/list/<destination>/<directory>/"
```

The format is chosen with the `Accept` header. Without one (or with `*/*`) the answer is the
HTML page.

| `Accept` | Result |
|----------|--------|
| `application/json` | A JSON array, one object per entry |
| `text/csv` | `name,size,time,directory` with a header line (RFC 4180 quoting) |
| `text/plain` | One name per line, with `/` after a directory |
| `text/html` | The Data Portal page |

A JSON entry has `name`, `size` (`null` for a directory), `time` (ISO-8601, UTC) and
`directory`. A file also has `destination`, `target`, `dataTransferId`, `dataFileId`,
`fileInstance` and `etag`, which identify the exact version of the file listed.

```json
[
  {"name": "accum_001day.tif", "size": 1043512, "time": "2026-12-19T00:00:00Z", "directory": false,
   "destination": "demo_noaa_cpc", "target": "accum_001day.tif", "dataTransferId": 163,
   "dataFileId": 163, "fileInstance": 0, "etag": "…"}
]
```

## Search by metadata

```
GET data/search/{destination}?q=<rules>&from=<date>&to=<date>&limit=<n>
```

Finds the files of one destination whose metadata (`stream`, `type`, `time`, `step` and any
other `key=value` the producer attached) match **all** the rules. The same search is available
in the Data Portal (**Metadata search**) and, with the same rules, in the Monitor destination
page.

| Parameter | Required | Description |
|-----------|----------|-------------|
| `{destination}` | yes | The destination, as shown in the listing |
| `q` | yes | The rules, separated by spaces (see below), at most 2048 characters |
| `from` | no | Start of the period: `yyyy-MM-dd`, an instant (`2026-12-20T00:00:00Z`) or milliseconds since the epoch. Default: seven days ago |
| `to` | no | End of the period. A date includes the whole day. Default: tomorrow |
| `limit` | no | Maximum number of files, the most recent first. Default 200 |

The period applies to the production time of the files (their time base, in UTC). It cannot be
longer than `[DataFileAccess] searchMaxDays` (31 days by default) and the answer holds at most
`[DataFileAccess] searchMaxResults` files (1000 by default); see the
[Master configuration](../configuration/master.md).

**Rules.** A rule is `meta.<name>` followed by an operator and a value, for example
`meta.type=fc`. Use `=`, `!=`, `>`, `>=`, `<` or `<=`. Quote a value that contains spaces
(`meta.stream="a b"`). At most eight rules can be given.

- `=` and `!=` ignore case and accept the wildcards `*` (any characters) and `?` (one
  character). A number also equals its zero-padded form: `meta.step=24` finds `024`.
- `>`, `>=`, `<` and `<=` compare numbers. A file whose value is not a number never matches.
- `!=` also matches the files that do not have the attribute.

```bash
curl -u "$USER" --get "https://<data-mover>/ecpds/data/search/<destination>" \
  --data-urlencode "q=meta.type=fc meta.step>=24 meta.step<=48" \
  --data-urlencode "from=2026-12-13" --data-urlencode "to=2026-12-20" --data-urlencode "limit=100"
```

```json
{
  "destination": "<destination>",
  "from": "2026-12-13T00:00:00Z",
  "to": "2026-12-21T00:00:00Z",
  "count": 1,
  "truncated": false,
  "files": [
    {"name": "accum_001day.tif", "path": "2026-12-19/accum_001day.tif", "size": 1043512,
     "time": "2026-12-19T08:30:12Z", "timeBase": "2026-12-19T00:00:00Z",
     "dataTransferId": 163, "dataFileId": 163, "etag": "…"}
  ]
}
```

`path` is relative to the destination and can be appended to `data/file/<destination>/` to
download the file. `truncated` is `true` when the answer was cut at `limit`: narrow the period
or the rules.

| Status | Meaning |
|--------|---------|
| `400` | A rule or a date is not valid, or the period is too long. The body says which rule or what is wrong, for example `Only '=' and '!=' allowed for the non numeric rule 'meta.step'` |
| `401`, `403` | Not authenticated, or the user has no `dir` permission or cannot list this destination |
| `404` | The destination does not exist or is not associated with the user |

## Download

```bash
curl -u "$USER" -O "https://<data-mover>/ecpds/data/file/<destination>/<path>"
curl -u "$USER" -r 0-1023 "https://<data-mover>/ecpds/data/file/<destination>/<path>"
```

- `Range: bytes=…` returns `206 Partial Content` with a `Content-Range` header; the answers
  carry `Accept-Ranges: bytes`. Several ranges can be requested.
- Every answer has an `ETag` that identifies the version of the file. Send it back as
  `If-Match` (or as the `etag` query parameter) to be sure to read that version: `412
  Precondition Failed` is returned when the file was replaced. `If-None-Match`,
  `If-Modified-Since` and `If-Unmodified-Since` give `304 Not Modified` when they apply.
- `HEAD` returns the same headers without the content.
- The user needs the `get` permission. When the download quota of the user is exceeded the
  answer is `429 Too Many Requests`. A file whose copy is not available yet (not retrieved, no
  Mover reachable) gets `503 Service Unavailable`.

## Upload

```bash
curl -u "$USER" -X POST -H "Content-Type: application/octet-stream" \
  --data-binary @forecast.grib "https://<data-mover>/ecpds/data/file/<destination>/<path>"
```

The body is the content of the file, sent with a `Content-Length` or with
`Transfer-Encoding: chunked`. The Data User needs the `put` permission, limited to the paths matching
`portal.putPathPermRegex` when it is set (see [Data User Options](data-portal-user-options.md)).
The answer is a text line with the identifier and the ETag of the new file:

```
Upload complete (id: 123456, ETag: …)
```

The upload follows the [Synchronous Push](data-portal.md#synchronous-push) workflow, including
the direct upload path when it is enabled.

## Delete

```bash
curl -u "$USER" -X DELETE "https://<data-mover>/ecpds/data/file/<destination>/<path>"
```

Returns `200 OK`, or `404 Not Found` if the file does not exist. The user needs the `delete`
permission.

## Inspect a file

```
GET inspect/{scanner}/{encoded}?from=<n>&count=<n>
```

Runs the [file inspector](data-portal.md#inspecting-files) on a file. `{scanner}` is the family
of the inspector (`grib`, `bufr`, `csv`, `netcdf`, `zarr`, `geojson`, `tiff`, …; the Inspector
Guide lists them) and `{encoded}` is the portal-relative path of the file encoded as UTF-8
Base64URL. `from` (default 1) and `count` (default 25, at most 1000) select the page of messages.
The answer is `application/x-ndjson`: one JSON event per line, streamed while the scan
progresses. A client can send `If-Match` with the ETag of the version it listed.

`429 Too Many Requests` is returned when the Mover is already running as many inspections as
`[Inspection] maxConcurrent` allows (8 by default), and `403` when the user has no access to the inspector.

## GRIB indexes

When the destination has `scheduler.gribIndex="yes"`, an index is kept for each acquired GRIB
file. `grib-pairs/{encoded}/latest` (with `{encoded}` as for the inspector) returns the links
to the latest index and to the paired GRIB; both can then be downloaded with `GET` and byte
ranges. See [Acquired GRIB index generations](data-portal.md#acquired-grib-index-generations).

## Status codes

| Status | Meaning |
|--------|---------|
| `200`, `206`, `304` | Success, partial content, not modified |
| `400` | A parameter is missing or not valid |
| `401` | Authentication is needed or failed |
| `403` | The user is not allowed to do this, or HTTPS is required |
| `404` | The destination, the file or the directory does not exist for this user |
| `412` | The requested version of the file is no longer available |
| `416` | The requested byte range cannot be served |
| `429` | A download quota or a concurrency limit is reached |
| `500` | An error in the Mover or the Master; the body gives the reason |
| `503` | The content is not available yet, or no Mover can serve it |

Errors are returned as plain text, except for a browser (the Data Portal session) which gets a
styled page.

## Related

- [Data Portal](data-portal.md) — the web interface, the inspector and the upload workflow
- [Data Users](data-users.md) and [Data User Options](data-portal-user-options.md)
- [REST API](../rest-api.md) — the management API (`/ecpds/v1/…`)
- [Mover control channel security](../administration/mover-control-channel-security.md)
