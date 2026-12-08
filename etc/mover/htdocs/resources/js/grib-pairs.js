// SPDX-License-Identifier: Apache-2.0
(function() {
  'use strict';
  var panel = document.getElementById('gribPairActions');
  var indexLink = document.getElementById('gribPairIndex');
  var sourceLink = document.getElementById('gribPairSource');
  var inspectButton = document.getElementById('gribPairInspect');
  var cancelButton = document.getElementById('gribInspectorCancel');
  var status = document.getElementById('gribInspectorStatus');
  var results = document.getElementById('gribInspectorResults');
  if (!panel || !indexLink || !sourceLink || !inspectButton) return;
  var sequence = 0, controller = null, pair = null, indexView = false, indexNavigation = null;

  function clearIndexNavigation() {
    if (indexNavigation) indexNavigation.remove();
    indexNavigation = null;
  }

  function cancel() {
    sequence++;
    if (controller) controller.abort();
    controller = null;
  }
  function reset() {
    cancel();
    clearIndexNavigation();
    indexView = false;
    pair = null;
    panel.hidden = true;
    indexLink.removeAttribute('href');
    sourceLink.removeAttribute('href');
  }
  function safePair(value, discovery) {
    if (!value || typeof value.index !== 'string' || typeof value.source !== 'string') return null;
    var index = new URL(value.index, discovery);
    var source = new URL(value.source, discovery);
    var prefix = discovery.pathname.slice(0, -'latest'.length);
    if (index.origin !== location.origin || source.origin !== location.origin ||
        index.username || index.password || source.username || source.password ||
        index.search || index.hash || source.search || source.hash ||
        !index.pathname.startsWith(prefix) ||
        !/^[0-9a-f]{32}\/source\.index$/.test(index.pathname.slice(prefix.length)) ||
        source.href !== index.href.slice(0, -6) + '.grib2') return null;
    return { index: index.href, source: source.href };
  }
  function discover(url) {
    reset();
    var target = new URL(url, location.href);
    var match = target.pathname.match(/^(.*\/home\/[^/]+\/)(.+)$/) ||
      target.pathname.match(/^(.*\/ecpds\/)data\/file\/(.+)$/);
    if (target.origin !== location.origin || !/^https?:$/.test(target.protocol) ||
        target.username || target.password || !match || !window.fetch || !window.TextEncoder) return;
    var path;
    try { path = decodeURIComponent(match[2]); } catch (error) { return; }
    var filename = path.split('/').pop();
    indexLink.download = filename.replace(/\.(grib|grib1|grib2|grb|grb1|grb2)$/i, '.index');
    sourceLink.download = filename;
    var bytes = new TextEncoder().encode(path), binary = '';
    for (var i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]);
    var encoded = btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
    var discovery = new URL(match[1] + 'grib-pairs/' + encoded + '/latest', target);
    controller = new AbortController();
    var active = sequence;
    var timeout = setTimeout(function() { if (active === sequence) cancel(); }, 10000);
    fetch(discovery.href, { credentials: 'same-origin', cache: 'no-store', redirect: 'error',
      signal: controller.signal }).then(function(response) {
      if (!response.ok || !response.headers.get('Content-Type') ||
          !response.headers.get('Content-Type').toLowerCase().includes('application/json')) return null;
      return boundedText(response, 8192);
    }).then(function(text) {
      if (active !== sequence || text === null || text === undefined) return;
      var found = safePair(JSON.parse(text), discovery);
      if (!found) return;
      pair = found;
      indexLink.href = found.index;
      sourceLink.href = found.source;
      panel.hidden = false;
    }).catch(function() {
      // Ordinary downloads do not depend on a generated pair.
    }).finally(function() { clearTimeout(timeout); });
  }
  async function boundedText(response, maximum) {
    if (!response.body || !response.body.getReader) throw new Error('Streaming response unavailable');
    var reader = response.body.getReader(), decoder = new TextDecoder('utf-8', { fatal: true });
    var text = '', size = 0;
    try {
      for (;;) {
        var next = await reader.read();
        if (next.done) return text + decoder.decode();
        size += next.value.byteLength;
        if (size > maximum) throw new Error('Response exceeds limit');
        text += decoder.decode(next.value, { stream: true });
      }
    } finally { await reader.cancel(); }
  }
  function validateRecord(record) {
    if (!record || typeof record !== 'object' || Array.isArray(record) ||
        !Number.isSafeInteger(record._offset) || !Number.isSafeInteger(record._length) ||
        record._offset < 0 || record._length <= 0 ||
        !Number.isSafeInteger(record._offset + record._length)) throw new Error('Invalid index range');
    Object.keys(record).forEach(function(key) {
      if (key === '_offset' || key === '_length') return;
      if (typeof record[key] !== 'string' || key.length > 128 || record[key].length > 4096)
        throw new Error('Invalid index metadata');
    });
  }
  function appendRecord(record, count) {
    var item = document.createElement('li'), title = document.createElement('h3');
    item.className = 'card p-3 mb-3';
    title.className = 'h6 fw-semibold';
    title.tabIndex = -1;
    title.textContent = 'Message ' + count;
    item.appendChild(title);
    var range = document.createElement('p');
    range.className = 'badge bg-body-tertiary text-body border fw-normal text-wrap text-start align-self-start mb-3';
    range.textContent = record._length.toLocaleString('en-US') + ' bytes; ' +
      record._offset.toLocaleString('en-US') + ' – ' +
      (record._offset + record._length - 1).toLocaleString('en-US') + ' (inclusive)';
    item.appendChild(range);
    var table = document.createElement('table'), body = document.createElement('tbody');
    table.className = 'table table-sm align-middle mb-0';
    Object.keys(record).forEach(function(key) {
      if (key === '_offset' || key === '_length') return;
      var row = document.createElement('tr'), label = document.createElement('th');
      var value = document.createElement('td');
      label.setAttribute('scope', 'row');
      label.className = value.className = 'text-break';
      label.textContent = key;
      value.textContent = record[key];
      row.appendChild(label);
      row.appendChild(value);
      body.appendChild(row);
    });
    table.appendChild(body);
    item.appendChild(table);
    results.appendChild(item);
  }
  inspectButton.addEventListener('click', async function() {
    if (!pair) return;
    var selected = pair.index;
    if (window.ecpdsGribInspector) window.ecpdsGribInspector.cancel();
    cancel();
    clearIndexNavigation();
    indexView = true;
    var active = sequence;
    controller = new AbortController();
    var timeout = setTimeout(function() { if (active === sequence) controller.abort(); }, 20000);
    results.replaceChildren();
    ['gribInspectorSummary', 'gribInspectorNavigation'].forEach(function(id) {
      var element = document.getElementById(id);
      if (element) element.hidden = true;
    });
    if (cancelButton) cancelButton.hidden = false;
    status.textContent = 'Reading immutable index metadata…';
    indexNavigation = document.createElement('div');
    indexNavigation.className = 'border rounded-3 p-3 mb-3';
    var label = document.createElement('label');
    label.className = 'small fw-semibold me-2';
    label.htmlFor = 'gribPairMessage';
    label.textContent = 'Message number';
    var selection = document.createElement('select');
    selection.id = 'gribPairMessage';
    selection.className = 'form-select form-select-sm d-inline-block w-auto me-2';
    var back = document.createElement('button'), forward = document.createElement('button');
    back.type = forward.type = 'button';
    back.className = forward.className = 'btn btn-sm btn-outline-secondary me-2';
    back.textContent = 'Previous';
    forward.textContent = 'Next';
    indexNavigation.appendChild(label);
    indexNavigation.appendChild(selection);
    indexNavigation.appendChild(back);
    indexNavigation.appendChild(forward);
    results.parentNode.insertBefore(indexNavigation, results);
    var records = [], position = 0;
    function showIndex(index, focus) {
      if (index < 0 || index >= records.length) return;
      position = index;
      selection.value = String(index);
      results.replaceChildren();
      appendRecord(records[index], index + 1);
      back.disabled = index === 0;
      forward.disabled = index + 1 >= records.length;
      if (focus) results.querySelector('h3').focus();
    }
    selection.addEventListener('change', function() { showIndex(Number(selection.value), false); });
    back.addEventListener('click', function() { showIndex(position - 1, false); });
    forward.addEventListener('click', function() { showIndex(position + 1, false); });
    back.disabled = forward.disabled = true;
    var reader = null, count = 0, partial = false;
    try {
      var response = await fetch(selected, { credentials: 'same-origin', cache: 'no-store',
        redirect: 'error', signal: controller.signal });
      if (!response.ok || !response.body) throw new Error('Index unavailable');
      reader = response.body.getReader();
      var decoder = new TextDecoder('utf-8', { fatal: true }), pending = '';
      function line(value) {
        if (!value.trim()) return;
        if (count === 100) { partial = true; return; }
        var record = JSON.parse(value);
        validateRecord(record);
        records.push(record);
        var option = document.createElement('option');
        option.value = String(count);
        option.textContent = 'Message ' + (++count);
        selection.appendChild(option);
        if (count === 1) showIndex(0, false);
        else forward.disabled = position + 1 >= records.length;
      }
      while (!partial) {
        var next = await reader.read();
        if (active !== sequence) return;
        pending += next.done ? decoder.decode() : decoder.decode(next.value, { stream: true });
        var newline;
        while ((newline = pending.indexOf('\n')) !== -1 && !partial) {
          var record = pending.slice(0, newline);
          if (record.length > 65536) throw new Error('Index record exceeds limit');
          pending = pending.slice(newline + 1);
          line(record);
        }
        if (pending.length > 65536 && !partial) throw new Error('Index record exceeds limit');
        if (next.done) { if (!partial) line(pending); break; }
      }
      if (active === sequence) status.textContent = (partial ? 'PARTIAL: Showing the first 100 messages.' :
        'COMPLETE: ' + count + ' messages.') + ' Metadata describes the immutable GRIB copy, not the current ordinary file.';
    } catch (error) {
      if (active === sequence) status.textContent = 'Index metadata could not be read completely. Downloads remain available.';
    } finally {
      clearTimeout(timeout);
      if (reader) await reader.cancel().catch(function() {});
      if (active === sequence && cancelButton) cancelButton.hidden = true;
    }
  });
  if (cancelButton) cancelButton.addEventListener('click', function() {
    if (!indexView) return;
    cancel();
    cancelButton.hidden = true;
    status.textContent = 'Inspection cancelled. Download remains available.';
  });
  window.ecpdsGribPairs = { start: discover, cancel: cancel, reset: reset,
    clearIndexNavigation: clearIndexNavigation,
    isIndexView: function() { return indexView; } };
}());
