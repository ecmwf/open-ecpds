# Test Transfer Module

!!! info
    The **Test** module is a *simulation module* used for benchmarking and testing
    transfer pipelines without sending data to any real remote host. All operations
    (connect, put, del, copy) are faked — no actual network connections are made. All
    options use the `test.` prefix and are written one `key=value` pair per line in the
    Host's option editor (see [Option syntax](index.md#option-syntax) for the notation of
    durations and byte sizes). The module also accepts the [ECtrans common options](ectrans.md)
    (`ectrans.*`).

## How it works

- **connect** — resolves the local hostname and sets status. No TCP connection is made.
- **put** — returns an output stream that discards the bytes it receives, throttled to
  `test.bytesPerSec` to simulate network throughput.
- **del** — does nothing (the remote file does not exist).
- **copy** — waits for the time it would take to transfer *size* bytes at the
  configured rate; no data is copied.
- **size** — returns the number of bytes written to the discarding stream. It fails with
  a "file not found" error if no `put` was done before.
- **get** — not supported (it fails with an error).

## Options

| Option | Default | Description |
|--------|---------|-------------|
| `test.bytesPerSec` | `10MB` | Simulated transfer rate in bytes per second. Controls how quickly bytes are consumed by the discarding stream and how long a copy operation waits. Accepts byte-size notation, for example `50MB`, `1GB`. A value of `0` selects the default (`10MB`) |
| `test.delay` | `500ms` (`PT0.5S`) | Fixed delay before every operation (connect, del, put, copy, size, close). Accepts duration notation, for example `1s`, `PT0.2S` |
| `test.errorsFrequency` | `1000` | Raise a simulated I/O error about once every N operations among connect, del, put, copy and size (the counter is shared by all test transfers of the Data Mover). Set to `0` to disable error injection. Useful for testing retry and error-handling behaviour |

## Examples

Simulate a slow 1 MB/s link with a 1-second connect delay:

```properties
# Simulate a slow 1 MB/s link with a 1-second connect delay
test.bytesPerSec = "1MB"
test.delay = "1s"
test.errorsFrequency = "0"
```

Fast throughput test with occasional errors (1 in every 50 ops):

```properties
# Fast throughput test with occasional errors (1 in every 50 ops)
test.bytesPerSec = "500MB"
test.delay = "0s"
test.errorsFrequency = "50"
```

## Related

- [Transfer Modules overview](index.md)
- [Continental Data Movers](../architecture/continental-data-movers.md)
- [Hosts & Transfer Methods](../concepts/entities.md)
