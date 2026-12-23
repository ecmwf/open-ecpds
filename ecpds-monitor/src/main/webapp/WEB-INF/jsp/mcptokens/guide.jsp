<%@ page contentType="text/html;charset=UTF-8"%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%-- Access token guide offcanvas --%>
<c:set var="guideMcp" value="${empty tokenResource ? 'https://monitor.example/mcp/' : tokenResource}"/>
<c:set var="guideName" value="${empty tokenServerName ? 'ecpds' : tokenServerName}"/>
<c:set var="guideBase" value="${fn:contains(guideMcp, '/mcp/') ? fn:substringBefore(guideMcp, '/mcp/') : 'https://monitor.example'}"/>
<div class="offcanvas offcanvas-end" tabindex="-1" id="tokenGuideOffcanvas"
     aria-labelledby="tokenGuideLabel" style="width:760px;max-width:95vw;">
  <div class="offcanvas-header border-bottom py-2 px-3">
    <h6 class="offcanvas-title mb-0 fw-semibold" id="tokenGuideLabel">
      <i class="bi bi-book me-2 text-info"></i>Access Token Guide
    </h6>
    <button type="button" class="btn-close" data-bs-dismiss="offcanvas" aria-label="Close"></button>
  </div>
  <div class="offcanvas-body p-3" style="overflow-y:auto; font-size:0.85rem;">

    <div class="alert alert-info py-2 px-3 mb-3 small d-flex align-items-start gap-2">
      <i class="bi bi-info-circle flex-shrink-0 mt-1"></i>
      <div>A personal access token lets a program act as <strong>you</strong>, with read-only access to the destinations
      and data you can already see in this Monitor. It is meant for AI assistants (through the MCP service) and for
      scripts that automate checks (through the REST API). Both accept the same token.</div>
    </div>

    <ul class="nav nav-tabs nav-fill mb-3" role="tablist">
      <li class="nav-item"><button class="nav-link active small py-1" data-bs-toggle="tab" data-bs-target="#tkg-about" type="button"><i class="bi bi-key me-1"></i>About tokens</button></li>
      <li class="nav-item"><button class="nav-link small py-1" data-bs-toggle="tab" data-bs-target="#tkg-cli" type="button"><i class="bi bi-terminal me-1"></i>AI CLI</button></li>
      <li class="nav-item"><button class="nav-link small py-1" data-bs-toggle="tab" data-bs-target="#tkg-rest" type="button"><i class="bi bi-braces me-1"></i>REST API</button></li>
      <li class="nav-item"><button class="nav-link small py-1" data-bs-toggle="tab" data-bs-target="#tkg-safe" type="button"><i class="bi bi-shield-lock me-1"></i>Expiry &amp; safety</button></li>
    </ul>

    <div class="tab-content">

      <div class="tab-pane fade show active" id="tkg-about" role="tabpanel">
        <ul class="small mb-3">
          <li><strong>Create</strong> a token below, give it a name that says what uses it (for example
          <em>nightly-check</em> or <em>claude-laptop</em>), and pick how long it stays valid.</li>
          <li><strong>Copy it immediately</strong>: the secret is shown once and cannot be read again. If it is lost,
          revoke the token and create another.</li>
          <li>The token carries <strong>your permissions</strong>, limited further by the MCP client policy. It never
          gives more than you can see yourself, and it is <strong>read-only</strong>.</li>
          <li>It keeps working after you sign out, until it expires or you <strong>revoke</strong> it from the list
          below. <em>Last used</em> shows when it was last presented.</li>
          <li>Use <strong>one token per tool or script</strong>, so that a leaked or retired one can be revoked on its own.</li>
        </ul>
        <div class="table-responsive">
          <table class="table table-sm table-bordered small mb-0">
            <thead class="table-light"><tr><th>I want to&hellip;</th><th>Use</th></tr></thead>
            <tbody>
              <tr><td>Ask an AI assistant about destinations, queues, failures or traffic</td><td>The MCP endpoint, from an AI CLI or any MCP client (see <em>AI CLI</em>)</td></tr>
              <tr><td>Automate a check, a report or an alert from a script or a scheduler</td><td>The REST API (see <em>REST API</em>)</td></tr>
            </tbody>
          </table>
        </div>
      </div>

      <div class="tab-pane fade" id="tkg-cli" role="tabpanel">
        <p class="small text-muted mb-2">Any client that supports remote (Streamable HTTP) MCP servers and a custom
        <code>Authorization</code> header can connect. The endpoint of this Monitor is:</p>
        <pre class="small bg-body-tertiary border rounded p-2 mb-3 text-break" style="white-space:pre-wrap"><c:out value="${guideMcp}"/></pre>

        <h6 class="small fw-semibold">Claude Code</h6>
        <p class="small text-muted mb-1">Add the server once. Keep the token in an environment variable rather than typing it in the command:</p>
<pre class="small bg-body-tertiary border rounded p-2 mb-3" style="white-space:pre-wrap">export ECPDS_TOKEN='&lt;paste the token here&gt;'

claude mcp add --transport http <c:out value="${guideName}"/> <c:out value="${guideMcp}"/> \
  --header "Authorization: Bearer $ECPDS_TOKEN"</pre>

        <h6 class="small fw-semibold">Other MCP clients</h6>
        <p class="small text-muted mb-1">Most clients take a JSON entry of this shape (the exact keys differ, check the documentation of your client):</p>
<pre class="small bg-body-tertiary border rounded p-2 mb-3" style="white-space:pre-wrap">{
  "mcpServers": {
    "<c:out value="${guideName}"/>": {
      "type": "http",
      "url": "<c:out value="${guideMcp}"/>",
      "headers": { "Authorization": "Bearer &lt;token&gt;" }
    }
  }
}</pre>

        <h6 class="small fw-semibold">What to ask</h6>
        <ul class="small mb-0">
          <li>&ldquo;Which of my destinations have failed transfers in the last hour?&rdquo;</li>
          <li>&ldquo;Why is the transfer of <em>file</em> to <em>destination</em> stuck? Show its history.&rdquo;</li>
          <li>&ldquo;Is <em>destination</em> blocked, and what are its hosts and properties?&rdquo;</li>
          <li>&ldquo;Search the documentation for how to configure a data portal user.&rdquo;</li>
        </ul>
      </div>

      <div class="tab-pane fade" id="tkg-rest" role="tabpanel">
        <p class="small text-muted mb-2">The same token works against a read-only REST API, for scripts and schedulers.
        Send it in the <code>Authorization</code> header. Base address of this Monitor:</p>
        <pre class="small bg-body-tertiary border rounded p-2 mb-3 text-break" style="white-space:pre-wrap"><c:out value="${guideBase}"/>/api/operations/v1/</pre>

        <h6 class="small fw-semibold">Examples</h6>
<pre class="small bg-body-tertiary border rounded p-2 mb-3" style="white-space:pre-wrap">export ECPDS_TOKEN='&lt;paste the token here&gt;'
BASE=<c:out value="${guideBase}"/>/api/operations/v1

# Overview of everything you can see
curl --fail -H "Authorization: Bearer $ECPDS_TOKEN" "$BASE/overview"

# Destinations with bad transfers, worst first
curl --fail -H "Authorization: Bearer $ECPDS_TOKEN" \
  "$BASE/destinations?badTransfers=true&amp;sort=bad&amp;limit=20"

# One destination, its queue and its recent failures (UTC times, at most 24 h apart)
curl --fail -H "Authorization: Bearer $ECPDS_TOKEN" "$BASE/destinations/MY_DESTINATION"
curl --fail -H "Authorization: Bearer $ECPDS_TOKEN" "$BASE/destinations/MY_DESTINATION/queue"
curl --fail -H "Authorization: Bearer $ECPDS_TOKEN" \
  "$BASE/destinations/MY_DESTINATION/failures?from=2026-12-22T10:00:00Z&amp;until=2026-12-22T11:00:00Z"</pre>

        <h6 class="small fw-semibold">Automating a task</h6>
        <p class="small text-muted mb-1">A script run by cron or a scheduler that lists the destinations in trouble (needs <code>jq</code>):</p>
<pre class="small bg-body-tertiary border rounded p-2 mb-3" style="white-space:pre-wrap">#!/bin/sh
# Keep the token outside the script, for example in a file readable only by its owner
ECPDS_TOKEN=$(cat "$HOME/.ecpds-token")
BASE=<c:out value="${guideBase}"/>/api/operations/v1

curl -s --fail -H "Authorization: Bearer $ECPDS_TOKEN" \
  "$BASE/destinations?badTransfers=true&amp;limit=100" \
  | jq -r '.destinations[] | "\(.destination) \(.badTransferCount) bad, \(.queued) queued"'</pre>
        <p class="small text-muted mb-1">The same call in Python:</p>
<pre class="small bg-body-tertiary border rounded p-2 mb-3" style="white-space:pre-wrap">import os, requests
r = requests.get("<c:out value="${guideBase}"/>/api/operations/v1/destinations",
                 params={"badTransfers": "true", "limit": 100},
                 headers={"Authorization": "Bearer " + os.environ["ECPDS_TOKEN"]}, timeout=30)
r.raise_for_status()
for d in r.json()["destinations"]:
    print(d["destination"], d["badTransferCount"], d["queued"])</pre>
        <p class="small mb-0">Other routes cover hosts, destination and host properties, transfers, traffic, the change
        log, acquisition and Data User traffic. A <code>401</code> answer means the token is wrong, expired or revoked;
        <code>403</code> means your account may not read that destination.</p>
      </div>

      <div class="tab-pane fade" id="tkg-safe" role="tabpanel">
        <h6 class="small fw-semibold">Choosing the expiry</h6>
        <ul class="small">
          <li><strong>Interactive use</strong> (an AI assistant on your laptop): 7 to 30 days is usually enough, and
          you simply create a new token when it ends.</li>
          <li><strong>Unattended pipelines and monitoring</strong>: pick 90 days up to 12 months so the job is not
          interrupted. Put the expiry date in your calendar and create the replacement token <em>before</em> it ends;
          both can be valid together.</li>
          <li>The list below shows when each token expires. Expired tokens stop working at once.</li>
        </ul>
        <h6 class="small fw-semibold">Limits</h6>
        <ul class="small">
          <li>Your account has a limit on the number of active tokens and on how long a token may live, shown above
          the creation form. An administrator can change them for your account.</li>
          <li>The calls of all your tokens together are limited too<c:if test="${tokenMaxConcurrent > 0}"> (at most
          <strong><c:out value="${tokenMaxConcurrent}"/></strong> at the same time)</c:if>, on the whole system
          whichever Monitor you use. A call over the limit waits a few seconds, then is refused with
          <code>RATE_LIMITED</code> (HTTP <code>429</code> with a <code>Retry-After</code> header): wait and retry,
          and avoid sending many requests at once.</li>
        </ul>
        <h6 class="small fw-semibold">Keeping a token safe</h6>
        <ul class="small mb-0">
          <li>Treat it like a password: never put it in a repository, a ticket, a chat or a shared document.</li>
          <li>Store it in a secret store or an environment variable, in a file readable only by its owner if it must be
          on disk, and avoid typing it on a command line that is kept in the shell history.</li>
          <li>If it may have been seen by someone else, <strong>revoke it here</strong> and create a new one. Revoking
          takes effect immediately.</li>
          <li>Revoke the tokens you no longer use. The number of active tokens per user is limited.</li>
        </ul>
      </div>

    </div>
  </div>
</div>
