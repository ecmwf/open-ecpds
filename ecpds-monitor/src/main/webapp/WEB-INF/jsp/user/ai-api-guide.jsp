<%@ page pageEncoding="UTF-8" %>

<%-- AI & API Guide — offcanvas panel included from the web user pages --%>
<div class="offcanvas offcanvas-end" tabindex="-1" id="aiApiGuideOffcanvas"
     aria-labelledby="aiApiGuideLabel" style="width:760px;max-width:95vw;">
  <div class="offcanvas-header border-bottom py-2 px-3">
    <h6 class="offcanvas-title mb-0 fw-semibold" id="aiApiGuideLabel">
      <i class="bi bi-book me-2 text-info"></i>AI &amp; API Guide
    </h6>
    <button type="button" class="btn-close" data-bs-dismiss="offcanvas" aria-label="Close"></button>
  </div>
  <div class="offcanvas-body p-3" style="overflow-y:auto; font-size:0.85rem;">

    <ul class="nav nav-tabs nav-fill mb-3" id="aagTabs" role="tablist">
      <li class="nav-item"><button class="nav-link active small py-1" data-bs-toggle="tab" data-bs-target="#aag-overview" type="button"><i class="bi bi-grid me-1"></i>Overview</button></li>
      <li class="nav-item"><button class="nav-link small py-1" data-bs-toggle="tab" data-bs-target="#aag-tokens" type="button"><i class="bi bi-key me-1"></i>Tokens</button></li>
      <li class="nav-item"><button class="nav-link small py-1" data-bs-toggle="tab" data-bs-target="#aag-limits" type="button"><i class="bi bi-speedometer2 me-1"></i>Limits</button></li>
      <li class="nav-item"><button class="nav-link small py-1" data-bs-toggle="tab" data-bs-target="#aag-traffic" type="button"><i class="bi bi-robot me-1"></i>Traffic</button></li>
    </ul>

    <div class="tab-content">

      <%-- OVERVIEW --%>
      <div class="tab-pane fade show active" id="aag-overview" role="tabpanel">
        <div class="alert alert-info py-2 px-3 mb-3 small d-flex align-items-start gap-2">
          <i class="bi bi-info-circle-fill flex-shrink-0 mt-1"></i>
          <span>A web user can connect an <strong>AI client</strong> (through the MCP service) or a <strong>script</strong> (through the REST API) to OpenECPDS. Both use a <strong>personal access token</strong> and can only <strong>read</strong>.</span>
        </div>
        <p>Typical uses are asking in plain language which destinations have problems, why a transfer is late, whether a file was delivered, what changed on a destination, or who did what. The service never starts, stops, retries or changes anything: changes are made in the Monitor or with the command-line tool.</p>
        <ul class="ps-3">
          <li><strong>Same view as the Monitor</strong> &mdash; a token gives its owner's own view: the destinations and pages the user may open in the Monitor, and no others. Removing a permission or disabling the account takes effect within a few seconds.</li>
          <li><strong>No secrets</strong> &mdash; passwords, keys and tokens are left out, and options whose names say they hold a credential are masked.</li>
          <li><strong>Audited</strong> &mdash; every call that reads operational data is written to the Master's audit log with the web user's name.</li>
          <li><strong>No model provider</strong> &mdash; the model is the one of the client the user chooses.</li>
        </ul>
        <p class="mb-0">The <strong>AI &amp; API Traffic</strong> icon on this page opens the calls this user made, day by day.</p>
      </div>

      <%-- TOKENS --%>
      <div class="tab-pane fade" id="aag-tokens" role="tabpanel">
        <p>Each web user creates their own tokens. An administrator cannot create a token for another user, and a token never gives more than its owner has. An administrator can see the tokens of a user (never their secrets) on the web user page and revoke one or all of them.</p>
        <ol class="ps-3">
          <li>The user opens the user menu beside <strong>Sign Out</strong> and chooses <strong>Access tokens (AI &amp; API)</strong>. The page opens only at the Monitor's configured public address.</li>
          <li>The user enters a name, such as <em>My laptop</em>, chooses an expiry within the limit shown, and creates the token.</li>
          <li>The token is shown <strong>once</strong>. It is copied into the AI client or the script, as a bearer token in the <code>Authorization</code> header.</li>
        </ol>
        <p>The tokens page lists the names, creation and expiry times, last use and status of the user's tokens, and lets the user <strong>revoke</strong> any of them. A revoked token stops working within a few seconds.</p>
        <p class="mb-0">A token is issued for the Monitor the user is signed in to. With several Monitors, the user creates a token on each one they want to use.</p>
      </div>

      <%-- LIMITS --%>
      <div class="tab-pane fade" id="aag-limits" role="tabpanel">
        <p>The limits of a user come from the Master's defaults and can be set for one user in the <strong>AI &amp; API access</strong> fields of the web user's edit page, which write the <strong>Properties</strong> field. The properties are described in <em>Web User Options</em> of the documentation.</p>
        <div class="table-responsive">
          <table class="table table-sm table-bordered align-middle" style="font-size:0.82rem;">
            <thead class="table-light"><tr><th>Property</th><th>What it limits</th><th>Default</th><th>Largest value</th></tr></thead>
            <tbody>
              <tr><td><code>monitor.apiEnabled</code></td><td>Whether the user may use tokens at all. <code>no</code> refuses new tokens and stops the existing ones; they work again when set back to <code>yes</code>.</td><td><code>yes</code></td><td>&mdash;</td></tr>
              <tr><td><code>monitor.apiMaxConcurrent</code></td><td>Calls of the user running at the same time on the whole system.</td><td><code>8</code></td><td><code>256</code></td></tr>
              <tr><td><code>monitor.apiMaxActiveTokens</code></td><td>Active tokens of the user.</td><td><code>10</code></td><td><code>100</code></td></tr>
              <tr><td><code>monitor.apiMaxTokenDays</code></td><td>Longest lifetime of a token, in days.</td><td><code>365</code></td><td><code>365</code></td></tr>
            </tbody>
          </table>
        </div>
        <p>A call over the user's own limit waits a few seconds, then is <strong>refused</strong> (HTTP <code>429</code>, <code>RATE_LIMITED</code>). When the Master itself is full the answer is <code>UNAVAILABLE</code> (HTTP <code>503</code>). Changes of <code>monitor.apiEnabled</code> apply within a few seconds, the others within about ten seconds.</p>
        <p class="mb-0">The user sees their own limits, and the calls of the last 24 hours, on the <strong>Access tokens</strong> page.</p>
      </div>

      <%-- TRAFFIC --%>
      <div class="tab-pane fade" id="aag-traffic" role="tabpanel">
        <p>The <strong>AI &amp; API Traffic</strong> page shows, for this web user (or for all web users from <strong>Data Storage</strong>), the calls made with personal access tokens, day by day.</p>
        <ul class="ps-3">
          <li><strong>Calls</strong> &mdash; calls that reached the operational service, successful or not.</li>
          <li><strong>Failed</strong> &mdash; calls that ended in an error: not allowed, not found, timeout, service unavailable or refused.</li>
          <li><strong>Refused</strong> &mdash; calls refused because the user had too many calls at the same time. They are also counted as failed.</li>
          <li><strong>Average time</strong> &mdash; the time per call in the Master, including the time a call waited for a free place.</li>
        </ul>
        <p>Many refused calls mean that a client or script sends too many calls at once: lower its parallelism, or raise <code>monitor.apiMaxConcurrent</code> for this user. Many failed calls that are not refused usually mean that the user asks for destinations or pages they may not read.</p>
        <p class="mb-0">The figures are written to the database every minute. Hourly detail is kept 7 days, daily totals are kept indefinitely. The calls of the documentation tools are not counted, because they do not read operational data. The 24-hour count on the Access tokens page is kept in the memory of the Master and starts again at zero when the Master restarts; this page does not.</p>
      </div>

    </div>
  </div>
</div>
