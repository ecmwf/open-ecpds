<%@ page pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>

<%-- Card: Network Statistics (TCP socket statistics per connection, grouped by attempt) --%>
<c:forEach var="socketSection" items="${transferStatisticsSections}">
<c:set var="transferStatistics" value="${socketSection.rows}"/>
<c:set var="transferStatisticsGroups" value="${socketSection.groups}"/>
<c:set var="_nstPrefix" value="nst-${socketSection.id}"/>
<div id="${_nstPrefix}">
<c:if test="${not empty transferStatistics}">

<%-- Pre-compute global timeline bounds across all groups --%>
<c:set var="_globalMin" value="0"/>
<c:set var="_globalMax" value="0"/>
<c:forEach var="_pg" items="${transferStatisticsGroups}" varStatus="_pgs">
  <c:forEach var="_pt" items="${_pg}" varStatus="_ptl">
    <c:if test="${_pgs.first and _ptl.first}">
      <c:set var="_globalMin" value="${_pt.startTime}"/>
      <c:set var="_globalMax" value="${_pt.endTime}"/>
    </c:if>
    <c:if test="${_pt.startTime lt _globalMin}"><c:set var="_globalMin" value="${_pt.startTime}"/></c:if>
    <c:if test="${_pt.endTime gt _globalMax}"><c:set var="_globalMax" value="${_pt.endTime}"/></c:if>
  </c:forEach>
</c:forEach>
<c:set var="_globalSpan" value="${_globalMax - _globalMin}"/>
<c:if test="${_globalSpan le 0}"><c:set var="_globalSpan" value="1"/></c:if>

<div class="card border-0 shadow-sm mb-3">
<div class="card-header d-flex flex-wrap align-items-center gap-2" style="background:var(--bs-secondary-bg)">
  <i class="bi bi-diagram-3 text-primary"></i>
  <span class="fw-semibold"><c:out value="${socketSection.title}"/></span>
  <span class="badge rounded-pill bg-secondary ms-1">${fn:length(transferStatistics)}</span>
  <c:if test="${fn:length(transferStatisticsGroups) > 1}">
    <span class="badge rounded-pill bg-warning text-dark ms-1" title="Statistics from ${fn:length(transferStatisticsGroups)} separate transfer attempts">${fn:length(transferStatisticsGroups)} attempts</span>
  </c:if>
  <button class="btn btn-link btn-sm p-0 text-info ms-1" type="button"
          data-bs-toggle="collapse" data-bs-target="#${_nstPrefix}-info" aria-expanded="false"
          title="About these statistics">
    <i class="bi bi-info-circle"></i>
  </button>
  <button class="btn btn-link btn-sm ms-auto p-0 text-secondary" type="button"
          data-bs-toggle="collapse" data-bs-target="#${_nstPrefix}-collapse" aria-expanded="true">
    <i class="bi bi-chevron-up" id="${_nstPrefix}-chevron"></i>
  </button>
</div>

<%-- Info panel --%>
<div id="${_nstPrefix}-info" class="collapse">
<div class="ecpds-help-panel">
  <p class="mb-2"><strong class="text-body">How are these statistics collected?</strong><br>
  Each row represents one TCP socket connection opened during the transfer. Statistics are captured
  at the end of every connection using OS-level socket diagnostics (equivalent to <code>tcp_info</code>).
  A single file transfer may open several connections &mdash; for example when the protocol uses
  parallel streams, or when a connection drops and is retried.</p>

  <p class="mb-2"><strong class="text-body">Multiple attempts vs. multiple connections</strong><br>
  Retrieval and dissemination connections are separated using recorded provenance, not guessed from addresses.
  Rows without reliable provenance appear under <em>unidentified leg</em>.
  Connections are grouped by a recorded <em>attempt index</em>, not a count of requeues. If the transfer was retried or requeued
  and restarted, each restart appears as a separate attempt group labelled <em>Attempt 1, Attempt 2&hellip;</em>.
  Within a single attempt, multiple connections indicate that the transfer module opened parallel
  TCP sessions &mdash; common with S3 or Azure multi-part uploads.</p>

  <p class="mb-2"><strong class="text-body">How to interpret the metrics</strong><br>
  <strong>Bytes sent / received</strong> &mdash; cumulative TCP payload bytes on that socket, including protocol overhead.
  This is typically larger than the raw file size.<br>
  <strong>Delivery rate</strong> &mdash; the peak TCP goodput measured by the kernel on that socket, in bytes/sec.
  It reflects the sustained throughput seen by the network stack, not application-level speed.<br>
  <strong>Avg throughput</strong> &mdash; total bytes received for retrieval, or sent for dissemination,
  across all sockets divided by the wall-clock duration of the attempt. It is omitted for unidentified legs.
  This is the sustained transfer rate and is generally more representative than the peak delivery rate, which
  captures only the best burst seen on a single socket.<br>
  <strong>RTT</strong> &mdash; smoothed round-trip time reported by the kernel. High RTT indicates distant or congested paths.<br>
  <strong>Retransmits</strong> &mdash; number of TCP segments retransmitted due to loss or timeout. Any non-zero value suggests
  network congestion or packet loss on the path.</p>

  <p class="mb-0"><strong class="text-body">How does this differ from the global transfer rate?</strong><br>
  The <em>global transfer rate</em> shown in the main transfer card (<em>Duration / Size / Rate</em>) is
  computed end-to-end by ECpds: it divides the acknowledged file size by the wall-clock time from first byte
  sent to transfer completion, including connection setup, protocol handshakes, and any gaps between connections.
  Socket statistics report per-connection kernel metrics only for the time each socket was active.
  The global rate will therefore generally be <em>lower</em> than the peak per-socket delivery rate,
  and may cover a longer time window than any individual connection.</p>
</div>
</div>

<div id="${_nstPrefix}-collapse" class="collapse show">
<div class="card-body pt-2 pb-1">

<%-- Multi-attempt navigation (only when more than one group) --%>
<c:if test="${fn:length(transferStatisticsGroups) > 1}">

<%-- Emit group timing data for JS to render the cross-attempt timeline --%>
<script type="application/json" id="${_nstPrefix}-groups">
{"groups":[
<c:forEach var="grp" items="${transferStatisticsGroups}" varStatus="grpStatus">
  <%-- Compute per-group time bounds --%>
  <c:set var="_grpMinT" value="0"/>
  <c:set var="_grpMaxT" value="0"/>
  <c:set var="_grpTotalSentJ" value="0"/>
  <c:set var="_grpHasSentJ" value="false"/>
  <c:forEach var="ts" items="${grp}" varStatus="loop">
    <c:if test="${loop.first}">
      <c:set var="_grpMinT" value="${ts.startTime}"/>
      <c:set var="_grpMaxT" value="${ts.endTime}"/>
    </c:if>
    <c:if test="${ts.startTime lt _grpMinT}"><c:set var="_grpMinT" value="${ts.startTime}"/></c:if>
    <c:if test="${ts.endTime gt _grpMaxT}"><c:set var="_grpMaxT" value="${ts.endTime}"/></c:if>
    <c:if test="${not empty ts.bytesSent}">
      <c:set var="_grpTotalSentJ" value="${_grpTotalSentJ + ts.bytesSent}"/>
      <c:set var="_grpHasSentJ" value="true"/>
    </c:if>
  </c:forEach>
  {"idx":${grpStatus.index},"label":"Attempt ${grp[0].requeueHistory + 1}","start":${_grpMinT},"end":${_grpMaxT},"conns":${fn:length(grp)},"sent":${_grpHasSentJ ? _grpTotalSentJ : -1}}${grpStatus.last ? '' : ','}
</c:forEach>
],"min":${_globalMin},"max":${_globalMax}}
</script>

<%-- Badge navigation row --%>
<div class="d-flex flex-wrap align-items-center gap-2 mb-3 pt-1">
<c:choose>
<c:when test="${fn:length(transferStatisticsGroups) > 12}">
  <label for="${_nstPrefix}-attempt-select" class="small text-muted fw-semibold mb-0">Attempt:</label>
  <select id="${_nstPrefix}-attempt-select" class="form-select form-select-sm nst-attempt-select"
          style="width:100%;max-width:20rem;" aria-label="Select socket statistics attempt">
    <c:forEach var="grp" items="${transferStatisticsGroups}" varStatus="grpStatus">
      <option value="${grpStatus.index}" ${grpStatus.last ? 'selected' : ''}>Attempt ${grp[0].requeueHistory + 1} (${fn:length(grp)} connections)</option>
    </c:forEach>
  </select>
  <div class="d-flex flex-wrap gap-2">
    <button type="button" class="btn btn-sm btn-outline-secondary nst-attempt-prev">Previous</button>
    <button type="button" class="btn btn-sm btn-outline-secondary nst-attempt-next">Next</button>
    <button type="button" class="btn btn-sm btn-outline-primary nst-attempt-latest">Latest</button>
  </div>
  <span class="small text-muted nst-attempt-position" aria-live="polite"></span>
</c:when>
<c:otherwise>
  <span class="small text-muted fw-semibold me-1"><i class="bi bi-layers me-1"></i>Attempts:</span>
  <c:forEach var="grp" items="${transferStatisticsGroups}" varStatus="grpStatus">
    <button class="btn btn-sm nst-attempt-btn ${grpStatus.last ? 'btn-primary' : 'btn-outline-secondary'}"
            data-grp="${grpStatus.index}"
            title="${fn:length(grp)} connection${fn:length(grp) > 1 ? 's' : ''}">
      Attempt ${grp[0].requeueHistory + 1}
      <span class="badge ${grpStatus.last ? 'bg-light text-dark' : 'bg-secondary'} ms-1" style="font-size:0.7em">${fn:length(grp)}</span>
    </button>
  </c:forEach>
</c:otherwise>
</c:choose>
</div>

<c:if test="${fn:length(transferStatisticsGroups) > 12}">
<div class="d-flex flex-wrap align-items-center gap-2 mb-2">
  <span class="small text-muted nst-timeline-range"></span>
  <button type="button" class="btn btn-sm btn-outline-secondary nst-timeline-prev" aria-label="Previous timeline window">Earlier attempts</button>
  <button type="button" class="btn btn-sm btn-outline-secondary nst-timeline-next" aria-label="Next timeline window">Later attempts</button>
</div>
</c:if>
<%-- Cross-attempt timeline bar (rendered by JS) --%>
<div id="${_nstPrefix}-global-timeline" class="mb-1" style="position:relative;min-height:52px;"></div>

<hr class="my-2">
</c:if><%-- end multi-group nav --%>

<%-- Per-attempt panels — one visible at a time (all shown for single group) --%>
<c:forEach var="grp" items="${transferStatisticsGroups}" varStatus="grpStatus">
<c:set var="_grpId" value="${_nstPrefix}-grp-${grpStatus.index}"/>

<%-- Per-group aggregates --%>
<c:set var="_nstTotalSent" value="0"/>
<c:set var="_nstTotalRecv" value="0"/>
<c:set var="_nstMaxRate"   value="0"/>
<c:set var="_nstHasRate"   value="false"/>
<c:set var="_nstMinStart"  value="0"/>
<c:set var="_nstMaxEnd"    value="0"/>
<c:set var="_nstHasSent"   value="false"/>
<c:set var="_nstHasRecv"   value="false"/>
<c:forEach var="ts" items="${grp}" varStatus="loop">
  <c:if test="${not empty ts.bytesSent}">
    <c:set var="_nstTotalSent" value="${_nstTotalSent + ts.bytesSent}"/>
    <c:set var="_nstHasSent" value="true"/>
  </c:if>
  <c:if test="${not empty ts.bytesReceived}">
    <c:set var="_nstTotalRecv" value="${_nstTotalRecv + ts.bytesReceived}"/>
    <c:set var="_nstHasRecv" value="true"/>
  </c:if>
  <c:if test="${not empty ts.deliveryRateBps}">
    <c:set var="_nstHasRate" value="true"/>
    <c:if test="${ts.deliveryRateBps > _nstMaxRate}">
      <c:set var="_nstMaxRate" value="${ts.deliveryRateBps}"/>
    </c:if>
  </c:if>
  <c:if test="${loop.first or ts.startTime < _nstMinStart}">
    <c:set var="_nstMinStart" value="${ts.startTime}"/>
  </c:if>
  <c:if test="${loop.first or ts.endTime > _nstMaxEnd}">
    <c:set var="_nstMaxEnd" value="${ts.endTime}"/>
  </c:if>
</c:forEach>
<c:set var="_nstSpan" value="${_nstMaxEnd - _nstMinStart}"/>
<c:if test="${_nstSpan le 0}"><c:set var="_nstSpan" value="1"/></c:if>

<%-- Panel: hidden for all but the last attempt; single-group always visible --%>
<div id="${_grpId}" class="nst-panel" style="${fn:length(transferStatisticsGroups) == 1 || grpStatus.last ? '' : 'display:none;'}">

<%-- Sending provenance applies to single-group panels too. --%>
<div class="d-flex flex-wrap align-items-center gap-2 mb-2">
  <span class="badge bg-primary rounded-pill fs-6">Attempt ${grp[0].requeueHistory + 1}</span>
  <c:choose>
    <c:when test="${grp[0].weatherProvenanceUnavailable}">
      <span class="text-warning small ms-1">Transfer provenance could not be read; inspect the Master log</span>
    </c:when>
    <c:when test="${not empty grp[0].weatherOutcome}">
      <span class="badge bg-secondary ms-1"><c:out value="${grp[0].weatherOutcome}"/></span>
      <span class="text-muted small ms-1">Transfer attempt outcome; not an outcome for each connection</span>
    </c:when>
    <c:otherwise><span class="text-muted small ms-1">Transfer provenance unavailable (legacy or collection schema not ready)</span></c:otherwise>
  </c:choose>
  <span class="text-muted small">${fn:length(grp)} connection${fn:length(grp) > 1 ? 's' : ''}</span>
  <c:if test="${grp[0].requeueHistory > 0}">
    <span class="text-muted small">&mdash; attempt index ${grp[0].requeueHistory}</span>
  </c:if>
  <span class="text-muted small ms-2">
    <i class="bi bi-clock me-1"></i><span class="nst-abs-time" data-ts="${_nstMinStart}"></span>
    &ndash;
    <span class="nst-abs-time" data-ts="${_nstMaxEnd}"></span>
    (${_nstMaxEnd - _nstMinStart}&nbsp;ms)
  </span>
</div>

<%-- Summary stats row --%>
<div class="d-flex flex-wrap gap-3 mb-2 small text-muted">
  <span><i class="bi bi-arrow-up-circle text-primary me-1"></i>Total sent:
    <c:choose>
      <c:when test="${_nstHasSent}"><strong class="text-body nst-bytes" data-bytes="${_nstTotalSent}">${_nstTotalSent} B</strong></c:when>
      <c:otherwise><strong class="text-body">&#8212;</strong></c:otherwise>
    </c:choose>
  </span>
  <span><i class="bi bi-arrow-down-circle text-success me-1"></i>Total recv:
    <c:choose>
      <c:when test="${_nstHasRecv}"><strong class="text-body nst-bytes" data-bytes="${_nstTotalRecv}">${_nstTotalRecv} B</strong></c:when>
      <c:otherwise><strong class="text-body">&#8212;</strong></c:otherwise>
    </c:choose>
  </span>
  <span><i class="bi bi-speedometer2 text-warning me-1"></i>Peak delivery:
    <c:choose>
      <c:when test="${_nstHasRate}"><strong class="text-body nst-rate" data-bps="${_nstMaxRate}">${_nstMaxRate} bps</strong></c:when>
      <c:otherwise><strong class="text-body">&#8212;</strong></c:otherwise>
    </c:choose>
  </span>
  <c:if test="${(socketSection.retrieval and _nstHasRecv) or (socketSection.id eq 'dissemination' and _nstHasSent)}">
  <c:set var="_nstPayloadBytes" value="${socketSection.retrieval ? _nstTotalRecv : _nstTotalSent}"/>
  <span><i class="bi bi-graph-up text-info me-1"></i>Avg throughput (${socketSection.retrieval ? 'received' : 'sent'}): <strong class="text-body nst-rate" data-bps="${_nstPayloadBytes * 8000 / _nstSpan}">${_nstPayloadBytes * 8000 / _nstSpan} bps</strong></span>
  </c:if>
  <span><i class="bi bi-clock text-secondary me-1"></i>Wall time: <strong class="text-body">${_nstMaxEnd - _nstMinStart} ms</strong></span>
</div>

<%-- Per-connection timeline bars --%>
<div class="nst-timeline mb-2" style="position:relative;overflow-x:auto;">
<c:forEach var="ts" items="${grp}" varStatus="loop">
<c:set var="_nstLeft"  value="${(ts.startTime - _nstMinStart) * 100 / _nstSpan}"/>
<c:set var="_nstWidth" value="${(ts.endTime - ts.startTime) * 100 / _nstSpan}"/>
<c:if test="${_nstWidth lt 1}"><c:set var="_nstWidth" value="1"/></c:if>
<c:set var="_nstRateRel" value="0"/>
<c:if test="${not empty ts.deliveryRateBps and _nstMaxRate gt 0}">
  <c:set var="_nstRateRel" value="${ts.deliveryRateBps * 100 / _nstMaxRate}"/>
</c:if>
<c:choose>
  <c:when test="${_nstRateRel ge 75}"><c:set var="_nstBarColor" value="#198754"/></c:when>
  <c:when test="${_nstRateRel ge 40}"><c:set var="_nstBarColor" value="#0d6efd"/></c:when>
  <c:otherwise><c:set var="_nstBarColor" value="#6c757d"/></c:otherwise>
</c:choose>
<div style="position:relative;height:28px;background:var(--bs-tertiary-bg);border-radius:4px;margin-bottom:4px;overflow:hidden;"
     title="Conn ${loop.index+1}: <c:out value="${ts.remoteAddress}"/> | ${ts.durationMs}ms | RTT: ${ts.rttMs}ms | Sent: ${ts.bytesSent}B | Rate: ${ts.deliveryRateBps}bps">
  <div style="position:absolute;left:${_nstLeft}%;width:${_nstWidth}%;height:100%;background:${_nstBarColor};opacity:0.8;border-radius:3px;"></div>
  <div style="position:absolute;left:${_nstLeft}%;padding:0 6px;line-height:28px;font-size:11px;color:#fff;white-space:nowrap;overflow:hidden;max-width:${_nstWidth}%;">
    <c:out value="${ts.remoteAddress}"/>
  </div>
</div>
</c:forEach>
<div style="display:flex;justify-content:space-between;font-size:10px;color:var(--bs-secondary-color);margin-top:2px;">
  <span>0 ms</span><span>${_nstMaxEnd - _nstMinStart} ms</span>
</div>
</div>

<%-- Per-connection detail table --%>
<div class="table-responsive">
<table class="table table-sm table-hover mb-0" style="font-size:0.8rem;">
<thead class="table-light">
<tr>
  <th>#</th><th>Remote</th><th>Duration</th><th>RTT (ms)</th>
  <th>Sent</th><th>Rcvd</th><th>Delivery Rate</th><th>cwnd</th><th>Segs out/in</th>
</tr>
</thead>
<tbody>
<c:forEach var="ts" items="${grp}" varStatus="loop">
<tr>
  <td class="text-muted">${loop.index+1}</td>
  <td><span class="val-code small"><c:out value="${empty ts.remoteAddress ? '—' : ts.remoteAddress}"/></span></td>
  <td><span class="val-num">${ts.durationMs}</span> ms</td>
  <td><span class="val-num">${empty ts.rttMs ? '&#8212;' : ts.rttMs}</span></td>
  <td><c:choose><c:when test="${not empty ts.bytesSent}"><span class="nst-bytes" data-bytes="${ts.bytesSent}">${ts.bytesSent} B</span></c:when><c:otherwise>&#8212;</c:otherwise></c:choose></td>
  <td><c:choose><c:when test="${not empty ts.bytesReceived}"><span class="nst-bytes" data-bytes="${ts.bytesReceived}">${ts.bytesReceived} B</span></c:when><c:otherwise>&#8212;</c:otherwise></c:choose></td>
  <td><c:choose><c:when test="${not empty ts.deliveryRateBps}"><span class="nst-rate" data-bps="${ts.deliveryRateBps}">${ts.deliveryRateBps} bps</span></c:when><c:otherwise>&#8212;</c:otherwise></c:choose></td>
  <td>${empty ts.cwnd ? '&#8212;' : ts.cwnd}</td>
  <td>${empty ts.segsOut ? '&#8212;' : ts.segsOut} / ${empty ts.segsIn ? '&#8212;' : ts.segsIn}</td>
</tr>
</c:forEach>
</tbody>
</table>
</div>

</div><%-- end nst-panel --%>
</c:forEach><%-- end groups --%>

</div>
</div>
</div>
</c:if>

<c:if test="${not empty transferStatistics}">
<script>
(function() {
    var prefix = '${_nstPrefix}';
    var card = document.getElementById(prefix);
    var ATTEMPT_COLORS = ['#0d6efd','#198754','#dc3545','#fd7e14','#6f42c1','#20c997','#d63384','#0dcaf0'];
    function fmtBytes(b) {
        if (b >= 1073741824) return (b/1073741824).toFixed(2) + ' GiB';
        if (b >= 1048576)    return (b/1048576).toFixed(2) + ' MiB';
        if (b >= 1024)       return (b/1024).toFixed(1) + ' KiB';
        return b + ' B';
    }
    function fmtBps(b) {
        if (b >= 1000000000) return (b/1000000000).toFixed(2) + ' Gbps';
        if (b >= 1000000)    return (b/1000000).toFixed(2) + ' Mbps';
        if (b >= 1000)       return (b/1000).toFixed(1) + ' Kbps';
        return b + ' bps';
    }
    function fmtTime(ms) {
        if (!ms) return '';
        try { return new Date(ms).toLocaleTimeString([], {hour:'2-digit',minute:'2-digit',second:'2-digit'}); }
        catch(e) { return ''; }
    }
    card.querySelectorAll('.nst-bytes').forEach(function(s) {
        var b = parseInt(s.dataset.bytes); if (!isNaN(b)) s.textContent = fmtBytes(b);
    });
    card.querySelectorAll('.nst-rate').forEach(function(s) {
        var b = parseInt(s.dataset.bps); if (!isNaN(b)) s.textContent = fmtBps(b);
    });
    card.querySelectorAll('.nst-abs-time').forEach(function(s) {
        var t = parseInt(s.dataset.ts); if (!isNaN(t) && t > 0) s.textContent = fmtTime(t);
    });

    // Card-level collapse chevron
    var col = document.getElementById(prefix + '-collapse');
    if (col) {
        col.addEventListener('hidden.bs.collapse', function() {
            var ch = document.getElementById(prefix + '-chevron');
            if (ch) { ch.classList.replace('bi-chevron-up','bi-chevron-down'); }
        });
        col.addEventListener('shown.bs.collapse', function() {
            var ch = document.getElementById(prefix + '-chevron');
            if (ch) { ch.classList.replace('bi-chevron-down','bi-chevron-up'); }
        });
    }

    // Multi-attempt navigation
    var data = document.getElementById(prefix + '-groups');
    var timings = data ? JSON.parse(data.textContent) : null;
    var groups = timings && timings.groups;
    if (!groups || groups.length < 2) return;

    var globalMin = timings.min, globalMax = timings.max;
    var globalSpan = Math.max(globalMax - globalMin, 1);
    var attemptSelect = card.querySelector('.nst-attempt-select');
    var compact = !!attemptSelect;
    var selectedIdx = groups[groups.length - 1].idx;
    var pageStart = -1;
    var pageSize = 12;
    var tlContainer = document.getElementById(prefix + '-global-timeline');

    // Panel switcher
    function showAttempt(idx) {
        selectedIdx = idx;
        card.querySelectorAll('.nst-panel').forEach(function(p) { p.style.display = 'none'; });
        var panel = document.getElementById(prefix + '-grp-' + idx);
        if (panel) panel.style.display = '';
        card.querySelectorAll('.nst-attempt-btn').forEach(function(b) {
            var active = parseInt(b.dataset.grp) === idx;
            b.className = b.className.replace(/btn-(primary|outline-secondary)/g, active ? 'btn-primary' : 'btn-outline-secondary');
            // update inner badge contrast
            var badge = b.querySelector('.badge');
            if (badge) {
                badge.className = badge.className.replace(/bg-(light|secondary)/g, active ? 'bg-light' : 'bg-secondary');
                badge.className = badge.className.replace(/text-(dark|white|[a-z]+)/g, active ? 'text-dark' : '');
                if (active && badge.className.indexOf('text-dark') === -1) badge.className += ' text-dark';
            }
        });
        if (compact) {
            attemptSelect.value = String(idx);
            card.querySelector('.nst-attempt-prev').disabled = idx === 0;
            card.querySelector('.nst-attempt-next').disabled = idx === groups.length - 1;
            card.querySelector('.nst-attempt-latest').disabled = idx === groups.length - 1;
            card.querySelector('.nst-attempt-position').textContent = (idx + 1) + ' of ' + groups.length;
            var start = Math.floor(idx / pageSize) * pageSize;
            if (start !== pageStart) {
                pageStart = start;
                renderTimeline();
            }
        }
        // Highlight selected band in timeline
        card.querySelectorAll('.nst-tl-band').forEach(function(band) {
            var active = parseInt(band.dataset.grp) === idx;
            band.style.opacity = active ? '1' : '0.35';
            band.style.outline = active ? '2px solid #fff' : 'none';
        });
    }

    // Badge click handlers
    card.querySelectorAll('.nst-attempt-btn').forEach(function(btn) {
        btn.addEventListener('click', function() { showAttempt(parseInt(this.dataset.grp)); });
    });
    if (compact) {
        attemptSelect.addEventListener('change', function() { showAttempt(Number(this.value)); });
        card.querySelector('.nst-attempt-prev').addEventListener('click', function() { showAttempt(selectedIdx - 1); });
        card.querySelector('.nst-attempt-next').addEventListener('click', function() { showAttempt(selectedIdx + 1); });
        card.querySelector('.nst-attempt-latest').addEventListener('click', function() { showAttempt(groups.length - 1); });
        card.querySelector('.nst-timeline-prev').addEventListener('click', function() { showAttempt(Math.max(0, pageStart - pageSize)); });
        card.querySelector('.nst-timeline-next').addEventListener('click', function() { showAttempt(pageStart + pageSize); });
    }

    // Build cross-attempt timeline
    if (!tlContainer) return;

    function renderTimeline() {
    var visibleGroups = compact ? groups.slice(pageStart, pageStart + pageSize) : groups;
    var timelineMin = globalMin, timelineMax = globalMax;
    if (compact) {
        timelineMin = Math.min.apply(null, visibleGroups.map(function(g) { return g.start; }));
        timelineMax = Math.max.apply(null, visibleGroups.map(function(g) { return g.end; }));
        card.querySelector('.nst-timeline-range').textContent = 'Timeline: attempts '
            + (pageStart + 1) + '\u2013' + (pageStart + visibleGroups.length) + ' of ' + groups.length
            + ' (window scale)';
        card.querySelector('.nst-timeline-prev').disabled = pageStart === 0;
        card.querySelector('.nst-timeline-next').disabled = pageStart + pageSize >= groups.length;
    }
    var timelineSpan = compact ? Math.max(timelineMax - timelineMin, 1) : globalSpan;
    var trackH = 32, labelH = 14, totalH = trackH + labelH + 6;
    var html = '<div style="position:relative;height:' + totalH + 'px;background:var(--bs-tertiary-bg);border-radius:6px;overflow:' + (compact ? 'hidden' : 'visible') + ';">';
    // Background track
    html += '<div style="position:absolute;top:0;left:0;right:0;height:' + trackH + 'px;background:var(--bs-tertiary-bg);border-radius:6px;border:1px solid var(--bs-border-color);"></div>';

    visibleGroups.forEach(function(g) {
        var leftPct  = (g.start - timelineMin) / timelineSpan * 100;
        var widthPct = Math.max((g.end - g.start) / timelineSpan * 100, 0.5);
        if (compact) {
            leftPct = Math.min(99.5, Math.max(0, leftPct));
            widthPct = Math.min(widthPct, 100 - leftPct);
        }
        var color = ATTEMPT_COLORS[(g.idx) % ATTEMPT_COLORS.length];
        var tip = g.label + ' | ' + g.conns + ' conn' + (g.conns !== 1 ? 's' : '') +
                  ' | ' + fmtTime(g.start) + ' \u2013 ' + fmtTime(g.end) +
                  ' (' + Math.round(g.end - g.start) + ' ms)' +
                  (g.sent >= 0 ? ' | Sent: ' + fmtBytes(g.sent) : '');
        html += '<div class="nst-tl-band" data-grp="' + g.idx + '"' +
                ' style="position:absolute;top:4px;left:' + leftPct.toFixed(2) + '%;width:' + widthPct.toFixed(2) + '%;' +
                'height:' + (trackH - 8) + 'px;background:' + color + ';border-radius:4px;cursor:pointer;' +
                'box-sizing:border-box;transition:opacity 0.15s;"' +
                ' title="' + tip.replace(/"/g,'&quot;') + '"' +
                '>' +
                '<span style="position:absolute;left:4px;right:4px;top:50%;transform:translateY(-50%);' +
                'font-size:10px;font-weight:600;color:#fff;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">' +
                g.label + '</span></div>';
        // Dense timelines use only boundary labels to avoid overlapping ticks.
        if (!compact) {
        html += '<span style="position:absolute;top:' + (trackH + 2) + 'px;left:' + leftPct.toFixed(2) + '%;' +
                'font-size:9px;color:var(--bs-secondary-color);white-space:nowrap;transform:translateX(-0%);">' +
                fmtTime(g.start) + '</span>';
        }
    });
    if (compact) {
        html += '<span style="position:absolute;top:' + (trackH + 2) + 'px;left:0;max-width:48%;overflow:hidden;white-space:nowrap;font-size:9px;color:var(--bs-secondary-color);" title="' + new Date(timelineMin).toISOString() + '">' +
                new Date(timelineMin).toLocaleString() + '</span>';
    }
    // End-time label
    html += '<span style="position:absolute;top:' + (trackH + 2) + 'px;right:0;' + (compact ? 'max-width:48%;overflow:hidden;white-space:nowrap;text-align:right;' : '') + 'font-size:9px;color:var(--bs-secondary-color);">' +
            (compact ? new Date(timelineMax).toLocaleString() : fmtTime(globalMax)) + '</span>';
    html += '</div>';
    tlContainer.innerHTML = html;
    }

    if (compact) showAttempt(selectedIdx);
    else renderTimeline();

    tlContainer.addEventListener('click', function(event) {
        var band = event.target.closest('.nst-tl-band');
        if (!band) return;
        var idx = Number(band.dataset.grp);
        showAttempt(idx);
        document.getElementById(prefix + '-grp-' + idx).scrollIntoView({behavior:'smooth',block:'nearest'});
    });
})();
</script>
</c:if>
</div>
</c:forEach>

