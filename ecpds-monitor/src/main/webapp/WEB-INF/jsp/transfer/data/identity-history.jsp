<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<fmt:setLocale value="en" scope="page"/>
<section class="card border-0 shadow-sm mt-3 mb-3">
  <div class="card-header d-flex align-items-center gap-2 flex-wrap" style="background:var(--bs-secondary-bg)">
    <i class="bi bi-files text-primary"></i><strong>Transfers for this identity</strong>
    <button class="btn btn-sm btn-link text-muted p-0" type="button" data-bs-toggle="collapse" data-bs-target="#identityInfoPanel" aria-expanded="false" title="About transfer identity"><i class="bi bi-info-circle"></i></button>
    <div class="ms-auto d-flex flex-wrap align-items-center gap-2">
<div class="dropdown">
    <button class="btn btn-sm btn-outline-secondary dropdown-toggle" type="button" id="dtOlderColModeBtn" data-bs-toggle="dropdown" data-bs-auto-close="outside" data-bs-boundary="viewport" aria-expanded="false">
      <i class="bi bi-layout-three-columns me-1"></i>Auto
    </button>
    <ul class="dropdown-menu dropdown-menu-end" aria-labelledby="dtOlderColModeBtn">
      <li><a class="dropdown-item" href="#" data-col-mode="auto"><i class="bi bi-check me-1"></i><strong>Auto</strong><small class="d-block text-muted ms-4">Adapts to screen width</small></a></li>
      <li><a class="dropdown-item" href="#" data-col-mode="all"><strong>All</strong><small class="d-block text-muted ms-0">All columns visible</small></a></li>
      <li><a class="dropdown-item" href="#" data-col-mode="compact"><strong>Compact</strong><small class="d-block text-muted ms-0">Hides: Host, Start, Finish, TS, %, Mbits/s, Prior</small></a></li>
      <li><hr class="dropdown-divider"></li>
      <li><a class="dropdown-item" href="#" data-col-mode="custom"><strong>Custom</strong><small class="d-block text-muted ms-0">Choose individual columns</small></a></li>
      <li id="dtOlderCustomColChkPanel" style="display:none;">
        <div class="px-3 py-2 d-flex flex-column gap-1" style="min-width:160px;">
          <div class="form-check mb-0"><input class="form-check-input dto-col-chk" type="checkbox" id="dtochk-0" data-col="0" checked disabled><label class="form-check-label text-muted" for="dtochk-0">Destination <small>(required)</small></label></div>
          <div class="form-check mb-0"><input class="form-check-input dto-col-chk" type="checkbox" id="dtochk-1" data-col="1" checked><label class="form-check-label" for="dtochk-1">Transfer Host</label></div>
          <div class="form-check mb-0"><input class="form-check-input dto-col-chk" type="checkbox" id="dtochk-2" data-col="2" checked><label class="form-check-label" for="dtochk-2">Sched. Time</label></div>
          <div class="form-check mb-0"><input class="form-check-input dto-col-chk" type="checkbox" id="dtochk-3" data-col="3" checked><label class="form-check-label" for="dtochk-3">Start Time</label></div>
          <div class="form-check mb-0"><input class="form-check-input dto-col-chk" type="checkbox" id="dtochk-4" data-col="4" checked><label class="form-check-label" for="dtochk-4">Finish Time</label></div>
          <div class="form-check mb-0"><input class="form-check-input dto-col-chk" type="checkbox" id="dtochk-5" data-col="5" checked disabled><label class="form-check-label text-muted" for="dtochk-5">Target <small>(required)</small></label></div>
          <div class="form-check mb-0"><input class="form-check-input dto-col-chk" type="checkbox" id="dtochk-6" data-col="6" checked><label class="form-check-label" for="dtochk-6">TS</label></div>
          <div class="form-check mb-0"><input class="form-check-input dto-col-chk" type="checkbox" id="dtochk-7" data-col="7" checked><label class="form-check-label" for="dtochk-7">%</label></div>
          <div class="form-check mb-0"><input class="form-check-input dto-col-chk" type="checkbox" id="dtochk-8" data-col="8" checked><label class="form-check-label" for="dtochk-8">Mbits/s</label></div>
          <div class="form-check mb-0"><input class="form-check-input dto-col-chk" type="checkbox" id="dtochk-9" data-col="9" checked><label class="form-check-label" for="dtochk-9">Status</label></div>
          <div class="form-check mb-0"><input class="form-check-input dto-col-chk" type="checkbox" id="dtochk-10" data-col="10" checked><label class="form-check-label" for="dtochk-10">Prior</label></div>
        </div>
      </li>
    </ul>
  </div>
  <div class="input-group flex-nowrap" style="width:auto" title="Page size">
    <span class="input-group-text px-2"><i class="bi bi-list-ol"></i></span>
    <select id="dtOlderPageLen" class="form-select form-select-sm" style="width:auto">
      <option value="10">10</option>
      <option value="25">25</option>
      <option value="50">50</option>
      <option value="100">100</option>
      <option value="250">250</option>
    </select>
  </div>
    </div>
  </div>
  <div class="collapse" id="identityInfoPanel"><div class="ecpds-help-panel">
    An identity identifies recurring data transfers, typically by removing dates and times from the target.
    By default, the identity is the target itself. Current identity: <code><c:out value="${datatransfer.identity}"/></code>
  </div></div>
  <c:if test="${identityTransfersError}"><div class="alert alert-warning m-3">Unable to load transfers for this identity.</div></c:if>
  <div class="card-body p-0"><div class="table-responsive">
    <table id="olderTransfersTable" class="table table-sm table-hover table-striped align-middle mb-0" style="width:100%">
      <thead class="table-light"><tr><th>Destination</th><th>Transfer Host</th><th>Sched. Time (UTC)</th><th>Start Time (UTC)</th><th>Finish Time (UTC)</th><th>Target</th><th>TS</th><th>%</th><th>Mbits/s</th><th>Status</th><th>Prior</th></tr></thead>
      <tbody><c:forEach var="transfer" items="${identityTransfers}">
        <tr>
          <td><c:choose><c:when test="${canViewDestination}"><a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination/<monitor:pathSegment value='${transfer.destinationName}'/>"><c:out value="${transfer.destinationName}"/></a></c:when><c:otherwise><c:out value="${transfer.destinationName}"/></c:otherwise></c:choose></td>
          <td><c:choose><c:when test="${empty transfer.hostNickName}"><i class="bi bi-dash text-muted" title="No Host: not transferred to a remote host, or the Host has since been removed"></i></c:when><c:when test="${identityHostLinks.contains(transfer.hostName)}"><a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/host/<monitor:pathSegment value='${transfer.hostName}'/>" <c:if test="${not empty transfer.transferServerName}">title="Transmitted through <c:out value='${transfer.transferServerName}'/>"</c:if>><c:out value="${transfer.hostNickName}"/></a></c:when><c:otherwise><c:out value="${transfer.hostNickName}"/></c:otherwise></c:choose></td>
          <td data-order="${empty transfer.scheduledTime ? 0 : transfer.scheduledTime.time}"><c:if test="${not empty transfer.scheduledTime}"><fmt:formatDate value="${transfer.scheduledTime}" pattern="dd MMM HH:mm" timeZone="UTC"/></c:if></td>
          <td data-order="${empty transfer.startTime ? 0 : transfer.startTime.time}"><c:if test="${not empty transfer.startTime}"><fmt:formatDate value="${transfer.startTime}" pattern="dd MMM HH:mm" timeZone="UTC"/></c:if></td>
          <td data-order="${empty transfer.realFinishTime ? 0 : transfer.realFinishTime.time}"><c:if test="${not empty transfer.realFinishTime}"><fmt:formatDate value="${transfer.realFinishTime}" pattern="dd MMM HH:mm" timeZone="UTC"/></c:if></td>
          <td><c:choose><c:when test="${transfer.id != datatransfer.id and identityTransferLinks.contains(transfer.id)}"><a class="${transfer.deleted ? 'text-danger' : ''}" href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/data/<monitor:pathSegment value='${transfer.id}'/>" title="Size: <c:out value='${transfer.formattedSize}'/>"><c:out value="${transfer.target}"/></a></c:when><c:otherwise><span class="${transfer.id == datatransfer.id ? 'fw-semibold' : ''} ${transfer.deleted ? 'text-danger' : ''}"><c:out value="${transfer.target}"/></span></c:otherwise></c:choose></td>
          <td><c:out value="${transfer.dataFile.timeStep}"/></td><td><c:out value="${transfer.progress}"/></td>
          <td><c:choose><c:when test="${transfer.transferRate > 0}"><span title="Rate: <c:out value='${transfer.formattedTransferRate}'/>"><c:out value="${transfer.formattedTransferRateInMBitsPerSeconds}"/></span></c:when><c:otherwise>—</c:otherwise></c:choose></td>
          <td><c:choose><c:when test="${transfer.deleted or transfer.statusCode == 'FAIL'}"><c:set var="rowStatusClass" value="bg-danger"/></c:when><c:when test="${transfer.statusCode == 'DONE'}"><c:set var="rowStatusClass" value="bg-success"/></c:when><c:when test="${transfer.statusCode == 'EXEC' or transfer.statusCode == 'FETC' or transfer.statusCode == 'INIT'}"><c:set var="rowStatusClass" value="bg-primary"/></c:when><c:when test="${transfer.statusCode == 'RETR' or transfer.statusCode == 'WAIT' or transfer.statusCode == 'SCHE' or transfer.statusCode == 'HOLD'}"><c:set var="rowStatusClass" value="bg-warning text-dark"/></c:when><c:otherwise><c:set var="rowStatusClass" value="bg-secondary"/></c:otherwise></c:choose><span class="badge ${rowStatusClass}"><c:out value="${privileged ? transfer.detailedStatus : transfer.memberStateFormattedStatus}"/></span></td>
          <td><c:out value="${transfer.priority}"/></td>
        </tr>
      </c:forEach></tbody>
    </table>
  </div></div>
</section>
<script>
$(document).ready(function() {
var _dtOlderLen = (function() { try { var v = parseInt(localStorage.getItem('dtOlderPageLen'), 10); return [10,25,50,100,250].indexOf(v) >= 0 ? v : 25; } catch(e) { return 25; } })();
var dtOlder = $('#olderTransfersTable').DataTable({
paging:    true,
pageLength: _dtOlderLen,
searching: false,
ordering:  true,
info:      true,
order:     [[2, 'desc']],
dom: 't<"d-flex align-items-start mt-2 px-3 pb-2"i<"ms-auto"p>>'
});
$('#dtOlderPageLen').val(_dtOlderLen);
$('#dtOlderPageLen').on('change', function() {
    var len = +this.value;
    try { localStorage.setItem('dtOlderPageLen', len); } catch(e) {}
    dtOlder.page.len(len).draw();
});
// Cols:Auto for Older Transfers
var _dtoColMode = (function() { try { return localStorage.getItem('dtOlderColMode') || 'auto'; } catch(e) { return 'auto'; } })();
var _dtoCustomCols = (function() { try { var s = localStorage.getItem('dtOlderCustomCols'); return s ? JSON.parse(s) : [0,1,2,3,4,5,6,7,8,9,10]; } catch(e) { return [0,1,2,3,4,5,6,7,8,9,10]; } })();
var _DTO_MD = [3,4,6,7,8,10];
var _DTO_SM = [1,2];
function _dtoShowCols(hide) { dtOlder.columns().every(function(i) { dtOlder.column(i).visible(hide.indexOf(i) === -1, false); }); dtOlder.columns.adjust(); }
function _dtoApplyCustom() { dtOlder.columns().every(function(i) { var v = _dtoCustomCols.indexOf(i) !== -1; if (i === 0 || i === 5) v = true; dtOlder.column(i).visible(v, false); }); dtOlder.columns.adjust(); }
function _dtoApplyAuto() { if (_dtoColMode !== 'auto') return; var w = window.innerWidth; if (w < 768) _dtoShowCols(_DTO_MD.concat(_DTO_SM)); else if (w < 992) _dtoShowCols(_DTO_MD); else _dtoShowCols([]); }
function _dtoApplyMode(mode) {
    var label = mode.charAt(0).toUpperCase() + mode.slice(1);
    $('#dtOlderColModeBtn').html('<i class="bi bi-layout-three-columns me-1"></i>' + label);
    $('#dtOlderColModeBtn').toggleClass('btn-outline-secondary', mode === 'auto').toggleClass('btn-primary', mode !== 'auto');
    document.getElementById('dtOlderCustomColChkPanel').style.display = mode === 'custom' ? '' : 'none';
    $('#dtOlderColModeBtn').closest('.dropdown').find('[data-col-mode]').each(function() { $(this).find('i.bi-check').remove(); if ($(this).data('col-mode') === mode) $(this).prepend('<i class="bi bi-check me-1"></i>'); });
    if (mode === 'auto') _dtoApplyAuto(); else if (mode === 'all') _dtoShowCols([]); else if (mode === 'compact') _dtoShowCols([1,3,4,6,7,8,10]); else if (mode === 'custom') { _dtoApplyCustom(); document.querySelectorAll('.dto-col-chk').forEach(function(c) { c.checked = _dtoCustomCols.indexOf(+c.dataset.col) !== -1; }); }
}
document.querySelectorAll('.dto-col-chk').forEach(function(chk) {
    chk.addEventListener('change', function() { var col = +this.dataset.col; var idx = _dtoCustomCols.indexOf(col); if (this.checked && idx === -1) _dtoCustomCols.push(col); else if (!this.checked && idx !== -1) _dtoCustomCols.splice(idx, 1); try { localStorage.setItem('dtOlderCustomCols', JSON.stringify(_dtoCustomCols)); } catch(e) {} if (_dtoColMode === 'custom') _dtoApplyCustom(); });
});
$('#dtOlderColModeBtn').closest('.dropdown').on('click', '[data-col-mode]', function(e) { e.preventDefault(); _dtoColMode = $(this).data('col-mode'); try { localStorage.setItem('dtOlderColMode', _dtoColMode); } catch(e) {} _dtoApplyMode(_dtoColMode); });
$(window).on('resize.dto', function() { _dtoApplyAuto(); });
_dtoApplyMode(_dtoColMode);
});
</script>
