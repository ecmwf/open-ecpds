# Daily operations with an AI client

This page shows how operators use an AI command-line client, connected to the
[read-only MCP service](../mcp.md), for the routine questions of running
OpenECPDS: what needs attention today, why a destination is late, whether a file
was delivered, what changed and who did what. The client asks the service for
the facts, and the person reads the answer and decides what to do.

The service only reads. Changes to destinations, hosts and transfers are made in
the Monitor or with the [command-line tool](ecpds-cli.md), as usual.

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

Use `weekly_report`, or type: *"Summarise the traffic of the last weeks, the
destinations with the most problems and what changed on them."*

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
  prompts, access tokens and limits.
- [Data transfers](../monitor-ui/data-transfers.md): the status, history and
  delivery trace of one transfer in the Monitor.
- [Web user options](../concepts/web-user-options.md): how administrators limit
  the number, lifetime and parallel calls of each user's tokens.
