<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<c:set var="base"><c:out value="${pageContext.request.contextPath}"/>/do/user/incoming</c:set>
<c:set var="id"><monitor:pathSegment value="${fields.id}"/></c:set>
<c:choose>
<c:when test="${incomingDelete}">
  <monitor:deleteWarning entityLabel="Data User" entityName="${fields.id}"/>
  <form method="post" action="${base}/edit/delete/${id}">
    <input type="hidden" name="csrf" value="<c:out value="${incomingCsrf}"/>">
    <monitor:deleteConfirmation entityLabel="Data User" entityName="${fields.id}"/>
    <button class="btn btn-danger" type="submit"><i class="bi bi-trash me-1"></i>Permanently Delete</button>
    <a class="btn btn-outline-secondary ms-2" href="${base}/${id}"><i class="bi bi-x me-1"></i>Cancel</a>
  </form>
</c:when>
<c:otherwise>
<c:if test="${not empty incomingError}"><div class="alert alert-danger"><c:out value="${incomingError}"/></div></c:if>
<div class="row g-3">
<div class="<c:choose><c:when test="${incomingInsert}">col-12</c:when><c:otherwise>col-12 col-lg-6</c:otherwise></c:choose> order-1">
<form id="incomingForm" method="post" action="${base}/edit/<c:choose><c:when test="${incomingInsert}">insert</c:when><c:otherwise>update/${id}</c:otherwise></c:choose>">
<input type="hidden" name="csrf" value="<c:out value="${incomingCsrf}"/>">
<input type="hidden" name="activePresent" value="true">
<input type="hidden" name="synchronizedPresent" value="true">
<div class="card">
  <div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)"><i class="bi bi-person-plus text-primary"></i> <span class="fw-semibold"><c:choose><c:when test="${incomingInsert}">Create</c:when><c:otherwise>Edit</c:otherwise></c:choose> Data User</span>
    <button type="button" class="btn btn-link btn-sm text-muted p-0" data-bs-toggle="collapse" data-bs-target="#incomingUserInfo" aria-expanded="false" aria-controls="incomingUserInfo" title="About this section"><i class="bi bi-info-circle"></i></button>
    <button type="button" class="btn btn-sm btn-outline-info ms-1" data-bs-toggle="offcanvas" data-bs-target="#portalServiceGuideOffcanvas" title="Open Portal Service Guide" aria-label="Open Portal Service Guide"><i class="bi bi-book"></i><span class="d-none d-sm-inline ms-1">Portal Service Guide</span></button>
  </div>
  <div class="collapse" id="incomingUserInfo"><div class="ecpds-help-panel">
    <strong class="d-block mb-1">Data User &mdash; overview</strong>
    <p class="mb-1">A <em>Data User</em> is an account that can connect to the <strong>OpenECPDS Data Portal</strong> (HTTPS, SFTP, FTP, WebDAV) to push or pull data files. Destinations and Data Policies control what data the user can access.</p>
    <ul class="mb-1 ps-3">
      <li><strong>Data Login</strong> &mdash; unique username used to authenticate against the Data Portal.</li>
      <li><strong>Portal Service</strong> &mdash; controls how access is granted: Standard Login requires credentials, Open Access allows unauthenticated access, and Self-Service provides generated credentials after email registration.</li>
      <li><strong>Comment</strong> &mdash; a free-text label to identify the account.</li>
      <li><strong>Country</strong> &mdash; country associated with this user, used to display the corresponding flag.</li>
      <li><strong>External authentication</strong> &mdash; uses the configured Master authentication provider instead of the local password; the provider must be active.</li>
      <li><strong>Or password</strong> &mdash; local password used when external authentication is disabled. Use <em>Generate</em> to create a secure random password.</li>
      <li><strong>Enabled</strong> &mdash; when disabled, the user cannot connect regardless of authentication mode.</li>
    </ul>
  </div></div>
  <div class="card-body"><div class="${incomingInsert ? 'row g-3' : 'd-flex flex-column gap-2'}">
    <div class="${incomingInsert ? 'col-12 col-md-6' : 'row g-2 align-items-center'}"><label class="${incomingInsert ? 'form-label form-label-sm fw-semibold text-muted mb-1' : 'col-sm-4 col-form-label col-form-label-sm fw-semibold text-muted mb-0'}" for="incomingId">Data Login<c:if test="${incomingInsert}"> <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="top" data-bs-content="Login name for this Data User. Use letters, digits, '_' and '.' only (e.g. john.doe_1)" tabindex="0"></i></c:if></label>
      <div class="${incomingInsert ? '' : 'col-sm-8'}"><c:choose><c:when test="${incomingInsert}"><div class="d-flex align-items-center gap-2"><input id="incomingId" name="id" maxlength="128" class="form-control form-control-sm" required pattern="[a-zA-Z0-9._]+" data-char-filter="a-zA-Z0-9._" value="<c:out value="${fields.id}"/>" data-pattern-feedback="incomingIdFeedback" data-availability-status="incomingIdStatus" data-availability-url="${base}/list" data-availability-label="Login" data-availability-taken="is already taken."><span id="incomingIdFeedback"></span></div><div id="incomingIdStatus" class="small mt-1" aria-live="polite"></div></c:when>
      <c:otherwise><span id="incomingId"><c:out value="${fields.id}"/></span></c:otherwise></c:choose></div>
    </div>
    <div class="${incomingInsert ? 'col-12 col-md-6' : 'row g-2 align-items-center'}"><label for="portalService" class="${incomingInsert ? 'form-label form-label-sm fw-semibold text-muted mb-1' : 'col-sm-4 col-form-label col-form-label-sm fw-semibold text-muted mb-0'}">Portal Service <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="Controls how users access the data portal. Standard Login: requires pre-configured credentials. Open Access: anyone can access without credentials. Self-Service: visitors register with their email and receive generated credentials." tabindex="0"></i></label>
      <div class="${incomingInsert ? '' : 'col-sm-8'}" style="min-width:0"><select id="portalService" name="portalService" class="form-select form-select-sm">
        <option value="standard-login" <c:if test="${fields.portalService == 'standard-login'}">selected</c:if>>Standard Login</option>
        <option value="open-access" <c:if test="${fields.portalService == 'open-access'}">selected</c:if>>Open Access</option>
        <option value="self-service" <c:if test="${fields.portalService == 'self-service'}">selected</c:if>>Self-Service</option>
      </select></div>
    </div>
    <div class="${incomingInsert ? 'col-12 col-md-6' : 'row g-2 align-items-center'}"><label for="incomingComment" class="${incomingInsert ? 'form-label form-label-sm fw-semibold text-muted mb-1' : 'col-sm-4 col-form-label col-form-label-sm fw-semibold text-muted mb-0'}">Comment <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="A short description or note for this user." tabindex="0"></i></label><div class="${incomingInsert ? '' : 'col-sm-8'}"><input id="incomingComment" maxlength="512" name="comment" class="form-control form-control-sm" value="<c:out value="${fields.comment}"/>"></div></div>
    <div class="${incomingInsert ? 'col-12 col-md-6' : 'row g-2 align-items-center'}"><label for="incomingCountry" class="${incomingInsert ? 'form-label form-label-sm fw-semibold text-muted mb-1' : 'col-sm-4 col-form-label col-form-label-sm fw-semibold text-muted mb-0'}">Country <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="Country associated with this user (used to display the corresponding flag)." tabindex="0"></i></label>
      <div class="${incomingInsert ? '' : 'col-sm-8'}" style="min-width:0"><select id="incomingCountry" name="countryIso" class="form-select form-select-sm">
        <option value="">None</option>
        <c:forEach items="${countryOptions}" var="country"><option value="<c:out value="${country.iso}"/>" <c:if test="${fields.countryIso == country.iso}">selected</c:if>><c:out value="${country.name}"/></option></c:forEach>
      </select></div>
    </div>
    <c:if test="${incomingInsert}"><div class="col-6"><label for="permissionPreset" class="form-label form-label-sm fw-semibold text-muted mb-1">Permissions <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="top" data-bs-content="Initial permissions for this user. All grants every available permission. Read Only grants non-writing permissions such as dir, get, mtime and size." tabindex="0"></i></label>
      <select id="permissionPreset" name="permissionPreset" class="form-select form-select-sm">
        <option value="none" <c:if test="${fields.permissionPreset == 'none'}">selected</c:if>>None</option>
        <option value="all" <c:if test="${fields.permissionPreset == 'all'}">selected</c:if>>All</option>
        <option value="read-only" <c:if test="${fields.permissionPreset == 'read-only'}">selected</c:if>>Read Only</option>
      </select><div class="form-text">None prevents login until permissions are added.</div>
    </div></c:if>
    <c:if test="${incomingInsert}"><div class="col-6"><label for="incomingActive" class="form-label form-label-sm fw-semibold text-muted mb-1">Enabled</label><div class="form-check form-switch mb-0"><input class="form-check-input" id="incomingActive" type="checkbox" name="active" value="true" <c:if test="${fields.active == 'true'}">checked</c:if>></div></div></c:if>
    <div id="standardLoginFields" class="${incomingInsert ? 'col-12' : ''}"><div class="${incomingInsert ? 'row g-3' : 'd-flex flex-column gap-2'}">
      <div class="${incomingInsert ? 'col-12 col-md-6' : 'row g-2 align-items-start'}"><label for="incomingSynchronized" class="${incomingInsert ? 'form-label form-label-sm fw-semibold text-muted mb-1' : 'col-sm-4 col-form-label col-form-label-sm fw-semibold text-muted mb-0'}">External authentication <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="Use the configured Master authentication provider instead of the local password." tabindex="0"></i></label><div class="${incomingInsert ? '' : 'col-sm-8'}"><div class="form-check form-switch mb-0"><input class="form-check-input" id="incomingSynchronized" type="checkbox" name="synchronized" value="true" <c:if test="${fields['synchronized'] == 'true'}">checked</c:if>></div>
        <c:if test="${authenticationProviderActive == false}"><div class="text-warning small">No external authentication provider is active; enabling this prevents login until one is configured.</div></c:if>
        <c:if test="${authenticationProviderActive == null}"><div class="text-warning small">External authentication provider status is unavailable.</div></c:if>
      </div></div>
      <div class="${incomingInsert ? 'col-12 col-md-6' : 'row g-2 align-items-center'}" id="passwordRow"><label for="incomingPassword" class="${incomingInsert ? 'form-label form-label-sm fw-semibold text-muted mb-1' : 'col-sm-4 col-form-label col-form-label-sm fw-semibold text-muted mb-0'}">Or password <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="Local password used when external authentication is disabled. Use 'Generate' to create a secure random password." tabindex="0"></i></label>
        <div class="${incomingInsert ? '' : 'col-sm-8'}"><div class="d-flex align-items-center gap-2"><input id="incomingPassword" name="password" type="password" class="form-control form-control-sm" autocomplete="new-password" maxlength="4096"><button type="button" class="btn btn-sm btn-outline-secondary" onclick="generateIncomingPassword()">Generate</button></div>
        <c:if test="${not incomingInsert}"><div class="form-text"><c:choose><c:when test="${passwordSet}">Password set.</c:when><c:otherwise>No password set.</c:otherwise></c:choose> Leave blank to keep it unchanged.</div></c:if>
      </div></div>
    </div></div>
    <c:if test="${not incomingInsert}"><div class="row g-2 align-items-center"><label for="s3Action" class="col-sm-4 col-form-label col-form-label-sm fw-semibold text-muted mb-0">S3 signing secret</label><div class="col-sm-8">
      <select id="s3Action" name="s3Action" class="form-select form-select-sm"><option value="">Leave unchanged</option><option value="replace">Set separate S3 secret</option><option value="disable">Disable signed S3 access</option></select>
      <input id="s3Secret" name="s3Secret" type="password" class="form-control form-control-sm mt-2" aria-label="New S3 signing secret" autocomplete="new-password" maxlength="128" hidden disabled>
      <div class="form-text"><c:out value="${s3CredentialStatus}"/>. Replacing or disabling this secret retires the legacy S3 credential.</div>
    </div></div><div class="row g-2 align-items-center"><label for="incomingActive" class="col-sm-4 col-form-label col-form-label-sm fw-semibold text-muted mb-0">Enabled</label><div class="col-sm-8"><div class="form-check form-switch mb-0"><input class="form-check-input" id="incomingActive" type="checkbox" name="active" value="true" <c:if test="${fields.active == 'true'}">checked</c:if>></div></div></div></c:if>
  </div></div>
</div>
</form></div>
<c:if test="${not incomingInsert}">
<div class="col-12 col-lg-6 order-2"><div class="row g-3">
  <div class="col-sm-6"><div class="card assoc-card h-100"><div class="card-header"><i class="bi bi-shield-check text-secondary"></i> <strong>Data Policies</strong><button type="button" class="btn btn-sm btn-outline-primary ms-auto" data-bs-toggle="collapse" data-bs-target="#incomingPolicyChooser" aria-expanded="false" aria-controls="incomingPolicyChooser"><i class="bi bi-plus-lg"></i> Add</button></div><div class="card-body p-2">
    <c:if test="${empty policies}"><p class="text-muted">No policies assigned.</p></c:if>
    <c:forEach items="${policies}" var="policy"><form class="d-inline" method="post" action="${base}/edit/update/${id}/deletePolicy/_"><input type="hidden" name="csrf" value="<c:out value="${incomingCsrf}"/>"><input type="hidden" name="selected" value="<c:out value="${policy.id}"/>"><span class="assoc-chip" title="<c:out value="${policy.comment}"/>"><c:out value="${policy.id}"/> <button class="assoc-remove" title="Remove" aria-label="Remove policy" type="submit" data-confirm="Remove this policy?"><i class="bi bi-x-lg"></i></button></span></form></c:forEach>
    <div class="collapse" id="incomingPolicyChooser"><c:if test="${not empty policyOptions}"><form method="post" action="${base}/edit/update/${id}/addPolicy/_" class="mb-0"><input type="hidden" name="csrf" value="<c:out value="${incomingCsrf}"/>"><input type="search" class="form-control form-control-sm assoc-search mb-1" data-incoming-association-search placeholder="Search policies..." aria-label="Search policies"><div style="max-height:180px;overflow-y:auto"><c:forEach items="${policyOptions}" var="option"><button type="submit" name="selected" value="<c:out value="${option.id}"/>" class="assoc-chooser-item d-flex align-items-center gap-1 px-2 py-1 rounded border-0 w-100 text-start"><i class="bi bi-plus-circle text-success small flex-shrink-0"></i><span title="<c:out value="${option.comment}"/>"><c:out value="${option.id}"/></span></button></c:forEach></div></form></c:if><c:if test="${empty policyOptions}"><p class="assoc-empty"><i class="bi bi-exclamation-triangle-fill flex-shrink-0"></i> No data policies available to add.</p></c:if></div>
  </div></div></div>
  <div class="col-sm-6"><div class="card assoc-card h-100"><div class="card-header"><i class="bi bi-gear text-secondary"></i> <strong>Permissions</strong>
    <div class="btn-group btn-group-sm ms-auto"><button type="button" class="btn btn-outline-primary" data-bs-toggle="collapse" data-bs-target="#incomingOperationChooser" aria-expanded="false" aria-controls="incomingOperationChooser"><i class="bi bi-plus-lg"></i> Add</button>
    <button type="button" class="btn btn-outline-secondary dropdown-toggle dropdown-toggle-split" data-bs-toggle="dropdown" aria-expanded="false"><span class="visually-hidden">Presets</span></button>
    <ul class="dropdown-menu dropdown-menu-end"><c:forEach items="${['addAllOperations','setReadOnlyOperations','deleteAllOperations']}" var="action"><li><form class="mb-0" method="post" action="${base}/edit/update/${id}/${action}/all"><input type="hidden" name="csrf" value="<c:out value="${incomingCsrf}"/>"><button type="submit" class="dropdown-item ${action == 'deleteAllOperations' ? 'text-danger' : ''}" data-confirm="Change permissions?"><c:choose><c:when test="${action == 'addAllOperations'}">Add All</c:when><c:when test="${action == 'setReadOnlyOperations'}">Read Only</c:when><c:otherwise>Remove All</c:otherwise></c:choose></button></form></li></c:forEach></ul></div>
  </div><div class="card-body p-2">
    <c:if test="${empty operations}"><div class="alert alert-warning d-flex align-items-start gap-2 py-2 px-3 mb-2 small" role="alert">
      <i class="bi bi-exclamation-triangle-fill flex-shrink-0"></i>
      <span><strong>No permissions assigned.</strong> All login attempts for this user will be denied until at least one permission is added. Use the preset dropdown above to assign <strong>Add All</strong> or <strong>Read Only</strong> permissions.</span>
    </div></c:if>
    <c:forEach items="${operations}" var="operation"><form class="d-inline" method="post" action="${base}/edit/update/${id}/deleteOperation/_"><input type="hidden" name="csrf" value="<c:out value="${incomingCsrf}"/>"><input type="hidden" name="selected" value="<c:out value="${operation.name}"/>"><span class="assoc-chip" title="<c:out value="${operation.comment}"/>"><c:out value="${operation.name}"/> <button class="assoc-remove" title="Remove" aria-label="Remove permission" type="submit" data-confirm="Remove this permission?"><i class="bi bi-x-lg"></i></button></span></form></c:forEach>
    <div class="collapse" id="incomingOperationChooser"><c:if test="${not empty operationOptions}"><form method="post" action="${base}/edit/update/${id}/addOperation/_" class="mb-0"><input type="hidden" name="csrf" value="<c:out value="${incomingCsrf}"/>"><input type="search" class="form-control form-control-sm assoc-search mb-1" data-incoming-association-search placeholder="Search permissions..." aria-label="Search permissions"><div style="max-height:180px;overflow-y:auto"><c:forEach items="${operationOptions}" var="option"><button type="submit" name="selected" value="<c:out value="${option.name}"/>" class="assoc-chooser-item d-flex align-items-center gap-1 px-2 py-1 rounded border-0 w-100 text-start"><i class="bi bi-plus-circle text-success small flex-shrink-0"></i><span title="<c:out value="${option.comment}"/>"><c:out value="${option.name}"/></span></button></c:forEach></div></form></c:if><c:if test="${empty operationOptions}"><p class="assoc-empty"><i class="bi bi-exclamation-triangle-fill flex-shrink-0"></i> No permissions available to add.</p></c:if></div>
  </div></div></div>
  <div class="col-12"><div class="card assoc-card"><div class="card-header"><i class="bi bi-geo-alt text-secondary"></i> <strong>Destinations</strong><button type="button" class="btn btn-sm btn-outline-primary ms-auto" data-bs-toggle="collapse" data-bs-target="#incomingDestinationChooser" aria-expanded="false" aria-controls="incomingDestinationChooser"><i class="bi bi-plus-lg"></i> Add</button></div><div class="card-body p-2">
    <c:if test="${empty destinations}">
      <c:set var="policyHasDestinations" value="false"/>
      <c:forEach items="${policies}" var="assignedPolicy"><c:if test="${not empty assignedPolicy.associatedDestinations}"><c:set var="policyHasDestinations" value="true"/></c:if></c:forEach>
      <c:choose>
        <c:when test="${policyHasDestinations}"><div class="alert alert-info d-flex align-items-start gap-2 py-2 px-3 mb-2 small" role="alert">
          <i class="bi bi-info-circle-fill flex-shrink-0 mt-1"></i><span>No destinations assigned directly, but access is granted through the associated Data <c:choose><c:when test="${fn:length(policies) gt 1}">Policies</c:when><c:otherwise>Policy</c:otherwise></c:choose>.</span>
        </div></c:when>
        <c:otherwise><div class="alert alert-warning d-flex align-items-start gap-2 py-2 px-3 mb-2 small" role="alert">
          <i class="bi bi-exclamation-triangle-fill flex-shrink-0"></i><span><strong>No destinations assigned.</strong> All login attempts for this user will be denied until at least one destination is added here or via an associated Data Policy.</span>
        </div></c:otherwise>
      </c:choose>
    </c:if>
    <c:forEach items="${destinations}" var="destination"><form class="d-inline" method="post" action="${base}/edit/update/${id}/deleteDestination/_"><input type="hidden" name="csrf" value="<c:out value="${incomingCsrf}"/>"><input type="hidden" name="selected" value="<c:out value="${destination.name}"/>"><span class="assoc-chip" title="<c:out value="${destination.comment}"/>"><c:out value="${destination.name}"/> <button class="assoc-remove" title="Remove" aria-label="Remove destination" type="submit" data-confirm="Remove this destination?"><i class="bi bi-x-lg"></i></button></span></form></c:forEach>
    <div class="collapse" id="incomingDestinationChooser"><c:if test="${not empty destinationOptions}"><form method="post" action="${base}/edit/update/${id}/addDestination/_" class="mb-0"><input type="hidden" name="csrf" value="<c:out value="${incomingCsrf}"/>"><input type="search" class="form-control form-control-sm assoc-search mb-1" data-incoming-association-search placeholder="Search destinations..." aria-label="Search destinations"><div style="max-height:180px;overflow-y:auto"><c:forEach items="${destinationOptions}" var="option"><button type="submit" name="selected" value="<c:out value="${option.name}"/>" class="assoc-chooser-item d-flex align-items-center gap-1 px-2 py-1 rounded border-0 w-100 text-start"><i class="bi bi-plus-circle text-success small flex-shrink-0"></i><span title="<c:out value="${option.value}"/>"><c:out value="${option.name}"/></span></button></c:forEach></div></form></c:if><c:if test="${empty destinationOptions}"><p class="assoc-empty"><i class="bi bi-exclamation-triangle-fill flex-shrink-0"></i> No destinations available to add.</p></c:if></div>
  </div></div></div>
</div></div>
</c:if>
<c:if test="${not incomingInsert}">
<div class="col-12 order-3"><jsp:include page="/WEB-INF/jsp/user/incoming-sessions.jsp"/></div>
</c:if>
<div class="col-12 order-4"><div class="card"><div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)"><i class="bi bi-sliders text-primary"></i> <span class="fw-semibold">Options</span></div>
  <div class="card-body p-2">
    <c:if test="${not empty uploadQuota or not empty downloadQuota}"><div class="d-flex flex-wrap gap-2 mb-2">
      <c:if test="${not empty uploadQuota}"><span class="badge rounded-pill bg-warning text-dark">Upload limit: <c:out value="${uploadQuota}"/></span></c:if>
      <c:if test="${not empty downloadQuota}"><span class="badge rounded-pill bg-info text-dark">Download limit: <c:out value="${downloadQuota}"/></span></c:if>
    </div></c:if>
    <div class="accordion" id="incomingOptionsAccordion">
      <div class="accordion-item"><h2 class="accordion-header" style="position:relative">
        <button class="accordion-button collapsed" id="incomingAccPropertiesBtn" type="button" data-bs-toggle="collapse" data-bs-target="#incomingAccProperties" aria-expanded="false" aria-controls="incomingAccProperties">Properties</button>
        <span role="button" tabindex="0" class="acc-help-btn" onclick="openIncomingHelp()" onkeydown="if(event.key==='Enter'||event.key===' ')openIncomingHelp()" title="Open properties reference"><i class="bi bi-question-circle"></i></span>
      </h2><div id="incomingAccProperties" class="accordion-collapse collapse" data-bs-parent="#incomingOptionsAccordion"><div class="accordion-body p-2">
        <pre id="incomingData" class="ace-panel"><c:out value="${fields.data}"/></pre>
        <textarea form="incomingForm" name="data" style="display:none"></textarea>
        <div class="d-flex align-items-center gap-2 mt-2"><button type="button" class="btn btn-sm btn-outline-secondary" onclick="formatSource(editorProperties)">Format</button><button type="button" class="btn btn-sm btn-outline-secondary" onclick="clearSource(editorProperties)">Clear</button><small class="text-muted ms-auto"><i class="bi bi-keyboard"></i> Ctrl+Space for completions</small></div>
      </div></div></div>
      <div class="accordion-item"><h2 class="accordion-header"><button class="accordion-button collapsed" type="button" data-bs-toggle="collapse" data-bs-target="#incomingAccSSHKeys" aria-expanded="false" aria-controls="incomingAccSSHKeys">Authorized SSH Keys</button></h2>
      <div id="incomingAccSSHKeys" class="accordion-collapse collapse" data-bs-parent="#incomingOptionsAccordion"><div class="accordion-body p-2">
        <pre id="incomingKeys" class="ace-panel"><c:out value="${fields.sshKeys}"/></pre>
        <textarea form="incomingForm" name="sshKeys" style="display:none"></textarea>
        <button type="button" class="btn btn-sm btn-outline-secondary mt-2" onclick="clearSource(editorKeys)">Clear</button>
      </div></div></div>
    </div>
  </div>
</div></div>
<div class="col-12 order-5"><button form="incomingForm" type="submit" class="btn btn-primary"><i class="bi ${incomingInsert ? 'bi-plus-lg' : 'bi-check-lg'} me-1" aria-hidden="true"></i>Process</button>
<a class="btn btn-outline-secondary ms-2" href="${base}<c:if test="${not incomingInsert}">/${id}</c:if>"><i class="bi bi-x me-1" aria-hidden="true"></i>Cancel</a></div>
</div>
<jsp:include page="/WEB-INF/jsp/user/portal-service-guide.jsp"/>
<div class="offcanvas offcanvas-end" tabindex="-1" id="incomingHelpOffcanvas" style="width:480px;max-width:95vw;"><div class="offcanvas-header"><h6>Properties Reference</h6><button type="button" class="btn-close" data-bs-dismiss="offcanvas"></button></div><div class="offcanvas-body"><div id="incomingHelpNav"></div><div id="incomingHelpContent"></div></div></div>
<script>
document.querySelectorAll('[data-incoming-association-search]').forEach(function(input) {
  input.addEventListener('keydown', function(event) {
    if (event.key === 'Enter') event.preventDefault();
  });
  input.addEventListener('input', function() {
    var query = input.value.trim().toLocaleLowerCase();
    input.form.querySelectorAll('.assoc-chooser-item').forEach(function(item) {
      if (item.textContent.toLocaleLowerCase().includes(query)) item.style.removeProperty('display');
      else item.style.setProperty('display', 'none', 'important');
    });
  });
});
var editorProperties = getEditorProperties(false, true, "incomingData", "crystal");
var editorKeys = getEditorProperties(false, false, "incomingKeys", "text");
editorProperties.setOptions({minLines: 10, maxLines: 20});
editorKeys.setOptions({minLines: 10, maxLines: 20});
var completions = [${completions}];
editorProperties.completers = [{
  getCompletions: function(editor, session, pos, prefix, callback) {
    var line = session.getLine(editor.getCursorPosition().row);
    var matches = completions.map(function(item) { return Object.assign({}, item, {value: item.caption + ' = ""'}); })
      .filter(function(item) { return !checkIfExist(editor, item.value) && (line.length === 0 || item.value.startsWith(line)); })
      .map(function(item) { item.value = prefix + item.value.substring(line.length); return item; });
    callback(null, matches);
  }
}];
function validateIncomingProperties() { checkEachLine(editorProperties, 'incomingAccPropertiesBtn'); }
editorProperties.getSession().on('change', validateIncomingProperties);
editorProperties.addEventListener('changeSelection', validateIncomingProperties);
validateIncomingProperties();
$('#incomingForm').on('submit', function() {
  $('textarea[name="data"]').val(editorProperties.getSession().getValue());
  $('textarea[name="sshKeys"]').val(editorKeys.getSession().getValue());
});
makeResizable(editorProperties); makeResizable(editorKeys);
document.getElementById('incomingAccProperties').addEventListener('shown.bs.collapse', function() { editorProperties.resize(true); });
document.getElementById('incomingAccSSHKeys').addEventListener('shown.bs.collapse', function() { editorKeys.resize(true); });
$(function() {
  $('#incomingHelpContent').html(getHelpHtmlContent(completions, 'Available Options for this Data User'));
  var nav = document.querySelector('#incomingHelpContent .help-nav'); if (nav) document.getElementById('incomingHelpNav').appendChild(nav);
});
function openIncomingHelp() { bootstrap.Offcanvas.getOrCreateInstance(document.getElementById('incomingHelpOffcanvas')).show(); }
function updateIncomingLogin() {
  var fields = document.getElementById('standardLoginFields');
  var password = document.getElementById('passwordRow');
  var synchronized = document.getElementById('incomingSynchronized');
  if (fields) fields.style.display = document.getElementById('portalService').value === 'standard-login' ? '' : 'none';
  if (password && synchronized) password.style.display = synchronized.checked ? 'none' : '';
}
document.getElementById('portalService').addEventListener('change', updateIncomingLogin);
var incomingSynchronized = document.getElementById('incomingSynchronized');
if (incomingSynchronized) incomingSynchronized.addEventListener('change', updateIncomingLogin);
updateIncomingLogin();
var s3Action = document.getElementById('s3Action');
if (s3Action) s3Action.addEventListener('change', function() {
  var field = document.getElementById('s3Secret'); field.hidden = field.disabled = this.value !== 'replace'; field.required = !field.disabled;
});
function generateIncomingPassword() {
  var password = getPassword(); document.getElementById('incomingPassword').value = password;
  confirmationDialog({title: 'Password Generated', message: 'Save this password; it will not be shown again: <code>' + $('<span>').text(password).html() + '</code>', confirmText: 'OK', showLoading: false, onConfirm: function() {}});
}
</script>
</c:otherwise>
</c:choose>
