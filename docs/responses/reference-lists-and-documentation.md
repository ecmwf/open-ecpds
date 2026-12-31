# Reference lists, files and documentation

Data files, destination metadata, the reference lists, and the documentation and source tools. The conventions shared by every result (dates, sizes, paging, `null`) are on the [overview page](index.md#conventions).

## `ecpds_get_data_file`

<!-- source: OperationalService.dataFile; OperationalService.transferItem; OperationalService.observed -->

REST route: `GET /api/operations/v1/data-files/{id}`. One data file (a file received by the system) as the Monitor's Data File page shows it, with its product metadata and its transfers. Any user who may open the Data File page can read it. Only the transfers to destinations the token covers and the user may open are listed; the others are only counted in `transfersNotShown`. The comment and user status of a transfer appear only when the token may also read failures for that destination.

| Field | Type | Meaning |
|---|---|---|
| `file` | object | The data file itself, see below. |
| `metadata` | list of objects | The metadata values attached to the file (at most 100 entries, in database order). |
| `metadataTruncated` | true or false | `true` when the file has more than 100 metadata values and the list is cut. |
| `transfers` | list of objects | The transfers of the file that the user may see (at most 300 are examined, sorted by destination name then transfer identifier). |
| `transfersNotShown` | whole number | Number of examined transfers that belong to destinations the user may not read. |
| `transfersTruncated` | true or false | `true` when the file has more than 300 transfers and the list is cut. |
| `note` | text | A fixed sentence explaining the result. |
| `observedAt` | date and time | When the answer was read. |
| `build` | text | The software version that answered. |

The object `file`:

| Field | Type | Meaning |
|---|---|---|
| `id` | whole number | The data file identifier. |
| `name` | text | Original file name. Can be `null`. |
| `source` | text | Where the file came from (path or URL). Can be `null`. |
| `size` | whole number | Size in bytes. `null` when unknown. |
| `checksum` | text | Checksum of the file. Can be `null`. |
| `transferGroup` | text | Name of the transfer group (the set of Data Movers) that stores the file. Can be `null`. |
| `arrivedAt` | date and time | When the file arrived. `null` when not set. |
| `productTime` | date and time | The product (base) time of the file. `null` when not set. |
| `fileTime` | date and time | The file time recorded for the file, as shown by the Monitor in its Times section. `null` when not set. |
| `timeStep` | whole number | The time step of the file, as the Monitor shows it. 0 when not set. |
| `stream` | text | Product metadata: stream. Can be `null`. |
| `type` | text | Product metadata: type. Can be `null`. |
| `time` | text | Product metadata: time. Can be `null`. |
| `target` | text | Product metadata: target. Can be `null`. |
| `deleted` | true or false | Whether the file is marked as deleted. |
| `removed` | true or false | Whether the file was removed from the Data Movers. |
| `downloaded` | true or false | Whether the file was downloaded (fetched) onto a Data Mover. |
| `deleteOriginal` | true or false | Whether the original source file is to be deleted after reception. |
| `standby` | true or false | Whether the file was submitted in standby mode (its transfers wait). |
| `groupBy` | text | The group-by value of the file, used to group related files. Can be `null`. |
| `submittedFrom` | text | Host from which the file was submitted. Can be `null`. |
| `submittedBy` | text | User who submitted the file. Can be `null`. |
| `remoteHost` | text | The remote host recorded for the file (shown in the Acquisition section of the Monitor). Can be `null`. |
| `retrievedFrom` | text | Host the file was retrieved from. Can be `null`. |
| `retrievedAt` | date and time | When the retrieval started. `null` when not set. |
| `retrievalSeconds` | number | Duration of the retrieval, in seconds. `null` when not set. |
| `retrievalCompleteSeconds` | number | Duration until the retrieval was complete, in seconds. `null` when not set. |
| `filteredAt` | date and time | When the filter was applied. `null` when not set. |
| `filter` | text | Name of the filter applied. Can be `null`. |
| `filteredSize` | whole number | Size in bytes after filtering. `null` when unknown. |

Each entry of `metadata`:

| Field | Type | Meaning |
|---|---|---|
| `name` | text | Name of the metadata attribute. Can be `null`. |
| `value` | text | Its value, cut at 256 characters. Can be `null`. |

Each entry of `transfers`:

| Field | Type | Meaning |
|---|---|---|
| `destination` | text | Name of the destination. |
| `transferId` | whole number | Identifier of the transfer. |
| `target` | text | Target file name on the destination (cut at 256 characters). Can be `null`. |
| `status` | text | Status code: `INIT`, `SCHE`, `FETC`, `HOLD`, `WAIT`, `EXEC`, `DONE`, `RETR`, `STOP`, `FAIL` or `INTR`. |
| `statusLabel` | text | Label of the status as the Monitor shows it: Arriving, Preset, Fetching, StandBy, Queued, Transferring, Done, ReQueued, Stopped, Failed, Interrupted. |
| `size` | whole number | Size in bytes. `null` when unknown. |
| `sent` | whole number | Bytes sent so far. |
| `productTime` | date and time | Product time. `null` when not set. |
| `scheduledAt` | date and time | When the transfer is scheduled. `null` when not set. |
| `startedAt` | date and time | When the last attempt started. `null` when not set. |
| `finishedAt` | date and time | When the transfer finished. `null` when not set. |
| `starts` | whole number | Number of attempts started. |
| `requeues` | whole number | Number of times the transfer was put back in the queue. |
| `comment` | text | Last comment (cut at 200 characters). Present only when the user may read failures for the destination; `null` when empty. |
| `userStatus` | text | Status text set by the user or the system (cut at 32 characters). Present only under the same condition; `null` when empty. |

Notes: text fields are cleaned (control characters removed) and cut with an ellipsis when longer than their limit. An unknown file returns the error `NOT_FOUND`.

## `ecpds_get_destination_metadata`

<!-- source: OperationalService.destinationMetadata; OperationalService.unavailable -->

REST route: `GET /api/operations/v1/destinations/{destination}/metadata`. The metadata of one destination (contract, organisation, contacts, comments, operator notes) as the Monitor's destination Metadata page shows it. The user needs the right to open that page and the token must cover the destination. Only fields that have a value are returned.

| Field | Type | Meaning |
|---|---|---|
| `destination` | text | The destination name. |
| `fields` | list of objects | The metadata fields that have a value, in database order (at most 500 values are read). |
| `truncated` | true or false | `true` when there were more than 500 values and the rest was not read. |
| `note` | text | A fixed sentence explaining the result. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The software version of the server that answered. |

Each entry of `fields`:

| Field | Type | Meaning |
|---|---|---|
| `name` | text | Technical name of the field. |
| `label` | text | Label the Monitor shows. Can be `null`. |
| `type` | text | Type of the field (for example `password`). Can be `null`. |
| `category` | text | Category (group) of the field. Can be `null`. |
| `values` | list of objects | The values of the field, see below. |

Each entry of `values`:

| Field | Type | Meaning |
|---|---|---|
| `value` | text | The value (cut at 2000 characters, line breaks kept). Always `********` for a field of type `password`; `null` when empty. |
| `position` | whole number | Position of the value within the field. `null` when not set. |
| `includeInNotes` | true or false | Whether the value is included in the operator notes. `null` when not set. |

Notes: contacts and comments are free text typed by operators. An unknown destination returns the error `NOT_FOUND` or `FORBIDDEN` according to the access of the caller.

## `ecpds_list_transfer_methods`

<!-- source: OperationalService.transferMethods; OperationalService.configurationList; OperationalService.page -->

REST route: `GET /api/operations/v1/transfer-methods`. The transfer methods (how a host is reached, through a transfer module), as the Monitor's Transfer Methods page shows them. Any user who may open that page can read it. The options of a method are never returned.

| Field | Type | Meaning |
|---|---|---|
| `items` | list of objects | The methods of this page. |
| `offset` | whole number | Number of entries skipped. |
| `limit` | whole number | Page size used (1 to 100, default 50). |
| `hasMore` | true or false | `true` when another page follows; ask again with a larger `offset`. |
| `note` | text | A fixed sentence explaining the result. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The software version of the server that answered. |

Each entry of `items`:

| Field | Type | Meaning |
|---|---|---|
| `name` | text | Name of the method. |
| `module` | text | Name of the transfer module the method uses. Can be `null`. |
| `enabled` | true or false | Whether the method is enabled. |
| `restrict` | true or false | The method's restrict flag, as on the Transfer Methods page. |
| `resolve` | true or false | The method's resolve flag, as on the Transfer Methods page. |
| `comment` | text | Comment (cut at 300 characters, line breaks kept). Can be `null`. |
| `hosts` | whole number | Number of hosts that use the method. |

Notes: sorted by name. The flags can be `null` when the database holds no value. The exact effect of `restrict` and `resolve` is not described in the code that builds the result.

## `ecpds_list_transfer_modules`

<!-- source: OperationalService.transferModules; OperationalService.configurationList; OperationalService.page -->

REST route: `GET /api/operations/v1/transfer-modules`. The transfer modules (the code a transfer method uses to move files), as the Monitor's Transfer Modules page shows them. Any user who may open that page can read it.

| Field | Type | Meaning |
|---|---|---|
| `items` | list of objects | The modules of this page. |
| `offset` | whole number | Number of entries skipped. |
| `limit` | whole number | Page size used (1 to 100, default 50). |
| `hasMore` | true or false | `true` when another page follows. |
| `note` | text | A fixed sentence explaining the result. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The software version of the server that answered. |

Each entry of `items`:

| Field | Type | Meaning |
|---|---|---|
| `name` | text | Name of the module. |
| `class` | text | Name of the Java class that implements it (cut at 256 characters). Can be `null`. |
| `enabled` | true or false | Whether the module is enabled. |
| `methods` | whole number | Number of transfer methods that use the module. |

Notes: sorted by name.

## `ecpds_list_policies`

<!-- source: OperationalService.policies; OperationalService.configurationList; OperationalService.page -->

REST route: `GET /api/operations/v1/policies`. The policies of the data users (named sets of rules), as the Monitor's Policies page shows them. Any user who may open that page can read it. The rules themselves are never returned.

| Field | Type | Meaning |
|---|---|---|
| `items` | list of objects | The policies of this page. |
| `offset` | whole number | Number of entries skipped. |
| `limit` | whole number | Page size used (1 to 100, default 50). |
| `hasMore` | true or false | `true` when another page follows. |
| `note` | text | A fixed sentence explaining the result. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The software version of the server that answered. |

Each entry of `items`:

| Field | Type | Meaning |
|---|---|---|
| `policy` | text | Name (identifier) of the policy. |
| `enabled` | true or false | Whether the policy is enabled. |
| `comment` | text | Comment (cut at 300 characters, line breaks kept). Can be `null`. |
| `destinations` | whole number | Number of destinations the policy is associated with. |
| `users` | whole number | Number of data users the policy is associated with. |

Notes: sorted by name.

## `ecpds_list_categories`

<!-- source: OperationalService.categories; OperationalService.configurationList; OperationalService.page -->

REST route: `GET /api/operations/v1/categories`. The categories of the web users, as the Monitor's Categories page shows them. A category gives access to a set of Monitor pages (resources). Any user who may open that page can read it.

| Field | Type | Meaning |
|---|---|---|
| `items` | list of objects | The categories of this page. |
| `offset` | whole number | Number of entries skipped. |
| `limit` | whole number | Page size used (1 to 100, default 50). |
| `hasMore` | true or false | `true` when another page follows. |
| `note` | text | A fixed sentence explaining the result. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The software version of the server that answered. |

Each entry of `items`:

| Field | Type | Meaning |
|---|---|---|
| `id` | whole number | Identifier of the category. |
| `name` | text | Name of the category. |
| `enabled` | true or false | Whether the category is enabled. |
| `description` | text | Description (cut at 300 characters, line breaks kept). Can be `null`. |
| `resources` | whole number | Number of Monitor pages (resources) the category gives access to. |
| `webUsers` | whole number | Number of web users in the category. |

Notes: sorted by name.

## `ecpds_search_documentation`

<!-- source: KnowledgeTools.search; KnowledgeTools.call; KnowledgeIndex.search; KnowledgeIndex.build -->

MCP tool only (no REST route). A ranked keyword search in the documentation packaged with the running version. Any personal token and the assistant widget may use it; it needs no destination permission and returns no runtime data.

| Field | Type | Meaning |
|---|---|---|
| `build` | text | The software version the documentation comes from. |
| `provenance` | text | Always `packaged-with-this-build`. |
| `coverage` | text | `documentation` for this tool. |
| `matches` | list of objects | The matching passages, best first (1 to 10 per call, default 5). |
| `truncated` | true or false | `true` when more matches exist after this page. |
| `nextCursor` | whole number | Present only when `truncated` is `true`: pass it as `cursor` to get the next matches. |

Each entry of `matches`:

| Field | Type | Meaning |
|---|---|---|
| `path` | text | Path of the page; pass it to `ecpds_read_documentation`. |
| `title` | text | Title of the page. |
| `section` | text | Section heading of the passage. |
| `startLine` | whole number | First line of the passage in the page. |
| `endLine` | whole number | Last line of the passage in the page. |
| `text` | text | The passage. |
| `score` | number | Relevance, rounded to 2 decimals. Higher is better; it has no fixed maximum and is only meant to compare matches of the same search. |

Notes: the result is reference text, not evidence of how an installation is configured. A call with an empty index returns the error `INDEX_UNAVAILABLE`; a call without the knowledge permission returns `FORBIDDEN`.

## `ecpds_read_documentation`

<!-- source: KnowledgeTools.read; KnowledgeTools.call; KnowledgeIndex.document; KnowledgeIndex.build -->

MCP tool only (no REST route). Reads lines of one packaged documentation page or source file. Same access as `ecpds_search_documentation`.

| Field | Type | Meaning |
|---|---|---|
| `build` | text | The software version the content comes from. |
| `provenance` | text | Always `packaged-with-this-build`. |
| `path` | text | The path that was read. |
| `title` | text | Title of the page or file. |
| `startLine` | whole number | First line returned (default 1). |
| `endLine` | whole number | Last line returned. |
| `totalLines` | whole number | Number of lines of the page or file. |
| `text` | text | The lines, one per line, each cut at 4000 characters. |
| `truncated` | true or false | `true` when lines remain after `endLine`. |
| `nextStartLine` | whole number | Present only when `truncated` is `true`: the line to ask for next. |

Notes: at most 200 lines (default 100) and 24 KB of text per call, so `endLine` can be smaller than requested. A path that was not packaged, or a `startLine` beyond the end, returns `INVALID_ARGUMENT`.

## `ecpds_list_documentation`

<!-- source: KnowledgeTools.list; KnowledgeTools.call; KnowledgeIndex.documents; KnowledgeIndex.build -->

MCP tool only (no REST route). Lists every documentation page and source file that can be searched and read. Same access as `ecpds_search_documentation`.

| Field | Type | Meaning |
|---|---|---|
| `build` | text | The software version the content comes from. |
| `provenance` | text | Always `packaged-with-this-build`. |
| `files` | list of objects | All packaged pages and files, in index order. |

Each entry of `files`:

| Field | Type | Meaning |
|---|---|---|
| `path` | text | Path to use with `ecpds_read_documentation`. |
| `title` | text | Title of the page or file. |
| `lines` | whole number | Number of lines. |
| `kind` | text | `documentation` or `source`. |

Notes: not paged; source files are listed only when source search is available.

## `ecpds_search_source`

<!-- source: KnowledgeTools.search; KnowledgeTools.call; KnowledgeIndex.search; KnowledgeIndex.build -->

MCP tool only (no REST route). The same ranked search as `ecpds_search_documentation`, over the selected Java source files packaged with the running version (transfer status, scheduling and protocol classes). The tool exists only when source files are packaged.

| Field | Type | Meaning |
|---|---|---|
| `build` | text | The software version the source comes from. |
| `provenance` | text | Always `packaged-with-this-build`. |
| `coverage` | text | `selected-source-files` for this tool. |
| `matches` | list of objects | The matching passages, best first (1 to 10 per call, default 5). |
| `truncated` | true or false | `true` when more matches exist after this page. |
| `nextCursor` | whole number | Present only when `truncated` is `true`: pass it as `cursor` to get the next matches. |

Each entry of `matches`:

| Field | Type | Meaning |
|---|---|---|
| `path` | text | Path of the source file; pass it to `ecpds_read_documentation`. |
| `title` | text | Title of the file. |
| `section` | text | Section (for example class or method heading) of the passage. |
| `startLine` | whole number | First line of the passage in the file. |
| `endLine` | whole number | Last line of the passage in the file. |
| `text` | text | The passage. |
| `score` | number | Relevance, rounded to 2 decimals; higher is better. |

Notes: the source is reference material, not evidence of what a running installation does.
