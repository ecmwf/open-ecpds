<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%
    final boolean hasPassword = Boolean.TRUE.equals(request.getAttribute("hasPassword"));
    final String capError   = (String) request.getAttribute("capError");
    final String capSuccess = (String) request.getAttribute("capSuccess");
%>

<div class="mb-4 px-3 py-3 rounded" style="background:rgba(108,117,125,0.07); border-left:4px solid #6c757d; font-size:0.85rem; color:var(--bs-body-color);">
    <div class="d-flex align-items-start gap-2">
        <i class="bi bi-key-fill text-secondary flex-shrink-0 mt-1"></i>
        <span>
            The <strong>Critical Password</strong> is required to confirm irreversible administrative actions
            (such as purging all data). It is separate from your normal administrator password and is stored as a
            secure hash in the database. Only administrators can set or renew it.
        </span>
    </div>
</div>

<% if (capError != null) { %>
<div class="alert alert-danger d-flex gap-2 mb-4" role="alert">
    <i class="bi bi-exclamation-circle-fill flex-shrink-0 mt-1"></i>
    <span><c:out value="${capError}"/></span>
</div>
<% } %>

<% if (capSuccess != null) { %>
<div id="criticalPasswordSuccess" class="alert alert-success fade show d-flex gap-2 mb-4" role="status">
    <i class="bi bi-check-circle-fill flex-shrink-0 mt-1"></i>
    <span><c:out value="${capSuccess}"/></span>
</div>
<script>
    setTimeout(function() {
        var el = document.getElementById('criticalPasswordSuccess');
        if (el) bootstrap.Alert.getOrCreateInstance(el).close();
    }, 5000);
</script>
<% } %>

<div class="card shadow-sm mb-4" style="max-width:540px;">
    <div class="card-header fw-semibold d-flex align-items-center gap-2">
        <i class="bi bi-key-fill"></i>
        <span><% if (hasPassword) { %>Renew Critical Password<% } else { %>Set Critical Password<% } %></span>
        <button class="btn btn-link btn-sm text-muted p-0" type="button"
            data-bs-toggle="collapse" data-bs-target="#capInfo"
            aria-expanded="false" title="About this section">
          <i class="bi bi-info-circle"></i>
        </button>
    </div>
    <div class="collapse" id="capInfo">
      <div class="ecpds-help-panel">
        <strong class="d-block mb-1">About the Critical Password</strong>
        <ul class="mb-0 ps-3">
            <li>Stored as a SHA-256 hash in the database — the plaintext is never persisted.</li>
            <li>Independent of your administrator login credentials.</li>
            <li>Required when performing destructive operations such as <em>Purge All Data</em>.</li>
            <li>Only administrators with access to this <em>System Configuration</em> page can set or renew it.</li>
            <li>Renewing the password takes effect immediately for all logged-in administrators.</li>
        </ul>
      </div>
    </div>
    <div class="card-body">
        <% if (!hasPassword && !Boolean.TRUE.equals(request.getAttribute("capUnavailable"))) { %>
        <div class="alert alert-warning mb-3 py-2 px-3 d-flex gap-2" role="alert">
            <i class="bi bi-exclamation-triangle-fill flex-shrink-0 mt-1"></i>
            <span>No Critical Password has been configured yet. Please set one before performing any
            irreversible administrative actions.</span>
        </div>
        <% } %>

        <c:if test="${not capUnavailable}">
        <form method="post" action="${pageContext.request.contextPath}/do/admin/criticalpassword" autocomplete="off">
            <input type="hidden" name="csrf" value="<c:out value="${capCsrf}"/>">

            <% if (hasPassword) { %>
            <div class="mb-3">
                <label for="currentPassword" class="form-label fw-semibold">Current Password</label>
                <input type="password" class="form-control" id="currentPassword" name="currentPassword"
                       autocomplete="current-password" required />
                <div class="form-text text-muted">Enter the existing Critical Password to confirm your identity.</div>
            </div>
            <% } %>

            <div class="mb-3">
                <label for="newPassword" class="form-label fw-semibold">New Password</label>
                <input type="password" class="form-control" id="newPassword" name="newPassword"
                       autocomplete="new-password" minlength="12" required />
                <div class="form-text text-muted">Minimum 12 characters. Choose a strong, unique password.</div>
            </div>

            <div class="mb-4">
                <label for="confirmPassword" class="form-label fw-semibold">Confirm New Password</label>
                <input type="password" class="form-control" id="confirmPassword" name="confirmPassword"
                       autocomplete="new-password" minlength="12" required />
            </div>

            <div class="d-flex gap-2">
                <button type="submit" class="btn btn-warning">
                    <i class="bi bi-key-fill me-1"></i>
                    <% if (hasPassword) { %>Renew Password<% } else { %>Set Password<% } %>
                </button>
            </div>
        </form>
        </c:if>
    </div>
</div>
