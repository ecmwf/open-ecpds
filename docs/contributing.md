# Contributing

OpenECPDS is an open-source project, and contributions from the community are welcome.
Ongoing maintenance and updates focus on long-term sustainability and continuous
improvement to meet evolving user needs.

## Where development happens

The main development of OpenECPDS is done at the **European Centre for Medium-Range
Weather Forecasts (ECMWF)**. The project is hosted on GitHub:

- Repository: [github.com/ecmwf/open-ecpds](https://github.com/ecmwf/open-ecpds)

OpenECPDS was launched to encourage collaboration with other organisations, strengthen
integration efforts, and enhance data service capabilities through community
contributions.

## Setting up a development environment

1. Review the [System Requirements](getting-started/requirements.md).
2. Follow the [Installation](getting-started/installation.md) guide to download the
   distribution and build the development container (`make dev`, `make build`).
3. Configure your IDE using the [IDE Setup](getting-started/ide-setup.md) guide
   (VS Code Dev Containers or Eclipse).
4. Start the database and services and verify your build with the
   [First Run](getting-started/first-run.md) guide.

## Building and testing

The repository has two Makefiles for different workflows. Use the repository
root Makefile to build the project and prepare services for IDE development.
Use the runtime Makefile only when you want to run the application services in
containers.

### Build and run with an IDE

On the host, create or enter the development container:

```bash
make dev
```

Inside the development container, from the repository root:

```bash
make build         # compile, package RPMs and build application images
make start-backend # start the database and all local backend dependencies
make stop-backend  # stop those dependencies, preserving their data
```

`start-backend` starts the database, OpenTelemetry Collector, OpenBao, Hawtio
and FDB. Then launch the application services from your IDE. Use `make start-db`
instead if you need only the database. `stop-backend` does not stop IDE-launched
application services.

### Run all services in containers

From the repository root, use the runtime Makefile:

```bash
make -C run/bin/ecpds up   # start all application and backend containers
make -C run/bin/ecpds ps   # check running containers
make -C run/bin/ecpds logs # view container output
make -C run/bin/ecpds down # stop containers, preserving persistent data
```

This workflow starts the backend dependencies as part of `up`; do not run
`make start-backend` first.

### Clean development data

The repository-root `make clean` removes local runtime data, including database
contents, FDB archives, and OpenBao vault contents and secrets. It also removes
selected-architecture application images, Maven build outputs, packaged RPMs
and license files, staged JARs, and generated documentation; development-container
images are preserved. Stop IDE services and back up anything you need first.
Use it only for disposable development data.

The runtime-only cleanup is `make -C run/bin/ecpds clean`. It also deletes
service data, but preserves application images and build outputs. Both cleanup
targets are destructive; see the
[installation guide](getting-started/installation.md) for details.

### Credential rotation checks

Local credential-rotation regression fixtures are maintained separately and are
not distributed in this repository. Component and integration checks do not
replace deployment acceptance with the actual Monitor, Master and Movers.
Keep application validation separate from changes to shared running services.

## Database schema ownership

Administrators keep the database schema aligned with the application.
Application runtime code and named SQL must not create, alter or repair schema.
Keep schema definitions in installation/database initialization artifacts;
read-only capability checks may reject missing or incompatible schema.

## Documentation conventions

Document the current OpenECPDS release, assuming all components run that release.
This applies to guides, references and README files. Keep release history and
cross-release instructions exclusively in the [changelog](changelog.md).
Elsewhere, describe supported behavior and configuration directly, without
before/after release comparisons or plans for future functionality.

Describe configuration and operations through the Monitor UI, command-line tools
and supported APIs. Do not instruct users, including administrators, to edit
application records directly in the database.
Keep developer-only test evidence, readiness assessments and implementation
investigations in local, untracked notes rather than end-user/admin guides.
Dedicated contributor and IDE-development pages remain separate.
Every new page must be added to the `nav` section of `mkdocs.yml` and listed in the
[documentation guide](documentation-guide.md); a new term goes into the
[glossary](glossary.md). The pages under `docs/` are also packed into the
[read-only MCP service](mcp.md#documentation-tools) and the built-in documentation of
the Monitor, so keep them self-contained.
Physical database table names belong only in the [database reference](architecture/database.md)
and [changelog](changelog.md), not in other documentation or user-facing option help.

## Regenerating documentation screenshots

Use a disposable instance, not production: screenshots and recordings can expose
hostnames, user names, file names and configuration. The examples below use
the standalone image and keep its destinations stopped. The
[standalone access instructions](getting-started/standalone.md#access) explain
how to obtain its generated passwords.

Upload a synthetic file to the stopped `aviso_demo` destination through the Data
Portal. Repeat with other names to populate the table; include `forecast.txt`
for the optional recording:

```sh
printf 'Synthetic forecast for documentation\n' |
  curl --insecure --user test --upload-file - \
    https://localhost:7443/webdav/aviso_demo/forecast.txt
```

`--insecure` is for the standalone's self-signed certificate only. Do not start
the other example destinations merely to create screenshots: acquisition may
contact external providers.

From the development container, set `MONITOR_UI_BASE` to the reachable Monitor
URL and run:

```sh
MONITOR_UI_BASE=https://localhost:8443 make docs-screenshots \
  SCREENSHOT_FLAGS="--insecure --video --globe-demo"
```

The tool prompts privately for the generated `admin` and `monitor` passwords.
For automated use, `MONITOR_ADMIN_PASS` and `MONITOR_MON_PASS` can be supplied
through the environment; avoid exposing them in shell history or logs. Omit
`--insecure` when the certificate is trusted. Dark theme is the default;
`--theme light` selects the light theme instead. `--video` is optional and
records queue filtering, MQTT publication details and the Live Earth views.
`--globe-demo` supplies sample transfer events in the capture browser only;
it does not send transfers to the Master or contact remote hosts.
The capture excludes the product monitoring dashboard, which has no product
records in a fresh standalone.
Use `--destination NAME` to
choose another destination or `--output-dir PATH` to review captures separately.
Use `--api-client ID` if the existing client is named something other than `api`.
Run `python3 scripts/crawl_monitor_ui.py --help` for all options.
All selected pages must load successfully before generated files are replaced.
Review the resulting media for private information before committing it.

For populated traffic charts, use an evaluation instance with recorded transfer
and Data Portal activity. Do not edit database counters to populate screenshots.
Use the [MQTT upload example](getting-started/standalone.md#try-mqtt-upload-notifications)
to populate MQTT Activity and wait for broker outcomes before capture. The
capture tool itself does not insert statistics, upload files or modify accounts.

## Database requests

Keep application SQL in `etc/master/conf/sql` and execute it through
`ECpdsBase`/`DataBase` and Broker. Bind application values; reserve templates
for fixed conditional clauses and explicitly allowed structural choices.

For value parameters, keep the normal prompt declaration, add its binding
type, and use an **unquoted** `:name` placeholder:

```sql
#menu "ECpdsBase"
#name "boundHostExample"
#group "select"
#timeout "5"
#prompt "host;Host identifier;;"
#bind "host;LONG"
SELECT :host
```

`#prompt` remains available to existing request-discovery and prompting tools.
`#bind` opts the request into JDBC value binding. Names can repeat in SQL and
are matched by name, not Java argument order. Placeholders inside SQL quoted
strings, identifiers and ordinary comments are left alone.

Scalar binding types are `STRING`, `LONG`, `INTEGER`, `BOOLEAN`, `DECIMAL`,
`TIMESTAMP`, `DATE` and `TIME`. Types are checked before execution; boolean text
accepts `true`, `false`, `1` and `0`. Typed-map callers can supply Java `null` for
SQL `NULL`; the string `"null"` is not a null marker.

Database-layer methods can use the normal `executeSelect`, `executeQuery` and
`executeUpdate` APIs with a map of raw values, for example
`Map.of("host", hostId)`. Existing `String[]` arguments such as
`new String[] { "host=" + hostId }` also work. Do not SQL-escape bound values.
Pass collections through `STRING_LIST` or `LONG_LIST` bindings for `IN` predicates;
elements become individual placeholders, not a comma-joined SQL expression.
Each list accepts 1-1,000 elements. Larger inputs need bounded read batches or
composed bound-list fragments; do not truncate them or independently batch
`NOT IN` deletions, which would change exclusion semantics.
Handle empty-list inclusion and exclusion deliberately in the query or caller.
Interactive list prompts accept JSON arrays, such as `[1,2]` or `["a,b","c"]`;
numeric lists also accept comma-separated integers. Programmatic callers supply
collections or arrays.
Valid punctuation, newlines and Unicode remain data. Binding does not replace
domain validation, length limits, authorization or database constraints.
Bound `LIKE` patterns retain their `%` and `_` wildcard meaning.

For dependent operations, use `DataBase.scriptTransaction` and its named-map
`prepare`/`executeBatch` operations so all statements share one Broker
transaction. A standalone `FOR UPDATE` request does **not** make a later,
separate request atomic with it.

SQL identifiers and sort directions cannot be bound as scalar values.
If a bound request also needs `$parameter` structural substitution, declare
explicit `#prompt` choices and keep those choices in the SQL file; other values
are rejected. Conditional directives can inspect bound values without inserting
them into SQL. Bindings in an inactive branch do not require values.

Database-generated `FRAGMENT` bindings carry fixed, validated clauses and their
own bound arguments. They are for the database layer's search grammar, not
arbitrary caller-supplied SQL strings. They are programmatic-only: raw console
text is rejected. Use the application's search/filter interfaces for these
requests rather than supplying SQL clauses.

Bound reads and transaction-prepared requests contain one SQL statement.
Standalone maintenance updates can compose separately prepared statements and
use `LOOP`/`CHUNK` while preserving their per-operation transaction boundaries.
Semicolons inside bound data never split statements. Executable SQL comments
are not accepted by the binding compiler.
Native and emulated found-row counting support bound pagination, preserving
the query arguments separately from its limit and offset.

## Suggested contribution workflow

1. Check the [issue tracker](https://github.com/ecmwf/open-ecpds/issues) for an
   existing issue about the change.
2. Fork the repository, create a focused branch from `master`, and make the
   change with any necessary tests or documentation.
3. Run the tests relevant to the change. For documentation edits, run
   `make docs`; for source changes, use the relevant module tests and build
   instructions in the [installation guide](getting-started/installation.md).
   Run `git diff --check` before submitting.
4. Open a pull request against `master`. Explain the problem, the change and
   the checks you ran, and respond to review feedback.

## Reporting issues

Report bugs and request features in the
[OpenECPDS GitHub issue tracker](https://github.com/ecmwf/open-ecpds/issues).
Before opening an issue, check whether the same problem is already reported.

For a bug report, include the OpenECPDS version, affected component and
environment (for example, standalone, IDE or Kubernetes), the steps to
reproduce the problem, the result you expected and what happened instead.
Attach relevant sanitized logs from
[Event Logging](event-logging/overview.md) or
[First Run](getting-started/first-run.md#checking-the-containers-and-logs).
For a feature request, describe the task, the users it affects and the
behavior that would solve it.

Remove passwords, access tokens, private keys, certificate contents, personal
information and operational data from reports and logs before sharing them.

## Licensing

OpenECPDS is distributed under the **Apache License, Version 2.0**. By contributing, you
agree that your contributions will be licensed under the same terms. See the `LICENSE.txt`,
`AUTHORS`, and `NOTICE` files in the repository.

## Related

- [Support Materials](support.md)
- [Changelog](changelog.md)
- [Glossary](glossary.md)
