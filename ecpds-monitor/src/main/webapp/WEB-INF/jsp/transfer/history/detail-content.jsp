<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<div class="d-flex align-items-center gap-2 mb-3 px-3 py-2 rounded" style="background:var(--bs-tertiary-bg,#f8f9fa);color:var(--bs-body-color);border-left:4px solid var(--bs-border-color,#dee2e6)">
  <i class="bi bi-clock-history text-success flex-shrink-0"></i>Transfer History Entry: <strong><c:out value="${item.id}"/></strong>
</div>
<section class="card border-0 shadow-sm mb-3"><div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)"><i class="bi bi-info-circle text-primary"></i><span class="fw-semibold">Event Details</span></div>
<div class="card-body py-0"><div class="field-grid">
  <div class="field-row"><div class="field-label">Event Time</div><div class="field-value"><c:choose><c:when test="${not empty item.date}"><fmt:formatDate value="${item.date}" pattern="yyyy-MM-dd HH:mm:ss"/></c:when><c:otherwise><span class="badge rounded-pill border fw-normal bg-body-tertiary text-muted fst-italic">None</span></c:otherwise></c:choose></div></div>
  <c:choose>
    <c:when test="${item.status == 'DONE'}"><c:set var="statusClass" value="bg-success"/></c:when>
    <c:when test="${item.status == 'EXEC' or item.status == 'FETC' or item.status == 'INIT'}"><c:set var="statusClass" value="bg-primary"/></c:when>
    <c:when test="${item.status == 'RETR' or item.status == 'WAIT' or item.status == 'SCHE' or item.status == 'HOLD'}"><c:set var="statusClass" value="bg-warning text-dark"/></c:when>
    <c:when test="${item.status == 'FAIL'}"><c:set var="statusClass" value="bg-danger"/></c:when>
    <c:otherwise><c:set var="statusClass" value="bg-secondary"/></c:otherwise>
  </c:choose>
  <div class="field-row"><div class="field-label">Status</div><div class="field-value"><span class="badge ${statusClass}"><c:out value="${item.formattedStatus}"/></span></div></div>
  <div class="field-row"><div class="field-label">Error</div><div class="field-value"><span class="badge rounded-pill border fw-normal ${item.error ? 'bg-danger-subtle text-danger-emphasis' : 'bg-success-subtle text-success-emphasis'}"><i class="bi ${item.error ? 'bi-x-circle-fill' : 'bi-check-circle-fill'} me-1"></i>${item.error ? 'Yes' : 'No'}</span></div></div>
  <div class="field-row"><div class="field-label">Sent</div><div class="field-value"><span class="val-num" title="<c:out value='${item.formattedSent}'/>"><c:out value="${item.sent}"/> bytes</span></div></div>
  <div class="field-row"><div class="field-label">Comment</div><div class="field-value"><c:choose><c:when test="${not empty formattedComment}">${formattedComment}</c:when><c:otherwise><span class="badge rounded-pill border fw-normal bg-body-tertiary text-muted fst-italic">None</span></c:otherwise></c:choose></div></div>
</div></div></section>
<section class="card border-0 shadow-sm mb-3"><div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)"><i class="bi bi-arrow-left-right text-primary"></i><span class="fw-semibold">Transfer Reference</span></div>
<div class="card-body py-0"><div class="field-grid">
  <div class="field-row"><div class="field-label">Data Transfer</div><div class="field-value"><div class="d-flex flex-wrap align-items-baseline gap-2"><a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/data/<monitor:pathSegment value='${item.dataTransfer.id}'/>"><span class="val-code"><c:out value="${item.dataTransfer.id}"/></span></a><c:if test="${not empty item.dataTransfer.target}"><span class="val-code text-break"><c:out value="${item.dataTransfer.target}"/></span></c:if></div></div></div>
  <div class="field-row"><div class="field-label">Data File</div><div class="field-value"><div class="d-flex flex-wrap align-items-baseline gap-2"><c:choose><c:when test="${canViewDataFile}"><a href="<c:out value='${pageContext.request.contextPath}'/>/do/datafile/datafile/<monitor:pathSegment value='${item.dataTransfer.dataFileId}'/>"><span class="val-code"><c:out value="${item.dataTransfer.dataFileId}"/></span></a></c:when><c:otherwise><span class="val-code"><c:out value="${item.dataTransfer.dataFileId}"/></span></c:otherwise></c:choose><c:if test="${not empty item.dataTransfer.dataFile.original}"><span class="val-code text-break"><c:out value="${item.dataTransfer.dataFile.original}"/></span></c:if></div></div></div>
  <div class="field-row"><div class="field-label">Transfer Host</div><div class="field-value"><c:choose><c:when test="${not empty item.hostName}"><a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/host/<monitor:pathSegment value='${item.hostName}'/>"><c:out value="${empty item.hostNickName ? item.hostName : item.hostNickName}"/></a></c:when><c:otherwise><span class="badge rounded-pill border fw-normal bg-body-tertiary text-muted fst-italic">None</span></c:otherwise></c:choose></div></div>
</div></div></section>
<c:if test="${not empty item.dataTransfer.destinationName and not empty item.date}">
  <fmt:formatDate value="${item.date}" pattern="yyyy-MM-dd" var="historyDate"/>
  <a class="btn btn-outline-primary" href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/history?destinationName=<monitor:queryValue value='${item.dataTransfer.destinationName}'/>&amp;date=<monitor:queryValue value='${historyDate}'/>"><i class="bi bi-arrow-left me-1"></i>Full Transfer History</a>
</c:if>
