<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<div id="dt-progress-config" hidden data-status="<c:out value='${datatransfer.statusCode}'/>"
     data-url="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/data/progress/<c:out value='${datatransfer.id}'/>"></div>
<style>@keyframes dtLivePulse { 0%,100% { opacity:1; } 50% { opacity:0.4; } }</style>
<script>
(function() {
    var config = document.getElementById('dt-progress-config');
    var active = ['EXEC', 'FETC', 'INIT'];
    if (!config || active.indexOf(config.dataset.status) < 0) return;
    var dot = document.getElementById('dt-live-dot');
    if (!dot) return;
    var badge = dot.querySelector('.badge');
    var failures = 0;
    var pending = false;
    dot.style.display = '';
    var timer = setInterval(poll, 3000);

    function text(id, value) {
        var element = document.getElementById(id);
        if (element) element.textContent = value;
    }

    function indicator(label, className) {
        if (!badge) return;
        badge.className = 'badge ' + className;
        badge.textContent = label;
    }

    function poll() {
        if (pending) return;
        pending = true;
        fetch(config.dataset.url, {credentials: 'same-origin', headers: {'Accept': 'application/json'}})
            .then(function(response) {
                if (!response.ok) throw new Error('Progress unavailable');
                return response.json();
            })
            .then(function(data) {
                failures = 0;
                indicator('Live', 'bg-primary');
                var pct = Number(data.progress);
                if (!Number.isFinite(pct)) pct = 0;
                pct = Math.min(100, Math.max(0, pct));
                text('dt-progress-pct', pct + '%');
                var wrap = document.getElementById('dt-progress-bar-wrap');
                if (wrap) {
                    wrap.setAttribute('aria-valuenow', pct);
                    var bar = wrap.querySelector('.progress-bar');
                    if (bar) {
                        bar.style.width = pct + '%';
                        bar.classList.remove('bg-success', 'bg-secondary');
                        if (pct >= 100) bar.classList.add('bg-success');
                        else if (pct <= 0) bar.classList.add('bg-secondary');
                    }
                }
                text('dt-duration-val', data.formattedDuration || '—');
                var rate = document.getElementById('dt-rate-val');
                if (rate) {
                    rate.textContent = data.transferRate > 0 ? (data.formattedTransferRateText || data.formattedTransferRateInMBitsPerSeconds) + ' Mbits/s' : '—';
                    rate.title = data.transferRate > 0 ? 'Rate: ' + data.formattedTransferRate : '';
                }
                var delivered = document.getElementById('dt-delivered-name');
                if (delivered) {
                    delivered.className = data.deliveredName ? 'val-code text-break'
                        : 'badge rounded-pill border fw-normal bg-body-tertiary text-muted fst-italic';
                    delivered.textContent = data.deliveredName || 'None';
                }
                var sent = document.getElementById('dt-sent-val');
                if (sent) {
                    sent.textContent = data.sent + ' bytes';
                    sent.title = 'Sent: ' + data.formattedSent;
                }
                var status = document.getElementById('dt-status-val');
                if (status && data.detailedStatus) {
                    var code = data.statusCode;
                    var cls = code === 'DONE' ? 'bg-success'
                        : active.indexOf(code) >= 0 ? 'bg-primary'
                        : ['RETR', 'WAIT', 'SCHE', 'HOLD'].indexOf(code) >= 0 ? 'bg-warning text-dark'
                        : code === 'FAIL' ? 'bg-danger' : 'bg-secondary';
                    var label = document.createElement('span');
                    label.className = 'badge ' + cls;
                    var separator = data.detailedStatus.indexOf('-');
                    var base = separator < 0 ? data.detailedStatus : data.detailedStatus.substring(0, separator);
                    var user = separator < 0 ? '' : data.detailedStatus.substring(separator + 1);
                    label.title = user ? base + ' · by ' + user : data.detailedStatus;
                    label.textContent = base;
                    if (user) {
                        label.style.display = 'inline-flex';
                        label.style.alignItems = 'center';
                        label.style.gap = '3px';
                        var icon = document.createElement('i');
                        icon.className = 'bi bi-person-fill';
                        icon.style.fontSize = '0.75em';
                        label.appendChild(icon);
                    }
                    status.replaceChildren(label);
                }
                if (active.indexOf(data.statusCode) < 0) {
                    clearInterval(timer);
                    dot.style.display = 'none';
                }
            })
            .catch(function() {
                failures++;
                if (failures >= 5) {
                    clearInterval(timer);
                    indicator('Live updates unavailable', 'bg-secondary');
                    if (badge) badge.style.animation = 'none';
                } else {
                    indicator('Retrying…', 'bg-warning text-dark');
                }
            }).finally(function() { pending = false; });
    }
})();
</script>
