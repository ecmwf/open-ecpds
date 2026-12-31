<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<c:set var="progress" value="${datatransfer.progress < 0 ? 0 : datatransfer.progress > 100 ? 100 : datatransfer.progress}"/>
<div class="row g-2 mb-3" style="align-items:stretch">
  <div class="col-6 col-sm-3"><div class="card border-0 shadow-sm text-center py-2 h-100 d-flex flex-column justify-content-center">
    <div class="text-muted small fw-semibold text-uppercase mb-1" style="font-size:0.7rem;letter-spacing:0.04em">Progress
      <span id="dt-live-dot" style="display:none"><span class="badge bg-primary" style="font-size:0.55rem;vertical-align:middle;animation:dtLivePulse 1.5s ease-in-out infinite"><i class="bi bi-broadcast me-1"></i>Live</span></span>
    </div>
    <div class="d-flex align-items-center gap-2 px-3">
      <div id="dt-progress-bar-wrap" class="progress flex-grow-1" style="height:0.75rem" role="progressbar" aria-valuenow="${progress}" aria-valuemin="0" aria-valuemax="100">
        <div class="progress-bar ${progress >= 100 ? 'bg-success' : progress <= 0 ? 'bg-secondary' : ''}" style="width:${progress}%"></div>
      </div>
      <span id="dt-progress-pct" class="fw-bold flex-shrink-0" style="font-size:0.8rem;min-width:2.8rem">${progress}%</span>
    </div>
  </div></div>
  <div class="col-6 col-sm-3"><div class="card border-0 shadow-sm text-center py-2 h-100 d-flex flex-column justify-content-center">
    <div class="text-muted small fw-semibold text-uppercase" style="font-size:0.7rem;letter-spacing:0.04em">Duration</div>
    <div id="dt-duration-val" class="fw-bold fs-6"><c:out value="${empty datatransfer.formattedDuration ? '—' : datatransfer.formattedDuration}"/></div>
  </div></div>
  <div class="col-6 col-sm-3"><div class="card border-0 shadow-sm text-center py-2 h-100 d-flex flex-column justify-content-center">
    <div class="text-muted small fw-semibold text-uppercase" style="font-size:0.7rem;letter-spacing:0.04em">Rate</div>
    <div id="dt-rate-val" class="fw-bold fs-6" title="<c:if test='${datatransfer.transferRate > 0}'>Rate: <c:out value='${datatransfer.formattedTransferRate}'/></c:if>"><c:choose><c:when test="${datatransfer.transferRate > 0}"><c:out value="${datatransfer.formattedTransferRateInMBitsPerSecondsText}"/> Mbits/s</c:when><c:otherwise>—</c:otherwise></c:choose></div>
  </div></div>
  <div class="col-6 col-sm-3"><div class="card border-0 shadow-sm text-center py-2 h-100 d-flex flex-column justify-content-center">
    <div class="text-muted small fw-semibold text-uppercase" style="font-size:0.7rem;letter-spacing:0.04em">Priority</div>
    <div class="fw-bold fs-6"><c:out value="${datatransfer.priority}"/></div>
  </div></div>
</div>
