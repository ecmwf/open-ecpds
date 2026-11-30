<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<jsp:include page="/WEB-INF/jsp/transfer/destination/header.jsp"/>
<c:choose>
<c:when test="${empty aliases}"><div class="alert alert-info d-flex align-items-center gap-2 mt-3"><i class="bi bi-info-circle-fill" aria-hidden="true"></i><span><c:choose><c:when test="${aliasesFrom}">Destination <strong><c:out value="${destination.name}"/></strong> is not aliased from any destination.</c:when><c:otherwise>No alias defined on destination <strong><c:out value="${destination.name}"/></strong>.</c:otherwise></c:choose></span></div></c:when>
<c:otherwise>
<div class="card border-0 shadow-sm mt-3">
<div class="card-header d-flex flex-wrap align-items-center gap-2" style="background:var(--bs-secondary-bg)">
  <i class="bi ${aliasesFrom ? 'bi-arrow-left-circle' : 'bi-arrow-right-circle'} text-primary" aria-hidden="true"></i>
  <span class="fw-semibold">Destination <c:out value="${destination.name}"/> <c:choose><c:when test="${aliasesFrom}">is Aliased From</c:when><c:otherwise>has Aliases To</c:otherwise></c:choose> the following Destination(s)</span>
  <div class="ms-auto d-flex flex-wrap align-items-center gap-2">
    <div class="input-group input-group-sm" style="width:auto">
      <span class="input-group-text"><i class="bi bi-search" aria-hidden="true"></i></span>
      <input id="aliasSearch" class="form-control" style="min-width:160px" placeholder="Filter..." aria-label="Filter aliases">
    </div>
    <div class="input-group input-group-sm flex-nowrap" style="width:auto" title="Page size">
      <span class="input-group-text px-2"><i class="bi bi-list-ol" aria-hidden="true"></i></span>
      <label class="visually-hidden" for="aliasPageLen">Page size</label>
      <select id="aliasPageLen" class="form-select form-select-sm" style="width:auto"><option>10</option><option>25</option><option>50</option><option>100</option><option>250</option></select>
    </div>
  </div>
</div>
<div class="card-body p-0"><div class="table-responsive"><table id="aliasTable" class="table table-sm table-hover table-striped align-middle" style="width:100%">
<thead class="table-light"><tr><th>Name</th><th>Type</th><th>Status</th><th>Rules</th><th>Comment</th></tr></thead><tbody>
<c:forEach var="row" items="${aliases}"><c:set var="alias" value="${row.destination}"/>
<tr><td><c:choose><c:when test="${row.accessible}"><a href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/destination/<monitor:pathSegment value="${alias.name}"/>"><c:out value="${alias.name}"/></a></c:when><c:otherwise><span class="text-muted" title="You do not have access to this destination"><c:out value="${alias.name}"/></span></c:otherwise></c:choose></td>
<td><c:out value="${alias.typeText}"/></td><td>
<c:set var="statusBase" value="${fn:contains(alias.formattedStatus, '-') ? fn:substringBefore(alias.formattedStatus, '-') : alias.formattedStatus}"/>
<span class="badge <c:choose><c:when test="${statusBase == 'Running'}">bg-success</c:when><c:when test="${statusBase == 'Restarting' or statusBase == 'Resending'}">bg-info text-dark</c:when><c:when test="${statusBase == 'Waiting' or statusBase == 'Retrying' or statusBase == 'Interrupted'}">bg-warning text-dark</c:when><c:when test="${statusBase == 'Initialized' or statusBase == 'Stopped' or statusBase == 'NoHosts' or statusBase == 'Failed'}">bg-danger</c:when><c:otherwise>bg-secondary</c:otherwise></c:choose>"><c:out value="${alias.formattedStatus}"/></span>
</td><td><c:out value="${alias.dataAlias}"/></td><td><c:out value="${alias.comment}"/></td></tr>
</c:forEach></tbody></table></div></div></div>
<script>
$(function() {
  var key = ${aliasesFrom ? "'aliasFromPageLen'" : "'aliasToPageLen'"};
  var size = 25;
  try { var saved = parseInt(localStorage.getItem(key), 10); if ([10,25,50,100,250].indexOf(saved) >= 0) size = saved; } catch (e) {}
  $('#aliasPageLen').val(size);
  var table = $('#aliasTable').DataTable({pageLength:size,dom:'t<"d-flex align-items-start mt-2 px-3 pb-2"i<"ms-auto"p>>',language:{info:'Showing _START_-_END_ of _TOTAL_'}});
  $('#aliasSearch').on('input', function() { table.search(this.value).draw(); });
  $('#aliasPageLen').on('change', function() { var n = +this.value; try { localStorage.setItem(key, n); } catch (e) {} table.page.len(n).draw(); });
});
</script>
</c:otherwise></c:choose>
