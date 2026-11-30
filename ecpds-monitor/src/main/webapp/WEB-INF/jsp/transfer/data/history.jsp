<%@ page pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%-- Transfer History --%>
<div class="card border-0 shadow-sm mt-3 mb-3">
<div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
<i class="bi bi-clock-history text-primary"></i>
<span class="fw-semibold">Transfer History</span>
<div class="ms-auto d-flex flex-wrap align-items-center gap-2">
  <div class="dropdown">
    <button class="btn btn-sm btn-outline-secondary dropdown-toggle" type="button" id="dtHistColModeBtn" data-bs-toggle="dropdown" data-bs-auto-close="outside" data-bs-boundary="viewport" aria-expanded="false">
      <i class="bi bi-layout-three-columns me-1"></i>Auto
    </button>
    <ul class="dropdown-menu dropdown-menu-end" aria-labelledby="dtHistColModeBtn">
      <li><a class="dropdown-item" href="#" data-col-mode="auto"><i class="bi bi-check me-1"></i><strong>Auto</strong><small class="d-block text-muted ms-4">Adapts to screen width</small></a></li>
      <li><a class="dropdown-item" href="#" data-col-mode="all"><strong>All</strong><small class="d-block text-muted ms-0">All columns visible</small></a></li>
      <li><a class="dropdown-item" href="#" data-col-mode="compact"><strong>Compact</strong><small class="d-block text-muted ms-0">Hides: Err, Host</small></a></li>
      <li><hr class="dropdown-divider"></li>
      <li><a class="dropdown-item" href="#" data-col-mode="custom"><strong>Custom</strong><small class="d-block text-muted ms-0">Choose individual columns</small></a></li>
      <li id="dtHistCustomColChkPanel" style="display:none;">
        <div class="px-3 py-2 d-flex flex-column gap-1" style="min-width:150px;">
          <div class="form-check mb-0"><input class="form-check-input dth-col-chk" type="checkbox" id="dthchk-0" data-col="0" checked><label class="form-check-label" for="dthchk-0">Err</label></div>
          <div class="form-check mb-0"><input class="form-check-input dth-col-chk" type="checkbox" id="dthchk-1" data-col="1" checked disabled><label class="form-check-label text-muted" for="dthchk-1">Event Time <small>(required)</small></label></div>
          <div class="form-check mb-0"><input class="form-check-input dth-col-chk" type="checkbox" id="dthchk-2" data-col="2" checked disabled><label class="form-check-label text-muted" for="dthchk-2">Status <small>(required)</small></label></div>
          <div class="form-check mb-0"><input class="form-check-input dth-col-chk" type="checkbox" id="dthchk-3" data-col="3" checked><label class="form-check-label" for="dthchk-3">Transfer Host</label></div>
          <div class="form-check mb-0"><input class="form-check-input dth-col-chk" type="checkbox" id="dthchk-4" data-col="4" checked><label class="form-check-label" for="dthchk-4">Comment</label></div>
        </div>
      </li>
    </ul>
  </div>
  <div class="input-group flex-nowrap" style="width:auto" title="Page size">
    <span class="input-group-text px-2"><i class="bi bi-list-ol"></i></span>
    <select id="dtHistPageLen" class="form-select form-select-sm" style="width:auto">
      <option value="10">10</option>
      <option value="25">25</option>
      <option value="50">50</option>
      <option value="100">100</option>
      <option value="250">250</option>
    </select>
  </div>
</div>
</div>
<div class="card-body p-0">
<div class="table-responsive">
<table data-history-url="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/data/history/<c:out value='${datatransfer.id}'/>" id="transferHistoryTable" class="table table-sm table-hover table-striped align-middle mb-0" style="width:100%">
<thead class="table-light">
<tr>
<th>Err</th>
<th title="Event Time (UTC)">Event Time</th>
<th>Status</th>
<th>Transfer Host</th>
<th>Comment</th>
</tr>
</thead>
<tbody></tbody>
</table>
</div>
</div>
</div>
<script>
$(document).ready(function() {
var _dtHistLen = (function() { try { var v = parseInt(localStorage.getItem('dtHistPageLen'), 10); return [10,25,50,100,250].indexOf(v) >= 0 ? v : 25; } catch(e) { return 25; } })();
var dtHist = $('#transferHistoryTable').DataTable({
serverSide: true,
processing: true,
ajax: {
    url: document.getElementById('transferHistoryTable').dataset.historyUrl,
    type: 'GET'
},
pageLength: _dtHistLen,
searching: false,
ordering:  true,
order:     [[1, 'desc']],
columns: [
    { orderable: true,  data: 0, render: function(d) { return d || ''; } },
    { orderable: true,  data: 1, render: function(d) { return d || ''; } },
    { orderable: true,  data: 2, render: function(d) { return d || ''; } },
    { orderable: true,  data: 3, render: function(d) { return d || ''; } },
    { orderable: false, data: 4, render: function(d) { return d || ''; } }
],
dom: 't<"d-flex align-items-start mt-2 px-3 pb-2"i<"ms-auto"p>>',
language: {
    processing: '<span class="spinner-border spinner-border-sm me-1"></span> Loading&hellip;',
    emptyTable: 'No matching records found.'
}
});
$('#dtHistPageLen').val(_dtHistLen);
$('#dtHistPageLen').on('change', function() {
    var len = +this.value;
    try { localStorage.setItem('dtHistPageLen', len); } catch(e) {}
    dtHist.page.len(len).draw();
});
// Cols:Auto for Transfer History
var _dthColMode = (function() { try { return localStorage.getItem('dtHistColMode') || 'auto'; } catch(e) { return 'auto'; } })();
var _dthCustomCols = (function() { try { var s = localStorage.getItem('dtHistCustomCols'); return s ? JSON.parse(s) : [0,1,2,3,4]; } catch(e) { return [0,1,2,3,4]; } })();
function _dthShowCols(hide) { dtHist.columns().every(function(i) { dtHist.column(i).visible(hide.indexOf(i) === -1, false); }); dtHist.columns.adjust(); }
function _dthApplyCustom() { dtHist.columns().every(function(i) { var v = _dthCustomCols.indexOf(i) !== -1; if (i === 1 || i === 2) v = true; dtHist.column(i).visible(v, false); }); dtHist.columns.adjust(); }
function _dthApplyAuto() { if (_dthColMode !== 'auto') return; var w = window.innerWidth; if (w < 768) _dthShowCols([0,3,4]); else if (w < 992) _dthShowCols([0]); else _dthShowCols([]); }
function _dthApplyMode(mode) {
    var label = mode.charAt(0).toUpperCase() + mode.slice(1);
    $('#dtHistColModeBtn').html('<i class="bi bi-layout-three-columns me-1"></i>' + label);
    $('#dtHistColModeBtn').toggleClass('btn-outline-secondary', mode === 'auto').toggleClass('btn-primary', mode !== 'auto');
    document.getElementById('dtHistCustomColChkPanel').style.display = mode === 'custom' ? '' : 'none';
    $('#dtHistColModeBtn').closest('.dropdown').find('[data-col-mode]').each(function() { $(this).find('i.bi-check').remove(); if ($(this).data('col-mode') === mode) $(this).prepend('<i class="bi bi-check me-1"></i>'); });
    if (mode === 'auto') _dthApplyAuto(); else if (mode === 'all') _dthShowCols([]); else if (mode === 'compact') _dthShowCols([0,3]); else if (mode === 'custom') { _dthApplyCustom(); document.querySelectorAll('.dth-col-chk').forEach(function(c) { c.checked = _dthCustomCols.indexOf(+c.dataset.col) !== -1; }); }
}
document.querySelectorAll('.dth-col-chk').forEach(function(chk) {
    chk.addEventListener('change', function() { var col = +this.dataset.col; var idx = _dthCustomCols.indexOf(col); if (this.checked && idx === -1) _dthCustomCols.push(col); else if (!this.checked && idx !== -1) _dthCustomCols.splice(idx, 1); try { localStorage.setItem('dtHistCustomCols', JSON.stringify(_dthCustomCols)); } catch(e) {} if (_dthColMode === 'custom') _dthApplyCustom(); });
});
$('#dtHistColModeBtn').closest('.dropdown').on('click', '[data-col-mode]', function(e) { e.preventDefault(); _dthColMode = $(this).data('col-mode'); try { localStorage.setItem('dtHistColMode', _dthColMode); } catch(e) {} _dthApplyMode(_dthColMode); });
$(window).on('resize.dth', function() { _dthApplyAuto(); });
_dthApplyMode(_dthColMode);
});
</script>

