<%@ page pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%-- Card: Delivery trace (what the transfer module reported about the attempts, failed ones by default) --%>
<c:if test="${empty deliveryTraces and not empty deliveryTraceNote}">
<div class="alert alert-secondary small mb-3" id="delivery-trace-note"><i class="bi bi-activity me-1"></i><c:out value="${deliveryTraceNote}"/></div>
</c:if>
<c:if test="${not empty deliveryTraces}">
<div class="card border-0 shadow-sm mb-3" id="delivery-trace">
<div class="card-header d-flex flex-wrap align-items-center gap-2" style="background:var(--bs-secondary-bg)">
  <i class="bi bi-activity text-primary"></i>
  <span class="fw-semibold">Delivery trace</span>
  <span class="badge rounded-pill bg-secondary ms-1">${fn:length(deliveryTraces)}</span>
  <button class="btn btn-link btn-sm p-0 text-info ms-1" type="button" data-bs-toggle="collapse"
          data-bs-target="#delivery-trace-info" aria-expanded="false" title="About the delivery trace">
    <i class="bi bi-info-circle"></i>
  </button>
</div>
<div id="delivery-trace-info" class="collapse">
<div class="ecpds-help-panel">
  <p class="mb-2"><strong class="text-body">What is this?</strong><br>
  What the transfer module reported during one delivery attempt: the lines of the protocol library (versions,
  negotiated algorithms, authentication methods offered and tried), the steps of the module with the time in
  milliseconds since the start of the attempt, how the attempt ended and the socket statistics. It is recorded for
  the failed attempts (host option <code>ectrans.trace</code>: <code>off</code>, <code>failures</code> or
  <code>all</code>), for SFTP, FTP, FTPS, S3, HTTP, WebDAV, GCS, Azure, FDB, Exec and ECauth, and kept 14 days. It never holds a password or a key.</p>
</div>
</div>
<div class="card-body p-0">
<c:forEach var="trace" items="${deliveryTraces}" varStatus="loop">
  <div class="border-top px-3 py-2 d-flex flex-wrap align-items-center gap-2">
    <c:choose>
      <c:when test="${trace.error}"><span class="badge bg-danger">Failed</span></c:when>
      <c:otherwise><span class="badge bg-success">Completed</span></c:otherwise>
    </c:choose>
    <span class="text-muted small"><fmt:formatDate value="${trace.timeDate}" pattern="dd MMM yyyy HH:mm:ss" timeZone="UTC"/></span>
    <c:if test="${not empty trace.protocol}"><span class="badge bg-light text-dark border"><c:out value="${trace.protocol}"/></span></c:if>
    <c:if test="${not empty trace.transferServerName}"><span class="small text-muted">on <c:out value="${trace.transferServerName}"/></span></c:if>
    <button class="btn btn-sm btn-outline-secondary ms-auto" type="button" data-bs-toggle="collapse"
            data-bs-target="#delivery-trace-${loop.index}" aria-expanded="${loop.first}">Show</button>
  </div>
  <div id="delivery-trace-${loop.index}" class="collapse${loop.first ? ' show' : ''}">
    <pre class="mb-0 px-3 py-2 small" style="white-space:pre-wrap;word-break:break-word;max-height:28rem;overflow:auto"><c:out value="${trace.text}"/></pre>
  </div>
</c:forEach>
</div>
</div>
</c:if>
