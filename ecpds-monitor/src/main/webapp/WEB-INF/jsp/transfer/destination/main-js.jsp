<script>
var selectedTransfers = {};
var destinationBase = document.getElementById('destination-base').dataset;
var destinationRoot = destinationBase.context + '/do/transfer/destination';
var destinationOperations = destinationRoot + '/operations/' + encodeURIComponent(destinationBase.id) + '/';
var selectionQueue = Promise.resolve();
var selectionPending = 0;
var selectionFailed = false;

document.addEventListener('DOMContentLoaded', function () {
    var panel = document.getElementById('destinationGribIndex');
    var status = document.getElementById('destinationGribIndexStatus');
    var preview = document.getElementById('destinationGribIndexPreview');
    var route, abort, trigger;
    document.addEventListener('click', function (event) {
        var button = event.target.closest('.ecpds-grib-index');
        if (!button) return;
        if (abort) abort.abort();
        route = (button.dataset.context || '') + '/do/transfer/destination/operations/' +
            encodeURIComponent(button.dataset.destination) + '/index/' +
            encodeURIComponent(button.dataset.transfer) + '/' + encodeURIComponent(button.dataset.generation) + '/';
        trigger = button;
        document.getElementById('destinationGribIndexName').textContent = button.dataset.name + '.index';
        status.textContent = '';
        preview.textContent = '';
        bootstrap.Modal.getOrCreateInstance(panel).show(button);
    });
    document.getElementById('destinationGribIndexView').addEventListener('click', async function () {
        if (!route) return;
        if (abort) abort.abort();
        var current = new AbortController();
        abort = current;
        status.textContent = 'Loading index…';
        preview.textContent = '';
        try {
            var response = await fetch(route + 'preview', {credentials: 'same-origin', cache: 'no-store',
                redirect: 'error', signal: current.signal});
            if (!response.ok) throw new Error('Index unavailable');
            var text = await response.text();
            if (abort !== current) return;
            preview.textContent = text;
            status.textContent = response.headers.get('X-Index-Truncated') === 'true'
                ? 'Preview limited to the first 64 KiB.' : 'Complete index preview.';
        } catch (error) {
            if (error.name !== 'AbortError') status.textContent = 'Unable to load the index. The storage Mover may be unavailable.';
        }
    });
    document.getElementById('destinationGribIndexDownload').addEventListener('click', function () {
        if (route) ecpdsDownload(route + 'download');
    });
    panel.addEventListener('hide.bs.modal', function () { if (abort) abort.abort(); abort = null; });
    panel.addEventListener('hidden.bs.modal', function () { if (trigger && trigger.isConnected) trigger.focus(); });
});

function queueSelection(work) {
    selectionPending++;
    selectionQueue = selectionQueue.then(work).catch(function () {
        selectionFailed = true;
        ecpdsAlert('Selection Error', 'Unable to update the transfer selection. Please try again.');
    }).finally(function () {
        selectionPending--;
        if (!selectionPending) refreshSelection();
    });
}

function afterSelection(action) {
    if (!selectionPending) {
        if (selectionFailed) ecpdsAlert('Selection Error', 'The transfer selection could not be updated. Please try again before continuing.');
        else action();
        return;
    }
    selectionQueue.then(function () {
        if (selectionPending) afterSelection(action);
        else if (!selectionFailed) action();
    });
}

function syncSelection(payload) {
    payload.destinationName = destinationBase.id;
    return fetch(destinationRoot + '?json=syncSelection', {
        method: 'POST',
        credentials: 'same-origin',
        headers: {'Content-Type': 'application/json', 'X-CSRF-Token': destinationBase.csrf},
        body: JSON.stringify(payload)
    }).then(function (response) {
        if (!response.ok) throw new Error('Unable to update transfer selection');
    });
}

function refreshSelection() {
    if (window._destTransferTable) window._destTransferTable.ajax.reload(null, false);
}

function reconcileSelection(ids, selectedIds) {
    if (selectionPending) return;
    var selected = new Set((selectedIds || []).map(String));
    ids.forEach(function (id) {
        selectedTransfers[String(id)] = selected.has(String(id));
    });
}

function select(element, id) {
    var wasSelected = !!selectedTransfers[id];
    selectedTransfers[id] = !wasSelected;
    $(element).find('i').toggleClass('bi-star', wasSelected).toggleClass('bi-star-fill text-warning', !wasSelected);
    if (!selectionPending) selectionFailed = false;
    queueSelection(function () {
        return syncSelection({type: 'delta', add: wasSelected ? '' : id, del: wasSelected ? id : ''});
    });
}

function _updateHdrStar() {
    var rows = $('#destTransferTable tbody span.star-select');
    var all = rows.length > 0;
    rows.each(function () { if (!selectedTransfers[String($(this).data('transferId'))]) all = false; });
    $('#hdr-star-icon').toggleClass('bi-star-fill text-warning', all).toggleClass('bi-star', !all);
}

function togglePageSelection() {
    var ids = [];
    var all = true;
    $('#destTransferTable tbody span.star-select').each(function () {
        var id = String($(this).data('transferId'));
        ids.push(id);
        if (!selectedTransfers[id]) all = false;
    });
    if (!selectionPending) selectionFailed = false;
    queueSelection(function () {
        return syncSelection({type: 'delta', add: all ? '' : ids.join(','), del: all ? ids.join(',') : ''});
    });
}

function checkAll(all, reverse) {
    if (!selectionPending) selectionFailed = false;
    queueSelection(async function () {
        var q = new URLSearchParams({
            json: 'idList',
            destinationName: destinationBase.id,
            disseminationStream: document.getElementById('dt-dissStream').value,
            dataStream: document.getElementById('dt-dataStream').value,
            dataTime: document.getElementById('dt-dataTime').value,
            status: document.getElementById('dt-status').value,
            date: document.getElementById('dt-date').value,
            fileNameSearch: document.getElementById('dt-search').value
        });
        var responses = await Promise.all([
            fetch(destinationRoot + '?' + q, {credentials: 'same-origin'}),
            fetch(destinationRoot + '?json=basketIdList&destinationName=' + encodeURIComponent(destinationBase.id),
                {credentials: 'same-origin'})
        ]);
        if (responses.some(function (r) { return !r.ok; })) throw new Error('Unable to load transfer selection');
        var filtered = (await responses[0].json()).ids;
        var selected = new Set((await responses[1].json()).ids.map(String));
        var add = [], del = [];
        filtered.forEach(function (value) {
            var id = String(value), next = all || (reverse && !selected.has(id));
            (next ? add : del).push(id);
        });
        await syncSelection({type: 'delta', add: add.join(','), del: del.join(',')});
    });
}

function submitOperation(operation, id) {
    var form = document.createElement('form');
    form.method = 'post';
    form.action = destinationOperations + encodeURIComponent(operation) + (id ? '/' + encodeURIComponent(id) : '');
    var csrf = document.createElement('input');
    csrf.type = 'hidden';
    csrf.name = 'csrf';
    csrf.value = destinationBase.csrf;
    form.appendChild(csrf);
    document.body.appendChild(form);
    form.submit();
}

function transferChange(operation, id) {
    afterSelection(async function () {
        if (operation === 'validate') {
            window.location.href = destinationOperations + 'validate';
        } else if (operation === 'download') {
            ecpdsDownload(destinationOperations + 'download/' + encodeURIComponent(id));
        } else if (operation !== 'stop' || await ecpdsConfirm('Stop this transfer?')) {
            submitOperation(operation, id);
        }
    });
}

async function destinationAction(operation) {
    var stopped = ['Stopped', 'Initialized', 'NoHosts', 'Interrupted', 'Failed']
        .includes((destinationBase.status || '').split('-')[0]);
    var destination = 'destination ' + destinationBase.id;
    var messages = {
        gracefulRestart: stopped ? 'Start ' + destination + '?' : 'Restart ' + destination + '? Ongoing transfers and acquisition listings will be allowed to finish.',
        immediateRestart: 'Restart ' + destination + ' immediately? Ongoing transfers and acquisition listings will be interrupted.',
        gracefulPutOnHold: 'Hold ' + destination + '? Ongoing transfers and acquisition listings will be allowed to finish.',
        immediatePutOnHold: 'Hold ' + destination + ' immediately? Ongoing transfers and acquisition listings will be interrupted.',
        cleanDestination: 'Remove all data transfers from ' + destination + (stopped ? '?' : ' and stop it?'),
        cleanExpiredDestination: 'Remove deleted, expired, stopped and failed transfers from ' + destination + (stopped ? '?' : ' and stop it?')
    };
    if (messages[operation] && await ecpdsConfirm(messages[operation]))
        afterSelection(function () { submitOperation(operation); });
}

async function hostAction(button) {
    var action = button.dataset.action;
    if ((action !== 'deactivateHost' && action !== 'duplicateHost') || await ecpdsConfirm('Perform ' + action + ' on this host?'))
        afterSelection(function () {
            ecpdsSaveAssociationScroll();
            submitOperation(action, button.dataset.host);
        });
}

function submitDestinationForm(form) {
    afterSelection(function () { form.submit(); });
}
function setFilter(name, value) {
    ecpdsSaveAssociationScroll();
    document.forms.destinationDetailActionForm.elements[name].value = value;
    submitDestinationForm(document.forms.destinationDetailActionForm);
}
function setStatus(value) { setFilter('status', value); }
function setDataStream(value) { setFilter('dataStream', value); }
function setDataTime(value) { setFilter('dataTime', value); }
function setDisseminationStream(value) { setFilter('disseminationStream', value); }
function setDate(value) { setFilter('date', value); }
function submitenter(field, event) {
    if (event.key === 'Enter' || event.keyCode === 13) { event.preventDefault(); submitDestinationForm(field.form); return false; }
    return true;
}
document.addEventListener('click', function (event) {
    if (!selectionPending || event.defaultPrevented || event.button !== 0 || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) return;
    var link = event.target.closest('a[href]');
    if (!link || link.target || link.hasAttribute('download')) return;
    var url = new URL(link.href, window.location.href);
    if (url.protocol !== 'http:' && url.protocol !== 'https:') return;
    if (url.origin === window.location.origin && url.pathname === window.location.pathname && url.search === window.location.search && url.hash) return;
    event.preventDefault();
    afterSelection(function () { window.location.href = url.href; });
});
</script>
