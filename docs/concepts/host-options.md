# Host Options

Host options are `key=value` lines written in the **Properties** field of the Host editor
(Monitor → Hosts → edit a Host). Each option has a prefix that tells where it applies.

!!! info
    This page covers the options with the `ecpds.`, `master.`, `proxy.` and `upload.`
    prefixes. Other prefixes are described on their own pages:

    | Prefix | Applies to | Where it is described |
    |---|---|---|
    | `ectrans.` and the module prefixes (`ftp.`, `sftp.`, `ftps.`, `http.`, `webdav.`, `s3.`, `azure.`, `gcs.`, `fdb.`, `ecauth.` ...) | The connection made by the Transfer Module of the Host | [ECtrans common options](../transfer-modules/ectrans.md) and the [Transfer Modules](../transfer-modules/index.md) pages |
    | `acquisition.` and `retrieval.` | Acquisition Hosts (file selection and download) | [Acquisition options](../use-cases/acquisition-options.md) |

    A value that is left empty, or an option that is not set, uses the default shown in the
    tables below.

## `ecpds.*` — Data Mover Allocation

These options select which OpenECPDS Data Movers should handle a given type of transfer.
Each option accepts a value spanning multiple lines. When an option is empty, the
Master chooses the Data Movers itself (see [Data Mover allocation](../architecture/datamover-allocation.md)). Every line uses this format:

```text
({operator} transferGroupName) mover1,mover2,...
```

`transferGroupName` is the name of a Transfer Group and `mover1,mover2,...` is the list of
Data Mover names to use when the condition is true. Supported operators are `==` (the group
name is equal), `!=` (not equal), `.=` (the group name starts with the text) and `=.` (the
group name ends with the text).
The first line that matches the Transfer Group is used. One of its Data Movers is picked at
random among those that are enabled and connected to the Master. If no listed Data Mover is available, the Data Mover chosen by the normal allocation is used. Names may contain letters,
digits, `.` and `-`.

| Option | Type | Default | Description |
|---|---|---|---|
| `ecpds.moverListForSource` | Multi-line rule set | *none* | Select the list of data movers to use when downloading source files |
| `ecpds.moverListForBackup` | Multi-line rule set | *none* | Select the list of data movers to use when backing up a destination (see [Backup hosts](host-types.md#backup)) |
| `ecpds.moverListForProcessing` | Multi-line rule set | *none* | Select the list of data movers to use when disseminating, retrieving data through acquisition, and generating network reports |

### Quick-start example

```properties
ecpds.moverListForSource = "
  (== internet) ecpds-dm1,ecpds-dm2
  (== rmdcn) ecpds-dm3
"

ecpds.moverListForProcessing = "
  (.= prod) ecpds-dm4,ecpds-dm5
"
```

## `master.*` — Virtual FTP Access

| Option | Type | Default | Description |
|---|---|---|---|
| `master.homeDir` | Path | *host default* | Home directory exposed when accessing this host through the master's virtual FTP server. This is especially useful for acquisition hosts containing multiple directories |

### Quick-start example

```properties
master.homeDir = "/incoming/research"
```

## `proxy.*` — Continental Data Mover / Proxy

These options apply when a host uses a Continental Data Mover or proxy path.

| Option | Type | Default | Description |
|---|---|---|---|
| `proxy.httpMoverUrl` | URL | *selected mover URL* | Alternative HTTP URL for the data mover used by the Continental Data Mover to report its activity. Useful when only one mover is reachable from the continental side |
| `proxy.httpProxyUrl` | URL | *none* | HTTP proxy URL to use when connecting to the Continental Data Mover |
| `proxy.modulo` | Integer | `3` | After unsuccessful transmissions on the Continental Data Mover, retry locally once every `proxy.modulo` attempts |
| `proxy.root` | String | *none* | The Continental Data Mover's own `[Login]` `root` setting (falls back to its `hostName` if `root` isn't set there). Required so the Master Server can tell which Continental Data Mover this Proxy Host points to — used for its "Live ECPDS Earth" marker (shown persistently, even with no current traffic) and for shifting a dissemination arc to start from the Continental Data Mover once a file is sent from there. If left empty and this is the only enabled Proxy Host, its own address is used instead since there is no other candidate; with more than one enabled Proxy Host, this must be set on each one or the unconfigured ones simply won't get a marker |
| `proxy.timeout` | Duration | `10s` | Connection timeout for the Continental Data Mover HTTP URL |
| `proxy.useDestinationFilter` | Boolean | *disabled* | Reuse the destination's compression method, `ectrans.filterpattern` and `ectrans.filterMinimumSize` settings for replication to Proxy Movers |

### Quick-start example

```properties
proxy.httpMoverUrl = "https://dm-west.example.org:8443/openecpds"
proxy.httpProxyUrl = "http://proxy.example.org:3128"
proxy.modulo = "5"
proxy.root = "ecpds-ny-dm3-green"
proxy.timeout = "30s"
proxy.useDestinationFilter = "yes"
```

## `upload.*` — Upload Rate Control (Dissemination Hosts)

These options control dissemination upload rates and slow-transfer handling.

| Option | Type | Default | Description |
|---|---|---|---|
| `upload.interruptSlow` | Boolean | *disabled* | Terminate slow data transmissions when `upload.maximumDuration` is reached or the transfer falls below `upload.minimumRate` |
| `upload.maximumDuration` | Duration | `10m` | Maximum duration checked during data transmission when `upload.interruptSlow` is enabled |
| `upload.minimumDuration` | Duration | `1m` | Interval before checking the transfer rate when `upload.interruptSlow` is enabled |
| `upload.minimumRate` | ByteRate | `2359296` bytes/s | Minimum rate allowed for a data transmission |
| `upload.rateThrottling` | ByteRate | *none* | Maximum rate allowed for a data transmission |

### Quick-start example

```properties
upload.minimumDuration = "2m"
upload.maximumDuration = "30m"
upload.minimumRate = "500KB"
upload.rateThrottling = "20MB"
upload.interruptSlow = "yes"
```

## Related

- [ECtrans common options](../transfer-modules/ectrans.md)
- [Acquisition options](../use-cases/acquisition-options.md)
- [OpenECPDS entities](../concepts/entities.md)
- [Continental Data Movers](../architecture/continental-data-movers.md)
