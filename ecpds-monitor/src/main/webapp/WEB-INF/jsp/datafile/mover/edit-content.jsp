<%@ page session="true"%>
<%@ taglib uri="jakarta.tags.core" prefix="c"%>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor"%>
<c:if test="${not empty moverError}"><div class="alert alert-danger"><c:out value="${moverError}"/></div></c:if>
<c:choose><c:when test="${moverDelete}">
<div class="alert alert-danger"><strong>This action is permanent and cannot be undone.</strong>
<p>Deleting Data Mover <strong><c:out value="${mover.name}"/></strong> affects Transfer Group <strong><c:out value="${mover.transferGroupName}"/></strong>.</p></div>
<form method="post" action="<c:out value="${pageContext.request.contextPath}"/>/do/datafile/transferserver/edit/delete/<monitor:pathSegment value="${mover.id}"/>">
<input type="hidden" name="csrf" value="<c:out value="${moverCsrf}"/>">
<monitor:deleteConfirmation entityLabel="Data Mover" entityName="${mover.name}"/>
<button type="submit" class="btn btn-danger"><i class="bi bi-trash me-1"></i>Permanently Delete</button>
<a class="btn btn-outline-secondary ms-2" href="<c:out value="${pageContext.request.contextPath}"/>/do/datafile/transferserver/<monitor:pathSegment value="${mover.id}"/>"><i class="bi bi-x me-1"></i>Cancel</a>
</form>
</c:when><c:otherwise>
<form id="moverForm" method="post"
 action="<c:out value="${pageContext.request.contextPath}"/>/do/datafile/transferserver/edit/<c:choose><c:when test="${moverInsert}">insert</c:when><c:otherwise>update/<monitor:pathSegment value="${mover.id}"/></c:otherwise></c:choose>">
<input type="hidden" name="csrf" value="<c:out value="${moverCsrf}"/>">
<div class="d-flex align-items-center gap-2 mb-3 px-3 py-2 rounded" style="background:rgba(13,110,253,0.06);border-left:4px solid #0d6efd;">
<i class="bi bi-server text-primary"></i><span><c:choose><c:when test="${moverInsert}">Register a new Data Mover for data file processing.</c:when><c:otherwise>Edit the Data Mover configuration.</c:otherwise></c:choose></span></div>
<div class="card border-0 shadow-sm mb-3"><div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)"><i class="bi bi-tag text-primary"></i><span class="fw-semibold">Identity</span></div><div class="card-body"><div class="row g-3">
<div class="col-sm-6"><label class="form-label" for="name">Name</label>
<c:choose><c:when test="${moverInsert}"><input required id="name" name="name" type="text" maxlength="32" class="form-control form-control-sm"
 pattern="[a-zA-Z0-9]+([_-][a-zA-Z0-9]+)*" title="Must start and end with a letter or digit; '_' or '-' allowed as single separators (e.g. server-1)" data-char-filter="a-zA-Z0-9_-" value="<c:out value="${fields.name}"/>"
 data-pattern-feedback="name-feedback" data-availability-status="name-exists-msg" data-availability-url="<c:out value="${pageContext.request.contextPath}"/>/do/datafile/transferserver" data-availability-label="Name" data-availability-taken="is already taken."><div id="name-feedback" class="form-text"></div><div id="name-exists-msg" class="small mt-1" aria-live="polite"></div><div class="form-text">Letters, digits, <code>_</code> and <code>-</code> separators (e.g. <code>server-1</code>).</div></c:when>
<c:otherwise><div class="form-control form-control-sm bg-body-secondary"><c:out value="${fields.name}"/></div></c:otherwise></c:choose></div>
<div class="col-sm-6"><label class="form-label" for="transferGroupName">Transfer Group</label><select class="form-select form-select-sm" id="transferGroupName" name="transferGroupName">
<c:if test="${empty fields.transferGroupName and (not moverInsert or empty groups)}"><option selected value=""></option></c:if><c:set var="groupFound" value="false"/><c:forEach var="group" items="${groups}"><c:if test="${group.name == fields.transferGroupName}"><c:set var="groupFound" value="true"/></c:if><option value="<c:out value="${group.name}"/>" <c:if test="${group.name == fields.transferGroupName}">selected</c:if>><c:out value="${group.name}"/></option></c:forEach>
<c:if test="${not groupFound and not empty fields.transferGroupName}"><option selected value="<c:out value="${fields.transferGroupName}"/>"><c:out value="${fields.transferGroupName}"/> (unavailable)</option></c:if>
</select></div></div></div></div>
<div class="card border-0 shadow-sm mb-3"><div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)"><i class="bi bi-ethernet text-primary"></i><span class="fw-semibold">Connection</span></div><div class="card-body"><div class="row g-3">
<div class="col-sm-5"><label class="form-label mb-1" for="host">Hostname <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="DNS name of the Data Mover host" tabindex="0"></i></label><div class="d-flex align-items-center gap-2"><input id="host" name="host" class="form-control form-control-sm" value="<c:out value="${fields.host}"/>" oninput="validateHostInput(this)"><span id="hostFeedback"></span></div></div>
<div class="col-sm-3"><label class="form-label mb-1" for="port">Port</label><div class="d-flex align-items-center gap-2"><input required type="number" min="1" max="65535" id="port" name="port" class="form-control form-control-sm" title="Valid port number (1-65535)" oninput="validatePatternInput(this, 'port-feedback')" value="<c:out value="${fields.port}"/>"><span id="port-feedback"></span></div></div>
<div class="col-sm-4"><label class="form-label" for="hostForReplicationName">Host For Replication</label><select id="hostForReplicationName" name="hostForReplicationName" class="form-select form-select-sm">
<c:if test="${empty fields.hostForReplicationName and (not moverInsert or empty replicationHosts)}"><option selected value=""></option></c:if><c:set var="hostFound" value="false"/><c:forEach var="host" items="${replicationHosts}"><c:if test="${host.name == fields.hostForReplicationName}"><c:set var="hostFound" value="true"/></c:if><option value="<c:out value="${host.name}"/>" <c:if test="${host.name == fields.hostForReplicationName}">selected</c:if>><c:out value="${host.nickName}"/></option></c:forEach>
<c:if test="${not hostFound and not empty fields.hostForReplicationName}"><option selected value="<c:out value="${fields.hostForReplicationName}"/>"><c:out value="${fields.hostForReplicationName}"/> (unavailable)</option></c:if>
</select></div></div></div></div>
<div class="card border-0 shadow-sm mb-3"><div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)"><i class="bi bi-toggles text-primary"></i><span class="fw-semibold">Options</span></div><div class="card-body"><div class="row g-3">
<c:forEach var="option" items="${['check','active','replicate']}"><div class="col-sm-4"><div class="form-check form-switch"><input class="form-check-input" type="checkbox" name="<c:out value="${option}"/>" id="<c:out value="${option}"/>" <c:if test="${fields[option] == 'on' or fields[option] == 'true' or fields[option] == 'yes'}">checked</c:if>><label class="form-check-label" for="<c:out value="${option}"/>"><c:choose><c:when test="${option == 'active'}">Enabled</c:when><c:when test="${option == 'check'}">Check <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="When enabled, this Data Mover is eligible to perform host connectivity checks - periodic probes used to verify whether destination hosts are reachable." tabindex="0"></i></c:when><c:otherwise>Replicate</c:otherwise></c:choose></label></div></div></c:forEach>
</div></div></div>
<button type="submit" class="btn btn-primary"><i class="bi ${moverInsert ? 'bi-plus-lg' : 'bi-check-lg'} me-1" aria-hidden="true"></i>Process</button>
<a class="btn btn-outline-secondary ms-2" href="<c:out value="${pageContext.request.contextPath}"/>/do/datafile/transferserver<c:if test="${not moverInsert}">/<monitor:pathSegment value="${mover.id}"/></c:if>"><i class="bi bi-x me-1" aria-hidden="true"></i>Cancel</a>
</form>
</c:otherwise></c:choose>
