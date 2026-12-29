# Replication, Source, Backup & Proxy Directory

!!! info
    For **Replication**, **Source**, **Backup**, **Proxy**, and unknown host types, the Directory field is a plain, static **base path** used on the DataMover (or remote server) when setting up the ECtrans destination. There is no scripting and no variable substitution for this host type, so **Test on Server** is not available.

## Format

Enter the path exactly as it should be used — plain text only, no `$variables` and no JavaScript/Python.

```
/ecpds/data/store/
```

Rules applied when the field is read:

- Only the **first line** is used. Any further lines are ignored.
- The path is cut at the first `$` character. `/data/$date/` is therefore used as `/data/`.
- A first line that starts with `(` (the selector syntax of [Dissemination Directory](dissemination.md)) is ignored, so no base path is set.
- Leave the field empty when no base path is needed.

## Related

- [Host Directory Field](index.md)
- [Acquisition Directory](acquisition.md)
- [Dissemination Directory](dissemination.md)
- [Transfer Modules](../transfer-modules/index.md)
