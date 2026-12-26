<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<c:set var="base"><c:out value="${pageContext.request.contextPath}"/>/do/user/user</c:set>
<c:set var="id"><monitor:pathSegment value="${webUser.id}"/></c:set>
<c:choose>
<c:when test="${webUserDelete}">
  <monitor:deleteWarning entityLabel="Web User" entityName="${fields.uid}"/>
  <form method="post" action="${base}/edit/delete/${id}">
    <input type="hidden" name="csrf" value="<c:out value="${webUserCsrf}"/>">
    <monitor:deleteConfirmation entityLabel="Web User" entityName="${fields.uid}"/>
    <button class="btn btn-danger" type="submit"><i class="bi bi-trash me-1"></i>Permanently Delete</button>
    <a class="btn btn-outline-secondary ms-2" href="${base}/${id}"><i class="bi bi-x me-1"></i>Cancel</a>
  </form>
</c:when>
<c:otherwise>
<c:if test="${not empty webUserError}"><div class="alert alert-danger"><c:out value="${webUserError}"/></div></c:if>
<div class="row g-3">
<div class="col-lg-6 order-1">
<form id="webUserForm" method="post" action="${base}/edit/<c:choose><c:when test="${webUserInsert}">insert</c:when><c:otherwise>update/${id}</c:otherwise></c:choose>">
  <input type="hidden" name="csrf" value="<c:out value="${webUserCsrf}"/>">
  <input type="hidden" name="activePresent" value="true">
  <div class="card">
    <div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)"><i class="bi bi-person-badge text-primary"></i> <span class="fw-semibold"><c:choose><c:when test="${webUserInsert}">Create</c:when><c:otherwise>Edit</c:otherwise></c:choose> Web User</span>
      <button type="button" class="btn btn-link btn-sm text-muted p-0" data-bs-toggle="collapse" data-bs-target="#webUserCardInfo" aria-expanded="false" aria-controls="webUserCardInfo" title="About this section"><i class="bi bi-info-circle"></i></button>
      <button type="button" class="btn btn-sm btn-outline-info ms-1" data-bs-toggle="offcanvas" data-bs-target="#aiApiGuideOffcanvas" title="Open AI &amp; API Guide" aria-label="Open AI &amp; API Guide"><i class="bi bi-book"></i><span class="d-none d-sm-inline ms-1">AI &amp; API Guide</span></button>
    </div>
    <div class="collapse" id="webUserCardInfo"><div class="ecpds-help-panel">
      <strong class="d-block mb-1">Web User &mdash; overview</strong>
      <p class="mb-1">A <em>Web User</em> is an account that can log in to the <strong>OpenECPDS Monitoring UI</strong>. Access is controlled by the <strong>Web Categories</strong> assigned to the account.</p>
      <ul class="mb-1 ps-3">
        <li><strong>Web Login</strong> &mdash; the unique username used to log in.</li>
        <li><strong>Password</strong> &mdash; used for local sign-in when no external authentication provider applies, and for operations that require local reauthentication. An existing password cannot be displayed.</li>
        <li><strong>Comment</strong> &mdash; a free-text label to identify the account.</li>
        <li><strong>Enabled</strong> &mdash; when disabled, the user cannot log in regardless of authentication mode.</li>
      </ul>
    </div></div>
    <div class="card-body">
      <div class="row g-2 align-items-center mb-2"><div class="col-sm-4"><label class="col-form-label col-form-label-sm fw-semibold text-muted" for="webUserUid">Web Login</label></div><div class="col-sm-8">
      <c:choose>
        <c:when test="${webUserInsert}"><div class="d-flex align-items-center gap-2"><input id="webUserUid" name="uid" maxlength="32" class="form-control form-control-sm" required pattern="[A-Za-z0-9]+(\.[A-Za-z0-9]+)*" title="Only letters and digits, optionally separated by a single '.'" data-char-filter="A-Za-z0-9." value="<c:out value="${fields.uid}"/>" data-pattern-feedback="webUserUidFeedback" data-pattern-detail="webUserUidDetail" data-availability-status="webUserUidStatus" data-availability-url="${base}/list" data-availability-label="Login" data-availability-taken="is already taken."><span id="webUserUidFeedback"></span></div><div id="webUserUidDetail" class="invalid-feedback" style="display:none">Must start and end with a letter or digit; single <code>.</code> separators only (e.g. <code>john.doe</code>).</div><div id="webUserUidStatus" class="small mt-1" aria-live="polite"></div></c:when>
        <c:otherwise><span id="webUserUid"><c:out value="${fields.uid}"/></span></c:otherwise>
      </c:choose>
      </div></div>
      <div class="row g-2 align-items-start mb-2"><div class="col-sm-4"><label class="col-form-label col-form-label-sm fw-semibold text-muted" for="password">Password</label></div><div class="col-sm-8">
      <div class="d-flex gap-2"><input id="password" name="password" type="password" class="form-control form-control-sm" autocomplete="new-password" maxlength="4096"><button type="button" class="btn btn-sm btn-outline-secondary" onclick="generatePassword()">Generate</button></div>
      <c:if test="${not webUserInsert}"><div class="form-text"><c:choose><c:when test="${passwordSet}">Password set.</c:when><c:otherwise>No password set.</c:otherwise></c:choose> Leave blank to keep it unchanged.</div></c:if>
      <c:if test="${authenticationProviderKnown}"><c:choose><c:when test="${authenticationProviderActive}"><div class="alert alert-warning mt-2">External authentication is active. This password is not used for login.</div></c:when><c:otherwise><div class="alert alert-info mt-2">No external authentication provider is active. This password is used for login.</div></c:otherwise></c:choose></c:if>
      </div></div>
      <div class="row g-2 align-items-center mb-2"><div class="col-sm-4"><label class="col-form-label col-form-label-sm fw-semibold text-muted" for="webUserName">Comment</label></div><div class="col-sm-8"><input id="webUserName" maxlength="255" name="name" class="form-control form-control-sm" value="<c:out value="${fields.name}"/>"></div></div>
      <div class="row g-2 align-items-center"><div class="col-sm-4"><label class="col-form-label col-form-label-sm fw-semibold text-muted" for="webUserActive">Enabled</label></div><div class="col-sm-8"><div class="form-check form-switch"><input id="webUserActive" name="active" type="checkbox" class="form-check-input" value="true" <c:if test="${fields.active == 'true'}">checked</c:if>></div></div></div>
    </div>
  </div>
</form></div>
<c:if test="${not webUserInsert}">
<div class="col-lg-6 order-2"><div class="card assoc-card"><div class="card-header"><i class="bi bi-folder2"></i> <strong>Associated Web Categories</strong>
  <div class="btn-group btn-group-sm ms-auto"><button type="button" class="btn btn-outline-primary" data-bs-toggle="collapse" data-bs-target="#webUserCategoryChooser" aria-expanded="false" aria-controls="webUserCategoryChooser"><i class="bi bi-plus-lg"></i> Add</button>
    <button type="button" class="btn btn-outline-secondary dropdown-toggle dropdown-toggle-split" data-bs-toggle="dropdown" aria-expanded="false"><span class="visually-hidden">Presets</span></button>
    <ul class="dropdown-menu dropdown-menu-end">
      <li><form class="mb-0" method="post" action="${base}/edit/update/${id}/setAdminCategories/all"><input type="hidden" name="csrf" value="<c:out value="${webUserCsrf}"/>"><button type="submit" class="dropdown-item" data-confirm="Replace all categories with the Admin preset?"><i class="bi bi-shield-fill text-warning me-1"></i>Admin Users</button></form></li>
      <li><form class="mb-0" method="post" action="${base}/edit/update/${id}/setMonitorCategories/all"><input type="hidden" name="csrf" value="<c:out value="${webUserCsrf}"/>"><button type="submit" class="dropdown-item" data-confirm="Replace all categories with the Monitor preset?"><i class="bi bi-eye text-info me-1"></i>Monitor Users</button></form></li>
      <c:if test="${not empty categories}"><li><hr class="dropdown-divider"></li><li><form class="mb-0" method="post" action="${base}/edit/update/${id}/deleteAllCategories/all"><input type="hidden" name="csrf" value="<c:out value="${webUserCsrf}"/>"><button type="submit" class="dropdown-item text-danger" data-confirm="Remove all web categories?"><i class="bi bi-trash me-1"></i>Remove All</button></form></li></c:if>
    </ul>
  </div>
</div>
  <div class="card-body p-2">
    <c:set var="hasMonitorCategory" value="false"/><c:set var="hasDestinationCategory" value="false"/><c:set var="hasOtherCategory" value="false"/>
    <c:forEach items="${categories}" var="category">
      <c:choose>
        <c:when test="${fn:endsWith(category.name, ' operations')}"><c:set var="hasDestinationCategory" value="true"/></c:when>
        <c:when test="${category.name == 'mstate' || category.name == 'monitoring' || category.name == 'transfers' || category.name == 'requirements'}"><c:set var="hasMonitorCategory" value="true"/></c:when>
        <c:otherwise><c:set var="hasOtherCategory" value="true"/></c:otherwise>
      </c:choose>
    </c:forEach>
    <c:if test="${hasMonitorCategory && not hasDestinationCategory && not hasOtherCategory}">
      <div class="alert alert-warning py-2 px-3 mb-2 small" role="alert">
        <div class="d-flex align-items-start gap-2 mb-1"><i class="bi bi-exclamation-triangle-fill flex-shrink-0"></i><strong>No destination assigned.</strong></div>
        <div class="text-muted mb-2">Monitor users must have at least one destination category. Select one or more destinations below and click <em>Add Selected</em>.</div>
        <c:set var="hasDestinationOptions" value="false"/>
        <c:forEach items="${categoryOptions}" var="category"><c:if test="${fn:endsWith(category.name, ' operations')}"><c:set var="hasDestinationOptions" value="true"/></c:if></c:forEach>
        <c:if test="${hasDestinationOptions}"><form method="post" action="${base}/edit/update/${id}/addCategories/_" class="mb-0" id="webUserDestinationForm">
          <input type="hidden" name="csrf" value="<c:out value="${webUserCsrf}"/>">
          <input type="search" class="form-control form-control-sm mb-1" id="webUserDestinationSearch" placeholder="Search destinations..." aria-label="Search destinations">
          <div style="max-height:160px;overflow-y:auto;border:1px solid var(--bs-border-color);border-radius:4px">
            <c:forEach items="${categoryOptions}" var="category"><c:if test="${fn:endsWith(category.name, ' operations')}">
              <label class="web-user-destination-item d-flex align-items-center gap-2 px-2 py-1 m-0"><input type="checkbox" class="form-check-input flex-shrink-0 m-0" name="category" value="<c:out value="${category.id}"/>"><c:out value="${fn:substring(category.name, 0, fn:length(category.name) - 11)}"/></label>
            </c:if></c:forEach>
          </div>
          <div class="mt-2 d-flex gap-2"><button type="submit" class="btn btn-sm btn-warning" id="webUserDestinationAdd" disabled><i class="bi bi-plus-lg"></i> Add Selected</button><button type="button" class="btn btn-sm btn-outline-secondary" id="webUserDestinationSelectAll">Select All</button></div>
        </form></c:if>
      </div>
    </c:if>
    <c:if test="${empty categories}"><div class="alert alert-danger d-flex align-items-start gap-2 py-2 px-3 mb-2 small" role="alert"><i class="bi bi-x-octagon-fill flex-shrink-0 mt-1"></i><div><strong>No web categories assigned.</strong> This user will not be able to log in to the portal until at least one category is added. Use the preset dropdown above to assign the <strong>Admin Users</strong> or <strong>Monitor Users</strong> category set.</div></div></c:if>
    <c:forEach items="${categories}" var="category">
      <form class="d-inline" method="post" action="${base}/edit/update/${id}/deleteCategory/_">
        <input type="hidden" name="csrf" value="<c:out value="${webUserCsrf}"/>"><input type="hidden" name="category" value="<c:out value="${category.id}"/>">
        <span class="assoc-chip" title="<c:out value="${category.description}"/>"><c:out value="${category.name}"/> <button class="assoc-remove" type="submit" title="Remove" aria-label="Remove web category" data-confirm="Remove this web category?"><i class="bi bi-x-lg"></i></button></span>
      </form>
    </c:forEach>
    <div class="collapse" id="webUserCategoryChooser">
    <c:if test="${not empty categoryOptions}">
      <form method="post" action="${base}/edit/update/${id}/addCategory/_" class="mb-0">
        <input type="hidden" name="csrf" value="<c:out value="${webUserCsrf}"/>">
        <input type="search" class="form-control form-control-sm assoc-search mb-1" id="webUserCategorySearch" placeholder="Search categories..." aria-label="Search categories">
        <div style="max-height:180px;overflow-y:auto"><c:forEach items="${categoryOptions}" var="category"><button type="submit" name="category" value="<c:out value="${category.id}"/>" class="assoc-chooser-item d-flex align-items-center gap-1 px-2 py-1 rounded border-0 w-100 text-start"><i class="bi bi-plus-circle text-success small flex-shrink-0"></i><span title="<c:out value="${category.description}"/>"><c:out value="${category.name}"/></span></button></c:forEach></div>
      </form>
    </c:if>
    <c:if test="${empty categoryOptions}"><p class="assoc-empty"><i class="bi bi-exclamation-triangle-fill flex-shrink-0"></i> No web categories available to add.</p></c:if>
    </div>
  </div>
</div></div>
</c:if>
  <div class="col-12 order-3"><div class="card"><div class="card-header"><i class="bi bi-sliders"></i> Options</div>
    <div class="card-body p-0"><div class="accordion" id="webUserOptionsAccordion">
      <div class="accordion-item"><h2 class="accordion-header">
        <button class="accordion-button collapsed" type="button" data-bs-toggle="collapse" data-bs-target="#webUserAccApi" aria-expanded="false" aria-controls="webUserAccApi"><i class="bi bi-robot me-2"></i>AI &amp; API access</button>
      </h2><div id="webUserAccApi" class="accordion-collapse collapse" data-bs-parent="#webUserOptionsAccordion"><div class="accordion-body p-2">
        <p class="small text-muted mb-2">Limits of the personal access tokens of this user. Leave a field empty to follow the defaults of the Master. The fields write the <code>monitor.api*</code> lines of the Properties.</p>
        <div class="row g-2">
          <div class="col-md-3"><label class="form-label small mb-0" for="apiEnabled">Access</label>
            <select class="form-select form-select-sm" id="apiEnabled" data-prop="monitor.apiEnabled"><option value="">Default (allowed)</option><option value="yes">Allowed</option><option value="no">Refused</option></select></div>
          <div class="col-md-3"><label class="form-label small mb-0" for="apiMaxConcurrent">Calls at the same time</label>
            <input type="number" class="form-control form-control-sm" id="apiMaxConcurrent" data-prop="monitor.apiMaxConcurrent" min="1" max="256" placeholder="default 8, at most 256"></div>
          <div class="col-md-3"><label class="form-label small mb-0" for="apiMaxActiveTokens">Active tokens</label>
            <input type="number" class="form-control form-control-sm" id="apiMaxActiveTokens" data-prop="monitor.apiMaxActiveTokens" min="1" max="100" placeholder="default 10, at most 100"></div>
          <div class="col-md-3"><label class="form-label small mb-0" for="apiMaxTokenDays">Longest lifetime (days)</label>
            <input type="number" class="form-control form-control-sm" id="apiMaxTokenDays" data-prop="monitor.apiMaxTokenDays" min="1" max="365" placeholder="default 365, at most 365"></div>
        </div>
      </div></div></div>
      <div class="accordion-item"><h2 class="accordion-header" style="position:relative">
        <button class="accordion-button collapsed" type="button" data-bs-toggle="collapse" data-bs-target="#webUserAccProperties" aria-expanded="false" aria-controls="webUserAccProperties">Properties</button>
        <span role="button" tabindex="0" class="acc-help-btn" onclick="openWebUserHelp()" onkeydown="if(event.key==='Enter'||event.key===' ')openWebUserHelp()" title="Open properties reference"><i class="bi bi-question-circle"></i></span>
      </h2><div id="webUserAccProperties" class="accordion-collapse collapse" data-bs-parent="#webUserOptionsAccordion"><div class="accordion-body p-2">
      <pre id="webUserData" class="ace-panel"><c:out value="${fields.data}"/></pre>
      <textarea form="webUserForm" name="data" style="display:none"></textarea>
      <div class="d-flex gap-2 mt-2"><button type="button" class="btn btn-sm btn-outline-secondary" onclick="formatSource(editorProperties)">Format</button><button type="button" class="btn btn-sm btn-outline-secondary" onclick="clearSource(editorProperties)">Clear</button></div>
    </div></div></div></div></div>
  </div></div>
  <div class="col-12 order-4">
  <button form="webUserForm" type="submit" class="btn btn-primary"><i class="bi ${webUserInsert ? 'bi-plus-lg' : 'bi-check-lg'} me-1" aria-hidden="true"></i>Process</button>
  <a class="btn btn-outline-secondary ms-2" href="${base}<c:if test="${not webUserInsert}">/${id}</c:if>"><i class="bi bi-x me-1" aria-hidden="true"></i>Cancel</a>
  </div>
</div>
<div class="offcanvas offcanvas-end" tabindex="-1" id="webUserHelpOffcanvas" style="width:480px;max-width:95vw;"><div class="offcanvas-header"><h6>Properties Reference</h6><button type="button" class="btn-close" data-bs-dismiss="offcanvas"></button></div><div class="offcanvas-body"><div id="webUserHelpNav"></div><div id="webUserHelpContent"></div></div></div>
<script>
function filterWebUserChoices(input, selector) {
  input.addEventListener('keydown', function(event) { if (event.key === 'Enter') event.preventDefault(); });
  input.addEventListener('input', function() {
    var query = input.value.trim().toLocaleLowerCase();
    input.form.querySelectorAll(selector).forEach(function(item) {
      if (item.textContent.toLocaleLowerCase().includes(query)) item.style.removeProperty('display');
      else item.style.setProperty('display', 'none', 'important');
    });
  });
}
var categorySearch = document.getElementById('webUserCategorySearch');
if (categorySearch) filterWebUserChoices(categorySearch, '.assoc-chooser-item');
var destinationForm = document.getElementById('webUserDestinationForm');
if (destinationForm) {
  var destinationSearch = document.getElementById('webUserDestinationSearch');
  var destinationAdd = document.getElementById('webUserDestinationAdd');
  filterWebUserChoices(destinationSearch, '.web-user-destination-item');
  function updateDestinationAdd() { destinationAdd.disabled = !destinationForm.querySelector('input[name="category"]:checked'); }
  destinationForm.addEventListener('change', updateDestinationAdd);
  document.getElementById('webUserDestinationSelectAll').addEventListener('click', function() {
    var visible = Array.from(destinationForm.querySelectorAll('.web-user-destination-item'))
      .filter(function(item) { return item.style.display !== 'none'; });
    var select = visible.some(function(item) { return !item.querySelector('input').checked; });
    visible.forEach(function(item) { item.querySelector('input').checked = select; });
    updateDestinationAdd();
  });
}
var editorProperties = getEditorProperties(false, true, "webUserData", "crystal");
editorProperties.setOptions({minLines: 10, maxLines: 20});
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
// The AI & API fields read and write the monitor.api* lines of the Properties text.
(function() {
  var fields = Array.prototype.slice.call(document.querySelectorAll('#webUserAccApi [data-prop]'));
  var busy = false;
  function lineOf(name) { return new RegExp('^\\s*' + name.replace(/\./g, '\\.') + '\\s*=\\s*"?([^"\\n]*)"?\\s*$', 'm'); }
  function load() {
    var text = editorProperties.getSession().getValue();
    fields.forEach(function(f) { var m = lineOf(f.dataset.prop).exec(text); f.value = m ? m[1].trim() : ''; });
  }
  function store(f) {
    var name = f.dataset.prop, value = f.value.trim();
    var lines = editorProperties.getSession().getValue().split('\n').filter(function(l) { return !lineOf(name).test(l); });
    while (lines.length && lines[lines.length - 1].trim() === '') lines.pop();
    if (value !== '') lines.push(name + ' = "' + value + '"');
    busy = true; editorProperties.getSession().setValue(lines.join('\n')); busy = false;
  }
  fields.forEach(function(f) { f.addEventListener('change', function() { store(f); }); });
  editorProperties.getSession().on('change', function() { if (!busy) load(); });
  load();
})();
$('#webUserForm').on('submit', function() { $('textarea[name="data"]').val(editorProperties.getSession().getValue()); });
makeResizable(editorProperties);
document.getElementById('webUserAccProperties').addEventListener('shown.bs.collapse', function() { editorProperties.resize(); });
$(function() {
  $('#webUserHelpContent').html(getHelpHtmlContent(completions, 'Available Options for this Web User'));
  var nav = document.querySelector('#webUserHelpContent .help-nav');
  if (nav) document.getElementById('webUserHelpNav').appendChild(nav);
});
function openWebUserHelp() { bootstrap.Offcanvas.getOrCreateInstance(document.getElementById('webUserHelpOffcanvas')).show(); }
function generatePassword() {
  var password = getPassword();
  document.getElementById('password').value = password;
  confirmationDialog({
    title: 'Password Generated',
    message: '<p>Save this password before continuing:</p><input class="form-control font-monospace" value="' + password + '" readonly>',
    confirmText: 'OK', cancelText: 'Dismiss', showLoading: false, onConfirm: function() {}, onCancel: function() {}
  });
}
</script>
<jsp:include page="/WEB-INF/jsp/user/ai-api-guide.jsp"/>
</c:otherwise>
</c:choose>
