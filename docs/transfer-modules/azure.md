# Azure Blob Storage Transfer Module

!!! info
    All options use the `azure.` prefix. Options are written one `key=value` pair per line in the Host's option editor (see [Option syntax](index.md#option-syntax) for the notation of durations, byte sizes and booleans). The module also accepts the [ECtrans common options](ectrans.md) (`ectrans.*`).
    Four authentication modes are supported: **Shared Key** (host Login/Password = account name/key), **SAS Token** (`azure.sasUrl` + `azure.sasSubscriptionKey`), **Managed Identity** (`azure.userAssignedClientId`) and a **Microsoft Entra ID service principal** (`azure.tenantId`). Prefer a SAS token or a service principal limited to one container over the account key, which gives access to the whole storage account.

## Minimal configuration

**Required:** one authentication mode (see [Authentication](#authentication)) and a container. The simplest setup is
Shared Key: set the Host *Login* to the storage account name and the Host *Password* to the account key, then name the
container in **Options → Properties**:

```properties
azure.containerName = "ecpds-data"
```

The Host's **Transfer Method** must use the `azure` module. Every other `azure.*` option has a default. Instead of
`azure.containerName`, the container can be embedded in the path (see the container naming rules below).

## Connection

### Endpoint URL

By default the module constructs the endpoint as `{scheme}://{host}:{port}` using the host record. Use `azure.url` to override with a full URL (for example the Azurite emulator or the endpoint of a sovereign cloud).

| Option | Default | Description |
| --- | --- | --- |
| `azure.url` | *scheme://host:port* | Full endpoint URL override (e.g. `http://127.0.0.1:10000/devstoreaccount1` for Azurite) |
| `azure.scheme` | `https` | URL scheme (`https` for production, `http` for local emulator) |
| `azure.port` | `443` | TCP port used to build the endpoint URL when `azure.url` is not set (the port is omitted from the URL when it is `80`) |
| `azure.region` | *empty* | Optional Azure region used to place the host approximately on maps; does not change the storage endpoint |

### Quick-start examples

```properties
azure.scheme = "https"
azure.port = "443"
```

```properties
azure.url = "http://127.0.0.1:10000/devstoreaccount1"
azure.scheme = "http"
```

## Authentication

### Mode 1 — Shared Key (Storage Account Key)

The simplest method. Set the Host *Login* to the storage account name and *Password* to the account key (base64-encoded). This is the default when no SAS URL or Managed Identity is configured.

| Field | Value |
| --- | --- |
| Host *Login* | Storage account name (e.g. `myaccount`) |
| Host *Password* | Storage account key (base64 string from Azure portal) |

### Mode 2 — SAS Token (via API gateway)

Obtain a Shared Access Signature token from a REST endpoint on each connection. Useful when tokens are managed centrally or expire frequently.

| Option | Default | Description |
| --- | --- | --- |
| `azure.sasUrl` | *empty* | URL of the SAS token endpoint (GET request returns the token) |
| `azure.sasSubscriptionKey` | *empty* | Value sent as the `Ocp-Apim-Subscription-Key` header on the SAS token request |

!!! warning
    Both `azure.sasUrl` and `azure.sasSubscriptionKey` must be set together. If either is empty, the module falls through to Shared Key or Managed Identity.

**The token endpoint.** ECPDS sends `GET {azure.sasUrl}` with the header `Ocp-Apim-Subscription-Key: {azure.sasSubscriptionKey}` (15 s to connect, 30 s to answer) and expects a `200` with a JSON body such as `{"token": "sv=2024-11-04&spr=https&se=2026-12-20T10%3A00%3A00Z&sp=cw&sr=c&sig=..."}`. A leading `?` is accepted. Any other answer fails the connection with a message naming the cause.

**Renewal.** ECPDS asks the endpoint for a token each time it creates an Azure client. The transfers that run at the same time with the same settings share one client, which is dropped when its last transfer ends. The `se` (expiry) parameter of the token is read, and a shared client whose token expires within 5 minutes is replaced for the next transfers, so a busy host does not keep using an expired token. Issue tokens that stay valid longer than your longest transfer.

**Recommended token.** Issue a *user-delegation* SAS (signed with a Microsoft Entra ID key, so it can be revoked by removing the role or the delegation key) rather than an account-key SAS, limited to the one container (`sr=c`), with only the rights needed (create and write, `sp=cw`; add read and list if `azure.ignoreCheck` is `false` or listings are used), `spr=https` and a short expiry (`se`).

### Mode 3 — Managed Identity

Use an Azure user-assigned managed identity. No passwords stored in the host record. Requires the Data Mover to run in Azure (a virtual machine, Azure Kubernetes Service or Azure App Service) with the identity assigned to it.

| Option | Default | Description |
| --- | --- | --- |
| `azure.userAssignedClientId` | *empty* | Client ID of the user-assigned managed identity. Managed Identity authentication is used when this option is set, `azure.tenantId` is empty, the Host *Login* and *Password* are not both set, and the SAS options are not both set (see [Auth priority](#auth-priority)). |

### Mode 4 — Microsoft Entra ID service principal

Authenticate as an application registered in Microsoft Entra ID, with a client secret or a certificate. Give the application only the role it needs (for example *Storage Blob Data Contributor*) on the one container, and rotate or revoke its secret on your side.

| Field or option | Default | Description |
| --- | --- | --- |
| `azure.tenantId` | *empty* | Directory (tenant) ID. When set, the service principal is used (Shared Key, SAS and Managed Identity are ignored). |
| Host *Login* | | Application (client) ID |
| Host *Password* | | Client secret. With a PFX certificate: the password of the file, if it has one. |
| `azure.clientCertificate` | *empty* | Path of a PEM (private key and certificate) or PFX/PKCS12 (`.pfx`, `.p12`) file on the Data Mover, used instead of the client secret |
| `azure.authorityHost` | *public cloud* | Microsoft Entra ID login endpoint of a sovereign cloud (for example `https://login.microsoftonline.us`) |

The token is requested for the storage scope and renewed by the Azure library. No account key is needed: the storage account can then have shared-key access disabled.

### Auth priority

1. If **tenantId** is set → **Service principal**
2. Else if **Login + Password** (account name + key) are both set → **Shared Key**
3. Else if **sasUrl + sasSubscriptionKey** are both set → **SAS Token**
4. Else if **userAssignedClientId** is set → **Managed Identity**

### Quick-start examples

```properties
azure.sasUrl = "https://apim.example.com/storage/sas"
azure.sasSubscriptionKey = "abc123key"
```

```properties
azure.userAssignedClientId = "xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx"
```

```properties
azure.tenantId = "xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx"
azure.containerName = "ecpds-data"
```

The host *Login* is then the application (client) ID and the *Password* its client secret. With a certificate, add `azure.clientCertificate = "/usr/local/ecpds/mover/etc/azure-app.pem"` and leave the *Password* empty.

## Container

### Container selection

The container name can be embedded in the URL path (`user:pass@host/containerName`) or set explicitly. If both are present, the option value takes precedence.

| Option | Default | Description |
| --- | --- | --- |
| `azure.containerName` | *from URL path* | Fixed container name for all transfers. When set, all blobs are placed in this container. |
| `azure.mkContainer` | `false` | Automatically create the container if it does not exist |

### Listing ownership

| Option | Default | Description |
| --- | --- | --- |
| `azure.ftpuser` | *storage account name* | Owner user name shown in generated directory listing entries |
| `azure.ftpgroup` | *storage account name* | Owner group name shown in generated directory listing entries |

### Quick-start example

```properties
azure.containerName = "ecpds-data"
azure.mkContainer = "yes"
```

## Transfer

### Upload strategy

Small files (below `azure.multipartSize`) are uploaded in a single PUT. Larger files use block-blob parallel upload with configurable block size and concurrency.

| Option | Default | Description |
| --- | --- | --- |
| `azure.multipartSize` | `256m` | Files at or above this size use parallel block upload; smaller files use a single PUT |
| `azure.blockSize` | `10k` | Size of each block in a parallel block-blob upload (for example `4m`, `100m`) |
| `azure.numBuffers` | `5` | Maximum number of concurrent block upload buffers (parallelism) |
| `azure.chunkSize` | `0` (disabled) | Size of the chunks used to read the input stream into the upload (`0` = no extra buffering). Leave it at `0` unless advised otherwise |

!!! info "Memory usage"
    Peak memory per transfer for files at or above `azure.multipartSize` (or of unknown size) is
    `numBuffers × blockSize` (e.g. defaults: 5 × 10 KB ≈ **50 KB**; the high-throughput example
    below: 10 × 4 MB = **40 MB**). Smaller files use a single synchronous PUT that streams directly
    with negligible memory overhead — unlike the S3 module, Azure has no full-buffering option and
    no chunked-encoding memory multiplier.

!!! tip "Memory Estimator"
    Open the host's edit page and click the **Memory Estimator** button in the *Options* panel
    (S3 and Azure hosts only) to compute these peaks live for the `azure.*` properties currently in
    the editor (including unsaved edits), across a range of file sizes.

### Integrity & overwrite

| Option | Default | Description |
| --- | --- | --- |
| `azure.overwrite` | `true` | Overwrite existing blobs. Set to `false` to fail if the blob already exists. |
| `azure.ignoreDelete` | `true` | `true` = do not delete an existing blob before the upload (the upload itself replaces it when `azure.overwrite` is `true`). `false` = delete the existing blob first, and fail the transfer if that delete fails |
| `azure.ignoreCheck` | `true` | `true` = skip the check after the upload. `false` = read the blob properties after the upload and fail when the blob size differs from the number of bytes sent, or when the blob reports a Content-MD5 that differs from the expected checksum |
| `azure.useMD5` | `false` | Compute the MD5 checksum of the data while it is uploaded. It is compared with the Content-MD5 reported by the blob only when `azure.ignoreCheck` is `false` and the blob reports one |

### Quick-start examples

```properties
azure.multipartSize = "64m"
azure.blockSize = "4m"
azure.numBuffers = "10"
azure.overwrite = "yes"
```

```properties
azure.ignoreDelete = "no"
azure.ignoreCheck = "no"
azure.useMD5 = "yes"
```

## Delivery trace

Each failed attempt records a bounded **delivery trace** (host option
`ectrans.trace`: `failures` by default, `all`, `off`): the connection settings
(endpoint, container and the authentication method in use: shared key, SAS,
Entra ID or managed identity) and every HTTP request of the Azure client,
retries included, with its method, the target (host and path: the query string
is never recorded because it holds the SAS token), the status, the time it took
and the `x-ms-error-code` (for example `AuthorizationFailure`, `BlobNotFound`,
`ServerBusy`), the `x-ms-request-id` that Microsoft support asks for and the
`retry-after` delay. The account key, the SAS token, the signature and the
login are never recorded. It is stored for 14 days, shown on the Monitor data
transfer page and read with the MCP tool `ecpds_get_delivery_trace`.

## Related

- [Transfer Modules overview](index.md)
- [Object Storage](../concepts/object-storage.md)
