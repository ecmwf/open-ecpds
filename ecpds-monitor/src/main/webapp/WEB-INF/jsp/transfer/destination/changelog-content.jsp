<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<jsp:include page="/WEB-INF/jsp/transfer/destination/header.jsp"/>
<c:choose>
<c:when test="${empty changes}"><div class="alert alert-info d-flex align-items-center gap-2 mt-3"><i class="bi bi-info-circle-fill" aria-hidden="true"></i><span>No change log available for destination <strong><c:out value="${destination.name}"/></strong>.</span></div></c:when>
<c:otherwise>
<jsp:include page="/WEB-INF/jsp/transfer/changelog-styles.jsp"/>
<div class="card border-0 shadow-sm mt-3">
<div class="card-header d-flex flex-wrap align-items-center gap-2" style="background:var(--bs-secondary-bg)">
  <i class="bi bi-clock-history text-primary" aria-hidden="true"></i><span class="fw-semibold">Change Log</span>
  <div class="ms-auto d-flex flex-wrap align-items-center gap-2">
  <div class="input-group input-group-sm" style="width:auto">
  <span class="input-group-text"><i class="bi bi-search" aria-hidden="true"></i></span>
  <input id="destinationChangesSearch" class="form-control" style="min-width:160px" placeholder="Search..." aria-label="Search change log">
  </div>
  <div class="input-group input-group-sm flex-nowrap" style="width:auto" title="Page size">
  <span class="input-group-text px-2"><i class="bi bi-list-ol" aria-hidden="true"></i></span>
  <label class="visually-hidden" for="destinationChangesPageLen">Page size</label>
  <select id="destinationChangesPageLen" class="form-select form-select-sm" style="width:auto"><option>2</option><option>5</option><option>10</option><option>25</option><option>50</option><option>100</option><option>250</option></select>
  </div>
  </div>
</div>
<div class="card-body p-0">
<div class="table-responsive"><table id="destinationChanges" class="changelog-table table table-sm table-hover table-striped align-middle mb-0" style="width:100%">
<thead class="table-light"><tr><th style="width:155px;white-space:nowrap" title="Date &amp; Time (UTC)">Date &amp; Time</th><th class="text-center" style="width:1%;white-space:nowrap">Actor</th><th>Differences</th></tr></thead><tbody>
<c:forEach var="change" items="${changes}">
<tr><td data-order="<c:out value="${change.date.time}"/>"><fmt:formatDate value="${change.date}" pattern="yyyy-MM-dd" timeZone="UTC"/><br><small class="text-muted"><fmt:formatDate value="${change.date}" pattern="HH:mm:ss" timeZone="UTC"/></small></td>
<td class="text-center"><c:out value="${change.user}"/></td><td>
<div class="small mb-1"><strong><c:out value="${change.type}"/></strong><c:if test="${change.hostEvent}"> <span class="text-muted"><c:out value="${change.hostIdentity}"/></span></c:if></div>
<div class="cl-tabs">
<ul class="nav nav-tabs"><li class="nav-item"><button class="nav-link active" data-bs-toggle="tab" data-bs-target="#dest-prev-${change.id}" type="button"><i class="bi bi-clock-history me-1" aria-hidden="true"></i>vs Previous</button></li>
<c:if test="${!change.hostEvent}"><li class="nav-item"><button class="nav-link" data-bs-toggle="tab" data-bs-target="#dest-curr-${change.id}" type="button" <c:if test="${empty change.current}">disabled</c:if>><i class="bi bi-arrow-repeat me-1" aria-hidden="true"></i>vs Current</button></li></c:if></ul>
<div class="tab-content"><div class="tab-pane show active" id="dest-prev-${change.id}"><pre class="diff-pre destination-diff"><c:out value="${change.previous}" escapeXml="false"/></pre></div>
<c:if test="${!change.hostEvent}"><div class="tab-pane" id="dest-curr-${change.id}"><pre class="diff-pre destination-diff"><c:out value="${change.current}" escapeXml="false"/></pre></div></c:if></div>
</div>
</td></tr></c:forEach></tbody></table></div>
</div></div>
<script>
$(function() {
  var size = 10;
  try { var saved = parseInt(localStorage.getItem('clDestPageLen'), 10); if ([2,5,10,25,50,100,250].indexOf(saved) >= 0) size = saved; } catch (e) {}
  $('#destinationChangesPageLen').val(size);
  var table = $('#destinationChanges').DataTable({order:[[0,'desc']],pageLength:size,dom:'t<"d-flex align-items-start mt-2 px-3 pb-2"i<"ms-auto"p>>',columnDefs:[{width:'155px',targets:0},{width:'1%',targets:1},{orderable:false,targets:2}]});
  $('#destinationChangesSearch').on('keyup', function() { table.search(this.value).draw(); });
  $('#destinationChangesPageLen').on('change', function() { var n = +this.value; try { localStorage.setItem('clDestPageLen', n); } catch (e) {} table.page.len(n).draw(); });
});
</script>
</c:otherwise></c:choose>
