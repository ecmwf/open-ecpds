// SPDX-License-Identifier: Apache-2.0
(function() {
  'use strict';
  var status = document.getElementById('gribInspectorStatus');
  var results = document.getElementById('gribInspectorResults');
  var cancel = document.getElementById('gribInspectorCancel');
  var summary = document.getElementById('gribInspectorSummary');
  var navigation = document.getElementById('gribInspectorNavigation');
  var jump = document.getElementById('gribInspectorJump');
  var input = document.getElementById('gribInspectorMessage');
  var previous = document.getElementById('gribInspectorPrevious');
  var next = document.getElementById('gribInspectorNext');
  var page = document.getElementById('gribInspectorPage');
  var sequence = 0, controller = null, activeReader = null;
  var source = null, first = 1, current = 1, total = null, finishPartial = null;
  var messages = new Map(), messageSizes = new Map(), cachedBytes = 0, scanFinished = false;
  var scanners = Object.create(null), pageSize = 25, recordLimit = 16 * 1024 * 1024;
  var summaryIdentityLimit = 4096, cacheLimit = 16 * 1024 * 1024;

  function text(tag, value, className) {
    var element = document.createElement(tag);
    if (className) element.className = className;
    element.textContent = String(value);
    return element;
  }
  function display(value) {
    if (value === null || value === undefined) return 'Unavailable or unsupported';
    return typeof value === 'object' ? JSON.stringify(value) : String(value);
  }
  function number(value) { return value.toLocaleString('en-US'); }
  function isGrib() { return !source || !source.format || source.format.id === 'grib'; }
  function unit() { return source && source.format ? source.format.unit : 'message'; }
  function unitTitle() { var value = unit(); return value.charAt(0).toUpperCase() + value.slice(1); }
  function observations(count) {
    return (isGrib() ? 'field' : 'observation') + (count === 1 ? '' : 's');
  }
  // What the entries of a record are called for each format (default: Field).
  var fieldTitles = { csv: 'Column', netcdf: 'Variable', video: 'Track', image: 'Image', zarr: 'Array', odim: 'Dataset',
    parquet: 'Column', orc: 'Column', avro: 'Field', arrow: 'Field', sqlite: 'Object', geopackage: 'Layer',
    shapefile: 'Shape type', tiff: 'Image', jp2: 'Component', zip: 'Entry', tar: 'Entry', office: 'Part', json: 'Path',
    geojson: 'Property', xml: 'Element', pdf: 'Section', gzip: 'Member', bzip2: 'Stream', xz: 'Stream', zstd: 'Frame' };
  function fieldTitle() {
    var id = source && source.format ? source.format.id : null;
    return id && Object.prototype.hasOwnProperty.call(fieldTitles, id) ? fieldTitles[id] : 'Field';
  }
  function safeURL(value) {
    var url = new URL(value, location.href);
    if (url.origin !== location.origin || !/^https?:$/.test(url.protocol) || url.username || url.password)
      throw new Error('Only same-origin inspection is allowed');
    return url.href;
  }
  // Running/finished indicator: spinner, elapsed time, animated bar and an end-state badge. The status line stays the
  // only live region (it is not rewritten every second); this element is purely visual.
  var busy = (function() {
    var box = null, label = null, badge = null, bar = null, timer = null, startedAt = 0, lastData = 0, running = false;
    function build() {
      if (box || !status || !status.parentNode) return;
      box = document.createElement('div');
      box.className = 'mb-2';
      box.hidden = true;
      var line = document.createElement('div');
      line.className = 'd-flex align-items-center gap-2 small mb-1';
      var spinner = document.createElement('span');
      spinner.className = 'spinner-border spinner-border-sm text-primary';
      spinner.setAttribute('aria-hidden', 'true');
      label = document.createElement('span');
      label.className = 'text-body-secondary';
      badge = document.createElement('span');
      badge.hidden = true;
      line.appendChild(spinner);
      line.appendChild(badge);
      line.appendChild(label);
      bar = document.createElement('div');
      bar.className = 'progress';
      bar.style.height = '4px';
      bar.setAttribute('aria-hidden', 'true');
      var fill = document.createElement('div');
      fill.className = 'progress-bar progress-bar-striped progress-bar-animated w-100';
      bar.appendChild(fill);
      box.appendChild(line);
      box.appendChild(bar);
      box._spinner = spinner;
      status.parentNode.insertBefore(box, status);
    }
    function elapsed() {
      var seconds = Math.floor((Date.now() - startedAt) / 1000);
      return seconds < 60 ? seconds + ' s' : Math.floor(seconds / 60) + ' min ' + (seconds % 60) + ' s';
    }
    function tick() {
      var idle = Math.floor((Date.now() - lastData) / 1000);
      label.textContent = 'Running \u00b7 ' + elapsed() + (idle >= 30 ? ' \u00b7 no data received for ' + idle +
        ' s; still waiting for the server' : '');
    }
    return {
      isRunning: function() { return running; },
      start: function() {
        build();
        if (!box) return;
        if (timer) clearInterval(timer);
        running = true;
        startedAt = lastData = Date.now();
        box.hidden = false;
        box._spinner.hidden = false;
        bar.hidden = false;
        badge.hidden = true;
        tick();
        timer = setInterval(tick, 1000);
        summary.classList.add('border-primary');
      },
      activity: function() { lastData = Date.now(); },
      // kind: 'complete', 'incomplete' or 'cancelled'
      end: function(kind) {
        if (timer) clearInterval(timer);
        timer = null;
        running = false;
        summary.classList.remove('border-primary');
        if (!box) return;
        if (!kind) { box.hidden = true; return; }
        box.hidden = false;
        box._spinner.hidden = true;
        bar.hidden = true;
        badge.hidden = false;
        badge.className = 'badge ' + (kind === 'complete' ? 'text-bg-success' :
          kind === 'cancelled' ? 'text-bg-secondary' : 'text-bg-warning');
        badge.textContent = kind === 'complete' ? 'Complete' : kind === 'cancelled' ? 'Cancelled' : 'Incomplete';
        label.textContent = 'Finished after ' + elapsed();
      }
    };
  })();
  function stop() {
    sequence++;
    if (controller) controller.abort();
    controller = null;
    if (activeReader) activeReader.cancel().catch(function() {});
    activeReader = null;
    cancel.hidden = true;
    results.setAttribute('aria-busy', 'false');
    busy.end(null);
  }
  function cancelInspection() {
    stop();
    busy.end('cancelled');
    status.textContent = 'CANCELLED: Inspection is incomplete. Downloads remain available.';
    if (finishPartial) finishPartial();
    finishPartial = null;
  }
  function updateNavigation(shown) {
    previous.disabled = current <= 1;
    next.disabled = !messages.has(current + 1) && (!scanFinished || total === null || current >= total);
    input.value = String(current);
    page.textContent = messages.has(current) ? unitTitle() + ' ' + number(current) +
      (total === null ? '' : ' of ' + number(total)) + '.' :
      shown ? 'Waiting for ' + unit() + ' ' + number(current) + '.' : 'No ' + unit() + ' available yet.';
  }
  function showMessage(index, focus, exampleField) {
    var record = messages.get(index);
    if (!record) return false;
    current = index;
    results.replaceChildren();
    var validField = Number.isSafeInteger(exampleField) && Array.isArray(record.fields) &&
      exampleField > 0 && exampleField <= record.fields.length;
    var heading = renderMessage(record, index, validField ? exampleField : null);
    updateNavigation(messages.size);
    if (focus && !validField) heading.focus();
    if (exampleField && !validField) status.textContent = 'Example field is unavailable in this message.';
    return true;
  }
  function rememberMessage(record, index, size) {
    for (var key of messages.keys()) {
      if (cachedBytes + size <= cacheLimit) break;
      if (key !== current) {
        cachedBytes -= messageSizes.get(key);
        messages.delete(key);
        messageSizes.delete(key);
      }
    }
    if (cachedBytes + size > cacheLimit && index !== current) return;
    messages.set(index, record);
    messageSizes.set(index, size);
    cachedBytes += size;
  }
  function renderMessage(record, index, exampleField) {
    var item = text('li', '', isGrib() ? 'card mb-3' : 'card border-0 shadow-sm mb-3');
    var content = text('div', '', 'card-body');
    var exampleHeading;
    var heading = text('h3', unitTitle() + ' ' + number(index), isGrib() ? 'h6 fw-semibold mb-0' : 'h6 fw-semibold');
    heading.tabIndex = -1;
    heading.id = 'gribInspectorMessageHeading' + index;
    var metadata = record.metadata || record;
    if (isGrib()) {
      var header = text('div', '', 'card-header bg-body-tertiary d-flex flex-wrap gap-2 align-items-center');
      header.appendChild(heading);
      var edition = record.edition === undefined ? metadata.edition : record.edition;
      if (edition !== undefined && edition !== null)
        header.appendChild(text('span', 'GRIB edition ' + display(edition),
          'badge bg-primary bg-opacity-10 text-primary border border-primary border-opacity-25 fw-normal text-wrap text-start'));
      item.appendChild(header);
    } else {
      content.appendChild(heading);
    }
    var offset = metadata._offset === undefined ? (record.offset === undefined ? metadata.offset : record.offset) : metadata._offset;
    var length = metadata._length === undefined ? (record.length === undefined ? metadata.length : record.length) : metadata._length;
    if (Number.isSafeInteger(offset) && Number.isSafeInteger(length) && offset >= 0 &&
        length > 0 && Number.isSafeInteger(offset + length)) {
      content.appendChild(text('p', number(length) + ' bytes · ' + number(offset) + '–' +
        number(offset + length - 1) + ' (inclusive byte offsets)', 'small text-muted'));
    }
    if (record.diagnosticKind || record.diagnostic)
      content.appendChild(text('p', display(record.diagnosticKind || 'Incomplete metadata') +
        ': ' + display(record.diagnostic), 'small text-warning-emphasis'));
    if (record.status && record.status !== 'supported')
      content.appendChild(text('p', String(record.status).toUpperCase() + ': ' +
        display(record.reason || 'Metadata is not fully supported.'), 'small text-warning-emphasis'));
    if (record.incomplete)
      content.appendChild(text('p', 'This item is incomplete.', 'small text-warning-emphasis'));
    if (Array.isArray(record.limitations))
      record.limitations.forEach(function(value) {
        content.appendChild(text('p', display(value), 'small text-muted'));
      });
    function table(values, caption) {
      var wrapper = text('div', '', 'table-responsive');
      var table = text('table', '', 'table table-sm align-middle mb-0');
      table.appendChild(text('caption', caption, 'visually-hidden'));
      var body = document.createElement('tbody');
      Object.keys(values).forEach(function(key) {
        if (key === '_offset' || key === '_length' || key === 'fields' ||
            key === 'type' || key === 'index' || key === 'raw') return;
        var row = document.createElement('tr');
        var label = text('th', key);
        label.setAttribute('scope', 'row');
        row.appendChild(label);
        row.appendChild(text('td', display(values[key]), 'text-break'));
        body.appendChild(row);
      });
      table.appendChild(body);
      wrapper.appendChild(table);
      content.appendChild(wrapper);
    }
    table(metadata, 'Metadata for ' + unit() + ' ' + number(index));
    if (Array.isArray(record.fields)) {
      var fieldContainer = document.createElement('div'), fieldSize = 10;
      var fieldStart = exampleField ? Math.floor((exampleField - 1) / fieldSize) * fieldSize : 0;
      var fieldPrevious, fieldNext, fieldRange;
      function renderFields(focusIndex) {
        fieldContainer.replaceChildren();
        exampleHeading = null;
        var saved = content;
        content = fieldContainer;
        record.fields.slice(fieldStart, fieldStart + fieldSize).forEach(function(field, localIndex) {
          var fieldIndex = fieldStart + localIndex;
          var fieldNumber = isGrib() ? fieldIndex + 1 : (field.index || fieldIndex + 1);
          var title = text('h4', fieldTitle() + ' ' + fieldNumber, isGrib() ? 'h6 mb-0' : 'h6 mt-3');
          title.tabIndex = -1;
          if (isGrib()) {
            var card = text('div', '', 'card mt-3');
            var fieldHeader = text('div', '', 'card-header bg-body-tertiary d-flex flex-wrap gap-2 align-items-center');
            fieldHeader.appendChild(title);
            if (field.diagnosticKind || field.diagnostic)
              fieldHeader.appendChild(text('span', display(field.diagnosticKind || 'Incomplete metadata'),
                'badge bg-warning bg-opacity-10 text-warning-emphasis border border-warning border-opacity-25 fw-normal text-wrap text-start'));
            if (field.raw !== undefined) {
              var rawPanel = text('div', '', 'w-100 pt-2');
              rawPanel.id = 'gribInspectorRaw' + index + '-' + fieldIndex;
              rawPanel.hidden = true;
              var actions = text('div', '', 'd-inline-flex flex-wrap justify-content-end align-items-center gap-2 ms-auto');
              var buttons = text('div', '', 'btn-group btn-group-sm');
              var rawToggle = text('button', 'Raw field metadata', 'btn btn-outline-secondary');
              rawToggle.type = 'button';
              rawToggle.setAttribute('aria-expanded', 'false');
              rawToggle.setAttribute('aria-controls', rawPanel.id);
              rawToggle.addEventListener('click', function() {
                rawPanel.hidden = !rawPanel.hidden;
                rawToggle.setAttribute('aria-expanded', String(!rawPanel.hidden));
              });
              var copy = text('button', 'Copy', 'btn btn-outline-secondary');
              copy.type = 'button';
              copy.style.minWidth = '5.5rem';
              copy.setAttribute('aria-label', 'Copy raw metadata for Field ' + fieldNumber);
              var feedback = text('span', '', 'visually-hidden');
              feedback.setAttribute('role', 'status');
              var rawText = display(field.raw), copyTimer = null, copyAttempt = 0;
              copy.addEventListener('click', function() {
                var attempt = ++copyAttempt;
                if (copyTimer !== null) clearTimeout(copyTimer);
                copyTimer = null;
                copy.textContent = 'Copy';
                feedback.className = 'visually-hidden';
                feedback.textContent = '';
                function failed() {
                  if (attempt !== copyAttempt) return;
                  feedback.className = 'small text-muted';
                  feedback.textContent = 'Copy unavailable. Expand the metadata to select and copy it.';
                }
                if (typeof navigator === 'undefined' || !navigator.clipboard || !navigator.clipboard.writeText) {
                  failed();
                  return;
                }
                Promise.resolve().then(function() {
                  return navigator.clipboard.writeText(rawText);
                }).then(function() {
                  if (attempt !== copyAttempt) return;
                  copy.textContent = '✓ Copied';
                  feedback.textContent = 'Copied.';
                  copyTimer = setTimeout(function() {
                    copy.textContent = 'Copy';
                    feedback.textContent = '';
                    copyTimer = null;
                  }, 2000);
                }, failed);
              });
              buttons.appendChild(rawToggle);
              buttons.appendChild(copy);
              actions.appendChild(feedback);
              actions.appendChild(buttons);
              fieldHeader.appendChild(actions);
              var rawContent = text('pre', rawText, 'small bg-body border rounded p-2 mb-0');
              rawContent.style.whiteSpace = 'pre-wrap';
              rawContent.style.overflowWrap = 'anywhere';
              rawPanel.appendChild(rawContent);
              fieldHeader.appendChild(rawPanel);
            }
            card.appendChild(fieldHeader);
            var fieldBody = text('div', '', 'card-body');
            card.appendChild(fieldBody);
            content.appendChild(card);
            content = fieldBody;
          } else {
            content.appendChild(title);
          }
          if (fieldIndex === focusIndex) exampleHeading = title;
          if (field.diagnosticKind || field.diagnostic)
            content.appendChild(text('p', display(field.diagnosticKind || 'Incomplete metadata') +
              ': ' + display(field.diagnostic), 'small text-warning-emphasis mb-2'));
          table(field.metadata || {}, fieldTitle() + ' ' + (fieldIndex + 1) + ' metadata');
          if (!field.metadata && field.decoded && typeof field.decoded === 'object') {
            content.appendChild(text('p', 'Decoded product information (read directly from the message sections; ' +
              'not interpreted as ECMWF index metadata)', 'small text-muted mt-2 mb-1'));
            table(field.decoded, fieldTitle() + ' ' + (fieldIndex + 1) + ' decoded information');
          }
          if (!isGrib() && field.raw !== undefined) {
            var details = document.createElement('details');
            details.appendChild(text('summary', 'Raw field metadata', 'small'));
            details.appendChild(text('pre', display(field.raw), 'small text-break'));
            content.appendChild(details);
          }
          content = fieldContainer;
        });
        content = saved;
        if (fieldRange) {
          fieldRange.textContent = fieldTitle() + 's ' + (fieldStart + 1) + '–' +
            Math.min(fieldStart + fieldSize, record.fields.length) + ' of ' + record.fields.length;
          fieldPrevious.disabled = fieldStart === 0;
          fieldNext.disabled = fieldStart + fieldSize >= record.fields.length;
        }
        if (exampleHeading) exampleHeading.focus();
      }
      if (record.fields.length > fieldSize) {
        var controls = text('div', '', 'd-flex flex-wrap gap-2 align-items-center mt-3');
        fieldPrevious = text('button', 'Previous ' + fieldTitle().toLowerCase() + 's', 'btn btn-sm btn-outline-secondary');
        fieldNext = text('button', 'Next ' + fieldTitle().toLowerCase() + 's', 'btn btn-sm btn-outline-secondary');
        fieldPrevious.type = fieldNext.type = 'button';
        fieldPrevious.setAttribute('aria-label', 'Previous ' + fieldTitle().toLowerCase() + 's in ' + unit() + ' ' + index);
        fieldNext.setAttribute('aria-label', 'Next ' + fieldTitle().toLowerCase() + 's in ' + unit() + ' ' + index);
        fieldRange = text('span', '', 'small text-muted');
        fieldRange.setAttribute('role', 'status');
        fieldPrevious.addEventListener('click', function() {
          fieldStart = Math.max(0, fieldStart - fieldSize); renderFields(fieldStart);
        });
        fieldNext.addEventListener('click', function() {
          fieldStart += fieldSize; renderFields(fieldStart);
        });
        controls.appendChild(fieldPrevious);
        controls.appendChild(fieldNext);
        controls.appendChild(fieldRange);
        content.appendChild(controls);
      }
      content.appendChild(fieldContainer);
      renderFields(exampleField ? exampleField - 1 : null);
    }
    item.appendChild(content);
    results.appendChild(item);
    if (exampleHeading) exampleHeading.focus();
    return heading;
  }
  function renderSummary(messages, fields, unsupported, complete, detail, aggregate, coverage) {
    summary.replaceChildren();
    summary.appendChild(text('h3', complete ? 'Scan summary' : 'Summary so far', 'h6'));
    if (busy.isRunning())
      summary.appendChild(text('p', 'Scan in progress: these counts are not final and may still increase.',
        'small fw-semibold text-primary mb-2'));
    var counts = [
      number(messages) + (isGrib() ? ' physical messages' : ' ' + unit() + (messages === 1 ? '' : 's')),
      fields === null ? observations() + ' count unavailable' : number(fields) + ' ' + observations(fields) + ' reported',
      unsupported === null ? 'support coverage unavailable' : number(unsupported) +
        ' page ' + unit() + (unsupported === 1 ? '' : 's') + ' with metadata diagnostics'
    ];
    if (isGrib()) {
      var chips = text('div', '', 'd-flex flex-wrap gap-2 mb-2');
      counts.forEach(function(count) {
        chips.appendChild(text('span', count, 'badge bg-body text-body border fw-normal text-wrap text-start'));
      });
      summary.appendChild(chips);
    } else {
      summary.appendChild(text('p', counts.join(' · '), 'mb-1 fw-semibold'));
    }
    summary.appendChild(text('p', detail || 'Counts cover all consumed records, not only the display window.',
      'small text-muted mb-0'));
    var title = text('h4', isGrib() ? 'Field identities' : 'Observation identities', 'h6 mt-3');
    summary.appendChild(title);
    if (!aggregate || !coverage) {
      summary.appendChild(text('p', isGrib() ? 'Coverage: pending; field identities are not yet available.' :
        'Coverage: pending; identities are not yet available.',
        'small text-muted mb-0'));
      return;
    }
    var effectiveCoverage = coverage === 'complete' && complete && !aggregate.omitted &&
      aggregate.seen === fields ? 'complete' : 'partial';
    var coverageText = effectiveCoverage === 'complete'
      ? (isGrib() ? 'COMPLETE: Field identities cover the entire scan.' : 'COMPLETE: Identities cover the entire scan.')
      : (isGrib() ? 'PARTIAL: Field identities cover only the reported portion of the scan.' :
        'PARTIAL: Identities cover only the reported portion of the scan.');
    if (!aggregate.seen && fields)
      coverageText = isGrib() ? 'UNAVAILABLE: The server did not provide field identity summaries.' :
        'UNAVAILABLE: The server did not provide identity summaries.';
    if (aggregate.omitted)
      coverageText += ' Identity limit reached; ' + number(aggregate.omitted) +
        (isGrib() ? ' field occurrences' : ' observations') + ' are omitted from this breakdown.';
    if (aggregate.seen !== fields)
      coverageText += ' Received identities for ' + number(aggregate.seen) +
        ' of ' + number(fields) + ' reported ' + observations() + '.';
    summary.appendChild(text('p', 'Coverage: ' + coverageText +
      (isGrib() ? ' “Supported” identifies interpreted metadata, not full GRIB validity.' :
        ' “Supported” identifies interpreted metadata, not full file validity.'), 'small mb-2'));
    if (!aggregate.rows.length) {
      summary.appendChild(text('p', isGrib() ? 'No field identities were reported.' : 'No identities were reported.', 'small text-muted mb-0'));
      return;
    }
    var rowStart = 0, rowSize = isGrib() ? 10 : pageSize, groupStart = 0, groupSize = 10, selectedGroup = null;
    var filters = text('div', '', 'd-flex flex-wrap gap-2 align-items-center mb-2');
    var groupLabel = text('label', 'Group by', 'small fw-semibold');
    groupLabel.htmlFor = 'gribInspectorGroup';
    var groupSelect = text('select', '', 'form-select form-select-sm w-auto');
    groupSelect.id = 'gribInspectorGroup';
    var options = isGrib() ? [['param', 'Parameter'], ['level', 'Level'], ['step', 'Forecast step']] : [];
    if (!isGrib()) {
      var keys = new Set();
      aggregate.rows.forEach(function(entry) {
        Object.keys(entry.identity).forEach(function(key) { if (keys.size < 128) keys.add(key); });
      });
      options = Array.from(keys).sort().map(function(key) { return [key, key]; });
      if (!options.length) options = [['', 'Identity']];
    }
    options.forEach(function(option) {
      var item = text('option', option[1]);
      item.value = option[0];
      groupSelect.appendChild(item);
    });
    groupSelect.value = options[0][0];
    var clearGroup = text('button', 'Show all groups', 'btn btn-sm btn-outline-secondary');
    clearGroup.type = 'button';
    filters.appendChild(groupLabel);
    filters.appendChild(groupSelect);
    filters.appendChild(clearGroup);
    summary.appendChild(filters);
    var graph = text('div', '', 'd-grid gap-1 mb-2');
    graph.setAttribute('aria-label', isGrib() ? 'Field occurrence groups' : 'Observation groups');
    summary.appendChild(graph);
    var groupControls = text('div', '', 'd-flex flex-wrap gap-2 align-items-center mb-3');
    var groupBack = text('button', 'Previous groups', 'btn btn-sm btn-outline-secondary');
    var groupNext = text('button', 'Next groups', 'btn btn-sm btn-outline-secondary');
    groupBack.type = groupNext.type = 'button';
    var groupRange = text('span', '', 'small text-body-secondary');
    groupRange.setAttribute('role', 'status');
    groupControls.appendChild(groupBack);
    groupControls.appendChild(groupNext);
    groupControls.appendChild(groupRange);
    summary.appendChild(groupControls);
    var details = document.createElement('details');
    details.appendChild(text('summary', isGrib() ? 'Search field identities' : 'Search observation identities', 'fw-semibold'));
    var searchLabel = text('label', 'Search identities', 'small fw-semibold mt-2');
    searchLabel.htmlFor = 'gribInspectorSearch';
    var search = text('input', '', 'form-control form-control-sm mb-2');
    search.id = 'gribInspectorSearch';
    search.type = 'search';
    details.appendChild(searchLabel);
    details.appendChild(search);
    var controls = text('div', '', 'd-flex flex-wrap gap-2 align-items-center mb-2');
    var back = text('button', 'Previous identities', 'btn btn-sm btn-outline-secondary');
    var forward = text('button', 'Next identities', 'btn btn-sm btn-outline-secondary');
    back.type = forward.type = 'button';
    var range = text('span', '', 'small text-muted');
    range.setAttribute('role', 'status');
    var wrapper = text('div', '', 'table-responsive');
    var table = text('table', '', 'table table-sm align-middle mb-0');
    table.appendChild(text('caption', 'Identities and occurrence counts', 'visually-hidden'));
    var head = document.createElement('thead'), headings = document.createElement('tr');
    [isGrib() ? 'Field identity' : 'Observation identity', 'Support', isGrib() ? 'Count' : 'Occurrences'].forEach(function(label, index) {
      var th = text('th', label, isGrib() && index > 0 ? 'text-center' : '');
      th.setAttribute('scope', 'col');
      if (isGrib() && label === 'Count') th.title = 'Number of fields with this identity and support status.';
      headings.appendChild(th);
    });
    head.appendChild(headings);
    table.appendChild(head);
    var body = document.createElement('tbody');
    table.appendChild(body);
    wrapper.appendChild(table);
    function groupOf(entry) {
      var identity = entry.identity, value;
      if (isGrib() && groupSelect.value === 'level') {
        var type = identity.levtype, level = identity.levelist;
        value = type === undefined && level === undefined ? null :
          [type, level].filter(function(part) { return part !== undefined && part !== null && part !== ''; }).join(' ');
      } else {
        value = identity[groupSelect.value];
      }
      var missing = value === undefined || value === null || value === '';
      return { key: JSON.stringify([missing, missing ? '' : String(value)]),
        label: missing ? 'Unavailable or unsupported' : String(value) };
    }
    function showGroups(focusKey) {
      var grouped = new Map();
      aggregate.rows.forEach(function(entry) {
        var group = groupOf(entry), existing = grouped.get(group.key);
        if (existing) existing.count += entry.count;
        else grouped.set(group.key, { key: group.key, label: group.label, count: entry.count });
      });
      var groups = Array.from(grouped.values()).sort(function(a, b) {
        return b.count - a.count || a.label.localeCompare(b.label);
      });
      var maximum = groups.length ? groups[0].count : 1;
      graph.replaceChildren();
      groups.slice(groupStart, groupStart + groupSize).forEach(function(group) {
        var button = text('button', '', 'btn btn-sm btn-outline-secondary text-start position-relative overflow-hidden');
        button.type = 'button';
        button.setAttribute('aria-pressed', String(group.key === selectedGroup));
        if (group.key === selectedGroup) button.className += ' active';
        button.setAttribute('aria-label', group.label + ': ' + number(group.count) + ' ' + observations(group.count));
        var bar = text('span', '', 'position-absolute top-0 start-0 h-100 bg-primary opacity-25');
        bar.style.width = (group.count / maximum * 100) + '%';
        bar.setAttribute('aria-hidden', 'true');
        var label = text('span', group.label + ' · ' + number(group.count), 'position-relative text-break');
        button.appendChild(bar);
        button.appendChild(label);
        button.addEventListener('click', function() {
          selectedGroup = group.key;
          rowStart = 0;
          details.open = true;
          showGroups(group.key);
          showRows();
        });
        graph.appendChild(button);
        if (group.key === focusKey) button.focus();
      });
      groupBack.disabled = groupStart === 0;
      groupNext.disabled = groupStart + groupSize >= groups.length;
      groupControls.classList.toggle('d-none', groups.length <= groupSize);
      groupRange.textContent = 'Groups ' + number(groupStart + 1) + '–' +
        number(Math.min(groupStart + groupSize, groups.length)) + ' of ' + number(groups.length);
      clearGroup.disabled = selectedGroup === null;
    }
    function showRows() {
      var query = search.value.toLocaleLowerCase();
      var rows = aggregate.rows.filter(function(entry) {
        return (selectedGroup === null || groupOf(entry).key === selectedGroup) &&
          (entry.label.toLocaleLowerCase().includes(query) || entry.status.includes(query));
      });
      body.replaceChildren();
      rows.slice(rowStart, rowStart + rowSize).forEach(function(entry) {
        var row = document.createElement('tr');
        var name = text('th', isGrib() && entry.example ? '' : entry.label, 'text-break');
        name.setAttribute('scope', 'row');
        if (isGrib() && entry.example) {
          var example = entry.example;
          var identityLine = text('div', '', 'd-flex flex-wrap align-items-center gap-2');
          var identityLabel = text('span', entry.label, 'flex-grow-1 text-break');
          identityLabel.style.flex = '1 1 12rem';
          identityLabel.style.minWidth = '0';
          identityLine.appendChild(identityLabel);
          var showExample = text('button', 'Message ' + number(example.message) + ' \u00b7 Field ' +
            number(example.field) + ' \u2197', 'btn btn-sm btn-outline-secondary rounded-pill py-0 px-2 fw-normal text-decoration-none flex-shrink-0');
          showExample.style.fontSize = '0.75rem';
          showExample.type = 'button';
          showExample.disabled = !!(source && source.versionChanged);
          showExample.title = 'Show example field';
          showExample.setAttribute('aria-label', 'Show example: message ' + number(example.message) +
            ', field ' + number(example.field));
          showExample.addEventListener('click', function() { navigate(example.message, example.field); });
          identityLine.appendChild(showExample);
          name.appendChild(identityLine);
          if (example.diagnostic) {
            name.appendChild(text('div', 'Example diagnostic: ' +
              (example.kind ? example.kind + ': ' : '') + example.diagnostic +
              ' (other occurrences may differ)', 'small text-body-secondary fw-normal mt-1'));
          }
        }
        row.appendChild(name);
        var support = text('td', '', isGrib() ? 'text-center' : '');
        if (isGrib()) {
          var indicator = text('span', '');
          var title = entry.status === 'supported' ? 'Supported: metadata interpreted; this is not a validity check.' :
            entry.status === 'unsupported' ? 'Unsupported: this metadata cannot be interpreted; the file may still be valid.' :
              'Unknown: metadata support could not be determined.';
          indicator.title = title;
          var icon = entry.status === 'supported' ? text('i', '', 'bi bi-check-circle-fill text-success') :
            entry.status === 'unsupported' ? text('i', '', 'bi bi-exclamation-triangle-fill text-warning-emphasis') :
              text('span', '–', 'text-body-secondary');
          icon.setAttribute('aria-hidden', 'true');
          indicator.appendChild(icon);
          indicator.appendChild(text('span', title, 'visually-hidden'));
          support.appendChild(indicator);
        } else {
          support.textContent = entry.status.toUpperCase();
        }
        row.appendChild(support);
        row.appendChild(text('td', number(entry.count), isGrib() ? 'text-center' : ''));
        body.appendChild(row);
      });
      back.disabled = rowStart === 0;
      forward.disabled = rowStart + rowSize >= rows.length;
      range.textContent = rows.length ? 'Identities ' + number(rowStart + 1) + '–' +
        number(Math.min(rowStart + rowSize, rows.length)) + ' of ' + number(rows.length) : 'No matching identities.';
      controls.classList.toggle('d-none', rows.length > 0 && rows.length <= rowSize);
    }
    groupSelect.addEventListener('change', function() {
      selectedGroup = null; groupStart = 0; rowStart = 0; showGroups(); showRows();
    });
    clearGroup.addEventListener('click', function() {
      selectedGroup = null; rowStart = 0; showGroups(); showRows();
    });
    groupBack.addEventListener('click', function() {
      groupStart = Math.max(0, groupStart - groupSize); showGroups();
    });
    groupNext.addEventListener('click', function() { groupStart += groupSize; showGroups(); });
    search.addEventListener('input', function() { rowStart = 0; showRows(); });
    back.addEventListener('click', function() { rowStart = Math.max(0, rowStart - rowSize); showRows(); });
    forward.addEventListener('click', function() { rowStart += rowSize; showRows(); });
    controls.appendChild(back);
    controls.appendChild(forward);
    controls.appendChild(range);
    details.appendChild(controls);
    details.appendChild(wrapper);
    summary.appendChild(details);
    showGroups();
    showRows();
  }
  async function inspect(selected, from, focus, requested, exampleField) {
    stop();
    if (window.ecpdsGribPairs && window.ecpdsGribPairs.clearIndexNavigation)
      window.ecpdsGribPairs.clearIndexNavigation();
    source = selected;
    first = from;
    current = requested || from;
    total = null;
    messages = new Map();
    messageSizes = new Map();
    cachedBytes = 0;
    scanFinished = false;
    var active = sequence, local = new AbortController();
    controller = local;
    var reader, shown = 0, count = 0, fields = 0, unsupported = 0;
    var terminal = false, lastSummary = 0;
    var aggregate = { rows: [], keys: Object.create(null), seen: 0, omitted: 0 };
    finishPartial = function() {
      renderSummary(count, Math.max(fields, aggregate.seen), unsupported, false,
        'The inspection was cancelled; counts and identities may be incomplete.', aggregate, 'partial');
    };
    results.replaceChildren();
    results.setAttribute('aria-busy', 'true');
    navigation.hidden = false;
    cancel.hidden = false;
    status.textContent = 'SCANNING: ' + selected.label;
    busy.start();
    renderSummary(0, fields, unsupported, false);
    updateNavigation(0);
    function consume(line) {
      busy.activity();
      if (!line.trim()) return;
      if (line.length > recordLimit) throw new Error('Metadata record exceeds the safe display size');
      var event = JSON.parse(line);
      if (!event || typeof event !== 'object' || Array.isArray(event))
        throw new Error('Invalid inspection record');
      if (terminal) throw new Error('Records after final scan status');
      if (event.type === 'start') {
        if (typeof event.etag === 'string') {
          if (selected.etag && selected.etag !== event.etag)
            throw new Error('File changed. Reopen the inspector to inspect its new version.');
          selected.etag = event.etag;
        }
        return;
      }
      if (event.type === 'progress' || event.type === 'heartbeat') return;
      if (event.type === 'field-summary') {
        if (!event.identity || typeof event.identity !== 'object' || Array.isArray(event.identity) ||
            !Number.isSafeInteger(event.count) || event.count < 1 ||
            !Number.isSafeInteger(aggregate.seen + event.count))
          throw new Error('Invalid field summary');
        var keys = Object.keys(event.identity).sort();
        if (keys.length > 128 || keys.some(function(key) {
          var value = event.identity[key];
          return key.length > 128 || (typeof value !== 'string' && typeof value !== 'number' &&
            typeof value !== 'boolean' && value !== null) ||
            (typeof value === 'string' && value.length > 4096);
        })) throw new Error('Invalid field identity');
        var support = ['supported', 'unsupported', 'unknown'].includes(event.status) ? event.status : 'unknown';
        var identity = keys.map(function(key) { return [key, event.identity[key]]; });
        var key = JSON.stringify([support, identity]);
        aggregate.seen += event.count;
        if (key.length > 8192) {
          aggregate.omitted += event.count;
          return;
        }
        var entry = aggregate.keys[key];
        if (entry) {
          if (!Number.isSafeInteger(entry.count + event.count)) throw new Error('Field count exceeds safe range');
          entry.count += event.count;
        } else if (aggregate.rows.length >= summaryIdentityLimit) {
          aggregate.omitted += event.count;
        } else {
          entry = { identity: event.identity, label: identity.length ? identity.map(function(pair) {
            return pair[0] + ': ' + display(pair[1]);
          }).join(' · ') : 'Unknown identity', status: support, count: event.count };
          var sample = event.example;
          if (isGrib() && sample && typeof sample === 'object' && !Array.isArray(sample) &&
              Number.isSafeInteger(sample.message) && sample.message > 0 &&
              Number.isSafeInteger(sample.field) && sample.field > 0 && sample.field <= 4096 &&
              (sample.kind === undefined || (typeof sample.kind === 'string' && sample.kind.length <= 32)) &&
              (sample.diagnostic === undefined || (typeof sample.diagnostic === 'string' && sample.diagnostic.length <= 256)))
            entry.example = sample;
          aggregate.keys[key] = entry;
          aggregate.rows.push(entry);
        }
        return;
      }
      if (event.type === 'complete' || event.type === 'error') {
        terminal = true;
        finishPartial = null;
        var complete = event.type === 'complete' && event.status === 'complete';
        if (Number.isSafeInteger(event.count) && event.count >= 0) count = event.count;
        if (Number.isSafeInteger(event.fields) && event.fields >= 0) fields = event.fields;
        total = count;
        scanFinished = true;
        var reasons = { 'message-limit': isGrib() ? 'Configured server message limit reached; remaining messages were not inspected.' :
          'Configured server inspection record limit reached; remaining records were not inspected.',
          'time-limit': 'Configured server time limit reached; the scan is incomplete.',
          'scanner-partial': 'The scanner could not inspect all supported metadata; the scan is incomplete.' };
        var reason = display((event.reason === 'scanner-partial' && event.message) || reasons[event.reason] || event.reason || event.message ||
          (complete ? 'All scanner results consumed.' : 'The scanner did not complete.'));
        if (event.code === 'unsupported') reason = 'UNSUPPORTED: ' + reason;
        if (event.code === 'version-changed') {
          selected.versionChanged = true;
          reason = 'File changed. Reopen the inspector to inspect its new version. ' + reason;
        }
        status.textContent = (complete ? 'COMPLETE: ' : 'INCOMPLETE: ') + reason;
        busy.end(complete ? 'complete' : 'incomplete');
        renderSummary(count, fields, unsupported, complete,
          reason + (complete ? (isGrib() ? ' Field counts cover the full scan.' : ' Observation counts cover the full scan.') :
            ' Counts cover only the scanned portion, not the whole file.') +
          ' Unsupported observations below describe this page only.', aggregate,
          event.summaryCoverage === 'complete' ? 'complete' : 'partial');
        return;
      }
      if (event.type !== 'message' || !Number.isSafeInteger(event.index) || event.index < 1)
        throw new Error('Invalid message number');
      var message = event, index = event.index;
      count = Math.max(count, index);
      if (Array.isArray(event.fields)) fields += event.fields.length;
      if (event.incomplete || event.diagnosticKind || event.diagnostic || (event.status && event.status !== 'supported') ||
          (Array.isArray(event.fields) && event.fields.some(function(field) {
          return !!field.diagnosticKind || !!field.diagnostic;
        }))) unsupported++;
      if (index >= first && shown < pageSize) {
        rememberMessage(message, index, line.length * 2);
        shown++;
        if (index === current) showMessage(index, focus, exampleField);
        else updateNavigation(shown);
      }
      if (count - lastSummary >= pageSize) {
        lastSummary = count;
        renderSummary(count, fields, unsupported, false, 'Counts so far reflect this page until the server supplies full scan totals.');
      }
    }
    try {
      var response = await selected.open(local.signal, from, pageSize);
      if (active !== sequence) {
        if (response.body && response.body.cancel) await response.body.cancel().catch(function() {});
        return;
      }
      if (response.status === 404 || response.status === 501)
        throw new Error('The file or server scanner is unavailable.');
      if (response.status === 412) {
        selected.versionChanged = true;
        throw new Error('File changed. Reopen the inspector to inspect its new version.');
      }
      if (response.status === 429)
        throw new Error('The server inspector is busy. Try again later.');
      if (response.status === 401 || response.status === 403)
        throw new Error('Inspection is not authorized for this session.');
      if (!response.ok || !response.body || !response.body.getReader)
        throw new Error('Inspection response unavailable');
      if (response.headers && !String(response.headers.get('Content-Type')).toLowerCase().includes('application/x-ndjson'))
        throw new Error('Unexpected inspection response format');
      if (response.url) safeURL(response.url);
      reader = response.body.getReader();
      activeReader = reader;
      var decoder = new TextDecoder('utf-8', { fatal: true }), pending = '';
      for (;;) {
        var chunk = await reader.read();
        if (active !== sequence) return;
        pending += chunk.done ? decoder.decode() : decoder.decode(chunk.value, { stream: true });
        var newline;
        while (!terminal && (newline = pending.indexOf('\n')) !== -1) {
          var line = pending.slice(0, newline);
          pending = pending.slice(newline + 1);
          consume(line);
        }
        if (terminal) break;
        if (pending.length > recordLimit) throw new Error('Metadata record exceeds the safe display size');
        if (chunk.done) { if (pending.trim()) consume(pending); break; }
      }
      if (!terminal) throw new Error('Stream ended without final scan status');
      updateNavigation(shown);
    } catch (error) {
      if (active !== sequence) return;
      status.textContent = 'INCOMPLETE: ' + (error.message || 'Inspection failed.') +
        ' Downloads remain available.';
      busy.end('incomplete');
      renderSummary(count, Math.max(fields, aggregate.seen), unsupported, false,
        'The inspection ended before full coverage could be established.', aggregate, 'partial');
    } finally {
      if (reader) await reader.cancel().catch(function() {});
      else if (response && response.body && response.body.cancel)
        await response.body.cancel().catch(function() {});
      if (active === sequence) {
        scanFinished = true;
        updateNavigation(shown);
        controller = null;
        activeReader = null;
        finishPartial = null;
        cancel.hidden = true;
        results.setAttribute('aria-busy', 'false');
        if (busy.isRunning()) busy.end('incomplete');
      }
    }
  }
  function endpoint(url, scanner) {
    var target = new URL(url);
    // A file download link, or the listing link of a folder (a Zarr store): both name a path below the destination.
    var match = target.pathname.match(/^(.*\/home\/[^/]+\/)(.+)$/) ||
      target.pathname.match(/^(.*\/ecpds\/)data\/file\/(.+)$/) ||
      target.pathname.match(/^(.*\/ecpds\/)data\/list\/(.+?)\/*$/);
    if (!match) throw new Error('Unsupported download path');
    var path = decodeURIComponent(match[2]), bytes = new TextEncoder().encode(path), binary = '';
    for (var i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]);
    var token = btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
    return new URL(match[1] + 'inspect/' + encodeURIComponent(scanner) + '/' + token, target);
  }
  function navigate(from, exampleField) {
    if (!source || !Number.isSafeInteger(from) || from < 1) {
      input.setCustomValidity('Enter a whole ' + unit() + ' number greater than zero.');
      input.reportValidity();
      return;
    }
    input.setCustomValidity('');
    if (total !== null && from > total) {
      input.setCustomValidity('Choose an inspected ' + unit() + ' number.');
      input.reportValidity();
      return;
    }
    if (exampleField && source.versionChanged) {
      status.textContent = 'File changed. Reopen the inspector to inspect its new version.';
      return;
    }
    if (exampleField && !messages.has(from) && !source.etag) {
      status.textContent = 'Cannot open the example without a file version. Reopen the inspector.';
      return;
    }
    if (!showMessage(from, true, exampleField))
      inspect(source, from < first ? Math.max(1, from - pageSize + 1) : from, true, from, exampleField);
  }
  jump.addEventListener('submit', function(event) { event.preventDefault(); navigate(Number(input.value)); });
  input.addEventListener('input', function() { input.setCustomValidity(''); });
  previous.addEventListener('click', function() { navigate(current - 1); });
  next.addEventListener('click', function() { navigate(current + 1); });
  cancel.addEventListener('click', cancelInspection);
  window.ecpdsGribInspector = {
    cancel: cancelInspection,
    register: function(scanner, factory) { scanners[scanner] = factory; },
    startSource: function(options) { return inspect(options, 1, false); },
    start: function(url, name, scanner) {
      stop();
      source = null;
      navigation.hidden = true;
      results.replaceChildren();
      summary.replaceChildren();
      scanner = scanner || 'grib';
      try {
        var target = safeURL(url);
        summary.hidden = false;
        if (Object.prototype.hasOwnProperty.call(scanners, scanner))
          return inspect(scanners[scanner](target, name), 1, false);
        var route = endpoint(target, scanner);
        var format = window.ecpdsInspectionFormats && window.ecpdsInspectionFormats.get(scanner);
        var selected = {
          format: format || { id: scanner, label: scanner.toUpperCase(), unit: scanner === 'grib' ? 'message' : 'record' },
          label: name + ' · ' + (format ? format.label : scanner.toUpperCase()) + ' server scanner',
          open: function(signal, from, count) {
            var request = new URL(route.href);
            request.searchParams.set('from', String(from));
            request.searchParams.set('count', String(count));
            var headers = { Accept: 'application/x-ndjson' };
            if (selected.etag) headers['If-Match'] = selected.etag;
            return fetch(request.href, { credentials: 'same-origin', cache: 'no-store',
              redirect: 'error', signal: signal, headers: headers });
          }
        };
        return inspect(selected, 1, false);
      } catch (error) {
        status.textContent = 'UNAVAILABLE: Inspection could not start. Download remains available.';
      }
    }
  };
}());
