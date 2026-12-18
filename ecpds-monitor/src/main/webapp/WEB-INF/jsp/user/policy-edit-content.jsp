<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<c:set var="base"><c:out value="${pageContext.request.contextPath}"/>/do/user/policy</c:set>
<c:set var="id"><monitor:pathSegment value="${fields.id}"/></c:set>
<c:choose>
<c:when test="${policyDelete}">
  <monitor:deleteWarning entityLabel="Data Policy" entityName="${fields.id}"/>
  <form method="post" action="${base}/edit/delete/${id}">
    <input type="hidden" name="csrf" value="<c:out value="${policyCsrf}"/>">
    <monitor:deleteConfirmation entityLabel="Data Policy" entityName="${fields.id}"/>
    <button class="btn btn-danger" type="submit"><i class="bi bi-trash me-1"></i>Permanently Delete</button>
    <a class="btn btn-outline-secondary ms-2" href="${base}/${id}"><i class="bi bi-x me-1"></i>Cancel</a>
  </form>
</c:when>
<c:otherwise>
<c:if test="${not empty policyError}"><div class="alert alert-danger"><c:out value="${policyError}"/></div></c:if>
<form id="policyForm" method="post" hidden action="${base}/edit/<c:choose><c:when test="${policyInsert}">insert</c:when><c:otherwise>update/${id}</c:otherwise></c:choose>">
<input type="hidden" name="csrf" value="<c:out value="${policyCsrf}"/>">
<input type="hidden" name="activePresent" value="true">
</form>
<div class="row g-3">
<div class="col-lg-6"><div class="card">
  <div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)"><i class="bi bi-shield-check text-primary"></i> <span class="fw-semibold"><c:choose><c:when test="${policyInsert}">Create</c:when><c:otherwise>Edit</c:otherwise></c:choose> Data Policy</span></div>
  <div class="card-body">
    <div class="row g-2 align-items-center"><div class="col-sm-4"><label class="col-form-label col-form-label-sm fw-semibold text-muted" for="policyId">Name</label></div>
    <div class="col-sm-8"><c:choose>
      <c:when test="${policyInsert}"><div class="d-flex align-items-center gap-2"><input form="policyForm" class="form-control form-control-sm" id="policyId" name="id" maxlength="32" required pattern="[a-zA-Z0-9]+([_.][a-zA-Z0-9]+)*" title="Must start and end with a letter or digit; underscores or dots may be used as single separators." data-char-filter="a-zA-Z0-9_." value="<c:out value="${fields.id}"/>" data-pattern-feedback="policyIdFeedback" data-availability-status="policyIdStatus" data-availability-url="${base}" data-availability-label="Policy" data-availability-taken="already exists."><span id="policyIdFeedback"></span></div><div id="policyIdStatus" class="small mt-1" aria-live="polite"></div></c:when>
      <c:otherwise><span id="policyId"><c:out value="${fields.id}"/></span></c:otherwise>
    </c:choose></div></div>
    <div class="row g-2 align-items-center mt-1"><div class="col-sm-4"><label class="col-form-label col-form-label-sm fw-semibold text-muted" for="policyComment">Comment</label></div>
    <div class="col-sm-8"><input form="policyForm" class="form-control form-control-sm" id="policyComment" name="comment" maxlength="512" value="<c:out value="${fields.comment}"/>"></div></div>
    <div class="row g-2 align-items-center mt-1"><div class="col-sm-4"><label class="col-form-label col-form-label-sm fw-semibold text-muted" for="policyActive">Enabled</label></div>
    <div class="col-sm-8"><div class="form-check form-switch mb-0"><input form="policyForm" class="form-check-input" id="policyActive" type="checkbox" name="active" value="true" <c:if test="${fields.active == 'true'}">checked</c:if>></div></div></div>
  </div>
</div></div>
<c:if test="${not policyInsert}">
<div class="col-lg-6"><div class="card assoc-card">
  <div class="card-header"><i class="bi bi-geo-alt text-secondary"></i> <strong>Destinations</strong>
    <div class="btn-group btn-group-sm ms-auto"><button type="button" class="btn btn-outline-primary" data-bs-toggle="collapse" data-bs-target="#policyDestChooser" aria-expanded="false" aria-controls="policyDestChooser"><i class="bi bi-plus-lg"></i> Add</button>
      <c:if test="${not empty destinations}"><button type="button" class="btn btn-outline-secondary dropdown-toggle dropdown-toggle-split" data-bs-toggle="dropdown" aria-expanded="false"><span class="visually-hidden">Toggle dropdown</span></button>
        <ul class="dropdown-menu dropdown-menu-end"><li><form method="post" action="${base}/edit/update/${id}/deleteAllDestinations/all" class="mb-0"><input type="hidden" name="csrf" value="<c:out value="${policyCsrf}"/>"><button type="submit" class="dropdown-item text-danger" data-confirm="Remove all destinations?"><i class="bi bi-trash me-1"></i>Remove All</button></form></li></ul></c:if>
    </div>
  </div>
  <div class="card-body p-2">
    <c:if test="${empty destinations}"><div class="alert alert-warning py-2 px-3 mb-2 small" role="alert">
      <div class="d-flex align-items-start gap-2 mb-1"><i class="bi bi-exclamation-triangle-fill flex-shrink-0"></i><strong>No destinations assigned.</strong></div>
      <div class="text-muted mb-2">Data users relying solely on this policy for destination access will be denied. Select one or more destinations below and click <em>Add Selected</em>.</div>
      <c:choose><c:when test="${not empty destinationOptions}">
        <form method="post" action="${base}/edit/update/${id}/addDestinations/_" class="mb-0" id="policyDestBulkForm">
          <input type="hidden" name="csrf" value="<c:out value="${policyCsrf}"/>">
          <input type="search" class="form-control form-control-sm mb-1" id="policyDestBulkSearch" placeholder="Search destinations..." aria-label="Search destinations">
          <div style="max-height:160px;overflow-y:auto;border:1px solid var(--bs-border-color);border-radius:4px">
            <c:forEach items="${destinationOptions}" var="destination"><label class="policy-destination-item d-flex align-items-center gap-2 px-2 py-1 m-0"><input type="checkbox" class="form-check-input flex-shrink-0 m-0" name="destination" value="<c:out value="${destination.name}"/>"><c:out value="${destination.name}"/><c:if test="${not empty destination.value}"><small class="text-muted ms-1"><c:out value="${destination.value}"/></small></c:if></label></c:forEach>
          </div>
          <div class="mt-2 d-flex gap-2"><button type="submit" class="btn btn-sm btn-warning" id="policyDestBulkAdd" disabled><i class="bi bi-plus-lg"></i> Add Selected</button><button type="button" class="btn btn-sm btn-outline-secondary" id="policyDestBulkSelectAll">Select All</button></div>
        </form>
      </c:when><c:otherwise><p class="text-muted small mb-0"><i class="bi bi-info-circle me-1"></i>All destinations are already assigned or none exist.</p></c:otherwise></c:choose>
    </div></c:if>
    <c:forEach items="${destinations}" var="destination">
      <form class="d-inline" method="post" action="${base}/edit/update/${id}/deleteDestination/_">
        <input type="hidden" name="csrf" value="<c:out value="${policyCsrf}"/>">
        <input type="hidden" name="destination" value="<c:out value="${destination.name}"/>">
        <span class="assoc-chip"><c:out value="${destination.name}"/> <button class="assoc-remove" type="submit" title="Remove" aria-label="Remove destination" data-confirm="Remove this destination?"><i class="bi bi-x-lg"></i></button></span>
      </form>
    </c:forEach>
    <div class="collapse" id="policyDestChooser">
      <c:choose><c:when test="${empty destinationOptions}"><p class="assoc-empty"><i class="bi bi-exclamation-triangle-fill flex-shrink-0"></i> No destinations available to add.</p></c:when><c:otherwise>
        <form method="post" action="${base}/edit/update/${id}/addDestination/_" class="mb-0">
          <input type="hidden" name="csrf" value="<c:out value="${policyCsrf}"/>">
          <input type="search" class="form-control form-control-sm assoc-search mb-1" id="policyDestSearch" placeholder="Search destinations..." aria-label="Search destinations">
          <div style="max-height:180px;overflow-y:auto"><c:forEach items="${destinationOptions}" var="destination"><button type="submit" name="destination" value="<c:out value="${destination.name}"/>" class="assoc-chooser-item d-flex align-items-center gap-1 px-2 py-1 rounded border-0 w-100 text-start"><i class="bi bi-plus-circle text-success small flex-shrink-0"></i><span title="<c:out value="${destination.value}"/>"><c:out value="${destination.name}"/></span></button></c:forEach></div>
        </form>
      </c:otherwise></c:choose>
    </div>
  </div>
</div></div>
</c:if>
</div>
<div class="card mt-3 mb-3">
  <div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)"><i class="bi bi-sliders text-primary"></i> <span class="fw-semibold">Options</span></div>
  <div class="card-body p-2"><div class="accordion" id="policyOptionsAccordion"><div class="accordion-item">
    <h2 class="accordion-header" style="position:relative">
      <button class="accordion-button collapsed" id="policyAccPropertiesBtn" type="button" data-bs-toggle="collapse" data-bs-target="#policyAccProperties" aria-expanded="false" aria-controls="policyAccProperties">Properties</button>
      <span role="button" tabindex="0" class="acc-help-btn" onclick="openPolicyHelp()" onkeydown="if(event.key==='Enter'||event.key===' ')openPolicyHelp()" title="Open properties reference"><i class="bi bi-question-circle"></i></span>
    </h2>
    <div id="policyAccProperties" class="accordion-collapse collapse" data-bs-parent="#policyOptionsAccordion"><div class="accordion-body p-2">
      <pre id="data" class="ace-panel"><c:out value="${fields.data}"/></pre>
      <textarea form="policyForm" name="data" style="display:none"></textarea>
      <div class="d-flex align-items-center gap-2 mt-2"><button type="button" class="btn btn-sm btn-outline-secondary" onclick="formatSource(editorProperties)">Format</button><button type="button" class="btn btn-sm btn-outline-secondary" onclick="clearSource(editorProperties)">Clear</button><small class="text-muted ms-auto"><i class="bi bi-keyboard"></i> Ctrl+Space for completions</small></div>
    </div></div>
  </div></div></div>
</div>
<button form="policyForm" type="submit" class="btn btn-primary"><i class="bi ${policyInsert ? 'bi-plus-lg' : 'bi-check-lg'} me-1" aria-hidden="true"></i>Process</button>
<a class="btn btn-outline-secondary ms-2" href="${base}<c:if test="${not policyInsert}">/${id}</c:if>"><i class="bi bi-x me-1" aria-hidden="true"></i>Cancel</a>
<div class="offcanvas offcanvas-end" tabindex="-1" id="policyHelpOffcanvas" style="width:480px;max-width:95vw;">
  <div class="offcanvas-header"><h6>Properties Reference</h6><button type="button" class="btn-close" data-bs-dismiss="offcanvas"></button></div>
  <div class="offcanvas-body"><div id="policyHelpNav"></div><div id="policyHelpContent"></div></div>
</div>
<script>
function filterPolicyChoices(input, selector) {
  input.addEventListener('keydown', function(event) { if (event.key === 'Enter') event.preventDefault(); });
  input.addEventListener('input', function() {
    var query = input.value.trim().toLocaleLowerCase();
    input.form.querySelectorAll(selector).forEach(function(item) {
      if (item.textContent.toLocaleLowerCase().includes(query)) item.style.removeProperty('display');
      else item.style.setProperty('display', 'none', 'important');
    });
  });
}
var policySearch = document.getElementById('policyDestSearch');
if (policySearch) filterPolicyChoices(policySearch, '.assoc-chooser-item');
var policyBulk = document.getElementById('policyDestBulkForm');
if (policyBulk) {
  filterPolicyChoices(document.getElementById('policyDestBulkSearch'), '.policy-destination-item');
  var policyAdd = document.getElementById('policyDestBulkAdd');
  function updatePolicyAdd() { policyAdd.disabled = !policyBulk.querySelector('input[name="destination"]:checked'); }
  policyBulk.addEventListener('change', updatePolicyAdd);
  document.getElementById('policyDestBulkSelectAll').addEventListener('click', function() {
    var visible = Array.from(policyBulk.querySelectorAll('.policy-destination-item'))
      .filter(function(item) { return item.style.display !== 'none'; });
    var select = visible.some(function(item) { return !item.querySelector('input').checked; });
    visible.forEach(function(item) { item.querySelector('input').checked = select; });
    updatePolicyAdd();
  });
}
var editorProperties = getEditorProperties(false, true, "data", "crystal");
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
$('#policyForm').on('submit', function() { $('textarea[name="data"]').val(editorProperties.getSession().getValue()); });
makeResizable(editorProperties);
document.getElementById('policyAccProperties').addEventListener('shown.bs.collapse', function() { editorProperties.resize(true); });
$(function() {
  $('#policyHelpContent').html(getHelpHtmlContent(completions, 'Available Options for this Data Policy'));
  var nav = document.querySelector('#policyHelpContent .help-nav');
  if (nav) document.getElementById('policyHelpNav').appendChild(nav);
});
function openPolicyHelp() { bootstrap.Offcanvas.getOrCreateInstance(document.getElementById('policyHelpOffcanvas')).show(); }
</script>
</c:otherwise>
</c:choose>
