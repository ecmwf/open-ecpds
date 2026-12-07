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
  var sequence = 0, controller = null, pair = null, indexView = false;

  function cancel() {
    sequence++;
    if (controller) controller.abort();
    controller = null;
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
    cancel();
    indexView = false;
    pair = null;
    panel.hidden = true;
    indexLink.removeAttribute('href');
    sourceLink.removeAttribute('href');
    var target = new URL(url, location.href);
    var match = target.pathname.match(/^(.*\/home\/[^/]+\/)(.+)$/) ||
      target.pathname.match(/^(.*\/ecpds\/)data\/file\/(.+)$/);
    if (target.origin !== location.origin || !match || !window.fetch || !window.TextEncoder) return;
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
      // Ordinary downloads and framing inspection do not depend on a generated pair.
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
  function appendRecord(record, count) {
    if (!record || typeof record !== 'object' || Array.isArray(record) ||
        !Number.isSafeInteger(record._offset) || !Number.isSafeInteger(record._length) ||
        record._offset < 0 || record._length <= 0 ||
        !Number.isSafeInteger(record._offset + record._length)) throw new Error('Invalid index range');
    var item = document.createElement('li'), title = document.createElement('h3');
    item.className = 'mb-3';
    title.className = 'h6';
    title.textContent = 'Message ' + count;
    item.appendChild(title);
    var range = document.createElement('p');
    range.className = 'small text-muted';
    range.textContent = record._length.toLocaleString('en-US') + ' bytes; ' +
      record._offset.toLocaleString('en-US') + ' – ' +
      (record._offset + record._length - 1).toLocaleString('en-US') + ' (inclusive)';
    item.appendChild(range);
    var table = document.createElement('table'), body = document.createElement('tbody');
    table.className = 'table table-sm table-bordered';
    Object.keys(record).forEach(function(key) {
      if (key === '_offset' || key === '_length') return;
      if (typeof record[key] !== 'string' || key.length > 128 || record[key].length > 4096)
        throw new Error('Invalid index metadata');
      var row = document.createElement('tr'), label = document.createElement('th');
      var value = document.createElement('td');
      label.setAttribute('scope', 'row');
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
    indexView = true;
    var active = sequence;
    controller = new AbortController();
    var timeout = setTimeout(function() { if (active === sequence) controller.abort(); }, 20000);
    results.replaceChildren();
    if (cancelButton) cancelButton.hidden = false;
    status.textContent = 'Reading immutable index metadata…';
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
        appendRecord(JSON.parse(value), ++count);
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
  window.ecpdsGribPairs = { start: discover, cancel: cancel,
    isIndexView: function() { return indexView; } };
}());
