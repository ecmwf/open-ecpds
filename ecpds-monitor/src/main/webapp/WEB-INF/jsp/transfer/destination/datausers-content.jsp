<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<jsp:include page="/WEB-INF/jsp/transfer/destination/header.jsp"/>
<div class="card border-0 shadow-sm mt-3">
<div class="card-header d-flex flex-wrap align-items-center gap-2" style="background:var(--bs-secondary-bg)">
  <i class="bi bi-people text-success" aria-hidden="true"></i>
  <span class="fw-semibold">Data Users</span>
  <div class="ms-auto d-flex flex-wrap align-items-center gap-2">
    <div class="input-group input-group-sm" style="width:auto">
      <span class="input-group-text"><i class="bi bi-search" aria-hidden="true"></i></span>
      <input id="destUsersSearch" type="text" class="form-control" placeholder="Search login..." autocomplete="off" style="min-width:120px" aria-label="Search data users">
    </div>
    <div class="input-group input-group-sm flex-nowrap" style="width:auto" title="Page size">
      <span class="input-group-text px-2"><i class="bi bi-list-ol" aria-hidden="true"></i></span>
      <label class="visually-hidden" for="destUsersPageLen">Page size</label>
      <select id="destUsersPageLen" class="form-select form-select-sm" style="width:auto"><option>10</option><option>25</option><option>50</option><option>100</option><option>250</option></select>
    </div>
    <div class="dropdown">
      <button class="btn btn-outline-secondary btn-sm dropdown-toggle" type="button" id="destUsrColModeBtn" data-bs-toggle="dropdown" data-bs-auto-close="outside" data-bs-boundary="viewport" aria-expanded="false">
        <i class="bi bi-layout-three-columns me-1" aria-hidden="true"></i>Auto
      </button>
      <ul class="dropdown-menu dropdown-menu-end" aria-labelledby="destUsrColModeBtn">
        <li><a class="dropdown-item" href="#" data-destusr-mode="auto"><strong>Auto</strong><br><small class="text-muted">Hides columns based on screen width</small></a></li>
        <li><a class="dropdown-item" href="#" data-destusr-mode="all"><strong>All</strong><br><small class="text-muted">Shows all columns</small></a></li>
        <li><a class="dropdown-item" href="#" data-destusr-mode="compact"><strong>Compact</strong><br><small class="text-muted">Hides: Comment, Country</small></a></li>
      </ul>
    </div>
  </div>
</div>
<div class="card-body p-0">
<c:choose>
<c:when test="${not empty usersError}"><div class="alert alert-danger m-3"><c:out value="${usersError}"/></div></c:when>
<c:when test="${empty directUsers and empty policyUsers}"><div class="alert alert-info d-flex align-items-center gap-2 m-3"><i class="bi bi-info-circle-fill" aria-hidden="true"></i><span>No data users are associated with this destination.</span></div></c:when>
<c:otherwise>
<div class="table-responsive"><table id="destUsersTable" class="table table-sm table-hover table-striped align-middle" style="width:100%">
<thead class="table-light"><tr><th>Data Login</th><th>Comment</th><th>Country</th><th class="text-center">Enabled</th><th class="text-center">Association</th></tr></thead><tbody>
<c:forEach var="group" items="${[directUsers, policyUsers]}" varStatus="groupStatus">
<c:forEach var="incoming" items="${group}">
<tr><td><c:choose><c:when test="${canManageUsers}"><a href="<c:out value="${pageContext.request.contextPath}"/>/do/user/incoming/<monitor:pathSegment value="${incoming.id}"/>"><c:out value="${incoming.id}"/></a></c:when><c:otherwise><c:out value="${incoming.id}"/></c:otherwise></c:choose></td>
<td><c:out value="${incoming.comment}"/></td><td><c:out value="${incoming.country.name}"/></td>
<td class="text-center" data-order="${incoming.active ? 1 : 0}"><c:choose><c:when test="${incoming.active}"><span class="badge rounded-pill border fw-normal bg-success-subtle text-success-emphasis"><i class="bi bi-check-circle-fill me-1" aria-hidden="true"></i>Yes</span></c:when><c:otherwise><span class="badge rounded-pill border fw-normal bg-secondary-subtle text-secondary-emphasis"><i class="bi bi-x-circle-fill me-1" aria-hidden="true"></i>No</span></c:otherwise></c:choose></td>
<td class="text-center"><c:choose><c:when test="${groupStatus.index == 0}"><span class="badge rounded-pill border fw-normal bg-primary-subtle text-primary-emphasis" title="Directly assigned to this destination"><i class="bi bi-person-check me-1" aria-hidden="true"></i>Direct</span></c:when><c:otherwise><span class="badge rounded-pill border fw-normal bg-secondary-subtle text-secondary-emphasis" title="Access via a Data Policy"><i class="bi bi-diagram-3 me-1" aria-hidden="true"></i>Via Policy</span></c:otherwise></c:choose></td></tr>
</c:forEach></c:forEach>
</tbody></table></div>
<script>
$(function() {
  var size = 25;
  try { var saved = parseInt(localStorage.getItem('destUsrPageLen'), 10); if ([10,25,50,100,250].indexOf(saved) >= 0) size = saved; } catch (e) {}
  $('#destUsersPageLen').val(size);
  var table = $('#destUsersTable').DataTable({pageLength:size,dom:'t<"d-flex align-items-start mt-2 px-3 pb-2"i<"ms-auto"p>>',language:{emptyTable:'No matching records found.'}});
  $('#destUsersSearch').on('input', function() { table.search(this.value).draw(); });
  $('#destUsersPageLen').on('change', function() { var n = +this.value; try { localStorage.setItem('destUsrPageLen', n); } catch (e) {} table.page.len(n).draw(); });
  var mode = 'auto';
  try { var savedMode = localStorage.getItem('destUsrColMode'); if (['auto','all','compact'].indexOf(savedMode) >= 0) mode = savedMode; } catch (e) {}
  function applyColumns() {
    var compact = mode === 'compact' || (mode === 'auto' && window.innerWidth < 992);
    table.column(1).visible(!compact, false);
    table.column(2).visible(!compact, false);
    table.columns.adjust();
    $('#destUsrColModeBtn').html('<i class="bi bi-layout-three-columns me-1" aria-hidden="true"></i>' + mode.charAt(0).toUpperCase() + mode.slice(1))
      .toggleClass('btn-outline-secondary', mode === 'auto').toggleClass('btn-primary', mode !== 'auto');
    $('#destUsrColModeBtn').siblings('.dropdown-menu').find('[data-destusr-mode]').each(function() {
      $(this).find('i.bi-check').remove();
      if ($(this).data('destusr-mode') === mode) $(this).prepend('<i class="bi bi-check me-1" aria-hidden="true"></i>');
    });
  }
  $('#destUsrColModeBtn').siblings('.dropdown-menu').find('[data-destusr-mode]').on('click', function(e) {
    e.preventDefault();
    mode = $(this).data('destusr-mode');
    try { localStorage.setItem('destUsrColMode', mode); } catch (e) {}
    applyColumns();
  });
  $(window).on('resize', applyColumns);
  applyColumns();
});
</script>
</c:otherwise></c:choose>
</div>
</div>
<c:if test="${canManageUsers}">
<a href="<c:out value="${pageContext.request.contextPath}"/>/do/user/incoming?destinationNameForSearch=<monitor:queryValue value="${destination.id}"/>" class="btn btn-sm btn-outline-secondary mt-3"><i class="bi bi-box-arrow-up-right" aria-hidden="true"></i> Manage in Data Users</a>
</c:if>
