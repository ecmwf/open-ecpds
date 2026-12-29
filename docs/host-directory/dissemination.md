# Dissemination Directory

!!! info
    For **Dissemination** hosts the Directory field is a **target-path template** applied to every transfer. Variable tokens (`$host[…]`, `$dataFile[…]`, `$dataTransfer[…]`, etc.) are replaced by their values each time a transfer is prepared. The field may also use a **selector syntax** to choose different paths based on conditions, or be a **script** that returns the path dynamically.

## Path Template

Enter a path template. All substitution variables are replaced at transfer time. If the resolved path ends with `/` (or is empty), the transfer's own target filename is appended automatically.

```
/outgoing/$destination[name]/$dataFile[original]
```

```
/outgoing/$host[name]/
```

## Selector Syntax

Use `(condition) path` lines to select different target paths based on variable values. The lines are read from top to bottom:

- A line that starts with `(condition)` is a **conditional line**. Several conditions can be combined in one line, separated by `;` or `,`. Every condition that is true adds one point to the line. A line with zero points is ignored.
- The conditional line with the most points wins. A conditional line replaces the previous choice only if it has at least as many points as the best line so far; two lines with the same best score are a tie (see below).
- A line without `(...)` is a **default line**. It is used when no conditional line matches. Write the default line **first**: a default line placed after a matching conditional line replaces that line.
- If two conditional lines tie for the highest score, the transfer fails with `Remote directory not set (duplicated score: N)`, where `N` is the tied score.
- If no conditional line matches and there is no default line, the transfer fails with `Remote directory not set (no default)`.

```
/default/$dataFile[original]
($destination[name]==ecpds) /high-priority/$dataFile[original]
($destination[name]==archive) /archive/$dataFile[metaStream]/$dataFile[original]
```

Example with two conditions on one line. A Destination named `ecpds` and a stream `oper` gives the second conditional line 2 points, so it wins over the first (1 point):

```
/default/
($destination[name]==ecpds) /ecpds/
($destination[name]==ecpds; $dataFile[metaStream]==oper) /ecpds/oper/
```

| Operator | Meaning | Example |
|---|---|---|
| `==` | Equals (or regex if second part is `{pattern}`) | `$host[name]=={ecpds.*}` |
| `!=` | Not equals | `$destination[name]!=test` |
| `.=` | Starts with | `$dataFile[original].=/data/` |
| `=.` | Ends with | `$dataFile[original]=..grib2` |

## Script Mode

!!! note
    Select **JavaScript** or **Python** with the radio buttons above the editor. When you save, OpenECPDS stores the script wrapped as `$(js:...)` or `$(python:...)`; you do not type the wrapper yourself. The script **returns a string**, which is then read exactly like a plain-text Directory field: it can be a single path, or several `(condition) path` lines as described above. Use an explicit `return` in both languages. JavaScript only adds the `return` automatically for a single-line expression; Python's `print()` writes output and does not return the path. All `$...[...]` tokens are replaced by their values **before** the script runs, so write them inside quotes, for example `"$host[name]"`.

### JavaScript

```javascript
// Return the resolved target path as a string
var host = "$host[name]";
var stream = "$dataFile[metaStream]";
return "/outgoing/" + host + "/" + stream + "/";
```

### Python

```python
host   = "$host[name]"
stream = "$dataFile[metaStream]"
return "/outgoing/" + host + "/" + stream + "/"
```

### Test on Server

The **Test on Server** button in the Directory card header sends the current editor content to the host server and runs it in the same environment used during real transfers — including variable substitution and the host's transfer method context. The resolved target path is displayed in a panel below the editor.

**How it works:**

- For **Plain Text** and selector-syntax modes: the template is evaluated with a representative set of runtime variables and the resulting path is returned.
- For **JavaScript** and **Python** modes: the script is executed and its returned string is shown as the resolved path.

**Picking values for `$dataFile[…]`/`$dataTransfer[…]`/`$destination[…]`/`$country[…]`/`$transferServer[…]`/`$transferGroup[…]`/`$moverName`:**

Since these tokens only have real values in the context of an actual transfer, testing a template or script that references any of them triggers a pre-flight step before the test runs:

- If the host's associated Destination(s) currently have DataTransfers — including ones not yet dispatched, such as **StandBy** (on hold) or **Queued** ones — a picker lists them so you can select one; its metadata is then used to resolve the tokens.
- Otherwise, or if you'd rather not pick a specific transfer (a **Manual** button is always available from the picker), a form lets you fill in a value for each token found in the editor by hand. Leaving a field blank keeps the literal placeholder in the output.

**Tips:**

- All `$host[…]`, `$dataFile[…]`, `$dataTransfer[…]`, and `$destination[…]` variables are substituted before execution, so the output reflects real runtime values.
- The button is **disabled** while the editor contains validation errors — fix those first.
- Use this to verify that your path template or script produces the correct target directory before saving.
- Unlike on Acquisition hosts, there is no **Preview File Content** option here: a Dissemination Directory template resolves to the path a file *would be written to*, not an existing file to read back, so previewing it would mean issuing a read against a write target rather than showing you anything meaningful about the actual output.

## Variables

Write a variable as `$group[field]`, for example `$dataFile[original]`. All tokens below are substituted before the path is used or the script runs. A token whose value is not set is replaced by an empty string.

Meaning of the main fields:

| Token | Value |
|---|---|
| `$dataFile[original]` | Original name of the file, as submitted to OpenECPDS. |
| `$dataFile[metaStream]`, `$dataFile[metaTime]` | Stream and time fields of the file's meta data. |
| `$dataTransfer[target]` | Target file name of this transfer. |
| `$dataTransfer[name]`, `$dataTransfer[path]`, `$dataTransfer[parent]` | File name, full path and parent directory of the target. |
| `$destination[name]` | Name of the Destination. |
| `$host[name]` | Name of the Host the file is sent to. |
| `$moverName` | Name of the Data Mover that sends the file. |
| `$ecuser[...]` | Fields of the ECuser (the account) that owns the Destination. |

### Host

`$host[name]` `$host[comment]` `$host[host]` `$host[login]` `$host[passwd]` `$host[userMail]` `$host[networkCode]` `$host[networkName]` `$host[nickname]` `$host[checkFilename]` `$host[data]`

`$host[passwd]` is rejected with an error when the Host password is vault-backed.

### Data File

`$dataFile[timeStep]` `$dataFile[arrivedTime]` `$dataFile[id]` `$dataFile[original]` `$dataFile[source]` `$dataFile[formatSize]` `$dataFile[size]` `$dataFile[timeBase]` `$dataFile[timeFile]` `$dataFile[metaTime]` `$dataFile[metaStream]` `$dataFile[checksum]`

### Data Transfer

`$dataTransfer[target]` `$dataTransfer[id]` `$dataTransfer[comment]` `$dataTransfer[identity]` `$dataTransfer[priority]` `$dataTransfer[scheduled]` `$dataTransfer[statusCode]` `$dataTransfer[name]` `$dataTransfer[path]` `$dataTransfer[parent]` `$dataTransfer[asap]`

### Destination

`$destination[name]` `$destination[comment]` `$destination[userMail]`

### ECuser

`$ecuser[name]` `$ecuser[comment]` `$ecuser[dir]` `$ecuser[shell]` `$ecuser[gid]` `$ecuser[uid]`

### Metadata and system

`$metadata[<attribute>]` is replaced by the value of the named metadata attribute of the Data File; unknown attributes are replaced by an empty string and a warning is logged. `$system[message]` holds a system message and is `(none)` when no message applies.

### Country

`$country[name]` `$country[iso]`

### Transfer Method, Module & Server

`$transferMethod[name]` `$transferMethod[comment]` `$transferMethod[value]` `$ectransModule[name]` `$ectransModule[classe]` `$ectransModule[archive]` `$transferServer[name]` `$transferServer[host]` `$transferServer[port]` `$originalTransferServer[name]` `$originalTransferServer[host]` `$originalTransferServer[port]` `$transferGroup[name]` `$transferGroup[comment]` `$moverName`

## Related

- [Host Directory Field](index.md)
- [Acquisition Directory](acquisition.md)
- [Replication, Source, Backup & Proxy Directory](replication.md)
- [Transfer Modules](../transfer-modules/index.md)
