<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<jsp:include page="header.jsp" />
<style>
.destination-operation-actions { gap:2px; }
.host-pills { display:flex; flex-wrap:wrap; gap:.25rem; margin-top:.2rem; }
.host-pills:empty { display:none; }
.host-cell { line-height:1.25; }
.host-cell .host-line { display:flex; align-items:center; gap:.35rem; }
.host-cell .host-rotation-action { font-size:inherit; line-height:inherit; }
.host-cell .host-dot { flex:0 0 1rem; width:1rem; text-align:center; font-size:.7rem; }
.host-cell .host-addr, .host-cell .host-pills { margin-left:1.35rem; }
.host-cell .host-addr { font-size:.75rem; color:var(--bs-secondary-color); }
.host-cell .host-action-slot { display:inline-flex; align-items:center; justify-content:center; width:1.2rem; }
.host-pills .badge { font-weight:500; font-size:.7rem; }
.host-dot.bi-circle-fill.host-busy { animation: destinationHostBusyPulse 1.2s ease-in-out infinite; }
.acquisition-action.acquisition-busy { animation: destinationHostBusyPulse 1.2s ease-in-out infinite; }
@keyframes destinationHostBusyPulse { 0%, 100% { opacity: 1; } 50% { opacity: 0.35; } }
</style>
<c:if test="${not empty destinationOperationSuccess}"><div class="alert alert-success" role="status"><c:out value="${destinationOperationSuccess}"/></div></c:if>
<c:if test="${not empty destinationOperationError}"><div class="alert alert-warning" role="alert"><c:out value="${destinationOperationError}"/></div></c:if>
<div id="destination-base" data-context="<c:out value="${pageContext.request.contextPath}"/>" data-id="<c:out value="${destination.name}"/>" data-status="<c:out value="${destination.formattedStatus}"/>" data-csrf="<c:out value="${csrf}"/>"></div>
<jsp:include page="main-js.jsp" />
<jsp:include page="/WEB-INF/jsp/transfer/file-inspector.jsp" />
<div class="modal fade" id="destinationGribIndex" tabindex="-1" aria-labelledby="destinationGribIndexTitle" aria-hidden="true">
  <div class="modal-dialog modal-lg modal-dialog-scrollable"><div class="modal-content">
    <div class="modal-header"><h2 class="modal-title fs-5" id="destinationGribIndexTitle">GRIB index</h2>
      <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button></div>
    <div class="modal-body">
      <p>This index refers to the GRIB file retrieved by OpenECPDS. Its offsets work with identical copies, but may not work if the target file was modified or transformed.</p>
      <p id="destinationGribIndexName"></p>
      <div class="d-flex gap-2 mb-3"><button type="button" class="btn btn-sm btn-outline-primary" id="destinationGribIndexView">View index</button>
        <button type="button" class="btn btn-sm btn-primary" id="destinationGribIndexDownload">Download index</button></div>
      <p id="destinationGribIndexStatus" role="status"></p>
      <pre id="destinationGribIndexPreview" class="text-break" style="white-space:pre-wrap"></pre>
    </div>
  </div></div>
</div>
<form name="destinationDetailActionForm" method="get" onsubmit="event.preventDefault(); submitDestinationForm(this)" action="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/destination/<monitor:pathSegment value="${destination.name}"/>">
  <input type="hidden" name="status" value="<c:out value="${destinationDetailActionForm.status}"/>">
  <input type="hidden" name="dataStream" value="<c:out value="${destinationDetailActionForm.dataStream}"/>">
  <input type="hidden" name="dataTime" value="<c:out value="${destinationDetailActionForm.dataTime}"/>">
  <input type="hidden" name="disseminationStream" value="<c:out value="${destinationDetailActionForm.disseminationStream}"/>">
  <input type="hidden" name="date" value="<c:out value="${destinationDetailActionForm.date}"/>">
  <div class="d-flex flex-wrap gap-3 align-items-center mb-3">
    <c:if test="${ecpdsCanHandleQueue}">
      <div class="destination-operation-actions d-flex flex-wrap align-items-center">
      <c:set var="statusBase" value="${fn:contains(destination.formattedStatus, '-') ? fn:substringBefore(destination.formattedStatus, '-') : destination.formattedStatus}"/>
      <c:set var="isStopped" value="${statusBase == 'Stopped' or statusBase == 'Initialized' or statusBase == 'NoHosts' or statusBase == 'Interrupted' or statusBase == 'Failed'}"/>
      <monitor:authorized basePathKey="transferhistory.basepath" paths="/">
        <button type="button" class="btn btn-link btn-sm p-0 border-0" onclick="destinationAction('cleanDestination')" title="Clean all transfers" aria-label="Clean all transfers"><i class="bi bi-trash-fill action-icon text-danger" aria-hidden="true"></i></button>
        <button type="button" class="btn btn-link btn-sm p-0 border-0 me-2" onclick="destinationAction('cleanExpiredDestination')" title="Clean expired transfers" aria-label="Clean expired transfers"><i class="bi bi-trash action-icon text-danger" aria-hidden="true"></i></button>
      </monitor:authorized>
      <c:choose><c:when test="${isStopped}">
        <button type="button" class="btn btn-link btn-sm p-0 border-0" onclick="destinationAction('gracefulRestart')" title="Start destination" aria-label="Start destination"><i class="bi bi-play-circle-fill action-icon text-success" aria-hidden="true"></i></button>
      </c:when><c:otherwise>
        <button type="button" class="btn btn-link btn-sm p-0 border-0" onclick="destinationAction('gracefulRestart')" title="Restart destination" aria-label="Restart destination"><i class="bi bi-arrow-clockwise action-icon text-primary" aria-hidden="true"></i></button>
        <button type="button" class="btn btn-link btn-sm p-0 border-0 me-2" onclick="destinationAction('immediateRestart')" title="Immediate restart" aria-label="Immediate restart"><i class="bi bi-lightning-charge-fill action-icon text-warning" aria-hidden="true"></i></button>
        <button type="button" class="btn btn-link btn-sm p-0 border-0" onclick="destinationAction('gracefulPutOnHold')" title="Hold destination" aria-label="Hold destination"><i class="bi bi-pause-circle action-icon text-secondary" aria-hidden="true"></i></button>
        <button type="button" class="btn btn-link btn-sm p-0 border-0" onclick="destinationAction('immediatePutOnHold')" title="Immediate hold" aria-label="Immediate hold"><i class="bi bi-stop-circle-fill action-icon text-danger" aria-hidden="true"></i></button>
      </c:otherwise></c:choose>
      <c:if test="${destination.dirty}"><span class="badge text-bg-warning" tabindex="0" title="Configuration has changed since the destination started. Restart the destination to apply the changes.">Dirty</span></c:if>
      </div>
    </c:if>
    <div class="d-flex align-items-center gap-1 flex-shrink-0 ms-auto" role="group" aria-label="Auto-refresh interval">
      <input type="hidden" name="refreshPeriod" value="<c:out value="${destinationDetailActionForm.refreshPeriod}"/>">
      <i class="bi bi-arrow-clockwise text-muted me-1" style="font-size:0.85rem;" title="Auto-refresh interval" aria-hidden="true"></i>
      <button type="button" class="date-pill dest-refresh-pill ${destinationDetailActionForm.refreshPeriod == '0' ? 'active' : ''}" data-value="0" aria-pressed="${destinationDetailActionForm.refreshPeriod == '0'}">Off</button>
      <button type="button" class="date-pill dest-refresh-pill ${destinationDetailActionForm.refreshPeriod == '60' ? 'active' : ''}" data-value="60" aria-pressed="${destinationDetailActionForm.refreshPeriod == '60'}">1m</button>
      <button type="button" class="date-pill dest-refresh-pill ${destinationDetailActionForm.refreshPeriod == '300' ? 'active' : ''}" data-value="300" aria-pressed="${destinationDetailActionForm.refreshPeriod == '300'}">5m</button>
      <button type="button" class="date-pill dest-refresh-pill ${destinationDetailActionForm.refreshPeriod == '600' ? 'active' : ''}" data-value="600" aria-pressed="${destinationDetailActionForm.refreshPeriod == '600'}">10m</button>
      <c:if test="${destinationDetailActionForm.refreshPeriod != '0' and destinationDetailActionForm.refreshPeriod != '60' and destinationDetailActionForm.refreshPeriod != '300' and destinationDetailActionForm.refreshPeriod != '600'}"><button type="button" class="date-pill dest-refresh-pill active" data-value="<c:out value="${destinationDetailActionForm.refreshPeriod}"/>" aria-pressed="true"><c:out value="${destinationDetailActionForm.refreshPeriod}"/>s</button></c:if>
    </div>
  </div>
  <div class="card border-0 shadow-sm mb-3"><div class="card-body py-2"><div class="meta-bar">
    <c:catch><div class="meta-item"><span class="meta-label">Last Transfer</span>
      <c:choose><c:when test="${not empty destination.lastTransfer and not empty destination.lastTransfer.finishTime}">
        <a class="badge rounded-pill border fw-normal text-decoration-none bg-body-tertiary text-body" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/data/<monitor:pathSegment value="${destination.lastTransfer.id}"/>"><fmt:formatDate value="${destination.lastTransfer.finishTime}" pattern="yyyy-MM-dd HH:mm:ss" timeZone="UTC"/></a>
      </c:when><c:otherwise><span class="badge rounded-pill border fw-normal bg-body-tertiary text-muted fst-italic">None</span></c:otherwise></c:choose>
    </div></c:catch>
    <c:catch><div class="meta-item"><span class="meta-label">Last Error</span>
      <c:choose><c:when test="${not empty destination.lastError and not empty destination.lastError.failedTime}">
        <a class="badge rounded-pill border fw-normal text-decoration-none bg-danger-subtle text-danger-emphasis" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/data/<monitor:pathSegment value="${destination.lastError.id}"/>"><fmt:formatDate value="${destination.lastError.failedTime}" pattern="yyyy-MM-dd HH:mm:ss" timeZone="UTC"/></a>
      </c:when><c:otherwise><span class="badge rounded-pill border fw-normal bg-success-subtle text-success-emphasis">None</span></c:otherwise></c:choose>
    </div></c:catch>
    <c:catch><div class="meta-item"><span class="meta-label">Started</span>
      <c:choose><c:when test="${not empty destination.startTime}"><span class="badge rounded-pill border fw-normal bg-body-tertiary text-body"><fmt:formatDate value="${destination.startTime}" pattern="yyyy-MM-dd HH:mm:ss" timeZone="UTC"/></span></c:when><c:otherwise><span class="badge rounded-pill border fw-normal bg-body-tertiary text-muted fst-italic">None</span></c:otherwise></c:choose>
    </div></c:catch>
    <div class="meta-item"><span class="meta-label">Filter</span><span class="badge rounded-pill border fw-normal bg-body-tertiary text-body"><c:choose><c:when test="${empty destination.filterName or destination.filterName == 'none'}">None</c:when><c:otherwise><jsp:include page="/WEB-INF/jsp/monitoring/compression-icon.jsp"><jsp:param name="name" value="${destination.filterName}"/><jsp:param name="showName" value="false"/></jsp:include> <c:out value="${destination.filterName}"/></c:otherwise></c:choose></span></div>
    <div class="meta-item"><span class="meta-label">Parallel</span><c:choose><c:when test="${destination.maxConnections > 1}"><span class="badge rounded-pill border fw-normal bg-body-tertiary text-body"><c:out value="${destination.maxConnections}"/></span></c:when><c:otherwise><span class="badge rounded-pill border fw-normal bg-secondary-subtle text-secondary-emphasis"><i class="bi bi-slash-circle me-1"></i>Disabled</span></c:otherwise></c:choose></div>
    <monitor:authorized basePathKey="transferhistory.basepath" paths="/"><div class="meta-item"><span class="meta-label">Acquisition</span><span class="badge rounded-pill border fw-normal ${destination.acquisition ? 'bg-success-subtle text-success-emphasis' : 'bg-danger-subtle text-danger-emphasis'}"><i class="bi ${destination.acquisition ? 'bi-check-circle-fill' : 'bi-x-circle-fill'} me-1"></i>${destination.acquisition ? 'Yes' : 'No'}</span></div></monitor:authorized>
    <div class="meta-item"><span class="meta-label">Monitored</span><span class="badge rounded-pill border fw-normal ${destination.showInMonitors ? 'bg-success-subtle text-success-emphasis' : 'bg-secondary-subtle text-secondary-emphasis'}"><i class="bi ${destination.showInMonitors ? 'bi-check-circle-fill' : 'bi-dash-circle'} me-1"></i>${destination.showInMonitors ? 'Yes' : 'No'}</span></div>
    <span class="text-muted ms-auto" style="font-size:.72rem" title="All times shown are in UTC"><i class="bi bi-clock"></i> UTC</span>
  </div></div></div>
  <jsp:include page="main-filters.jsp" />
  <jsp:include page="main-transfers.jsp" />
</form>
<div class="row g-3 mt-1">
  <div class="col-12<c:if test="${destination.acquisition}"> col-md-6</c:if>">
    <h3 class="h6">Dissemination Hosts
      <button class="btn btn-link btn-sm p-0 ms-1" type="button" data-bs-toggle="collapse" data-bs-target="#disseminationHostsInfo" aria-expanded="false" aria-controls="disseminationHostsInfo" title="About dissemination selection, transfers and limits"><i class="bi bi-info-circle"></i></button>
    </h3>
    <div class="collapse mb-2" id="disseminationHostsInfo"><div class="ecpds-help-panel">
      <p><strong>Failover host selection</strong> &mdash; Hosts are considered in priority order, with lower numbers first. The selected pill identifies the Host used for new dispatches; the scheduler may remain on a working fallback Host.</p>
      <p><strong>Transfer activity</strong> &mdash; The active pill counts this Destination's outgoing transfers, not physical connections. A pulsing green dot indicates activity; a steady green dot does not establish reachability.</p>
      <p><strong>Connection limits</strong> &mdash; The Host maximum applies per Destination by default, or across Destinations using that shared Host on the same Master. The Destination maximum independently caps outgoing transfers across its dissemination Hosts.</p>
      <p><strong>Retries</strong> &mdash; Each Host has its own retry budget and delay; Destination settings control retry cycles, holding the Destination and returning from a fallback Host. See the Limits &amp; Failover Guide in the Destination editor.</p>
      <p class="mb-0"><strong>On-the-fly fallback</strong> &mdash; An outgoing transfer still occupies its dissemination slots while a missing source file is retrieved; that extra retrieval is not counted against acquisition limits.</p>
    </div></div>
    <c:set var="destinationHosts" value="${destination.disseminationHostsAndPriorities}" scope="request"/>
    <c:set var="destinationHostType" value="dissemination" scope="request"/>
    <jsp:include page="main-hosts.jsp"/>
  </div>
  <c:if test="${destination.acquisition}">
    <div class="col-12 col-md-6">
      <h3 class="h6">Acquisition Hosts
        <button class="btn btn-link btn-sm p-0 ms-1" type="button" data-bs-toggle="collapse" data-bs-target="#acquisitionHostsInfo" aria-expanded="false" aria-controls="acquisitionHostsInfo" title="About acquisition discovery and file retrieval"><i class="bi bi-info-circle"></i></button>
      </h3>
      <div class="collapse mb-2" id="acquisitionHostsInfo"><div class="ecpds-help-panel">
        <p><strong>Parallel host processing</strong> &mdash; Eligible acquisition Hosts run independently, subject to their timing and scheduler capacity; priority does not determine acquisition scheduling.</p>
        <p><strong>Discovery</strong> lists remote directories and evaluates acquisition rules. Stopping discovery does not cancel already scheduled or running file retrievals. Network Weather probes are separate.</p>
        <p><strong>File retrieval</strong> is scheduled separately. The retrieving pill counts this Destination's active Master-scheduled jobs, not physical connections. Host limits apply per Destination unless shared on the same Master; Destination acquisition and scheduler pool limits also apply.</p>
        <p class="mb-0"><strong>On-the-fly fallback</strong> &mdash; Mover-side recovery of a missing file bypasses acquisition limits and is not included in the retrieval count. Listings, probes and idle connections are not counted either.</p>
      </div></div>
      <c:set var="destinationHosts" value="${destination.acquisitionHostsAndPriorities}" scope="request"/>
      <c:set var="destinationHostType" value="acquisition" scope="request"/>
      <jsp:include page="main-hosts.jsp"/>
    </div>
  </c:if>
</div>
<c:if test="${ecpdsCanOpenPendingPassword}"><jsp:include page="pending-host-password.jsp"/></c:if>
<script>
var hostStatusSequence = 0;
var destinationHostTables = [];
function destinationHostRows() {
  if (!destinationHostTables.length)
    return Array.from(document.querySelectorAll('tr[data-host-name][data-host-type]'));
  return destinationHostTables.flatMap(function (table) { return table.rows().nodes().toArray(); });
}
function refreshHostStatus() {
  var sequence = ++hostStatusSequence;
  return fetch(destinationRoot + '/hostsStatus/' + encodeURIComponent(destinationBase.id), {credentials: 'same-origin'})
    .then(function (response) {
      if (!response.ok || !(response.headers.get('content-type') || '').includes('application/json')) throw new Error('Host status unavailable');
      return response.json();
    }).then(function (statuses) {
      if (sequence !== hostStatusSequence) return;
      destinationHostRows().forEach(function (row) {
        var status = statuses.find(function (item) {
          return String(item.hostName) === row.dataset.hostName
            && (item.type === 'acquisition') === (row.dataset.hostType === 'acquisition');
        });
        var container = row.querySelector('.host-live-status');
        container.textContent = '';
        container.classList.remove('text-warning', 'small');
        row.querySelector('.host-dot').classList.remove('host-busy');
        if (!status) return;
        var count = Number(status.activeConnections);
        row.querySelector('.host-dot').classList.toggle('host-busy', count > 0);
        if (count > 0) {
          var badge = document.createElement('span');
          badge.className = 'badge rounded-pill text-bg-success me-1';
          badge.textContent = count + (status.type === 'acquisition' ? ' retrieving' : ' active');
          if (status.type === 'acquisition') {
            badge.title = 'This Destination: ' + count + ' active file retrieval(s) through this Host. '
              + (status.sharedConnectionLimit
                ? 'Across all Destinations: ' + status.totalConnections
                  + (status.maxConnections < 0 ? ' active (unlimited Host).' : ' / ' + status.maxConnections + ' Host slots in use.')
                : 'The Host maximum applies separately per Destination.')
              + ' Discovery and Network Weather probes are shown separately.';
          } else {
            badge.title = 'Active uploads for this Destination on this Host, not the combined count across Destinations. The Host connection limit may be shared; see the limit information icon.';
          }
          container.appendChild(badge);
        }
        if (status.type !== 'acquisition' && status.selected) {
          var selected = document.createElement('span');
          selected.className = 'badge rounded-pill text-bg-primary';
          selected.textContent = 'selected - ' + status.retriesUsed + '/' + status.retriesTotal + ' retries';
          selected.title = 'This Host is currently selected for new dispatches. It will fail over after '
            + (status.retriesTotal - status.retriesUsed) + ' more failed attempt(s) ('
            + status.retriesUsed + '/' + status.retriesTotal + ' retries used).';
          container.appendChild(selected);
        }
      });
    }).catch(function () {
      if (sequence !== hostStatusSequence) return;
      destinationHostRows().forEach(function (row) {
        var container = row.querySelector('.host-live-status');
        container.textContent = 'Status unavailable';
        container.classList.add('text-warning', 'small');
        row.querySelector('.host-dot').classList.remove('host-busy');
      });
    });
}
function refreshAcquisition(row) {
  var status = row.querySelector('.acquisition-discovery');
  if (!status) return;
  var sequence = row.acquisitionSequence = (row.acquisitionSequence || 0) + 1;
  return fetch(destinationBase.context + '/do/transfer/host/' + encodeURIComponent(row.dataset.hostId) + '?json=acquisitionRunning', {credentials: 'same-origin'})
    .then(function (response) {
      if (!response.ok || !(response.headers.get('content-type') || '').includes('application/json')) throw new Error('Unavailable');
      return response.json();
    }).then(function (result) {
      if (sequence !== row.acquisitionSequence) return;
      status.textContent = result.running ? 'Discovery running' : 'Discovery idle';
      status.className = 'acquisition-discovery visually-hidden';
      var button = row.querySelector('.acquisition-action');
      if (button) {
        button.dataset.running = String(!!result.running);
        var label = result.running ? 'Interrupt discovery' : 'Run discovery';
        button.setAttribute('aria-label', label);
        button.title = result.running
          ? 'Directory listing and file discovery are running; click to interrupt discovery. Scheduled or running file retrievals are not cancelled.'
          : 'Request directory listing and file discovery now. File retrievals are scheduled separately.';
        button.classList.toggle('text-warning', !!result.running);
        button.classList.toggle('text-success', !result.running);
        button.classList.toggle('acquisition-busy', !!result.running);
        button.querySelector('i').className = result.running ? 'bi bi-stop-fill' : 'bi bi-play-fill';
        button.hidden = false;
      }
      var indicator = row.querySelector('.acquisition-running');
      if (indicator) indicator.hidden = !result.running;
    }).catch(function () {
      if (sequence !== row.acquisitionSequence) return;
      status.textContent = 'Discovery status unavailable';
      status.className = 'acquisition-discovery text-warning small';
      var button = row.querySelector('.acquisition-action');
      if (button) button.hidden = true;
      var indicator = row.querySelector('.acquisition-running');
      if (indicator) indicator.hidden = true;
    });
}
function changeAcquisition(button) {
  var row = button.closest('tr');
  var operation = button.dataset.running === 'true' ? 'interruptAcquisition' : 'triggerAcquisition';
  button.disabled = true;
  fetch(destinationBase.context + '/do/transfer/host/' + encodeURIComponent(row.dataset.hostId) + '?json=' + operation, {
    method: 'POST', credentials: 'same-origin', headers: {'X-CSRF-Token': destinationBase.csrf}
  }).then(function (response) {
    if (!response.ok) throw new Error('Unable to change discovery');
  }).catch(function () {
    ecpdsAlert('Discovery Error', 'Unable to change acquisition discovery.');
  }).finally(function () {
    button.disabled = false;
    refreshAcquisition(row);
  });
}
function pollDestinationHosts() {
  if (document.visibilityState === 'hidden') return;
  refreshHostStatus();
  destinationHostRows().filter(function (row) { return row.dataset.hostType === 'acquisition'; }).forEach(refreshAcquisition);
}
$(function () {
  document.querySelectorAll('#disseminationHostsTable, #acquisitionHostsTable').forEach(function (element) {
    var columns = [{type: 'num', targets: 1}];
    if (element.querySelectorAll('thead th').length > 2) columns.push({orderable: false, targets: -1});
    destinationHostTables.push($(element).DataTable({
      paging: true, pageLength: 10, lengthChange: false, searching: false,
      ordering: true, info: false, order: [[1, 'asc']], dom: 'tp', columnDefs: columns,
      language: {emptyTable: 'No matching records found.'}
    }));
  });
  pollDestinationHosts();
});
setInterval(pollDestinationHosts, 4000);
document.addEventListener('visibilitychange', pollDestinationHosts);
function scheduleDestinationRefresh(remaining) {
  var delay = Math.min(remaining, 2147483647);
  setTimeout(function () {
    if (remaining > delay) scheduleDestinationRefresh(remaining - delay);
    else afterSelection(function () { window.location.reload(); });
  }, delay);
}
var destinationForm = document.forms.destinationDetailActionForm;
destinationForm.querySelectorAll('.dest-refresh-pill').forEach(function (button) {
  button.addEventListener('click', function () {
    destinationForm.elements.refreshPeriod.value = button.dataset.value;
    submitDestinationForm(destinationForm);
  });
});
var refreshPeriod = Number(destinationForm.elements.refreshPeriod.value);
if (refreshPeriod > 0) scheduleDestinationRefresh(refreshPeriod * 1000);
</script>
<monitor:authorized basePathKey="destination.basepath" paths="">
  <div class="mt-3">
    <a href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/destination" class="btn btn-outline-primary"><i class="bi bi-arrow-left" aria-hidden="true"></i> All Destinations</a>
  </div>
</monitor:authorized>
