# Google Cloud Storage Transfer Module

!!! info
    All options use the `gcs.` prefix. Authentication uses a Google Cloud **Service Account**. The Host *Login* is used as the service account client ID and the Host *Password* as the private key ID. When the Host *Login* or *Password* is empty, the value of `gcs.clientId` or `gcs.privateKeyId` is used instead.
    Options are written one `key=value` pair per line in the Host's option editor (see [Option syntax](index.md#option-syntax) for the notation of durations, byte sizes and booleans). The module also accepts the [ECtrans common options](ectrans.md) (`ectrans.*`).

## Minimal configuration

**Required:** the service account fields `gcs.projectId`, `gcs.clientEmail` and `gcs.privateKey`, plus the client ID
and private key ID (either in the Host *Login* and *Password* or in `gcs.clientId` and `gcs.privateKeyId`), and the
bucket (set with `gcs.bucketName` or taken from the Host *Directory*, see [Bucket selection](#bucket-selection)). The Host's **Transfer Method** must use the `gcs` module. The
full example is in [Service Account credentials](#service-account-credentials); everything else has a default.

## Connection

### Endpoint & URL

The module always connects to the Google Cloud Storage service (`storage.googleapis.com`) through the Google client library. The three options below do not change the address that is contacted: they only build the URL that appears in the log, in the connection error message and in the delivery trace.

| Option | Default | Description |
| --- | --- | --- |
| `gcs.url` | *scheme://host:port* | URL shown in the log and in the delivery trace. When unset, it is built from `gcs.scheme`, the Host name and `gcs.port` (the port is omitted when it is `80`). When set, the Host map location is not derived from `gcs.bucketLocation` |
| `gcs.scheme` | `http` | URL scheme (`http` or `https`) used to build the displayed URL when `gcs.url` is not set. |
| `gcs.port` | `443` | TCP port used to build the displayed URL when `gcs.url` is not set |

### TLS / SSL

| Option | Default | Description |
| --- | --- | --- |
| `gcs.protocol` | `TLS` | Java SSL/TLS protocol name (for example `TLS`, `TLSv1.2`, `TLSv1.3`) |
| `gcs.sslValidation` | `false` | `true` = validate the server TLS certificate. `false` = accept any certificate. Set it to `true` for production |

### Quick-start examples

```properties
gcs.sslValidation = "yes"
gcs.protocol = "TLSv1.3"
```

## Service Account

### Service Account credentials

GCS authentication requires a Service Account JSON key. The JSON file itself is not uploaded: copy the individual fields into the options below:

| Option | JSON field | Description |
| --- | --- | --- |
| `gcs.projectId` | `project_id` | GCP project ID |
| `gcs.clientId` | `client_id` | Service account client ID. Used only when the Host *Login* is empty |
| `gcs.clientEmail` | `client_email` | Service account email address |
| `gcs.privateKeyId` | `private_key_id` | Private key ID. Used only when the Host *Password* is empty |
| `gcs.privateKey` | `private_key` | RSA private key in PKCS8 PEM format (paste the full key block) |

!!! warning
    The `gcs.privateKey` value contains the full PEM block including newlines. Paste it exactly as it appears in the service account JSON file, replacing literal `\n` sequences with actual newlines.

### Quick-start example

```properties
gcs.projectId = "my-gcp-project"
gcs.clientEmail = "ecpds@my-gcp-project.iam.gserviceaccount.com"
gcs.clientId = "123456789012345678901"
gcs.privateKeyId = "abcdef1234567890"
gcs.privateKey = "-----BEGIN RSA PRIVATE KEY-----
MIIEo...
-----END RSA PRIVATE KEY-----"
```

## Bucket

### Bucket selection

The bucket name is the first path component of the Host *Directory* field, or it can be set explicitly here. The option overrides the value taken from the Directory.

| Option | Default | Description |
| --- | --- | --- |
| `gcs.bucketName` | *from Directory* | Fixed bucket name for all transfers. When set, all objects are placed in this bucket. |
| `gcs.prefix` | *empty* | Path prefix prepended to every object key inside the bucket (e.g. `data/incoming/`) |
| `gcs.allowEmptyBucketName` | `false` | Allow operations without a bucket name. The whole path is then used as the object name |

### Bucket creation

| Option | Default | Description |
| --- | --- | --- |
| `gcs.mkBucket` | `false` | Create the bucket if it does not exist when the module connects |
| `gcs.bucketLocation` | *empty* | GCS region / location for auto-created buckets (e.g. `EU`, `us-central1`); when configured, it is also used as the host's approximate map location |

### Listing ownership

| Option | Default | Description |
| --- | --- | --- |
| `gcs.ftpuser` | *owner reported by GCS* | Owner user name shown in generated directory listing entries |
| `gcs.ftpgroup` | *owner reported by GCS* | Owner group name shown in generated directory listing entries |

### Quick-start examples

```properties
gcs.bucketName = "my-data-bucket"
gcs.prefix = "ecpds/incoming/"
```

```properties
gcs.bucketName = "auto-created-bucket"
gcs.mkBucket = "yes"
gcs.bucketLocation = "EU"
```

## Transfer

### Upload chunk size

GCS uploads use a resumable upload protocol. The `gcs.chunkSize` controls how much data is buffered and sent per HTTP request. The value must be a multiple of 256 KiB (a different value is rounded down). Larger chunks reduce request overhead but use more memory.

| Option | Default | Description |
| --- | --- | --- |
| `gcs.chunkSize` | *library default* | Upload chunk size as a byte size value (for example `8m`, `32m`). The value is rounded down to a multiple of `256k`, with a minimum of `256k`. When the rounded value is above `50m`, the upload is rejected with an error. When unset, the Google client library default is used |

### Quick-start examples

```properties
gcs.chunkSize = "32m"
```

```properties
gcs.bucketName = "streaming-bucket"
gcs.prefix = "live/"
```

### Parallel composite upload

For large files, GCS supports splitting an upload into parts that are uploaded concurrently as temporary objects, then combined server-side into the final object (Google's "parallel composite upload", the same mechanism used by `gsutil -o GSUtil:parallel_composite_upload_threshold`). This can significantly reduce upload time on high-bandwidth links, at the cost of extra (short-lived) objects and API calls during the upload.

| Option | Default | Description |
| --- | --- | --- |
| `gcs.parallelUpload` | `false` | Enables parallel composite upload. When `false`, each file is uploaded as a single object in one stream |
| `gcs.parallelUploadNumThreads` | `0` | Number of threads used to upload parts concurrently. `0` lets the Google client library manage its own thread pool. Only used when `gcs.parallelUpload` is enabled |
| `gcs.parallelUploadPartSize` | *library default (16 MB)* | Size of each part uploaded concurrently, as a byte size value (e.g. `16m`, `32m`). Only used when `gcs.parallelUpload` is enabled. |
| `gcs.parallelUploadPartMaxAge` | *not set* | When set (for example `2d`), OpenECPDS makes sure the bucket has an Object Lifecycle rule that deletes any object whose name ends with `.part` once it is older than this duration (GCS rules work in whole days: the duration is rounded up to the next day, with a minimum of 1 day). The rule is added when OpenECPDS creates the bucket (`gcs.mkBucket`) and, with `gcs.parallelUploadPartCleanupExistingBucket`, to an existing bucket. It is only managed when `gcs.bucketName` is set, as a safety net against parts left behind by an interrupted transfer. When not set, OpenECPDS does not add or change any lifecycle rule |
| `gcs.parallelUploadPartCleanupExistingBucket` | `false` | Whether the `.part` cleanup lifecycle rule (see `gcs.parallelUploadPartMaxAge`) is also applied to a bucket that already exists (not created by OpenECPDS). Disabled by default so OpenECPDS never silently mutates a bucket's lifecycle configuration unless explicitly told to. |

!!! note
    Composite objects only expose a CRC32C checksum (no MD5). This has no impact on OpenECPDS, which does not rely on GCS-side MD5 hashes for verification.

!!! warning "Stray `.part` objects on an interrupted transfer"
    The GCS client library only deletes the temporary `.part` objects as part of its own graceful compose/close sequence. If the transfer process is killed, the connection is dropped hard, or the cleanup call itself fails (e.g. correlated network issue), some `.part` objects can be left behind permanently — Google Cloud Storage does not expire them on its own. Google's own documentation for parallel composite uploads recommends configuring a bucket lifecycle rule as a safety net; set `gcs.parallelUploadPartMaxAge` to have OpenECPDS manage that rule automatically (and `gcs.parallelUploadPartCleanupExistingBucket` if the bucket already exists and wasn't created by OpenECPDS).

### Quick-start examples

```properties
gcs.parallelUpload = "yes"
gcs.parallelUploadNumThreads = "8"
gcs.parallelUploadPartSize = "32m"
gcs.parallelUploadPartMaxAge = "2d"
```

### Object naming

GCS object names are derived from the remote file path. If `gcs.bucketName` is set, the object name is `{prefix}{filename}`. Otherwise, the first path component is used as the bucket name and the remainder as the object key.

## Delivery trace

Each failed attempt records a bounded **delivery trace** (host option
`ectrans.trace`: `failures` by default, `all`, `off`): the connection settings
(endpoint, bucket, project), every HTTP request of the Google client with its
method, the target (host and path, without the query), the status, the time it
took and the response headers that help to diagnose (`server`, `retry-after`,
`location`, `x-guploader-uploadid`, `x-goog-request-id`), the retries, and for a
failure the cause with the Google error code and reason. The bearer token, the
private key and the key identifier are never recorded, and the service account
login is not shown. It is stored for 14 days, shown on the Monitor data transfer
page and read with the MCP tool `ecpds_get_delivery_trace`.

## Related

- [Transfer Modules overview](index.md)
- [Object Storage](../concepts/object-storage.md)
