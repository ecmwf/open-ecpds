// SPDX-License-Identifier: Apache-2.0
(function() {
  'use strict';
  var worker = null, timer = null, sequence = 0, stopping = Promise.resolve();
  var status = document.getElementById('gribInspectorStatus');
  var results = document.getElementById('gribInspectorResults');
  var cancel = document.getElementById('gribInspectorCancel');

  var disciplines = { 0: 'Meteorological products', 1: 'Hydrological products',
    2: 'Land surface products', 3: 'Satellite remote sensing products',
    4: 'Space weather products', 10: 'Oceanographic products' };
  var categories = { 0: 'Temperature', 1: 'Moisture', 2: 'Momentum', 3: 'Mass',
    4: 'Short-wave radiation', 5: 'Long-wave radiation', 6: 'Cloud' };
  var parameters = {
    '0:0': 'Temperature', '0:4': 'Maximum temperature', '0:5': 'Minimum temperature',
    '0:6': 'Dew point temperature', '1:0': 'Specific humidity', '1:1': 'Relative humidity',
    '1:7': 'Precipitation rate', '1:8': 'Total precipitation',
    '2:0': 'Wind direction', '2:1': 'Wind speed', '2:2': 'U-component of wind',
    '2:3': 'V-component of wind', '3:0': 'Pressure', '3:1': 'Pressure reduced to mean sea level',
    '3:4': 'Geopotential', '3:5': 'Geopotential height'
  };
  var templates = { 0: 'Instantaneous analysis or forecast', 8: 'Statistically processed value' };

  function text(tag, value, className) {
    var element = document.createElement(tag);
    if (className) element.className = className;
    element.textContent = String(value);
    return element;
  }
  function lookup(table, value) {
    return Object.prototype.hasOwnProperty.call(table, value) ? table[value] : 'Not interpreted';
  }
  function code(value) {
    return value === null || value === undefined ? 'Missing or unavailable' : String(value);
  }
  function number(value) {
    return typeof value === 'number' && Number.isSafeInteger(value) ? value.toLocaleString('en-US') : String(value);
  }
  function renderMessage(message, index) {
    var item = document.createElement('li');
    item.className = 'mb-3';
    item.appendChild(text('h3', 'Message ' + (index + 1), 'h6'));
    item.appendChild(text('p', number(message.length) + ' bytes', 'mb-1'));
    var end = message.offset + message.length - 1;
    item.appendChild(text('p', number(message.offset) + ' – ' + number(end) +
      ' — byte offsets, inclusive', 'small text-muted'));
    var container = document.createElement('div');
    container.className = 'table-responsive';
    var table = document.createElement('table');
    table.className = 'table table-sm table-bordered align-middle mb-0';
    var head = document.createElement('thead'), headings = document.createElement('tr');
    [message.edition === 2 ? 'GRIB2 attribute' : 'GRIB1 attribute', 'Value', 'Meaning'].forEach(function(value) {
      var cell = text('th', value);
      cell.setAttribute('scope', 'col');
      headings.appendChild(cell);
    });
    head.appendChild(headings);
    table.appendChild(head);
    var body = document.createElement('tbody');
    function row(name, value, meaning) {
      var tr = document.createElement('tr'), label = text('th', name);
      label.setAttribute('scope', 'row');
      tr.appendChild(label);
      tr.appendChild(text('td', code(value)));
      tr.appendChild(text('td', meaning));
      body.appendChild(tr);
    }
    row('Centre', message.centre, message.centre === 98 ? 'ECMWF' : 'Not interpreted');
    row('Reference time', message.referenceTime, message.referenceTime === null ? 'Missing or unsupported' : 'UTC');
    if (message.edition === 1) {
      row('Parameter table', message.parameterTable, 'Not interpreted');
      row('Parameter', message.parameter, 'Not interpreted');
    } else {
      row('Subcentre', message.subcentre,
        message.centre === 98 && message.subcentre === 0 ? 'No specific subcentre' : 'Centre-specific; not interpreted');
      row('Discipline', message.discipline, lookup(disciplines, message.discipline));
      message.products.forEach(function(product, field) {
        var suffix = message.products.length > 1 ? ' (field ' + (field + 1) + ')' : '';
        var supported = product.parameterStatus === 'supported';
        var categoryMeaning = supported && message.discipline === 0
          ? lookup(categories, product.category) : 'Not interpreted';
        var parameterMeaning = !supported ? 'Unsupported product template' :
          product.parameter === null ? 'Missing' :
          typeof product.parameter === 'number' && product.parameter >= 192 && product.parameter <= 254
            ? 'Centre-specific/local parameter' :
          message.discipline === 0 ? lookup(parameters, product.category + ':' + product.parameter) : 'Not interpreted';
        row('Category' + suffix, product.category, categoryMeaning);
        row('Parameter' + suffix, product.parameter, parameterMeaning);
        row('Product template' + suffix, product.productTemplate, lookup(templates, product.productTemplate));
      });
    }
    row('Fields', message.fields, message.fields === 1 ? 'One field' : number(message.fields) + ' fields');
    table.appendChild(body);
    container.appendChild(table);
    item.appendChild(container);
    results.appendChild(item);
  }

  function stop() {
    clearTimeout(timer);
    if (worker) {
      var previous = worker;
      worker = null;
      stopping = new Promise(function(resolve) {
        var fallback = setTimeout(finish, 100);
        function finish() {
          clearTimeout(fallback);
          previous.terminate();
          resolve();
        }
        previous.onmessage = finish;
        previous.onerror = finish;
        try { previous.postMessage({ type: 'cancel' }); } catch (error) { finish(); }
      });
    }
    cancel.hidden = true;
    return stopping;
  }
  function cancelInspection() {
    sequence++;
    stop();
    status.textContent = 'Inspection cancelled. Download remains available.';
  }
  cancel.addEventListener('click', cancelInspection);
  window.ecpdsGribInspector = {
    cancel: cancelInspection,
    start: function(url, name) {
      sequence++;
      var current = sequence;
      var ready = stop();
      results.replaceChildren();
      status.textContent = 'Inspecting ' + name + '…';
      ready.then(function() {
        if (current !== sequence) return;
        try {
          var target = new URL(url, location.href);
          if (target.origin !== location.origin || !/^https?:$/.test(target.protocol))
            throw new Error('Invalid origin');
          worker = new Worker('/js/grib-inspector-worker.js?v=2');
          cancel.hidden = false;
          timer = setTimeout(function() {
            if (current !== sequence) return;
            sequence++;
            stop();
            status.textContent = 'Inspection timed out. Download remains available.';
          }, 21000);
          worker.onmessage = function(event) {
            if (current !== sequence || !event.data || event.data.type !== 'result') return;
            var data = event.data;
            stop();
            var detail = data.message === 'Inspection byte limit reached.'
              ? 'Reached the 1 MiB inspection limit; remaining bytes were not inspected.' : data.message;
            status.textContent = data.status.toUpperCase() + ': ' + detail +
              ' Physical messages inspected: ' + data.count + '.';
            data.messages.forEach(renderMessage);
          };
          worker.onerror = function() {
            if (current !== sequence) return;
            sequence++;
            stop();
            status.textContent = 'Inspector could not run. Download remains available.';
          };
          worker.postMessage({ type: 'start', url: target.href });
        } catch (error) {
          stop();
          status.textContent = 'Inspector could not run. Download remains available.';
        }
      });
    }
  };
}());
