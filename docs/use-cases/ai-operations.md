# Daily operations with an AI client

This page shows how operators use an AI command-line client, connected to the
[read-only MCP service](../mcp.md), for the routine questions of running
OpenECPDS: what needs attention today, why a destination is late, whether a file
was delivered, what changed and who did what. The client asks the service for
the facts, and the person reads the answer and decides what to do.

The service only reads. Changes to destinations, hosts and transfers are made in
the Monitor or with the [command-line tool](ecpds-cli.md), as usual.

Other ways to ask the same questions: the optional [assistant of the Monitor](../assistant.md) (a chat page
inside the Monitor) and the [iPhone application](../mobile-app.md), which has its own assistant. They read the
same data as the AI client.

## Before you start

Terms such as destination, host, Data Mover, delivery trace and data user are
explained in the [glossary](../glossary.md).

You need a Monitor account and a personal access token, and the token must be
added to your AI client. The steps take about five minutes and are in
[Start in five minutes](../mcp.md#start-in-five-minutes). The token gives the
same view as your own Monitor session: the destinations you can open in the
Monitor are the destinations the client can read, and no others.

The examples below use the ready-made [prompts](../mcp.md#prompts) that
many clients show as slash commands. You can also type the question in your own
words: the client chooses the tools.

## Start the day: what needs attention

Ask for the `daily_check` prompt, or type: *"Give me an overview and list the
destinations with bad transfers and the ones that are stuck."*

The client reads the overview (how many destinations are enabled, have bad
transfers, have a queue or are stuck) and then lists the destinations that need
a look, worst first. A destination is *stuck* when its oldest transfer that is
due has been waiting at least 60 minutes.

Useful follow-ups:

- *"Which of those are in Germany?"* (the list can be filtered by country).
- *"Show the queue of destination X."* (transfers and bytes per status, and how
  long the oldest due transfer has waited).
- *"Which destinations have at least 100 queued transfers?"*

## Find out why a destination is late

Use `why_is_it_late` with the destination name, or type: *"Why is destination X
late?"*

The client collects the status and queue of the destination, its hosts, the
destination and host properties, and the recent failures, and then summarises.
To go deeper, ask for the evidence one layer at a time:

- *"Analyse the failures of X over the last day."* The answer groups the errors
  by host, shows the most frequent error texts, the Data Movers involved and the
  errors hour by hour, so you can see whether one host, one Mover or one moment
  explains the problem.
- *"Show the delivery trace of the failed attempts to X."* The trace is what the
  transfer module reported about the attempt: protocol versions, negotiated
  algorithms, authentication methods tried, the steps with their timings and how
  the attempt ended. It often shows at which step a connection failed. By
  default only failed attempts are recorded, and traces are kept for 14 days.
- *"Show the properties of X and of its hosts."* The settings are the ones the
  Monitor shows. Passwords and keys are never included.

## Was my file delivered?

Use `was_it_delivered` with the destination and a part of the file name, or
type: *"Was the file named ... delivered to X?"*

The client searches the transfers of the destination, starting with the last 24
hours and widening step by step up to 7 days, then reads the history of the
transfer it finds: each status change, the bytes sent and whether a step was an
error. A transfer search covers at most 7 days at a time, within the last 90
days.

## What changed?

Use `what_changed` with the destination, or type: *"What changed on X in the
last 30 days, and did the volume change afterwards?"*

The answer lists who changed what and when, with the value before and after each
field, and compares the daily traffic before and after the latest change.

## Check an acquisition

Use `acquisition_check` with the destination, or type: *"Is X still acquiring
files from its source?"* The client reads the source host, the files acquired
recently, their rate and the recent changes on that host.

## Weekly review

Use `weekly_report`, or type: *"Summarise the traffic of the last weeks and the last 24 hours, the
storage, the destinations with the most problems, what changed on them and the hosts that had errors."*

## Is a product on time?

If your Monitor account may open the product summary page (`/do/monitoring/summary`),
ask: *"Which runs of product X were late in the last 24 hours?"* or *"Show the
steps of product X at 12 UTC that have not arrived."*

The client gives one row per run (a product at a cycle time, for a product time)
with the number of steps completed, started and expected, how many are late or
not received, and the worst delay in minutes. For single steps it adds the
scheduled and arrival times, the minutes ahead of the schedule (negative means
late) and the colour of the Monitor: green, yellow, orange, purple (late) or red
(still expected more than 15 minutes after its time). Without dates the window
is the last 24 hours; a run summary covers at most 7 days and a step list at most
3 days.

## Check the system and its storage

Four kinds of question need the pages **System Topology**, **Data Movers**,
**Transfer Groups** and **Live Earth**:

- *"What does the system consist of, and is any component not connected?"* The
  topology lists the Master, the connected Monitors, the database nodes and the
  Data Movers, with host, network services and connection state.
- *"How much was transferred in the last 24 hours, and is the Data Portal
  busy?"* The live figures of the Live Earth page give the bytes by host type,
  the open Data Portal sessions with their upload and download rates and the
  storage used. They come from the Master's memory, so the answer is immediate.
  The transfers in progress are only known while a Live Earth page is open.
- *"Is a Data Mover down?"* Each Data Mover shows whether it is enabled, whether
  it was available at the last one-minute check and the share of the last 24
  hours it was available.
- *"Is a transfer group running out of space?"* Each group shows its Data Movers
  and, for every storage volume, the bytes used, the total and the percentage
  used. The volumes also need the disk usage page that the Monitor uses.

## Look up a data file

If you have the identifier of a data file (shown in the Monitor and in transfer
details) and your account may open the **Data File** page, ask: *"Where did data
file 12345 come from, and where was it sent?"*

The client shows the file name, source, size, checksum, arrival time, product
metadata and who submitted or retrieved it. It lists the transfers of the file
only for destinations you may open; transfers to other destinations are counted
but not shown. This lookup needs a token that covers every destination.

## Look up how things are set up

For questions about configuration, the client reads the same pages as the
Monitor, and each needs its own permission:

- *"Who is the contact for destination X, and what is its contract?"* gives the
  **Metadata** of the destination: contract details, contacts and notes. Values of
  the password type are always shown as `********`.
- *"Which transfer methods use the SFTP module, and how many hosts use each?"* and
  *"Which modules are enabled?"* give the transfer methods and modules, without
  their options.
- *"Which policies apply to many destinations?"* and *"Which categories give
  access to the most pages?"* give the policies of the data users and the
  categories of the web users, without the rules of a policy.

## Who did what

If your Monitor account may open the **Web User Events**, **Data User History**
and **API Events** pages (see the
[permissions of each tool](../mcp.md#permissions-of-each-tool)), the client can answer who used the system and how:

- *"Which web users had the most events in the last 3 days, and how many failed?"*
  (what the Monitor users did).
- *"Which data users downloaded the most in the last 3 days, and over which
  protocol?"* (files uploaded and downloaded by data users).
- *"Which API clients had refused calls this week?"*

The event questions cover a window of at most 3 days (7 days for the rankings of
web user and API events).

## Look up how something works

The client can search and read the documentation of the running version, so you
can ask: *"How does the retry count of a destination work?"* or *"What does the
`ectrans.trace` option do?"* The answer comes from the pages of this
documentation for the version you run.

## How to read the answers

- **The tools report records, not causes.** They return what the system
  recorded. When the client suggests a cause, check it against the evidence it
  quotes (the transfer identifier, the error text, the trace).
- **Failure lists show the latest problem per retained transfer.** A transfer can
  appear after a successful requeue, and an empty answer does not prove that
  nothing failed.
- **Windows are bounded.** Each question covers a limited period: failures within
  the last 7 days, failure analysis and event questions at most 3 days, a transfer
  search at most 7 days within the last 90 days. Delivery traces and event logs
  are kept 14 days. The [tool reference](../mcp.md#tools) gives every limit; ask
  again with another period when needed.
- **You see what your Monitor account sees.** If a destination is missing, or the
  client reports a refusal, ask an administrator whether your account may read
  it. The [troubleshooting table](../mcp.md#troubleshooting) lists the usual errors.
- **Every call that reads operational data is audited**, and the token can be
  revoked at any time from the Monitor.

## Related pages

- [Operate with an AI client (MCP)](../mcp.md): what you can ask, the tools, the
  prompts, access tokens and limits. The REST routes under `/api/operations/v1/` are described there and in the
  [OpenAPI description](../operations-api.openapi.json).
- [Data transfers](../monitor-ui/data-transfers.md): the status, history and
  delivery trace of one transfer in the Monitor.
- [Web user options](../concepts/web-user-options.md): how administrators limit
  the number, lifetime and parallel calls of each user's tokens.
