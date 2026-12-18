<%@ page session="true"%>
<%@ taglib uri="jakarta.tags.core" prefix="c"%>
<%@ taglib uri="jakarta.tags.functions" prefix="fn"%>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor"%>
<c:if test="${not empty groupError}"><div class="alert alert-danger"><c:out value="${groupError}"/></div></c:if>
<c:choose><c:when test="${groupDelete}">
<c:choose><c:when test="${not empty group.transferServers}"><div class="alert alert-warning"><strong>Transfer Group cannot be deleted yet.</strong> Remove its Data Movers first.<ul><c:forEach var="server" items="${group.transferServers}"><li><a href="<c:out value="${pageContext.request.contextPath}"/>/do/datafile/transferserver/<monitor:pathSegment value="${server.name}"/>"><c:out value="${server.name}"/></a></li></c:forEach></ul></div></c:when>
<c:otherwise><div class="alert alert-danger"><strong>This action is permanent and cannot be undone.</strong><p>Deleting Transfer Group <strong><c:out value="${group.name}"/></strong> unassigns its Hosts and Destinations. Data files stored exclusively on its Data Movers and not retrievable from a Source Host will become permanently unavailable.</p></div></c:otherwise></c:choose>
<form method="post" action="<c:out value="${pageContext.request.contextPath}"/>/do/datafile/transfergroup/edit/delete/<monitor:pathSegment value="${group.id}"/>"><input type="hidden" name="csrf" value="<c:out value="${groupCsrf}"/>"><c:if test="${empty group.transferServers}"><monitor:deleteConfirmation entityLabel="Transfer Group" entityName="${group.name}"/><button type="submit" class="btn btn-danger"><i class="bi bi-trash me-1"></i>Permanently Delete</button></c:if> <a class="btn btn-outline-secondary ms-2" href="<c:out value="${pageContext.request.contextPath}"/>/do/datafile/transfergroup/<monitor:pathSegment value="${group.id}"/>"><i class="bi bi-x me-1"></i>Cancel</a></form>
</c:when><c:otherwise>
<form id="groupForm" method="post" action="<c:out value="${pageContext.request.contextPath}"/>/do/datafile/transfergroup/edit/<c:choose><c:when test="${groupInsert}">insert</c:when><c:otherwise>update/<monitor:pathSegment value="${group.id}"/></c:otherwise></c:choose>">
<input type="hidden" name="csrf" value="<c:out value="${groupCsrf}"/>">
<c:choose>
  <c:when test="${groupInsert}">
    <div class="d-flex align-items-center gap-2 mb-3 px-3 py-2 rounded"
         style="background:rgba(13,110,253,0.06); color:var(--bs-body-color); border-left:4px solid #0d6efd;">
      <i class="bi bi-collection text-primary flex-shrink-0"></i>
      <span>Create a new Transfer Group to organise Data Movers.</span>
    </div>
  </c:when>
  <c:otherwise>
    <div class="d-flex align-items-center gap-2 mb-3 px-3 py-2 rounded"
         style="background:rgba(13,110,253,0.06); color:var(--bs-body-color); border-left:4px solid #0d6efd;">
      <i class="bi bi-collection text-primary flex-shrink-0"></i>
      <span>Edit the Transfer Group configuration.</span>
    </div>
  </c:otherwise>
</c:choose>

<%-- Card: Identity --%>
<div class="card border-0 shadow-sm mb-3">
  <div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
    <i class="bi bi-tag text-primary"></i>
    <span class="fw-semibold">Identity</span>
  </div>
  <div class="card-body">
    <div class="row g-3">
      <div class="col-sm-6">
        <label class="form-label mb-1">Name</label>
        <c:if test="${groupInsert}">
          <input id="name" name="name" type="text" maxlength="32"
            class="form-control form-control-sm"
            required
            pattern="[a-zA-Z0-9]+([_-][a-zA-Z0-9]+)*"
            title="Must start and end with a letter or digit; '_' or '-' allowed as single separators (e.g. group-1)"
            data-char-filter="a-zA-Z0-9_-"
            value="<c:out value='${fields.name}'/>" data-pattern-feedback="name-feedback" data-availability-status="name-exists-msg"
            data-availability-url="<c:out value="${pageContext.request.contextPath}"/>/do/datafile/transfergroup"
            data-availability-label="Name" data-availability-taken="is already taken.">
          <div id="name-feedback" class="form-text"></div>
          <div id="name-exists-msg" class="small mt-1" aria-live="polite"></div>
          <div class="form-text">Letters, digits, <code>_</code> and <code>-</code> separators (e.g. <code>group-1</code>).</div>
        </c:if>
        <c:if test="${not groupInsert}">
          <div class="form-control form-control-sm bg-body-secondary"><c:out value="${fields.name}" /></div>
          
        </c:if>
      </div>
      <div class="col-sm-6">
        <label for="comment" class="form-label mb-1">Comment</label>
        <input type="text" name="comment" id="comment" class="form-control form-control-sm" value="<c:out value='${fields.comment}'/>" />
      </div>
    </div>
    <div class="mt-3">
      <div class="form-check form-switch">
        <input type="checkbox" name="active" id="active" class="form-check-input" <c:if test="${fields.active == 'on' or fields.active == 'true' or fields.active == 'yes'}">checked</c:if> />
        <label class="form-check-label" for="active">Enabled</label>
      </div>
    </div>
  </div>
</div>

<%-- Card: Replication --%>
<div class="card border-0 shadow-sm mb-3">
  <div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
    <i class="bi bi-copy text-primary"></i>
    <span class="fw-semibold">Replication</span>
  </div>
  <div class="card-body">
    <div class="mb-3">
      <div class="form-check form-switch">
        <input type="checkbox" name="replicate" id="replicate" class="form-check-input" <c:if test="${fields.replicate == 'on' or fields.replicate == 'true' or fields.replicate == 'yes'}">checked</c:if> />
        <label class="form-check-label" for="replicate">Replicate data across Data Movers in this group</label>
      </div>
    </div>
    <div class="row g-3">
      <div class="col-sm-6">
        <label for="minReplicationCount" class="form-label mb-1">
          Min. Replication Count
          <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em"
             data-bs-toggle="popover" data-bs-placement="right"
             data-bs-content="Integer >= 0; must not exceed the number of active Data Movers in this group"
             tabindex="0"></i>
        </label>
        <div class="d-flex align-items-center gap-2">
          <input type="number" name="minReplicationCount" id="minReplicationCount"
            min="0" step="1" class="form-control form-control-sm"
            value="<c:out value='${fields.minReplicationCount}'/>"
            oninput="validatePatternInput(this, 'minRepFeedback')">
          <span id="minRepFeedback"></span>
        </div>
      </div>
      <div class="col-sm-6">
        <label for="volumeCount" class="form-label mb-1">
          Volume Count
          <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em"
             data-bs-toggle="popover" data-bs-placement="right"
             data-bs-content="Integer >= 1; number of storage volumes to distribute data across"
             tabindex="0"></i>
        </label>
        <div class="d-flex align-items-center gap-2">
          <input type="number" name="volumeCount" id="volumeCount"
            min="1" step="1" class="form-control form-control-sm"
            value="<c:out value='${fields.volumeCount}'/>"
            oninput="validatePatternInput(this, 'volCountFeedback')">
          <span id="volCountFeedback"></span>
        </div>
      </div>
    </div>
  </div>
</div>

<%-- Card: Filtering --%>
<div class="card border-0 shadow-sm mb-3">
  <div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
    <i class="bi bi-funnel text-primary"></i>
    <span class="fw-semibold">Filtering</span>
  </div>
  <div class="card-body">
    <div class="mb-3">
      <div class="form-check form-switch">
        <input type="checkbox" name="filter" id="filter" class="form-check-input" <c:if test="${fields.filter == 'on' or fields.filter == 'true' or fields.filter == 'yes'}">checked</c:if> />
        <label class="form-check-label" for="filter">Enable compression/filtering on this Transfer Group</label>
      </div>
    </div>
    <div class="row g-3">
      <div class="col-sm-6">
        <label for="minFilteringCount" class="form-label mb-1">
          Min. Filtering Count
          <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em"
             data-bs-toggle="popover" data-bs-placement="right"
             data-bs-content="Integer >= 0; must not exceed the number of active Data Movers in this group"
             tabindex="0"></i>
        </label>
        <div class="d-flex align-items-center gap-2">
          <input type="number" name="minFilteringCount" id="minFilteringCount"
            min="0" step="1" class="form-control form-control-sm"
            value="<c:out value='${fields.minFilteringCount}'/>"
            oninput="validatePatternInput(this, 'minFilterFeedback')">
          <span id="minFilterFeedback"></span>
        </div>
      </div>
    </div>
  </div>
</div>

<%-- Card: Backup --%>
<div class="card border-0 shadow-sm mb-3">
  <div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
    <i class="bi bi-cloud-arrow-up text-primary"></i>
    <span class="fw-semibold">Backup</span>
  </div>
  <div class="card-body">
    <div class="mb-3">
      <div class="form-check form-switch">
        <input type="checkbox" name="backup" id="backup" class="form-check-input" <c:if test="${fields.backup == 'on' or fields.backup == 'true' or fields.backup == 'yes'}">checked</c:if> />
        <label class="form-check-label" for="backup">Enable backup for this Transfer Group</label>
      </div>
    </div>
    <div class="row g-3">
      <div class="col-sm-6">
        <label for="hostForBackupName" class="form-label mb-1">Host For Backup</label>
        <select name="hostForBackupName" id="hostForBackupName" class="form-select form-select-sm">
          <option value="">None</option>
          <c:set var="backupHostFound" value="false"/>
          <c:forEach var="host" items="${backupHosts}"><c:if test="${host.name == fields.hostForBackupName}"><c:set var="backupHostFound" value="true"/></c:if><option value="<c:out value="${host.name}"/>" <c:if test="${host.name == fields.hostForBackupName}">selected</c:if>><c:out value="${host.nickName}"/></option></c:forEach>
          <c:if test="${not empty fields.hostForBackupName and not backupHostFound}"><option value="<c:out value="${fields.hostForBackupName}"/>" selected><c:out value="${fields.hostForBackupName}"/> (unavailable)</option></c:if>
        </select>
      </div>
    </div>
  </div>
</div>

<%-- Card: Cluster --%>
<div class="card border-0 shadow-sm mb-3">
  <div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
    <i class="bi bi-diagram-3 text-primary"></i>
    <span class="fw-semibold">Cluster</span>
  </div>
  <div class="card-body">
    <div class="row g-3">
      <div class="col-sm-6">
        <label for="clusterName" class="form-label mb-1">Cluster Name</label>
        <input type="text" name="clusterName" id="clusterName" maxlength="32" class="form-control form-control-sm" value="<c:out value='${fields.clusterName}'/>" />
      </div>
      <div class="col-sm-6">
        <label for="clusterWeight" class="form-label mb-1">
          Cluster Weight
          <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em"
             data-bs-toggle="popover" data-bs-placement="right"
             data-bs-content="Integer >= 0; higher values give this group proportionally more traffic when load-balancing across clusters"
             tabindex="0"></i>
        </label>
        <div class="d-flex align-items-center gap-2">
          <input type="number" name="clusterWeight" id="clusterWeight"
            min="0" step="1" class="form-control form-control-sm"
            value="<c:out value='${fields.clusterWeight}'/>"
            oninput="validatePatternInput(this, 'clusterWeightFeedback')">
          <span id="clusterWeightFeedback"></span>
        </div>
      </div>
    </div>
  </div>
</div>

<c:if test="${not groupInsert}">
<p class="fw-bold mb-1 mt-2">Data Movers <a href="<c:out value="${pageContext.request.contextPath}"/>/do/datafile/transferserver/edit/insert_form?transferGroupName=<monitor:queryValue value="${group.id}"/>"><i class="bi bi-plus-circle"></i></a></p>
<table id="tgFieldsServersTable" class="table table-sm table-hover table-striped align-middle" style="width:100%"><thead class="table-primary"><tr><th>Name</th><th class="text-center">Actions</th></tr></thead><tbody>
<c:forEach var="server" items="${group.transferServers}"><tr><td><c:out value="${server.name}"/></td><td class="buttons text-center">
<monitor:authorized basePathKey="transferserver.basepath" paths="/edit/update_form/${server.id}"><a href="<c:out value="${pageContext.request.contextPath}"/>/do/datafile/transferserver/edit/update_form/<monitor:pathSegment value="${server.id}"/>"><i class="bi bi-pencil"></i></a></monitor:authorized>
<monitor:authorized basePathKey="transferserver.basepath" paths="/edit/delete_form/${server.id}"><a href="<c:out value="${pageContext.request.contextPath}"/>/do/datafile/transferserver/edit/delete_form/<monitor:pathSegment value="${server.id}"/>"><i class="bi bi-trash"></i></a></monitor:authorized>
</td></tr></c:forEach></tbody></table>
<script>$(function() { $('#tgFieldsServersTable').DataTable({paging:false, searching:false, ordering:true, info:false, columnDefs:[{orderable:false,targets:-1}]}); });</script>
</c:if>

<script>
$(document).ready(function() {
  var feedbacks = {
    minReplicationCount: 'minRepFeedback',
    volumeCount: 'volCountFeedback',
    minFilteringCount: 'minFilterFeedback',
    clusterWeight: 'clusterWeightFeedback'
  };
  Object.keys(feedbacks).forEach(function(id) {
    var el = document.getElementById(id);
    if (el && el.value !== '') validatePatternInput(el, feedbacks[id]);
  });
});
</script>

<button type="submit" class="btn btn-primary"><i class="bi ${groupInsert ? 'bi-plus-lg' : 'bi-check-lg'} me-1" aria-hidden="true"></i>Process</button> <a class="btn btn-outline-secondary ms-2" href="<c:out value="${pageContext.request.contextPath}"/>/do/datafile/transfergroup<c:if test="${not groupInsert}">/<monitor:pathSegment value="${group.id}"/></c:if>"><i class="bi bi-x me-1" aria-hidden="true"></i>Cancel</a></form>
</c:otherwise></c:choose>
