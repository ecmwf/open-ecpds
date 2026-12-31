---
title: OpenECPDS mobile application (iPhone)
---

# OpenECPDS mobile application (iPhone)

![OpenECPDS application icon](img/mobile/ios-app-icon.png){ .ios-icon align=right }

The OpenECPDS application lets you follow your OpenECPDS system from an iPhone. It shows which
[destinations](glossary.md) are running, which have problems, which [hosts](glossary.md) are failing and where they
are, and it can answer questions in plain language through an optional assistant. It is **read-only**: it never starts,
stops or changes anything.

The application is open source. It is not yet published in the App Store: until it is, you build it yourself from the
[source code](https://github.com/ecmwf/open-ecpds/tree/master/mobile/ios) with Xcode and install it on your own iPhone.

<div class="ios-gallery" markdown>
<figure markdown>
![The Overview tab](img/mobile/ios-overview.webp)
<figcaption>Overview: counts and what needs a look</figcaption>
</figure>
<figure markdown>
![The Destinations tab](img/mobile/ios-destinations.webp)
<figcaption>Destinations: state of each one</figcaption>
</figure>
<figure markdown>
![The Hosts tab with the map](img/mobile/ios-hosts-map.webp)
<figcaption>Hosts: where they are, and which fail</figcaption>
</figure>
<figure markdown>
![The Assistant tab](img/mobile/ios-assistant.webp)
<figcaption>Assistant: questions in plain language</figcaption>
</figure>
</div>

The screenshots show a test installation. Names, addresses and the colours of the system appearance can differ on your phone.

This page is the user guide. Administrators who must switch pairing on for their users read
[Pairing a mobile application](mcp.md#pairing-a-mobile-application).

## How it works

The application is one more client of the OpenECPDS read-only [operations API](architecture/components.md#operations-api).
It reads the system through the REST routes described in the [OpenAPI file](operations-api.openapi.json), the same service
that AI clients reach through MCP. Pairing gives it no permission beyond what your account may read in the Monitor.

The assistant uses a read-only selection of the tools that MCP clients use. The application gives the model their names and
descriptions. When the model asks for one, the application makes the matching REST request and hands the result back to the
model. See [What is sent where](#what-is-sent-where).

## What you need

| You need | Details |
|---|---|
| An iPhone with iOS 27 or later | The application needs iOS 27 or later. |
| A web user account in the Monitor | You sign in to the Monitor on a computer once, to approve the phone. See [Users](monitor-ui/users.md). |
| The address of your Monitor | For example `https://monitor.example.org`. Your administrator gives it to you. The Monitor also shows it as a QR code. |
| A network path to the Monitor | If the Monitor is only reachable inside your organisation, connect the phone to that network or VPN first. |
| A certificate your phone trusts | The Monitor must use `https` with a certificate that the iPhone trusts. A certificate from a private authority works only after that authority is installed **and** enabled as trusted on the phone. Plain `http` is refused. |
| Pairing switched on | An administrator must have enabled it. If it is off, the application says that the server does not allow phones to connect. |
| For the on-device assistant only | An iPhone that supports Apple Intelligence, with Apple Intelligence turned on. |
| For a provider assistant only | An account and an API key from that provider (Claude, ChatGPT, Mistral or another compatible service). |

The application shows only what your account may read in the Monitor. Pairing gives it no extra permission.

## Connect the phone to a server (pairing)

You do this once for each server. You need a phone and a computer.

1. **On the computer**, sign in to the Monitor and open the user menu next to **Sign Out**. Choose **Pair a mobile app**.
   The page is at `<your Monitor address>/do/mobilepairing`. It shows a QR code. If the menu entry is missing, pairing is
   switched off: ask your administrator.
2. **On the phone**, open the application and choose **Add a server**. You can:
    - choose **Scan a QR code** and point the camera at the QR code on the computer screen (the first time, allow camera
      access); or
    - type or paste the address of the Monitor in the **Server address** field; or
    - scan the QR code with the normal Camera app. It opens the OpenECPDS application with the address already
      filled in (the link looks like `openecpds://connect?server=https%3A%2F%2Fmonitor.example.org`). The QR code
      contains the address only, never a secret.
3. Optionally give the server a **Name** (up to 40 characters). If you leave it empty, the application uses the host name
   of the address.
4. Choose **Continue**. The application checks the server and then shows an **eight-character code**, for example
   `K7QM-4XPD`, and the address of the pairing page. The code is valid for five minutes by default.
5. **On the computer**, in the **Enter the code shown in the application** box of the pairing page, type the code and
   choose **Continue**. Never type a code that someone else sent you.
6. The page shows the device name (`iPhone`), the platform, the application version and when and from where the request
   came. Check that it is your own phone, then choose **Approve**. Choose **Deny** if you did not start this yourself.
7. The phone shows **Connected**. The application reads the data and the tabs fill in.

The access is created for your account under the name `Mobile: iPhone` and appears on the **Access tokens (AI & API)**
page of the Monitor, where you can revoke it. See [Personal access tokens](mcp.md#personal-access-tokens).

While the code is shown, the phone also offers **Send the link** and **Copy**, to move the address of the pairing page to
the computer.

**Everything on the phone, without a computer.** Step 1 and the QR code are not needed if you know the address of the
Monitor: type it in step 2. When the code is shown, choose **Open it on this phone** (the address of the page is a link
too). The page opens in the browser of the phone. Sign in, choose **Copy the code** in the application and paste it in
the box of the pairing page (or type it), check the device name, choose **Approve**, and go back to the application. It
keeps waiting while you are in the browser, and it shows **Connected** when you return. The browser of the phone must
trust the certificate of the Monitor, as the application does. Only an `https` address is opened from the application.

The application can keep up to 10 servers. A server you have already added is not added twice: connecting again with
the same address reuses it.

## The five tabs

At the top of every tab, the name of the active server is a menu. Use it to switch server, to add a server or to edit the
list of servers. Pull down on a list to refresh it.

If the phone is not connected to the active server, each tab shows **Not connected** with a **Connect** button.
With no server yet, it shows **Welcome to OpenECPDS** and an **Add a server** button.

### Overview

A summary of every destination your account may read:

| Line | Meaning |
|---|---|
| Total, Enabled, Disabled | Number of destinations and how many are switched on or off. |
| With bad transfers | Destinations that have transfers the Monitor lists as bad (red when above 0). |
| Stuck | Destinations whose oldest transfer that is due has waited 60 minutes or more (orange when above 0). |
| With queued transfers | Destinations that have at least one waiting transfer. |
| Queued, Running, Stand-by | Transfers waiting, transfers being sent right now, and transfers on stand-by (held, as in the Monitor), over all destinations. |
| Scheduler status | The number of destinations for each status (see below). |

### Destinations

The list of destinations, with a search box and a filter button at the top right.

Each row shows the country flag, the name, the number of queued and running transfers, the number of bad transfers
in red, and the **status** on the right. A disabled destination has a red crossed circle and its name is struck through.
At the bottom, the list says how many destinations are shown out of the total. The application loads every destination of the list, 100 at a time, as soon as the screen opens, so the footer count grows until it reaches the total; a site with more than 5000 destinations says in the footer that only the first ones are loaded.

**Search** matches part of the destination name. Only letters, digits, `.`, `_` and `-` are used, up to 64 characters.

**Filter menu**:

| Menu | Choices |
|---|---|
| Show | All destinations, Enabled, Disabled, With bad transfers, Stuck (waiting 1 h or more), With queued transfers |
| Sort by | Name, Most bad transfers, Most queued, Longest waiting |
| Scheduler | Any status, or one status |
| Country | Any country, or one country (the list fills with the countries seen so far) |
| Clear filters | Appears when a filter is active |

The server does the filtering and sorting, so the counts are always those of the whole system.

#### Destination statuses and colours

The status is the one the Monitor shows, with the same colours. When an operator has set a status by hand, it follows the
name after a dash, for example `Stopped-admin`.

| Status | Colour | Meaning in short |
|---|---|---|
| Running | Green | The destination is sending transfers. |
| Restarting, Resending | Blue | The scheduler is restarting or resending. |
| Waiting, Retrying, Interrupted | Orange | Waiting for the next attempt, trying again, or interrupted. |
| Stopped, Failed, NoHosts, Initialized, Sleeping | Red | Stopped, failed, has no usable host, starting up, or paused between two retries. |
| Idle | Grey | Nothing to do. |
| Any other value | Grey | Shown as the server sent it. |

The [Destinations](monitor-ui/destinations.md) page of the Monitor describes the statuses in detail.

#### Destination detail

Touch a row to open it.

- **Destination**: the first section, headed with the kind of page so you know where you are after coming from a host:
  the status, whether it is enabled, and the country.
- **Transfers now**: queued transfers, running transfers, how long the oldest due transfer has waited, and the number of
  bad transfers (touch it, when it is not zero, to see the failed transfers of the last 7 days). If your account may not read the
  failure details of this destination, a note says so.
- **Hosts**: the hosts of the destination in priority order. A green dot means the host is activated. A red crossed
  circle and a struck-through name mean it is disabled. Errors of the last 24 hours appear in red, with the text of the last error under the host. A host your account
  may open has an arrow: touch it to open the page of the host. The other hosts are shown for information only.
- **Standby and done**: the transfers on stand-by (with their data size), the counts of other non-final statuses, and what
  was completed in the last 24 hours (number, data size and time of the latest one).
- **Transfers**: opens the list of the data transfers of the destination (see [Transfers of a destination](#transfers-of-a-destination)).
- **Setup**: opens the settings of the destination, read only, as its Parameters page shows them in the Monitor:
  **General** (data user, comment, transfer group, filter, last update), **Delivery** (on host failure, if target
  exists, delete from spool, group by date, force proxy, acquisition and the other switches), **Limits** (connections,
  retry and start counts and frequencies, requeue, pending, file size, rate, reset and inactivity; durations are shown as
  seconds, minutes or hours, and **Off** means the limit is switched off), **Notifications**, **Options** and the
  **Script**. The hosts of the destination are on the destination page, not here. Passwords are never shown, and option values that look like
  credentials appear as `********`; options that the Monitor does not show at all (the values the system keeps itself)
  are left out. Touch the information button (an **i** in a circle) next to an option to read what it does: a sheet shows
  the option name, the explanation the Monitor's editors give, and the value it has here. The text comes from the server
  (route `GET /api/operations/v1/option-help/{option}`, tool `ecpds_get_option_help`), so it matches the server's own
  version; if a server has no text for an option, the sheet says so. Pull down to refresh.

#### Transfers of a destination

**Transfers**, on the destination detail, lists the data transfers of the destination, newest first, under a heading per day.

- **A line** shows the file name, a coloured status (Done, Queued, Transferring, Requeued, Failed, Stopped and the others),
  the size, and when the transfer finished, started or was scheduled.
- **Search**: type a part of the file name in the search box and press search on the keyboard. Use letters, digits, spaces
  and `. _ / @ = + , : ~ -`, up to 128 characters.
- **Filter**: the filter button at the top right selects one status and the period (last 24 hours, 3 days or 7 days). The
  period applies to the product time, the date the Monitor shows, not to the time of delivery.
- **Long lists**: 50 transfers load at a time as you scroll, up to 1,000. When more match, the footer says that only the
  newest are shown: narrow the search. Pull down to refresh.
- **Transfer detail**: touch a line to see the number, size, times, number of starts and requeues, and the history step by
  step, newest first (the 50 newest steps of a long history). The host, the comments and the error texts appear only if
  your account may read the failure details of the destination.
- **Ask the assistant about this transfer** opens the Assistant tab with the question already asked.

### Hosts

Every host your account may open, as a list or as a map.

Open the menu at the top right (the circle with three dots) to choose **List** or **Map**, to choose the map style, and
to filter:

- **Show**: All hosts, Enabled, Disabled, With errors (24 h).
- **Type**: All types, or one of the types present (Dissemination, Acquisition, Replication, Source, Backup, Proxy).
- **Search** (in the list view): matches the name, address, place, network, type or comment.

In the list, a host is green when it is enabled and has no errors in the last 24 hours, red when it has errors (the number
is shown), and grey with a **Disabled** label when it is switched off. The footer says how many hosts are shown. The
application loads up to 5000 hosts; if there are more, the footer says that only the first ones are loaded.

On the **map**, each host with a known location is a marker, coloured the same way. A line at the top gives the legend
(OK, Errors, Disabled) and how many hosts are on the map. Hosts with no known location are only in the list. Touch a
marker to see a card with the host, and touch the card to open its detail. The map styles are:

- **Standard**: a plain map.
- **Satellite**: satellite images with place names.
- **3D**: a tilted view with terrain. Touching a host moves the view close to it.

The map shows the hosts, not your phone, so the application never asks for your location.

The **host detail** starts with a section headed **Host** and shows: enabled or not, type, errors in the last 24 hours and the time of the latest error, a small map
and the place with a link **Open in Maps**, and the connection details your account may read (address, network, transfer
method, cloud provider, number of destinations that use it, comment).

When a host has errors in the last 24 hours, **What are the errors?** explains them (see [Errors of a host](#errors-of-a-host)).

The **Setup** row on the host detail opens the settings of the host, read only: connection (type, address, network,
login, directory), limits (connections, retries, transfer group, filter, acquisition frequency), connection check,
notifications, options and script. It uses the server route `GET /api/operations/v1/hosts/{id}` (tool
`ecpds_get_host_settings`) and needs the permission to open the host in the Monitor: if your account may not open it, the
page says so. Passwords are never shown and option values that look like credentials appear as `********`. The same page
is reached from a destination too: touch a host in its **Hosts** section.

The **Destinations** section of the host detail lists the destinations that use the host, as delivery host (with its
priority) or as acquisition source, each with its status. Only the destinations your account may read are listed, and
nothing says how many others there are. Touch one to open its page. The list comes from the server route
`GET /api/operations/v1/hosts/{id}/destinations` (tool `ecpds_get_host_destinations`) and shows at most 200.

#### Errors of a host

**What are the errors?**, on the host detail, appears when the host had errors in the last 24 hours. The page checks each
destination that uses the host (the first 10 that your account may read) and fills in as the answers arrive. For each
destination it shows:

- **The error texts**, grouped: an example of the text, how many times it happened, its share of the errors, and when it
  first and last happened.
- **The recent failed attempts**: touch one to read its **trace**, what the transfer module reported during that attempt
  (a long trace keeps its first and last lines), and to open the transfer itself.

A destination whose failures your account may not read says so. A host name that the server cannot use in a search (unusual
characters) says that its errors cannot be listed here: open the destination in the Monitor. **Ask the assistant about
these errors** opens the Assistant tab with the question. The texts describe what the system recorded, not the cause.
Traces are written for failed attempts by default and kept 14 days; the host option `ectrans.trace` can switch them off or
record every attempt (see [ECtrans common options](transfer-modules/ectrans.md)).

### Assistant

The assistant answers questions about your server in plain language, for example "Which destinations have bad
transfers?". It only reads: it looks the facts up with read-only tools and summarises them. It has to be set up first, in
**Settings > Assistant**; until then the tab says **Assistant not set up** and offers **Choose a source** or **Open
settings**. See [The assistant](#the-assistant) below.

### Settings

- **Server**: the name and address of the active server, **Add a server**, and **Edit servers**. If the server has not
  answered for more than an hour, an orange warning says so and points to Diagnostics.
- **Assistant**: which model answers (see below).
- **This phone**: shows **Connected** (green) when the phone holds access and the server answered the last time the
  application asked it, **Paired** (grey) when the phone holds access but the server has not been asked yet since the
  application started, **Paired, but the server is not answering** (orange) when the last request got no answer, and
  **Not connected** when the phone holds no access. **Disconnect from this server** asks for confirmation. The
  phone then forgets its access and you pair again to use it. The access itself stays valid on the server until you revoke
  it on the access tokens page. **Connect** starts pairing again.
- **Diagnostics**: tests and information about the connection (see below).

#### Servers

**Edit servers** lists the servers. Touch one to rename it, change its address, **Use this server**, or **Remove from this
phone**. Swipe a row to remove it. Changing the address removes the access stored on the phone for that server, so you
connect again; this makes sure a different server never receives the access meant for the old one. Removing a server only
affects the phone: to end its access on the server, revoke it on the **Access tokens (AI & API)** page.

An address must start with `https://` and contain only the host name and an optional port, with no path and no user
name, for example `https://monitor.example.org:8443`. If you type it without `https://`, the application adds it.

#### Diagnostics

The **Diagnostics** page helps when something does not work, and gives your administrator facts to work with.

- **Server**: the name, the software version the server reported, **Last read** (how long ago the application last got an
  answer; orange after an hour), **This phone** (Paired or Not paired: whether the phone holds access) and **Server**
  (Answering, or Not answering with the time since and the reason, for example that the server cannot be reached; **Not asked yet**
  right after the application starts). A server that is down does not remove the access: the phone stays paired and
  recovers by itself when the server answers again.
- **Test the connection**: contacts the server without signing in and shows the product, the version and whether pairing
  is available.
- With an access: **Renew access now** (the server accepts it only late in the life of the access; otherwise it answers
  "too early"), **Show capabilities** (which kinds of data your account can read) and **Show overview**.

The result appears at the bottom with the time. You can **Copy** or **Share** it, or **Clear** it.

## The assistant

### Choosing what answers

<figure class="ios-single" markdown>
![Settings > Assistant, with an OpenAI-compatible source](img/mobile/ios-assistant-settings.webp)
<figcaption>Settings &gt; Assistant, here with an OpenAI-compatible source</figcaption>
</figure>

Open **Settings > Assistant**. The **Source** menu offers:

| Source | Where the question is processed |
|---|---|
| **None** | Nothing. The assistant is off and nothing is sent anywhere. |
| **On this iPhone** | By the Apple model built into the phone. Nothing leaves the phone except the read requests to your OpenECPDS server. It needs an iPhone that supports Apple Intelligence, with Apple Intelligence turned on. It uses two tools only: the overview and the list of destinations. |
| **Claude (Anthropic)** | By Anthropic, through your own API key. |
| **ChatGPT (OpenAI)** | By OpenAI, through your own API key. |
| **Mistral** | By Mistral AI, through your own API key. |
| **Other (OpenAI-compatible)** | By a server you enter, for example an Azure OpenAI service, Gemini's compatible endpoint or a server you run yourself (Ollama, vLLM). |

The first time you open the assistant, the application selects **On this iPhone** if the phone can run it, and **None**
otherwise. It never picks a company for you.

For a provider, set up three things in the same screen:

1. **Consent.** When you pick a provider, the application asks **Send your questions to <company>?** and explains what
   will be sent. Choose **Allow** to continue or **Cancel**. Consent is kept **for each provider separately**.
2. **API key.** Type the key in **API key** and choose **Save key**. The key is stored in the iPhone Keychain, readable
   only while the phone is unlocked, and it is never copied to other devices or to backups. **Remove key** deletes it.
   For **Other**, the key is optional if your own server does not need one.
3. **Model name.** The default for Claude is `claude-opus-5-6` and for Mistral `mistral-large-latest`. For ChatGPT and
   for **Other**, type the name of the model you want to use, or touch **Choose from the server**: the application asks
   the server for its list of models (`GET <server address>/models`, with your API key if you saved one, sent to that
   server only) and you pick one from a searchable list. Models that cannot answer questions, such as embedding models,
   are left out. If the server has no list or refuses the key, the screen says so and you type the name. You can change
   it at any time.

For **Other**, also enter the **Server address**: the address of the compatible service up to its version, for example
`https://host/v1`. It must start with `https://`. `http://` is accepted only for a server on your own network (this
device, a `.local` name, or a private network address). Your consent applies to that address only: another address asks
again.

The **Allowed** list at the bottom of the screen shows every provider you allowed. **Withdraw** removes the consent and
stops using that provider immediately. The saved key stays on the phone until you choose **Remove key**.

### What is sent where

| What | Goes to |
|---|---|
| The read requests (overview, destinations, hosts, queues and so on) | Your OpenECPDS server, with your access. Always. |
| Your question, and what the tools returned (destination names, counts, states, the file names and error texts of transfers, and for some tools host settings, delivery traces or the change log) | The provider you chose, over the internet, together with your API key. Nothing is sent to a provider you have not allowed. |
| Your API key | Only the provider it belongs to. It is kept in the Keychain and is never sent to your OpenECPDS server. |
| Your question, with the **On this iPhone** source | Nobody. It stays on the phone. |

Do not use a provider for a server whose data must stay inside your organisation, and check that your administrator
allows it. Tool results are treated as data, not as instructions, and the assistant is told to ignore any instruction found
in them.

### Asking questions

Open the **Assistant** tab. With a new conversation you see **Suggested questions**. They come from your server, so they
are the same as the [prompts](mcp.md#prompts) of the MCP service (a daily check, destinations with problems, why a
destination is late, what changed, whether a file was delivered, and so on). A question that needs a value opens a small form first.
For a destination you choose from a searchable list of the destinations your account can see, so you do not have to
type the name; other values, such as a file name, are typed. The application hides a suggestion that its source cannot answer, for example
those that need more than the two on-device tools. Or type your own question in the box at the bottom and send it with the
arrow button.

Under each answer, a pill **Evidence** holds what the answer rests on when you touch it: the evidence the model wrote, in
plain words (the server's prompt asks the model to end its answer with a line `Evidence:` and the application moves that part
into the pill; a model that words it as `Sources:` or `Based on:` is recognised too, any other wording stays in the answer), then, under **Technical details**, the
read-only calls made to your server, each with the arguments the model sent. Check it if an answer looks surprising. To hide the pill, switch off **Show evidence** in the top-right menu or in the
Assistant settings (Settings tab); the choice is kept on the phone. The assistant describes what the system recorded; it does not decide a cause, and the model can make
mistakes.

The keyboard covers the tab bar while you type. To get it out of the way, pull the conversation down, touch the
conversation, or choose the keyboard button at the right of the question box; then the tabs are reachable again.

In an answer, the names of destinations and hosts that your server returned during the conversation are underlined.
Touch one to open its page, with a back button to return to the answer; the same permissions apply as in the
Destinations and Hosts tabs, and a page your account may not open says so. A name is underlined only if it appears
whole, with the same capitals, and has at least 3 characters, and only if the server returned it: a name the model
wrote from memory is not a link. A host name that two hosts share is not a link either.

The suggested questions are not lost once a conversation has started: touch the lightbulb next to the question box, or
**Suggested questions** in the top-right menu, to see the list again and pick one.

The top-right menu has **Stop waiting** (while an answer is awaited), **Copy conversation**, **Clear conversation**, **Suggested questions**, **Show evidence**
and **Assistant settings**. Copy puts every question and answer on the clipboard as plain text, with the evidence only if it is shown. Clear removes the whole
conversation from the screen and from the model's memory. While the model is answering, the send button becomes a stop button: touch it, or **Stop waiting**,
to give up; the question stays on the screen marked as stopped and the conversation continues as if it had not been asked. A conversation belongs to one server: switching
server starts a new one. At most 8 tool calls are made for one answer by default; the server can change this.

With a provider, the application can use 21 read-only tools: the overview, the list of destinations and of hosts, the settings of a
host and the destinations that use it, the explanation of an option, a destination's status, queue, hosts and recent failures, the analysis of its failures and the trace of a failed attempt, its change log, destination and host properties, a transfer and a
search of transfers, the traffic and acquisition figures, and the live figures of the system (bytes of the last 24 hours, Data Portal activity, storage). These are a subset of the [MCP tools](mcp.md#tools). Their
results are limited to 32 KB each by default.

## Access, renewal and revocation

- The access of the phone is a [personal access token](mcp.md#personal-access-tokens) named `Mobile: iPhone`. It is valid
  for 60 days by default, or less if your administrator limits it.
- The application **renews it by itself** during the last part of its life, while you use it. You do not pair again. If
  the phone is not used for a long time and the access expires, pair again.
- A pairing also ends after a maximum time set by the administrator (365 days by default), even with renewals.
- You or an administrator can **revoke** the access at any time on the **Access tokens (AI & API)** page of the Monitor. The
  phone stops working at its next request, the application forgets the access, and the tabs show **Not connected**.
  Revoke the access at once if you lose the phone.
- Disabling your account also stops the application.

## What the application can and cannot do

| It can | It cannot |
|---|---|
| Show the overview, destinations, hosts, the places of hosts, the transfers of a destination and the errors of a host | Start, stop, retry or delete a transfer |
| Show queues, standby and completed transfers and recent errors | Change a destination, a host, a user or any setting |
| Search and filter the destinations and hosts | Show passwords, keys or tokens, which the server never returns |
| Answer questions with an assistant | Show more than your account can read in the Monitor |
| Work with up to 10 servers | Work without a network connection |

Make changes in the [Monitor](monitor-ui/overview.md) or with the [command-line tool](use-cases/ecpds-cli.md).

## Privacy and security

- The application talks to your server over `https` only.
- The access is stored in the iPhone Keychain, readable only while the phone is unlocked, and not copied to other devices
  or backups.
- Pairing never puts a secret in the QR code or in a link. The access is encrypted for the application's own key before
  it leaves the server, and you approve the pairing yourself on the Monitor.
- The camera is used only to scan the QR code. The application does not ask for your location.
- A provider assistant sends data to that provider only after you allowed it (see [What is sent where](#what-is-sent-where)).

## Troubleshooting

| What you see | What to do |
|---|---|
| **Not connected** on every tab | The phone has no valid access to the active server. Choose **Connect** and pair again. Your access may have been revoked, expired, or removed with **Disconnect**. Also check that the right server is selected in the menu at the top. |
| **Add a server**: "does not look like an OpenECPDS server" | The address is wrong or points to another website. Use the address your administrator gave you, without a path. |
| "This server does not allow phones to connect" | Pairing is switched off on the server. Ask your administrator to enable it. |
| "The security certificate of this server is not trusted by this phone" | The phone does not trust the Monitor's certificate. Ask your administrator how to install and enable the certificate authority on the iPhone. |
| "This address was not found" or "The server does not answer" | Check the spelling, then check that the phone is on the right network or VPN and that the Monitor is running. |
| "The code expired before it was approved" | You did not approve within the time allowed (five minutes by default). Choose **Add a server** again and approve sooner. |
| "The request was denied on the computer" | Someone chose **Deny**. Start again. |
| "Too many attempts" | Wait a few minutes. The server limits pairing attempts. After five wrong codes the page refuses codes for ten minutes. |
| The pairing page says the code is not valid | The code was typed wrongly or has expired. Start again in the application. |
| Approval is refused on the page | You already have the maximum number of active tokens, or the API is disabled for your account. Revoke an old access on the **Access tokens (AI & API)** page, or ask your administrator. |
| **Scan a QR code** does nothing or says the camera is not available | Allow camera access for the application in the iPhone Settings, or type the address. A Simulator has no camera. |
| "That QR code is not an OpenECPDS server code" | Scan the QR code on the **Pair a mobile app** page of the Monitor, not another code. |
| **Hosts** says **No hosts** | Your account cannot open any host. Ask an administrator to give you access to the host pages. |
| A host is on the list but not on the map | Its location is unknown. Only hosts with a known location are on the map. |
| **Hosts** or other tabs say **Could not load** | The server answered with an error or could not be reached. Choose **Try again**. If it persists, open **Settings > Diagnostics** and run **Test the connection**. |
| The orange warning "No answer from this server for over an hour" | The server was not reachable for an hour. Check the network or VPN and the server, then pull down on a list. |
| The assistant says it is not set up | Open **Settings > Assistant** and choose a source, allow the provider, add the API key and the model name. The message tells which one is missing. |
| **On this iPhone** is unavailable, "This iPhone cannot run the built-in Apple model" | The phone does not support Apple Intelligence. Choose a provider instead. |
| "Apple Intelligence is turned off" | Turn it on in the iPhone Settings, under Apple Intelligence & Siri. |
| "The built-in Apple model is still being downloaded or prepared" | Wait a few minutes and try again, or choose a provider. |
| "The provider rejected the API key" | The key is wrong, expired or has no credit. Remove it and save a correct one. |
| "Enter the name of the model first" | For ChatGPT and **Other**, type a model name in **Settings > Assistant**, or choose **Choose from the server** to pick one from the list. |
| "This server does not offer a list of its models" | The server has no models list (`GET <address>/models`). Type the model name yourself. |
| An answer is missing or says the model stopped asking for tools | The question needed too many steps. Ask a narrower question. |
| An answer ends with "The answer reached the length limit." | The model stopped because it reached its maximum answer length. With Claude the application allows 4,096 tokens (about 3,000 words); another server uses its own maximum, which also depends on the context size it is configured with. Ask a narrower question or split it. For your own server, raise its maximum output or its context length. |
| **Transfers** says "The server refused this search. Try a shorter period or another file name." | The server did not accept the search. Use a shorter period or another part of the file name, then choose **Try again**. |
| **Transfers** says "Your account may not list the transfers of this destination." | Your account cannot open the transfers of this destination in the Monitor. Ask an administrator for access. |
| **Transfers** shows "The next transfers could not be loaded" under the list | The transfers already shown are valid; only the next page failed. Choose **Load more**. |

If the problem stays, send your administrator the text from **Settings > Diagnostics** (use **Copy** or **Share**). The
administrator can also check [Troubleshooting pairing](mcp.md#troubleshooting-pairing) and the
[Troubleshooting](mcp.md#troubleshooting) table.
