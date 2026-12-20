// SPDX-License-Identifier: Apache-2.0
(function () {
  'use strict';
  var panel = document.getElementById('gribInspector');
  if (!panel) return;
  var trigger;

  function prepare(root) {
    var buttons = [];
    if (root.matches && root.matches('.ecpds-inspect')) buttons.push(root);
    if (root.querySelectorAll) buttons = buttons.concat(Array.from(root.querySelectorAll('.ecpds-inspect')));
    buttons.forEach(function (button) {
      var format = window.ecpdsInspectionFormats && window.ecpdsInspectionFormats.forName(button.dataset.name || '');
      if (button.classList.contains('ecpds-inspect-action')) {
        if (button.dataset.inspectAvailable !== 'true') return;
        button.disabled = !format;
        button.title = format ? 'Inspect ' + format.label + ' metadata' : 'Unsupported file format';
        button.setAttribute('aria-label', format ? button.title + ': ' + button.dataset.name : 'Inspect: unsupported file format');
        return;
      }
      if (!format) return;
      button.title = 'Inspect ' + format.label + ' metadata';
      button.setAttribute('aria-label', button.title + ': ' + button.dataset.name);
      button.hidden = false;
      if (format.map && !button.nextElementSibling?.classList.contains('ecpds-map')) {
        var map = document.createElement('button');
        map.type = 'button';
        map.className = 'btn btn-sm btn-link text-secondary p-1 ecpds-map';
        map.dataset.name = button.dataset.name;
        map.dataset.context = button.dataset.context || '';
        map.dataset.destination = button.dataset.destination || '';
        map.dataset.transfer = button.dataset.transfer || '';
        map.title = 'Show the ' + format.label + ' extent on a map';
        map.setAttribute('aria-label', map.title + ': ' + button.dataset.name);
        var icon = document.createElement('i');
        icon.className = 'bi bi-map';
        icon.setAttribute('aria-hidden', 'true');
        map.appendChild(icon);
        button.after(map);
      }
    });
  }

  function inspectionRoute(button, format) {
    if (!/^[0-9]+$/.test(button.dataset.transfer || '')) return null;
    var path = (button.dataset.context || '') + '/do/transfer/destination/operations/' +
      encodeURIComponent(button.dataset.destination) + '/inspect/' +
      encodeURIComponent(button.dataset.transfer) + '/' + encodeURIComponent(format.id);
    var url = new URL(path, location.href);
    return url.origin === location.origin ? url : null;
  }

  prepare(document);
  new MutationObserver(function (mutations) {
    mutations.forEach(function (mutation) {
      mutation.addedNodes.forEach(function (node) {
        if (node.nodeType === 1) prepare(node);
      });
    });
  }).observe(document.body, { childList: true, subtree: true });

  document.addEventListener('click', function (event) {
    var mapButton = event.target.closest('.ecpds-map');
    if (mapButton) {
      var mapFormat = window.ecpdsInspectionFormats && window.ecpdsInspectionFormats.forName(mapButton.dataset.name || '');
      var mapRoute = mapFormat && inspectionRoute(mapButton, mapFormat);
      if (!mapRoute || !window.ecpdsMapViewer) return;
      if (window.ecpdsInspectorGuide) window.ecpdsInspectorGuide.remember(mapFormat);
      mapRoute.searchParams.set('from', '1');
      mapRoute.searchParams.set('count', '64');
      window.ecpdsMapViewer.openSource(function (signal) {
        return fetch(mapRoute.href, { credentials: 'same-origin', cache: 'no-store', redirect: 'error',
          signal: signal, headers: { Accept: 'application/x-ndjson' } });
      }, mapButton.dataset.name, mapFormat.id, mapFormat.label, mapButton, {
        file: function (signal) {
          var download = new URL((mapButton.dataset.context || '') + '/do/transfer/destination/operations/' +
            encodeURIComponent(mapButton.dataset.destination) + '/download/' + encodeURIComponent(mapButton.dataset.transfer), location.href);
          if (download.origin !== location.origin) return Promise.reject(new Error('Unexpected download address'));
          return fetch(download.href, { credentials: 'same-origin', cache: 'no-store', redirect: 'error', signal: signal });
        },
        preview: function (signal) {
          var route = inspectionRoute(mapButton, { id: 'tiffpreview' });
          if (!route) return Promise.reject(new Error('Unexpected inspection address'));
          route.searchParams.set('from', '1');
          route.searchParams.set('count', '1');
          return window.ecpdsMapViewer.readRecords(function (abort) {
            return fetch(route.href, { credentials: 'same-origin', cache: 'no-store', redirect: 'error',
              signal: abort, headers: { Accept: 'application/x-ndjson' } });
          }, signal);
        }
      });
      return;
    }
    var button = event.target.closest('.ecpds-inspect');
    if (!button || button.hidden || button.disabled) return;
    var format = window.ecpdsInspectionFormats && window.ecpdsInspectionFormats.forName(button.dataset.name || '');
    if (!format || !/^[0-9]+$/.test(button.dataset.transfer || '')) return;
    var path = (button.dataset.context || '') + '/do/transfer/destination/operations/' +
      encodeURIComponent(button.dataset.destination) + '/inspect/' +
      encodeURIComponent(button.dataset.transfer) + '/' + encodeURIComponent(format.id);
    var route = new URL(path, location.href);
    if (route.origin !== location.origin) return;
    trigger = button;
    if (window.ecpdsInspectorGuide) window.ecpdsInspectorGuide.remember(format);
    document.getElementById('gribInspectorName').textContent = button.dataset.name;
    document.getElementById('gribInspectorFormat').textContent = format.label;
    document.getElementById('gribInspectorCsvNotice').hidden = format.id !== 'csv';
    document.getElementById('gribInspectorNumberLabel').textContent =
      format.unit.charAt(0).toUpperCase() + format.unit.slice(1) + ' number';
    bootstrap.Modal.getOrCreateInstance(panel).show(button);
    if (!window.ecpdsGribInspector) {
      document.getElementById('gribInspectorStatus').textContent = 'Inspector could not be loaded.';
      return;
    }
    var selected = {
      format: format,
      label: button.dataset.name + ' · ' + format.label + ' server scanner',
      open: function (signal, from, count) {
        var url = new URL(route.href);
        url.searchParams.set('from', String(from));
        url.searchParams.set('count', String(count));
        var headers = { Accept: 'application/x-ndjson' };
        if (selected.etag) headers['If-Match'] = selected.etag;
        return fetch(url.href, { credentials: 'same-origin', cache: 'no-store',
          redirect: 'error', signal: signal, headers: headers });
      }
    };
    window.ecpdsGribInspector.startSource(selected);
  });
  panel.addEventListener('hide.bs.modal', function () {
    if (window.ecpdsGribInspector) window.ecpdsGribInspector.cancel();
  });
  document.getElementById('gribInspectorCancel').addEventListener('click', function () {
    document.getElementById('gribInspectorStatus').focus();
  });
  function restoreFocus() {
    if (!trigger || !trigger.isConnected) return;
    var dropdown = trigger.closest('.dropdown');
    var target = trigger.getClientRects().length ? trigger : dropdown && dropdown.querySelector('[data-bs-toggle="dropdown"]');
    if (target) target.focus();
  }
  panel.addEventListener('hidden.bs.modal', function () {
    var guide = document.getElementById('inspectorGuide');
    if (!guide || !guide.classList.contains('show')) restoreFocus();
  });
  document.addEventListener('hidden.bs.modal', function (event) {
    if (event.target.id === 'inspectorGuide') restoreFocus();
  });
}());
