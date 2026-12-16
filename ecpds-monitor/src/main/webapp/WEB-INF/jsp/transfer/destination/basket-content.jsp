<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<jsp:include page="header.jsp" />
<c:if test="${not empty destinationOperationSuccess}"><div class="alert alert-success" role="status"><c:out value="${destinationOperationSuccess}"/></div></c:if>
<c:if test="${not empty destinationOperationError}"><div class="alert alert-warning" role="alert"><c:out value="${destinationOperationError}"/></div></c:if>
<div id="destination-basket" data-context="<c:out value="${pageContext.request.contextPath}"/>" data-id="<c:out value="${destination.name}"/>" data-csrf="<c:out value="${csrf}"/>"></div>
<jsp:include page="/WEB-INF/jsp/transfer/file-inspector.jsp" />
<div id="basket-message" role="status" class="mb-2"></div>
<div style="overflow-x:auto">
<table id="basket-table" class="table table-striped table-sm table-hover">
  <thead class="table-light"><tr><th>Err</th><th>Host</th><th title="Scheduled Time (UTC)">Scheduled Time</th><th title="Start Time (UTC)">Start Time</th><th title="Finish Time (UTC)">Finish Time</th><th>Target</th><th>TS</th><th>%</th><th>Mbits/s</th><th>Size</th><th>Status</th><th title="Priority">P</th><th>Actions</th><th>Selection</th></tr></thead>
  <tbody></tbody>
</table>
</div>
<div id="basket-toolbar" class="d-flex flex-wrap align-items-center gap-2 mt-2 mb-1">
  <div class="btn-group btn-group-sm" role="group" aria-label="Batch selection">
  <button type="button" class="btn btn-sm btn-outline-secondary" onclick="selectBasket('all')"><i class="bi bi-check-all me-1" aria-hidden="true"></i>All</button>
  <button type="button" class="btn btn-sm btn-outline-secondary" onclick="selectBasket('none')"><i class="bi bi-dash me-1" aria-hidden="true"></i>None</button>
  <button type="button" class="btn btn-sm btn-outline-secondary" onclick="selectBasket('reverse')" title="Invert batch selection"><i class="bi bi-arrow-left-right me-1" aria-hidden="true"></i>Invert</button>
  </div>
  <c:if test="${permitted.requeue or permitted.stop or permitted.delete}">
  <div class="vr"></div>
  <div class="btn-group btn-group-sm" role="group" aria-label="Transfer operations">
  <c:if test="${permitted.requeue}"><button type="button" class="btn btn-sm btn-outline-primary" onclick="bulkAction('requeue')"><i class="bi bi-arrow-repeat me-1" aria-hidden="true"></i>Requeue</button></c:if>
  <c:if test="${permitted.stop}"><button type="button" class="btn btn-sm btn-outline-danger" onclick="bulkAction('stop')"><i class="bi bi-stop-circle me-1" aria-hidden="true"></i>Stop</button></c:if>
  <c:if test="${permitted.delete}"><button type="button" class="btn btn-sm btn-outline-danger" onclick="bulkAction('delete')"><i class="bi bi-trash me-1" aria-hidden="true"></i>Delete</button></c:if>
  </div>
  </c:if>
  <c:if test="${permitted.increaseTransferPriority or permitted.decreaseTransferPriority or permitted.setTransferPriority}">
  <div class="vr"></div>
  <div class="btn-group btn-group-sm" role="group" aria-label="Transfer priority">
  <c:if test="${permitted.increaseTransferPriority}"><button type="button" class="btn btn-sm btn-outline-secondary" onclick="bulkAction('increaseTransferPriority')" title="Increase priority of selected transfers"><i class="bi bi-arrow-up me-1" aria-hidden="true"></i>Priority</button></c:if>
  <c:if test="${permitted.decreaseTransferPriority}"><button type="button" class="btn btn-sm btn-outline-secondary" onclick="bulkAction('decreaseTransferPriority')" title="Decrease priority of selected transfers" aria-label="Decrease priority of selected transfers"><i class="bi bi-arrow-down" aria-hidden="true"></i></button></c:if>
  </div>
  <c:if test="${permitted.setTransferPriority}">
    <div class="input-group input-group-sm" style="width:auto">
    <input id="basket-priority" type="number" min="0" max="99" class="form-control form-control-sm text-center" style="width:4rem" aria-label="Transfer priority" title="Transfer priority">
    <button type="button" class="btn btn-sm btn-outline-secondary" onclick="bulkAction('setTransferPriority')"><i class="bi bi-check2 me-1" aria-hidden="true"></i>Set</button>
    </div>
  </c:if>
  </c:if>
  <c:if test="${permitted.extendLifetime}">
    <div class="vr"></div>
    <div class="input-group input-group-sm" style="width:auto">
    <input id="basket-days" type="number" min="1" max="365" step="1" value="1" required class="form-control form-control-sm text-center" style="width:4.5rem" aria-label="Days to extend lifetime" title="Days to extend lifetime">
    <span class="input-group-text">days</span>
    <button type="button" class="btn btn-sm btn-outline-secondary" onclick="bulkAction('extendLifetime')"><i class="bi bi-clock-history me-1" aria-hidden="true"></i>Extend</button>
    </div>
  </c:if>
  <div class="vr"></div>
  <button type="button" class="btn btn-sm btn-outline-secondary" onclick="cleanBasket()" title="Clear the selection and go back to the destination"><i class="bi bi-eraser me-1" aria-hidden="true"></i>Clean</button>
  <a class="btn btn-sm btn-outline-secondary" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/destination/<monitor:pathSegment value="${destination.name}"/>" title="Back to destination"><i class="bi bi-arrow-left me-1" aria-hidden="true"></i>Back</a>
  <button class="btn btn-link btn-sm text-muted p-0 ms-1" type="button" data-bs-toggle="collapse" data-bs-target="#basket-action-help" aria-expanded="false" title="How to use these actions"><i class="bi bi-info-circle" aria-hidden="true"></i></button>
</div>
<div class="collapse" id="basket-action-help">
  <div class="alert alert-info small mt-2 mb-0">
    Use the stars to select transfers for batch operations. All, None and Invert apply across every page of this selection.
    Requeue, Stop, Delete, priority and lifetime actions apply only to selected transfers.
    Clean empties the selection of this destination and returns to it. Back returns to the destination without clearing the selection.
  </div>
</div>
<script>
var basket = document.getElementById('destination-basket').dataset;
var basketRoot = basket.context + '/do/transfer/destination';
var basketOperations = basketRoot + '/operations/' + encodeURIComponent(basket.id) + '/';
var basketChanges = {};
var basketBusy = false;
var basketTable = $('#basket-table').DataTable({
    serverSide: true, processing: true, pageLength: 25,
    ajax: {url: basketRoot + '?json=validateList', data: function (d) { d.destinationName = basket.id; }},
    columnDefs: [{targets: [12, 13], orderable: false}],
    order: [[2, 'desc']],
    drawCallback: function (settings) {
        var result = settings.json;
        if (result && result.error) document.getElementById('basket-message').textContent = result.error;
        $('#basket-table span.batch-select').each(function () {
            var id = String($(this).data('transferId')), selected = basketChanges[id] !== false;
            $(this).find('i').toggleClass('bi-star', !selected).toggleClass('bi-star-fill text-warning', selected);
        });
    }
});
function select(element, id) {
    if (basketBusy) return;
    basketChanges[id] = basketChanges[id] === false;
    $(element).find('i').toggleClass('bi-star', !basketChanges[id]).toggleClass('bi-star-fill text-warning', basketChanges[id]);
}
async function selectBasket(mode) {
    if (basketBusy) return;
    basketBusy = true;
    try {
        var response = await fetch(basketRoot + '?json=basketIdList&destinationName=' + encodeURIComponent(basket.id), {credentials: 'same-origin'});
        if (!response.ok) throw new Error('Unable to load selection');
        var ids = (await response.json()).ids;
        ids.forEach(function (value) {
            var id = String(value);
            basketChanges[id] = mode === 'all' || (mode === 'reverse' && basketChanges[id] === false);
        });
        basketTable.draw(false);
    } catch (e) { document.getElementById('basket-message').textContent = e.message; }
    finally { basketBusy = false; }
}
async function cleanBasket() {
    if (basketBusy) return;
    basketBusy = true;
    try {
        var response = await fetch(basketRoot + '?json=syncSelection', {
            method: 'POST', credentials: 'same-origin',
            headers: {'Content-Type': 'application/json', 'X-CSRF-Token': basket.csrf},
            body: JSON.stringify({destinationName: basket.id, type: 'replace', ids: ''})
        });
        if (!response.ok) throw new Error('Unable to clear the selection.');
        basketChanges = {};
        window.location.href = basket.context + '/do/transfer/destination/' + encodeURIComponent(basket.id);
    } catch (e) {
        document.getElementById('basket-message').textContent = e.message;
        basketBusy = false;
    }
}
async function removeFromBasket(id) {
    if (basketBusy) return;
    basketBusy = true;
    try {
        var response = await fetch(basketRoot + '?json=syncSelection', {
            method: 'POST', credentials: 'same-origin',
            headers: {'Content-Type': 'application/json', 'X-CSRF-Token': basket.csrf},
            body: JSON.stringify({destinationName: basket.id, type: 'delta', del: id})
        });
        if (!response.ok) throw new Error('Unable to remove the transfer from the selection.');
        delete basketChanges[id];
        basketTable.ajax.reload(null, false);
    } catch (e) { document.getElementById('basket-message').textContent = e.message; }
    finally { basketBusy = false; }
}
async function syncBasketChanges() {
    var on = [], off = [];
    Object.keys(basketChanges).forEach(function (id) { (basketChanges[id] ? on : off).push(id); });
    var response = await fetch(basketRoot + '?json=syncSelection', {
        method: 'POST', credentials: 'same-origin',
        headers: {'Content-Type': 'application/json', 'X-CSRF-Token': basket.csrf},
        body: JSON.stringify({destinationName: basket.id, type: 'basketAction', on: on.join(','), off: off.join(',')})
    });
    if (!response.ok) throw new Error('Unable to update the transfer selection.');
    basketChanges = {};
}
async function bulkAction(action) {
    if (basketBusy) return;
    basketBusy = true;
    var message = document.getElementById('basket-message');
    var requested = false;
    try {
        if ((action === 'delete' || action === 'stop') && !await ecpdsConfirm('Perform ' + action + ' on the selected transfers?')) return;
        var days = document.getElementById('basket-days'), priority = document.getElementById('basket-priority');
        if (action === 'extendLifetime' && !days.reportValidity()) return;
        if (action === 'setTransferPriority' && (!priority.value || !priority.reportValidity())) return;
        await syncBasketChanges();
        var url = action === 'delete' ? basketRoot + '/deletions/' + encodeURIComponent(basket.id) + '/delete'
            : basketOperations + encodeURIComponent(action) + '?bulk=true';
        var body = new URLSearchParams({csrf: basket.csrf});
        if (action === 'extendLifetime') body.set('extendDays', days.value);
        if (action === 'setTransferPriority') body.set('newPriority', priority.value);
        requested = true;
        var response = await fetch(url, {method: 'POST', credentials: 'same-origin', body: body});
        if (!response.ok) {
            if ([400, 401, 403, 404, 409].includes(response.status)) {
                requested = false;
                throw new Error('Unable to perform the action; check the selection and your access.');
            }
            throw new Error('Action could not be confirmed.');
        }
        var result = await response.json();
        message.textContent = result.processed + ' transfer(s) processed; ' + result.failed + ' failed.';
        if (result.errors && result.errors.length) {
            var list = document.createElement('ul');
            result.errors.forEach(function (error) {
                var item = document.createElement('li');
                item.textContent = error;
                list.appendChild(item);
            });
            message.appendChild(list);
            if (result.failed > result.errors.length)
                message.appendChild(document.createTextNode('Showing the first ' + result.errors.length + ' errors.'));
        }
        basketTable.ajax.reload(null, false);
    } catch (e) {
        message.textContent = requested
            ? 'Action outcome is unknown. Refresh transfer statuses before retrying.'
            : e.message;
    }
    finally { basketBusy = false; }
}
async function transferChange(action, id) {
    if (basketBusy) return;
    if (action === 'download') { ecpdsDownload(basketOperations + 'download/' + encodeURIComponent(id)); return; }
    basketBusy = true;
    try {
        if (action === 'stop' && !await ecpdsConfirm('Stop this transfer?')) return;
        await syncBasketChanges();
        var form = document.createElement('form');
        form.method = 'post'; form.action = basketOperations + encodeURIComponent(action) + '/' + encodeURIComponent(id);
        [['csrf', basket.csrf], ['from', 'selection']].forEach(function (entry) {
            var input = document.createElement('input'); input.type = 'hidden'; input.name = entry[0]; input.value = entry[1]; form.appendChild(input);
        });
        document.body.appendChild(form); form.submit();
    } catch (e) { document.getElementById('basket-message').textContent = e.message; }
    finally { basketBusy = false; }
}
</script>
