<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<section class="mx-auto" style="max-width:70rem">
  <div class="d-flex align-items-center gap-2 mb-3 px-3 py-2 rounded"
       style="background:rgba(108,117,125,0.07); color:var(--bs-body-color); border-left:4px solid #6c757d;">
    <i class="bi bi-key-fill text-secondary flex-shrink-0" aria-hidden="true"></i>
    <span><strong>Access tokens</strong> &mdash; let an AI assistant (MCP) or a script (REST API) read ECPDS on your behalf</span>
    <a href="#" class="btn btn-sm btn-outline-info ms-auto flex-shrink-0" onclick="var el=document.getElementById('tokenGuideOffcanvas');if(el)bootstrap.Offcanvas.getOrCreateInstance(el).show();return false;" title="Open the Access Token Guide" aria-label="Open the Access Token Guide"><i class="bi bi-book"></i><span class="d-none d-sm-inline ms-1">Access Token Guide</span></a>
  </div>
  <% if (ecmwf.ecpds.master.plugin.http.spring.MobilePairingController.pairingAvailable()) { %>
  <div class="d-flex align-items-center gap-2 mb-3 px-3 py-2 rounded border">
    <i class="bi bi-phone flex-shrink-0" aria-hidden="true"></i>
    <span>Use the OpenECPDS mobile app? <strong>Pair a phone</strong> with your account, without copying a token. It appears in the list below and you can revoke it here.</span>
    <a class="btn btn-sm btn-outline-primary ms-auto flex-shrink-0" href="<c:out value='${pageContext.request.contextPath}'/>/do/mobilepairing">Pair a mobile app</a>
  </div>
  <% } %>
  <p>Tokens use your current permissions and the MCP client policy. They remain valid after signing out until they expire or are revoked.</p>
  <c:if test="${not empty tokenNotice}"><div class="alert alert-info" role="status"><c:out value="${tokenNotice}"/></div></c:if>
  <c:if test="${not empty tokenIssued}">
    <div class="alert alert-warning">
      <strong>Copy this token now. It will not be shown again.</strong>
      Treat it like a password and keep it outside repositories.
      <label class="form-label d-block mt-2" for="issued-token">Bearer token</label>
      <div class="input-group">
        <input id="issued-token" class="form-control font-monospace" type="text" readonly autocomplete="off" spellcheck="false" value="<c:out value='${tokenIssued.secret()}'/>">
        <button id="copy-token" class="btn btn-outline-secondary" type="button">Copy</button>
      </div>
      <p class="mb-0 mt-2 small" id="copy-status" role="status"></p>
      <p class="mt-2 mb-0">Endpoint: <code class="text-break"><c:out value="${tokenResource}"/></code><br>
        Send the token in the HTTP header <code>Authorization: Bearer &lt;token&gt;</code>.</p>
    </div>
  </c:if>
  <c:if test="${tokenBlocked}">
    <div class="alert alert-warning" role="alert">
      Access tokens are disabled for your account: your existing tokens no longer work and no new token can be
      created. You can still revoke the tokens below. Contact an administrator if you need access.
    </div>
  </c:if>
  <c:if test="${not tokenBlocked}">
  <div class="card shadow-sm mb-3">
    <div class="card-header fw-semibold">Create a token</div>
    <div class="card-body">
      <p class="small mb-2">You have <strong><c:out value="${tokenActiveCount}"/> of <c:out value="${tokenMaxActive}"/></strong> active tokens<span class="text-muted"> (<c:out value="${tokenOwnActive ? 'set on your account' : 'system default'}"/>)</span>.
        A token is valid for up to <strong><c:out value="${tokenMaxDays}"/> days</strong><span class="text-muted"> (<c:out value="${tokenOwnDays ? 'set on your account' : 'system default'}"/>)</span><c:if test="${tokenMaxConcurrent > 0}">, and all of your tokens together may run at most <strong><c:out value="${tokenMaxConcurrent}"/> calls at the same time</strong><span class="text-muted"> (<c:out value="${tokenOwnConcurrent ? 'set on your account' : 'system default'}"/>)</span></c:if>.
        A call over your own limit waits briefly, then fails with <code>RATE_LIMITED</code> (HTTP 429). When the system as a whole is busy, a call can also fail with <code>UNAVAILABLE</code> (HTTP 503) even if you are within your limits: wait a moment and try again.</p>
      <c:if test="${not empty tokenActivitySince}">
      <p class="small mb-2">Last 24 hours<span class="text-muted"> (counted since <c:out value="${tokenActivitySince}"/>; the count restarts when the Master restarts)</span>:
        <strong><c:out value="${tokenActivityCalls}"/></strong> calls, <strong><c:out value="${tokenActivityErrors}"/></strong> not successful, <strong><c:out value="${tokenActivityLimited}"/></strong> over your limit (<code>RATE_LIMITED</code>).</p>
      </c:if>
      <p class="small">Choose the shortest lifetime that suits the use; an unattended script needs a longer one and must be given a new token before the old one expires.</p>
      <form id="create-token-form" method="post" action="<c:out value='${pageContext.request.contextPath}'/>/do/mcptokens">
        <input type="hidden" name="operation" value="create">
        <input type="hidden" name="csrf" value="<c:out value='${tokenCsrf}'/>">
        <input type="hidden" name="nonce" value="<c:out value='${tokenNonce}'/>">
        <div class="row g-2 align-items-end">
          <div class="col-12 col-md-6"><label class="form-label" for="token-name">Name</label>
            <input id="token-name" name="name" class="form-control" maxlength="100" required autocomplete="off"></div>
          <div class="col-12 col-md-3"><label class="form-label" for="token-days">Expiry</label>
            <select id="token-days" name="days" class="form-select" required>
              <c:forEach var="choice" items="${tokenDayChoices}">
                <option value="<c:out value='${choice.days()}'/>"<c:if test="${choice.days() == tokenDefaultDays}"> selected</c:if>><c:out value="${choice.label()}"/></option>
              </c:forEach>
            </select></div>
          <div class="col-12 col-md-3"><button class="btn btn-primary" type="submit">Create token</button></div>
        </div>
      </form>
    </div>
  </div>
  </c:if>
  <div class="card shadow-sm">
    <div class="card-header fw-semibold">Your tokens</div>
    <div class="card-body">
      <c:if test="${not empty tokenListError}"><div class="alert alert-danger" role="alert"><c:out value="${tokenListError}"/></div></c:if>
      <div class="table-responsive"><table class="table table-sm align-middle">
        <thead><tr><th>Name</th><th>Created</th><th>Expires</th><th>Last used</th><th>Status</th><th></th></tr></thead>
        <tbody>
          <c:forEach var="row" items="${tokenRows}"><tr>
            <td class="text-break"><c:out value="${row.name}"/></td><td><c:out value="${row.created}"/></td>
            <td><c:out value="${row.expires}"/></td><td><c:out value="${row.lastUsed}"/></td>
            <td><c:out value="${row.status}"/></td><td class="text-end">
              <c:if test="${row.status == 'Active'}"><form class="m-0" method="post" action="<c:out value='${pageContext.request.contextPath}'/>/do/mcptokens" data-confirm="Revoke this token?">
                <input type="hidden" name="operation" value="revoke">
                <input type="hidden" name="csrf" value="<c:out value='${tokenCsrf}'/>">
                <input type="hidden" name="id" value="<c:out value='${row.id}'/>">
                <button type="submit" class="btn btn-sm btn-outline-danger">Revoke</button>
              </form></c:if>
            </td></tr></c:forEach>
        </tbody>
      </table></div>
      <c:if test="${empty tokenRows and empty tokenListError}"><p class="text-muted mb-0">No tokens.</p></c:if>
    </div>
  </div>
</section>
<jsp:include page="/WEB-INF/jsp/mcptokens/guide.jsp"/>
<script>
(() => {
    // Create the token in the background and show the result in place: the address stays an ordinary page
    // load, so reloading never offers to re-submit the (single-use) form.
    const form = document.getElementById("create-token-form");
    if (form && window.fetch) {
        form.addEventListener("submit", async (event) => {
            event.preventDefault();
            try {
                const response = await fetch(form.action, {
                    method: "POST", credentials: "same-origin", cache: "no-store",
                    headers: { "Content-Type": "application/x-www-form-urlencoded" },
                    body: new URLSearchParams(new FormData(form))
                });
                const html = await response.text();
                if (!(response.headers.get("Content-Type") || "").includes("text/html")) throw new Error();
                document.open();
                document.write(html);
                document.close();
            } catch (_) {
                form.submit();
            }
        });
    }
    const token = document.getElementById("issued-token");
    const button = document.getElementById("copy-token");
    if (!token || !button) return;
    const status = document.getElementById("copy-status");
    button.addEventListener("click", async () => {
        try {
            if (!navigator.clipboard || !navigator.clipboard.writeText) throw new Error();
            await navigator.clipboard.writeText(token.value);
            status.textContent = "Copied.";
        } catch (_) {
            token.focus();
            token.select();
            status.textContent = "Token selected. Copy it using your browser or keyboard.";
        }
    });
    window.addEventListener("pagehide", () => { token.value = ""; token.removeAttribute("value"); });
})();
</script>
