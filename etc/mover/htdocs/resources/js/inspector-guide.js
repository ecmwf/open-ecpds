/*
 * Inspector Guide, shared by the Data Portal and the Monitor so that both show exactly the same Guide.
 *
 * The Guide itself is the fragment inspector-guide.html, served next to this script and fetched on first use. Any
 * element with the attribute data-inspector-guide opens it. The page tells which format the user inspected last with
 * ecpdsInspectorGuide.remember(format), and the Guide then opens on the tab of its family with its card highlighted.
 */
(function() {
  'use strict';
  if (window.ecpdsInspectorGuide) return;
  var script = document.currentScript;
  var fragment = script && script.src ? new URL('inspector-guide.html', script.src).href : '/js/inspector-guide.html';
  var loading = null;
  var lastFormat = null;

  function panel() {
    return document.getElementById('inspectorGuide');
  }
  function clearFocus() {
    panel().querySelectorAll('.guide-card-focus').forEach(function(card) {
      card.classList.remove('guide-card-focus', 'border-primary', 'border-2', 'shadow');
    });
  }
  function wire() {
    var guide = panel();
    guide.addEventListener('show.bs.modal', function() {
      clearFocus();
      if (!lastFormat) return;
      var tab = document.getElementById('guideTab' + lastFormat.family.charAt(0).toUpperCase() + lastFormat.family.slice(1));
      if (tab) bootstrap.Tab.getOrCreateInstance(tab).show();
      guide.querySelectorAll('.tab-pane .card-header strong').forEach(function(title) {
        var names = title.textContent.trim().split(/,\s*/);
        if (names.indexOf(lastFormat.label) < 0 && names.indexOf(lastFormat.label + 's') < 0) return;
        title.closest('.card').classList.add('guide-card-focus', 'border-primary', 'border-2', 'shadow');
      });
    });
    guide.addEventListener('shown.bs.modal', function() {
      var card = guide.querySelector('.guide-card-focus');
      if (card) card.scrollIntoView({ block: 'nearest' });
    });
  }
  function load() {
    if (panel()) return Promise.resolve();
    if (!loading) {
      loading = fetch(fragment, { credentials: 'same-origin', cache: 'no-cache' }).then(function(response) {
        if (!response.ok) throw new Error('Inspector Guide unavailable');
        return response.text();
      }).then(function(html) {
        var holder = document.createElement('div');
        holder.innerHTML = html;
        while (holder.firstChild) document.body.appendChild(holder.firstChild);
        wire();
      }).catch(function(error) { loading = null; throw error; });
    }
    return loading;
  }
  function open(trigger) {
    return load().then(function() {
      bootstrap.Modal.getOrCreateInstance(panel()).show(trigger);
    });
  }

  document.addEventListener('click', function(event) {
    var button = event.target.closest('[data-inspector-guide]');
    if (!button) return;
    event.preventDefault();
    open(button).catch(function() {
      button.title = 'The Inspector Guide could not be loaded';
    });
  });
  window.ecpdsInspectorGuide = {
    open: open,
    remember: function(format) { lastFormat = format; }
  };
}());
