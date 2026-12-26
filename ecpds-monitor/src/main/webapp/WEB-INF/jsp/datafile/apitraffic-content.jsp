<%@ page session="true" pageEncoding="UTF-8" %>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%-- Header: title + info button --%>
<div class="d-flex align-items-center gap-2 mb-3 px-3 py-2 rounded"
     style="background:rgba(13,110,253,0.06); color:var(--bs-body-color); border-left:4px solid #0d6efd;">
  <i class="bi bi-robot text-primary flex-shrink-0"></i>
  <span>
    <strong>AI &amp; API Traffic</strong><c:if test="${not empty aiApiTrafficUser}"> &mdash; <c:out value="${aiApiTrafficUser}"/></c:if>
    <c:if test="${empty aiApiTrafficUser}"> &mdash; calls made with personal access tokens by all web users</c:if>
  </span>
  <button class="btn btn-link btn-sm text-muted p-0 ms-1" type="button"
      data-bs-toggle="collapse" data-bs-target="#aaInfoPanel"
      aria-expanded="false" title="About this page">
    <i class="bi bi-info-circle"></i>
  </button>
</div>

<%-- Info panel --%>
<div class="collapse mb-3" id="aaInfoPanel">
  <div class="ecpds-help-panel">
    <c:choose>
      <c:when test="${not empty aiApiTrafficUser}">
        <strong class="d-block mb-1">AI &amp; API Traffic &mdash; web user <c:out value="${aiApiTrafficUser}"/></strong>
        <p class="mb-1">Daily calls that <strong><c:out value="${aiApiTrafficUser}"/></strong> made with personal access tokens, from AI clients (MCP) and from scripts (REST API).</p>
      </c:when>
      <c:otherwise>
        <strong class="d-block mb-1">AI &amp; API Traffic &mdash; all web users</strong>
        <p class="mb-1">Daily calls made with personal access tokens by all web users, from AI clients (MCP) and from scripts (REST API).</p>
      </c:otherwise>
    </c:choose>
    <ul class="mb-1 ps-3">
      <li><strong>Calls</strong> &mdash; every call that reached the operational service, successful or not.</li>
      <li><strong>Failed</strong> &mdash; calls that ended in an error (not allowed, not found, timeout, service unavailable or refused by a limit).</li>
      <li><strong>Refused</strong> &mdash; calls refused because the user had too many calls running at the same time. They are also counted as failed.</li>
      <li><strong>Average time</strong> &mdash; the time spent per call in the Master, in milliseconds, including the time a call waited for a free place.</li>
      <li><strong>Granularity</strong> &mdash; today appears within a minute; past days are aggregated nightly and kept indefinitely. The hourly detail is kept 7 days.</li>
    </ul>
    <p class="mb-1">Calls are counted per web user, whatever the token used. Calls of the documentation tools are not counted: they do not read operational data. Use the <strong>AI &amp; API Guide</strong> on the web user page for the limits and for how to read these figures.</p>
    <strong class="d-block mb-1 mt-2">Controls</strong>
    <ul class="mb-0 ps-3">
      <li><strong>Period</strong> &mdash; use the <kbd>30d</kbd> / <kbd>90d</kbd> / <kbd>180d</kbd> / <kbd>1y</kbd> / <kbd>All</kbd> buttons to restrict the visible data. The filter applies to the summary cards, the chart and the table.</li>
      <li><strong>Custom range</strong> &mdash; beside Period, select start/end dates in the two calendars and Apply. Both dates are included; click the same day twice for one day. Reset restores the full period.</li>
      <li><strong>Table / Chart</strong> &mdash; switch between the charts and a sortable, paginated table of daily figures.</li>
      <li><strong>Sort order</strong> (&uarr;&darr; button) &mdash; toggle between latest-first and earliest-first. Applies to both the chart and the table.</li>
    </ul>
  </div>
</div>

<c:if test="${not empty aiApiTrafficError}">
  <div class="alert alert-danger mt-3">Failed to load the AI &amp; API traffic data: <strong><c:out value="${aiApiTrafficError}"/></strong></div>
</c:if>

<c:if test="${empty aiApiTrafficList}">
  <div class="alert alert-info mt-3">No AI &amp; API traffic recorded yet. Calls made with personal access tokens appear here within a minute.</div>
</c:if>

<c:if test="${not empty aiApiTrafficList}">
<script src="<c:out value='${pageContext.request.contextPath}'/>/assets/js/chart.umd.min.js"></script>
<script>
const aaTimes = [], aaCalls = [], aaErrors = [], aaLimited = [], aaDuration = [];
<c:forEach var="aa" items="${aiApiTrafficList}">
aaTimes.push(('<c:out value="${aa.time}"/>').substring(0,10));
aaCalls.push(${aa.calls});
aaErrors.push(${aa.errors});
aaLimited.push(${aa.limited});
aaDuration.push(${aa.duration});
</c:forEach>
// Arrays remain in ascending (earliest-first) order; _aaReversed controls table display

function aaAvg(ms, calls) { return calls > 0 ? ms / calls : 0; }
function aaFmtMs(ms) { return ms >= 1000 ? (ms/1000).toFixed(2)+' s' : ms.toFixed(0)+' ms'; }
function aaFmtCount(n) {
  if (n >= 1e12) return (n/1e12).toFixed(2)+'T';
  if (n >= 1e9)  return (n/1e9).toFixed(2)+'B';
  if (n >= 1e6)  return (n/1e6).toFixed(2)+'M';
  if (n >= 1e3)  return (n/1e3).toFixed(1)+'K';
  return n.toLocaleString();
}

const aaAverage = aaDuration.map((v,i) => aaAvg(v, aaCalls[i]));

var _aaChartCalls = null, _aaChartTime = null, _aaObsTheme = null, _aaPeriod = 0, dateRange = null;

function aaGetThemeColors() {
  var s = getComputedStyle(document.documentElement);
  return {
    bodyColor:   (s.getPropertyValue('--bs-body-color')  ||'').trim()||'#212529',
    borderColor: (s.getPropertyValue('--bs-border-color')||'').trim()||'#dee2e6'
  };
}

function aaGetPeriodIndices() {
  if (_aaPeriod <= 0) return aaTimes.map(function(_, i) { return i; });
  var cutoff = new Date();
  cutoff.setDate(cutoff.getDate() - _aaPeriod);
  var cutStr = cutoff.toISOString().substring(0, 10);
  var out = [];
  for (var i = 0; i < aaTimes.length; i++) { if (aaTimes[i] >= cutStr) out.push(i); }
  return out;
}

function aaGetMatchingIndices() {
  return aaGetPeriodIndices().filter(function(i) {
    return !dateRange || dateRange.matches(aaTimes[i]);
  });
}

function aaSetPeriod(days) {
  _aaPeriod = days;
  if (dateRange) dateRange.reset(false);
  document.querySelectorAll('#aaPeriodSelector .btn').forEach(function(b) {
    b.classList.toggle('active', parseInt(b.getAttribute('data-days'), 10) === days);
  });
  aaUpdatePeriodLabel();
  aaUpdateStats();
  _aaPage = 0;
  aaBuildTable();
  if (document.getElementById('aaChartView').style.display !== 'none') aaBuildCharts();
  try { localStorage.setItem('aaPeriod', days); } catch(e) {}
}

function aaUpdatePeriodLabel() {
  var label = document.getElementById('aaPeriodLabel');
  if (!label) return;
  var idx = aaGetMatchingIndices();
  if (!idx.length) { label.textContent = ''; label.style.display = 'none'; return; }
  label.textContent = idx.length + ' day' + (idx.length === 1 ? '' : 's') +
    (_aaPeriod > 0 ? ' (' + aaTimes[idx[0]] + ' \u2013 ' + aaTimes[idx[idx.length-1]] + ')' : '');
  label.style.display = '';
}

function aaUpdateStats() {
  var idx = aaGetMatchingIndices();
  var calls = 0, errors = 0, limited = 0, duration = 0, peak = 0;
  idx.forEach(function(i) {
    calls += aaCalls[i]; errors += aaErrors[i]; limited += aaLimited[i]; duration += aaDuration[i];
    if (aaCalls[i] > peak) peak = aaCalls[i];
  });
  var callsEl = document.getElementById('aaStatCalls');
  callsEl.textContent = aaFmtCount(calls);
  callsEl.title       = calls.toLocaleString();
  var errEl = document.getElementById('aaStatErrors');
  errEl.textContent = aaFmtCount(errors) + (calls > 0 ? ' (' + (errors * 100 / calls).toFixed(1) + '%)' : '');
  errEl.title       = errors.toLocaleString();
  document.getElementById('aaStatLimited').textContent = aaFmtCount(limited);
  document.getElementById('aaStatTime').textContent    = aaFmtMs(aaAvg(duration, calls));
  document.getElementById('aaStatPeak').textContent    = aaFmtCount(peak);
}

function aaBuildCharts() {
  if (_aaChartCalls) { _aaChartCalls.destroy(); _aaChartCalls = null; }
  if (_aaChartTime)  { _aaChartTime.destroy();  _aaChartTime  = null; }
  var idx = aaGetMatchingIndices();
  if (_aaReversed) idx = idx.slice().reverse();
  var labels = idx.map(function(i) { return aaTimes[i]; });
  document.getElementById('aaNoMatches').classList.toggle('d-none', labels.length > 0);
  var calls   = idx.map(function(i) { return aaCalls[i]; });
  var errors  = idx.map(function(i) { return aaErrors[i]; });
  var limited = idx.map(function(i) { return aaLimited[i]; });
  var avg     = idx.map(function(i) { return aaAverage[i]; });
  var theme = aaGetThemeColors();
  _aaChartCalls = new Chart(document.getElementById('aaCallsChart'), {
    type: 'bar',
    data: { labels: labels, datasets: [
      { type:'bar', label:'Calls', data:calls,
        backgroundColor:'rgba(13,110,253,0.55)', borderColor:'#0d6efd', borderWidth:1 },
      { type:'line', label:'Failed', data:errors,
        borderColor:'#dc3545', backgroundColor:'rgba(220,53,69,0.12)', pointRadius:2, tension:0.2 },
      { type:'line', label:'Refused (too many calls at once)', data:limited,
        borderColor:'#fd7e14', backgroundColor:'rgba(253,126,20,0.12)', pointRadius:2, tension:0.2 }
    ]},
    options: { responsive:true, maintainAspectRatio:false, interaction:{mode:'index',intersect:false},
      plugins:{ legend:{labels:{color:theme.bodyColor}} },
      scales:{ x:{ticks:{color:theme.bodyColor},grid:{color:theme.borderColor}},
               y:{beginAtZero:true,ticks:{precision:0,color:theme.bodyColor},grid:{color:theme.borderColor}} }}
  });
  _aaChartTime = new Chart(document.getElementById('aaTimeChart'), {
    type: 'line',
    data: { labels: labels, datasets: [
      { label:'Average time per call (ms)', data:avg, borderColor:'#198754', backgroundColor:'rgba(25,135,84,0.08)', tension:0.25, pointRadius:2, fill:true }
    ]},
    options: { responsive:true, maintainAspectRatio:false, interaction:{mode:'index',intersect:false},
      plugins:{ legend:{labels:{color:theme.bodyColor}} },
      scales:{ x:{ticks:{color:theme.bodyColor},grid:{color:theme.borderColor}},
               y:{beginAtZero:document.getElementById('aaTimeAxisZero').checked,title:{display:true,text:'ms',color:theme.bodyColor},
                  ticks:{color:theme.bodyColor},grid:{color:theme.borderColor}} }}
  });
}

function aaSetView(v) {
  document.getElementById('aaTableView').style.display = v==='table' ? '' : 'none';
  document.getElementById('aaChartView').style.display = v==='chart' ? '' : 'none';
  document.getElementById('aaBtnTable').classList.toggle('active', v==='table');
  document.getElementById('aaBtnChart').classList.toggle('active', v==='chart');
  if (v==='chart') aaBuildCharts();
  if (v==='table') aaBuildTable();
  try { localStorage.setItem('aaView','aiApiTraffic_'+v); } catch(e){}
}
function aaSetTimeAxisZero(enabled) {
  try { localStorage.setItem('aiApiTimeAxisStartsAtZero', enabled ? 'true' : 'false'); } catch(e) {}
  if (_aaChartTime) aaBuildCharts();
}

  document.addEventListener('DOMContentLoaded', function() {
  dateRange = new EcpdsDateRange(document.getElementById('dateRangeControl'), {
    getDates: function() { return aaGetPeriodIndices().map(function(i) { return aaTimes[i]; }); },
    onChange: aaRefreshDateRange
  });
  // Restore reversed preference (default: true = latest first)
  try { var r = localStorage.getItem('aaReversed'); if (r !== null) _aaReversed = (r === '1'); } catch(e) {}
  try {
    var timeAxisZero = localStorage.getItem('aiApiTimeAxisStartsAtZero');
    if (timeAxisZero !== null) document.getElementById('aaTimeAxisZero').checked = timeAxisZero === 'true';
  } catch(e) {}
  // Restore period preference (default: 0 = all)
  try { var p = parseInt(localStorage.getItem('aaPeriod'), 10); if ([30,90,180,365,0].indexOf(p) >= 0) {
    _aaPeriod = p;
    document.querySelectorAll('#aaPeriodSelector .btn').forEach(function(b) {
      b.classList.toggle('active', parseInt(b.getAttribute('data-days'), 10) === p);
    });
  }} catch(e) {}
  // Populate summary cards (period-aware)
  aaUpdateStats();
  aaUpdatePeriodLabel();

  // Restore page size preference
  try { var ps = parseInt(localStorage.getItem('aaPageSize'),10); if([10,25,50,100,250].indexOf(ps)>=0){ _aaPageSize=ps; document.getElementById('aaPageSizeSelect').value=ps; } } catch(e){}

  // Restore saved view preference (default: chart)
  var saved = 'chart';
  try { saved = (localStorage.getItem('aaView')||'').replace('aiApiTraffic_','')||'chart'; } catch(e){}
  aaBuildTable();
  aaSetView(saved);
  aaApplyReverseBtn();

  // Rebuild charts on theme toggle
  new MutationObserver(function() {
    var t = document.documentElement.getAttribute('data-bs-theme') || 'light';
    if (t === _aaObsTheme) return;
    _aaObsTheme = t;
    if (_aaChartCalls || _aaChartTime) aaBuildCharts();
  }).observe(document.documentElement, { attributes:true, attributeFilter:['data-bs-theme'] });
});
</script>

<%-- Header bar: period selector (left) + view toggle (right) --%>
<div class="d-flex align-items-center mb-3 flex-wrap gap-2">
  <span class="text-muted" style="font-size:0.82rem;">Period:</span>
  <div class="btn-group btn-group-sm" id="aaPeriodSelector">
    <button class="btn btn-outline-secondary" data-days="30"  onclick="aaSetPeriod(30)">30d</button>
    <button class="btn btn-outline-secondary" data-days="90"  onclick="aaSetPeriod(90)">90d</button>
    <button class="btn btn-outline-secondary" data-days="180" onclick="aaSetPeriod(180)">180d</button>
    <button class="btn btn-outline-secondary" data-days="365" onclick="aaSetPeriod(365)">1y</button>
    <button class="btn btn-outline-secondary active" data-days="0" onclick="aaSetPeriod(0)">All</button>
  </div>
  <jsp:include page="/WEB-INF/jsp/common/date-range.jsp"/>
  <span id="aaPeriodLabel" class="badge rounded-pill bg-secondary-subtle text-secondary-emphasis border" style="display:none;font-size:0.75rem;font-weight:500;"></span>
  <div class="form-check form-switch small mb-0" title="When disabled, the axis scales automatically and may still start at zero.">
    <input class="form-check-input" type="checkbox" role="switch" id="aaTimeAxisZero" checked onchange="aaSetTimeAxisZero(this.checked)">
    <label class="form-check-label" for="aaTimeAxisZero">Always start time axis at zero</label>
  </div>
  <div class="ms-auto d-flex align-items-center gap-1">
    <button type="button" class="btn btn-sm btn-outline-secondary" id="aaBtnTable" onclick="aaSetView('table')">
      <i class="bi bi-table me-1"></i>Table
    </button>
    <button type="button" class="btn btn-sm btn-outline-secondary" id="aaBtnChart" onclick="aaSetView('chart')">
      <i class="bi bi-bar-chart-fill me-1"></i>Chart
    </button>
    <button type="button" class="btn btn-sm btn-outline-secondary active" id="aaBtnReverse"
        onclick="aaToggleOrder()" title="Showing latest first — click to show earliest first">
      <i class="bi bi-sort-up-alt" id="aaBtnReverseIcon"></i>
    </button>
  </div>
</div>

<%-- Summary stat cards --%>
<div class="d-flex flex-wrap gap-3 mb-4">
  <div class="traffic-stat-card" style="background:var(--bs-tertiary-bg);border:1px solid var(--bs-border-color);border-radius:8px;padding:0.75rem 1.25rem;flex:1;min-width:120px;">
    <div style="font-size:0.7rem;font-weight:600;text-transform:uppercase;color:var(--bs-secondary-color);letter-spacing:0.04em;"><i class="bi bi-robot me-1"></i>Total Calls</div>
    <div style="font-size:1.1rem;font-weight:700;overflow-wrap:anywhere;" id="aaStatCalls">&mdash;</div>
  </div>
  <div class="traffic-stat-card" style="background:var(--bs-tertiary-bg);border:1px solid var(--bs-border-color);border-radius:8px;padding:0.75rem 1.25rem;flex:1;min-width:120px;">
    <div style="font-size:0.7rem;font-weight:600;text-transform:uppercase;color:var(--bs-secondary-color);letter-spacing:0.04em;"><i class="bi bi-exclamation-triangle me-1 text-danger"></i>Failed</div>
    <div style="font-size:1.1rem;font-weight:700;overflow-wrap:anywhere;" id="aaStatErrors">&mdash;</div>
  </div>
  <div class="traffic-stat-card" style="background:var(--bs-tertiary-bg);border:1px solid var(--bs-border-color);border-radius:8px;padding:0.75rem 1.25rem;flex:1;min-width:120px;">
    <div style="font-size:0.7rem;font-weight:600;text-transform:uppercase;color:var(--bs-secondary-color);letter-spacing:0.04em;"><i class="bi bi-slash-circle me-1 text-warning"></i>Refused</div>
    <div style="font-size:1.1rem;font-weight:700;overflow-wrap:anywhere;" id="aaStatLimited">&mdash;</div>
  </div>
  <div class="traffic-stat-card" style="background:var(--bs-tertiary-bg);border:1px solid var(--bs-border-color);border-radius:8px;padding:0.75rem 1.25rem;flex:1;min-width:120px;">
    <div style="font-size:0.7rem;font-weight:600;text-transform:uppercase;color:var(--bs-secondary-color);letter-spacing:0.04em;"><i class="bi bi-stopwatch me-1"></i>Average Time per Call</div>
    <div style="font-size:1.1rem;font-weight:700;overflow-wrap:anywhere;" id="aaStatTime">&mdash;</div>
  </div>
  <div class="traffic-stat-card" style="background:var(--bs-tertiary-bg);border:1px solid var(--bs-border-color);border-radius:8px;padding:0.75rem 1.25rem;flex:1;min-width:120px;">
    <div style="font-size:0.7rem;font-weight:600;text-transform:uppercase;color:var(--bs-secondary-color);letter-spacing:0.04em;"><i class="bi bi-trophy-fill me-1 text-warning"></i>Busiest Day (calls)</div>
    <div style="font-size:1.1rem;font-weight:700;overflow-wrap:anywhere;" id="aaStatPeak">&mdash;</div>
  </div>
</div>

<%-- CHART VIEW --%>
<div id="aaChartView">
  <div id="aaNoMatches" class="alert alert-info d-none" role="status">No data in the selected date range. Reset the custom range to show the full period.</div>
  <div class="row g-3 mb-4">
    <div class="col-12">
      <div class="p-2 border rounded" style="position:relative; height:260px;">
        <canvas id="aaCallsChart" aria-label="Daily calls, failed calls and refused calls" role="img"></canvas>
      </div>
    </div>
    <div class="col-12">
      <div class="p-2 border rounded" style="position:relative; height:280px;">
        <canvas id="aaTimeChart" aria-label="Average time per call" role="img"></canvas>
      </div>
    </div>
  </div>
</div>

<%-- TABLE VIEW --%>
<div id="aaTableView" style="display:none;">
  <div class="card border-0 shadow-sm">
    <div class="card-header d-flex flex-wrap align-items-center gap-2" style="background:var(--bs-secondary-bg)">
      <i class="bi bi-table text-primary"></i>
      <span class="fw-semibold">Daily AI &amp; API Traffic</span>
      <div class="ms-auto d-flex flex-wrap align-items-center gap-2">
        <div class="input-group input-group-sm flex-nowrap" style="width:auto" title="Page size">
          <span class="input-group-text px-2"><i class="bi bi-list-ol"></i></span>
          <select id="aaPageSizeSelect" class="form-select form-select-sm" style="width:auto"
                  onchange="aaSetPageSize(this.value)">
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
        <table class="table table-sm table-striped table-hover table-bordered align-middle mb-0"
               id="aaDataTable" style="font-size:0.82rem; white-space:nowrap;">
          <thead class="table-primary">
            <tr>
<th onclick="aaSortTable(0)" style="cursor:pointer;" data-order="desc" title="Date (UTC)">Date <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
              <th onclick="aaSortTable(1)" style="cursor:pointer;" data-order="asc">Calls <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
              <th onclick="aaSortTable(2)" style="cursor:pointer;" data-order="asc">Failed <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
              <th onclick="aaSortTable(3)" style="cursor:pointer;" data-order="asc">Refused <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
              <th onclick="aaSortTable(4)" style="cursor:pointer;" data-order="asc">Average Time <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
            </tr>
          </thead>
          <tbody id="aaTableBody"></tbody>
        </table>
      </div>
    </div>
    <div class="card-footer d-flex justify-content-between align-items-center flex-wrap gap-2 py-2"
         style="background:var(--bs-secondary-bg)">
      <span id="aaPaginatorInfo" class="text-muted" style="font-size:0.82rem;"></span>
      <nav aria-label="AI and API traffic pages">
        <ul class="pagination pagination-sm mb-0" id="aaPaginatorPages"></ul>
      </nav>
    </div>
  </div>
</div>

<script>
var _aaSortedIdx = null, _aaPage = 0, _aaPageSize = 25, _aaReversed = true;

function aaGetFiltered() {
  var periodIdx = aaGetMatchingIndices();
  var base;
  if (_aaSortedIdx) {
    var periodSet = new Set(periodIdx);
    base = _aaSortedIdx.filter(function(i) { return periodSet.has(i); });
  } else {
    base = periodIdx.slice();
    if (_aaReversed) base = base.slice().reverse();
  }
  return base;
}

function aaBuildTable() {
  var rows = aaGetFiltered(), total = rows.length;
  var pageRows = (_aaPageSize > 0) ? rows.slice(_aaPage * _aaPageSize, (_aaPage+1) * _aaPageSize) : rows;
  var html = '';
  pageRows.forEach(function(i) {
    html += '<tr>' +
      '<td>' + aaTimes[i] + '</td>' +
      '<td class="text-end">' + aaCalls[i].toLocaleString() + '</td>' +
      '<td class="text-end">' + aaErrors[i].toLocaleString() + '</td>' +
      '<td class="text-end">' + aaLimited[i].toLocaleString() + '</td>' +
      '<td class="text-end">' + aaFmtMs(aaAverage[i]) + '</td>' +
      '</tr>';
  });
  document.getElementById('aaTableBody').innerHTML = html ||
    '<tr><td colspan="5" class="text-center text-muted fst-italic">No matching rows.</td></tr>';
  aaBuildPaginator(total);
}

function aaBuildPaginator(total) {
  var pages = (_aaPageSize > 0) ? Math.ceil(total / _aaPageSize) : 1;
  var start = (_aaPageSize > 0) ? _aaPage * _aaPageSize + 1 : 1;
  var end   = (_aaPageSize > 0) ? Math.min((_aaPage+1) * _aaPageSize, total) : total;
  document.getElementById('aaPaginatorInfo').textContent =
    total === 0 ? '' : 'Showing ' + start + '-' + end + ' of ' + total.toLocaleString() + ' rows';
  var html = '';
  if (pages > 1) {
    html += '<li class="page-item' + (_aaPage===0?' disabled':'') + '">' +
            '<a class="page-link" href="#" onclick="aaGoPage(' + (_aaPage-1) + ');return false;">&lsaquo;</a></li>';
    aaPageRange(_aaPage, pages).forEach(function(p) {
      if (p===-1) { html += '<li class="page-item disabled"><span class="page-link">&hellip;</span></li>'; }
      else { html += '<li class="page-item' + (p===_aaPage?' active':'') + '">' +
        '<a class="page-link" href="#" onclick="aaGoPage(' + p + ');return false;">' + (p+1) + '</a></li>'; }
    });
    html += '<li class="page-item' + (_aaPage>=pages-1?' disabled':'') + '">' +
            '<a class="page-link" href="#" onclick="aaGoPage(' + (_aaPage+1) + ');return false;">&rsaquo;</a></li>';
  }
  document.getElementById('aaPaginatorPages').innerHTML = html;
}

function aaPageRange(cur, total) {
  if (total <= 9) return Array.from({length:total},function(_,i){return i;});
  var r = [0];
  if (cur > 3) r.push(-1);
  for (var i = Math.max(1,cur-2); i <= Math.min(total-2,cur+2); i++) r.push(i);
  if (cur < total-4) r.push(-1);
  r.push(total-1);
  return r;
}

function aaGoPage(p) {
  var rows = aaGetFiltered();
  var pages = (_aaPageSize > 0) ? Math.ceil(rows.length/_aaPageSize) : 1;
  if (p<0||p>=pages) return;
  _aaPage = p;
  aaBuildTable();
  document.getElementById('aaDataTable').scrollIntoView({behavior:'smooth',block:'nearest'});
}

function aaSetPageSize(v) {
  _aaPageSize = parseInt(v, 10);
  _aaPage = 0;
  aaBuildTable();
  try { localStorage.setItem('aaPageSize', v); } catch(e){}
}

function aaRefreshDateRange() {
  _aaPage = 0;
  aaUpdatePeriodLabel();
  aaUpdateStats();
  aaBuildTable();
  if (document.getElementById('aaChartView').style.display !== 'none') aaBuildCharts();
}

function aaToggleOrder() {
  _aaReversed = !_aaReversed;
  if (_aaSortedIdx) _aaSortedIdx = _aaSortedIdx.slice().reverse();
  _aaPage = 0;
  aaApplyReverseBtn();
  aaBuildTable();
  if (document.getElementById('aaChartView').style.display !== 'none') aaBuildCharts();
  try { localStorage.setItem('aaReversed', _aaReversed ? '1' : '0'); } catch(e) {}
}

function aaApplyReverseBtn() {
  var btn  = document.getElementById('aaBtnReverse');
  var icon = document.getElementById('aaBtnReverseIcon');
  if (!btn) return;
  btn.classList.toggle('active', _aaReversed);
  if (_aaReversed) {
    icon.className = 'bi bi-sort-up-alt';
    btn.title = 'Showing latest first \u2014 click to show earliest first';
  } else {
    icon.className = 'bi bi-sort-down-alt';
    btn.title = 'Showing earliest first \u2014 click to show latest first';
  }
}

function aaSortTable(col) {
  var th = document.querySelector('#aaDataTable thead tr').cells[col];
  var asc = th.getAttribute('data-order') === 'asc';
  var idx = aaTimes.map(function(_,i){return i;});
  idx.sort(function(a,b) {
    var av, bv;
    if (col===0) return asc ? aaTimes[a].localeCompare(aaTimes[b]) : aaTimes[b].localeCompare(aaTimes[a]);
    if (col===1) av = aaCalls[a],    bv = aaCalls[b];
    else if (col===2) av = aaErrors[a],  bv = aaErrors[b];
    else if (col===3) av = aaLimited[a], bv = aaLimited[b];
    else              av = aaAverage[a], bv = aaAverage[b];
    return asc ? av-bv : bv-av;
  });
  th.setAttribute('data-order', asc ? 'desc' : 'asc');
  _aaSortedIdx = idx;
  if (col === 0) { _aaReversed = !asc; aaApplyReverseBtn(); }
  _aaPage = 0;
  aaBuildTable();
}
</script>

</c:if>
