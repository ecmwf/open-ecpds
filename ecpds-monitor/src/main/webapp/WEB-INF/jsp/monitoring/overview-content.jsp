<%@ page session="true" pageEncoding="UTF-8"%>
<%@ taglib uri="jakarta.tags.core" prefix="c"%>
<%@ taglib uri="jakarta.tags.functions" prefix="fn"%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt"%>
<%
    var messages = org.springframework.web.servlet.support.RequestContextUtils.findWebApplicationContext(request);
    request.setAttribute("dataTransferBase", messages.getMessage("datatransfer.basepath", null, "", request.getLocale()));
%>

<style>
/* Table layout */
table.pagelevel {
    border-collapse: collapse;
    font-size: 0.78rem;
}
table.toplevel {
    border-collapse: collapse;
    font-size: 0.78rem;
}
table.toplevel td.holder {
    vertical-align: top;
    border: 0;
    padding: 4px 6px;
}
table.toplevel td {
    border: 1px solid var(--bs-border-color);
    padding: 2px 4px;
    white-space: nowrap;
    text-align: center;
}
table.toplevel tr.titles td {
    background: var(--bs-secondary-bg);
    color: var(--bs-secondary-color);
    font-weight: 600;
    font-size: 0.72rem;
    text-align: center;
    padding: 3px 4px;
    text-transform: uppercase;
    letter-spacing: 0.03em;
    border: 1px solid var(--bs-border-color);
}
table.pagelevel tr.odd td  { background: var(--bs-body-bg); }
table.pagelevel tr.even td { background: var(--bs-tertiary-bg); }
table.pagelevel tr:hover td { background: var(--bs-primary-bg-subtle); }

</style>

<script>
function createAndSubmitDynamicForm(action,bcc,subject,body) {
        try{
                var form = document.createElement("form");
                form.setAttribute("target", "_parent");
                form.setAttribute("method", "post");
                form.setAttribute("enctype", "text/plain");
                form.setAttribute("action", action + '?from=' + escape('newops@ecmwf.int') + '&to=' + escape('operators@ecmwf.int') + '&bcc=' + bcc + '&subject=' + escape(subject) + '&body=' + body);
                document.body.appendChild(form);
                form.submit();
        }catch(e){
                showToast("Error: " + e, "danger");
        }
}

/* -- Horizontal / Vertical layout toggle --
   Horizontal: destinations split across multiple side-by-side sub-tables (default)
   Vertical  : all destinations in one single continuous table (same columns, no side-by-side split)
*/
(function() {
    var origHTML = null;

    function buildSingleTable() {
        var tables = Array.from(document.querySelectorAll('table.pagelevel'));
        if (!tables.length) return null;

        var newTable = document.createElement('table');
        newTable.className = 'pagelevel';

        /* Take the header row from the first sub-table */
        var firstTitle = tables[0].querySelector('tr.titles');
        if (firstTitle) newTable.appendChild(firstTitle.cloneNode(true));

        /* Collect all data rows (skip title rows) from every sub-table */
        var rowIndex = 0;
        tables.forEach(function(tbl) {
            Array.from(tbl.rows).forEach(function(row) {
                if (row.classList.contains('titles')) return;
                var clone = row.cloneNode(true);
                /* Re-apply alternating stripe so the merged table looks consistent */
                clone.className = (rowIndex % 2 === 0) ? 'even' : 'odd';
                rowIndex++;
                newTable.appendChild(clone);
            });
        });

        /* Append a footer title row identical to the header */
        if (firstTitle) newTable.appendChild(firstTitle.cloneNode(true));

        return newTable;
    }

    window.toggleMonitorLayout = function() {
        var toplevel = document.querySelector('table.toplevel');
        var btn      = document.getElementById('btnLayoutToggle');
        if (!toplevel || !btn) return;

        var isHoriz = !toplevel.dataset.vertical;

        if (isHoriz) {
            origHTML = toplevel.outerHTML;
            var vTable = buildSingleTable();
            if (!vTable) return;
            var wrapper = document.createElement('table');
            wrapper.className = 'toplevel';
            wrapper.dataset.vertical = '1';
            var tr = wrapper.insertRow();
            var td = tr.insertCell();
            td.className = 'holder';
            td.appendChild(vTable);
            toplevel.replaceWith(wrapper);
            btn.innerHTML = '<i class="bi bi-layout-sidebar-inset"></i> Split';
            localStorage.setItem('monLayout', 'v');
        } else {
            var tmp = document.createElement('div');
            tmp.innerHTML = origHTML;
            document.querySelector('table.toplevel').replaceWith(tmp.firstChild);
            btn.innerHTML = '<i class="bi bi-layout-three-columns"></i> Single';
            localStorage.setItem('monLayout', 'h');
        }
        /* Re-attach sort handlers to newly built table */
        if (window.attachSortHandlers) window.attachSortHandlers();
        if (window.applyProductLimit) window.applyProductLimit();
    };

    document.addEventListener('DOMContentLoaded', function() {
        if (localStorage.getItem('monLayout') === 'v') {
            window.toggleMonitorLayout();
        }
    });
})();

/* -- Column sort -- */
(function() {
    var sortCol = -1;
    var sortAsc = true;
    var DEST_COLS = 7;

    function getCellKey(row, col) {
        var cell = row.cells[col];
        if (!cell) return '';
        switch (col) {
            case 0: /* Host ? text */
            case 1: /* Dest ? text */
                return (cell.querySelector('a') || cell).innerText.trim().toLowerCase();
            case 2: /* Outs ? numeric; badge = count, check icon = 0 */
                var badge = cell.querySelector('.badge');
                return badge ? (parseInt(badge.innerText, 10) || 0) : 0;
            case 3: /* Q'd ? numeric */
                return parseInt(cell.innerText.trim(), 10) || 0;
            case 4: /* Last Tr ? use <a title> for full datetime, "None" sorts last */
            case 5: /* Last Er ? same */
                var a = cell.querySelector('a');
                return a ? (a.title || 'ZZZ') : 'ZZZ';
            case 6: /* OV - sort by severity: green(bs0) < yellow(bs1) < red(bs2) < unknown(bs3) < disabled */
                var dot = cell.querySelector('.mon-dot');
                if (!dot) return 99;
                var mbs = dot.className.match(/mon-dot-bs(\d+)/);
                if (mbs) return parseInt(mbs[1], 10);
                return 99; /* mon-dot-0 = OV disabled, sort last */
            default:
                return cell.innerText.trim().toLowerCase();
        }
    }

    function sortTable(col) {
        if (sortCol === col) { sortAsc = !sortAsc; } else { sortCol = col; sortAsc = true; }

        /* Collect data rows and remember how many are in each sub-table */
        var tables   = Array.from(document.querySelectorAll('table.pagelevel'));
        var sizes    = tables.map(function(t) {
            return Array.from(t.rows).filter(function(r) { return !r.classList.contains('titles'); }).length;
        });
        var allRows  = [];
        tables.forEach(function(t) {
            Array.from(t.rows).forEach(function(r) {
                if (!r.classList.contains('titles')) allRows.push(r);
            });
        });

        /* Sort */
        allRows.sort(function(a, b) {
            var ka = getCellKey(a, col), kb = getCellKey(b, col);
            var cmp = (typeof ka === 'number' && typeof kb === 'number')
                ? ka - kb
                : (ka < kb ? -1 : ka > kb ? 1 : 0);
            return sortAsc ? cmp : -cmp;
        });

        /* Redistribute rows back into their sub-tables, maintaining split sizes */
        var idx = 0;
        tables.forEach(function(tbl, ti) {
            /* Remove existing data rows ? use r.remove() so it works whether the row's
               parent is <table> (DOM-built, single mode) or implicit <tbody> (HTML-parsed, split mode) */
            Array.from(tbl.rows).forEach(function(r) {
                if (!r.classList.contains('titles')) r.remove();
            });
            /* Find footer title row (last .titles) to insert before it */
            var titleRows = tbl.querySelectorAll('tr.titles');
            var footer    = titleRows.length > 1 ? titleRows[titleRows.length - 1] : null;
            var count     = sizes[ti];
            for (var i = 0; i < count && idx < allRows.length; i++, idx++) {
                var row = allRows[idx];
                row.className = (i % 2 === 0) ? 'odd' : 'even';
                /* footer.before(row) works regardless of whether rows sit in <tbody> or <table> */
                if (footer) { footer.before(row); } else { tbl.appendChild(row); }
            }
        });

        /* Update sort indicators on every title row */
        tables.forEach(function(tbl) {
            tbl.querySelectorAll('tr.titles').forEach(function(titleRow) {
                Array.from(titleRow.cells).slice(0, DEST_COLS).forEach(function(td, i) {
                    var ind = td.querySelector('.sort-ind');
                    if (ind) ind.remove();
                    if (i === col) {
                        var sp = document.createElement('span');
                        sp.className = 'sort-ind';
                        sp.style.fontSize = '0.65rem';
                        sp.innerHTML = sortAsc ? ' &#9650;' : ' &#9660;';
                        td.appendChild(sp);
                    }
                });
            });
        });
    }

    window.attachSortHandlers = function() {
        document.querySelectorAll('table.pagelevel tr.titles').forEach(function(titleRow) {
            Array.from(titleRow.cells).slice(0, DEST_COLS).forEach(function(td, i) {
                td.style.cursor = 'pointer';
                td.title = (td.getAttribute('title') || '') + (td.getAttribute('title') ? ' - ' : '') + 'Click to sort';
                td.onclick = function() { sortTable(i); };
            });
        });
    };

    document.addEventListener('DOMContentLoaded', window.attachSortHandlers);
})();

/* -- Products per line -- */
(function() {
    var _saved = localStorage.getItem('monProductsLimit') || 'auto';

    function _computeAutoLimit() {
        var vw = window.innerWidth;
        /* Measure fixed dest columns from first data row */
        var fixedW = 320, pairW = 28;
        var row = document.querySelector('table.pagelevel tr:not(.titles)');
        if (row) {
            var f = 0;
            Array.from(row.cells).forEach(function(c) {
                if (!c.hasAttribute('data-prod-idx')) f += c.offsetWidth || 0;
            });
            if (f > 0) fixedW = f;
            var p0 = row.querySelectorAll('[data-prod-idx="0"]');
            var pw = 0;
            p0.forEach(function(c) { pw += c.offsetWidth || 0; });
            if (pw > 0) pairW = pw;
        }
        return Math.max(1, Math.floor((vw - fixedW - 20) / pairW));
    }

    window.applyProductLimit = function() {
        var val = localStorage.getItem('monProductsLimit') || 'auto';
        var limit;
        if (val === 'auto') {
            limit = _computeAutoLimit();
        } else if (val === 'all') {
            limit = 9999;
        } else {
            limit = parseInt(val, 10) || 9999;
        }
        document.querySelectorAll('[data-prod-idx]').forEach(function(el) {
            var idx = parseInt(el.getAttribute('data-prod-idx'), 10);
            el.style.display = (idx < limit) ? '' : 'none';
        });
        /* Update button label */
        var btn = document.getElementById('btnProductsLimit');
        if (btn) {
            var label = (val === 'auto') ? 'Auto' : (val === 'all') ? 'All' : val;
            btn.innerHTML = '<i class="bi bi-table"></i> Products: ' + label;
        }
        /* Highlight active chip */
        document.querySelectorAll('#productLimitPanel [data-plimit]').forEach(function(chip) {
            chip.classList.toggle('selected', chip.getAttribute('data-plimit') === val);
        });
    };

    window.setProductLimit = function(val) {
        localStorage.setItem('monProductsLimit', String(val));
        window.applyProductLimit();
        document.getElementById('productLimitPanel').style.display = 'none';
    };

    window.toggleProductLimitPanel = function() {
        var panel = document.getElementById('productLimitPanel');
        var btn = document.getElementById('btnProductsLimit');
        if (panel.style.display === 'block') { panel.style.display = 'none'; return; }
        if (panel.parentElement !== document.body) { document.body.appendChild(panel); }
        panel.style.position = 'absolute';
        panel.style.zIndex = '9999';
        panel.style.visibility = 'hidden';
        panel.style.display = 'block';
        var pw = panel.offsetWidth;
        panel.style.display = 'none';
        panel.style.visibility = '';
        var r = btn.getBoundingClientRect();
        var sy = window.pageYOffset || document.documentElement.scrollTop;
        var sx = window.pageXOffset || document.documentElement.scrollLeft;
        panel.style.top  = (r.bottom + sy + 4) + 'px';
        panel.style.left = Math.max(sx, r.right + sx - pw) + 'px';
        panel.style.right = 'auto';
        panel.style.display = 'block';
    };

    document.addEventListener('DOMContentLoaded', function() {
        var savedLimit = localStorage.getItem('monProductsLimit') || 'auto';
        window.applyProductLimit();
        if (savedLimit === 'auto') {
            /* Re-measure after layout is complete */
            requestAnimationFrame(function() { requestAnimationFrame(function() { window.applyProductLimit(); }); });
        }
    });

    /* Re-apply on resize when in auto mode */
    window.addEventListener('resize', function() {
        if ((localStorage.getItem('monProductsLimit') || 'auto') === 'auto') {
            window.applyProductLimit();
        }
    });

    /* Close panel on outside click */
    document.addEventListener('click', function(e) {
        var panel = document.getElementById('productLimitPanel');
        var btn   = document.getElementById('btnProductsLimit');
        if (panel && panel.style.display === 'block'
                && !panel.contains(e.target) && btn && !btn.contains(e.target)) {
            panel.style.display = 'none';
        }
    });
})();
</script>

<jsp:include page="/WEB-INF/jsp/monitoring/overview-reload.jsp" />

<div class="d-flex flex-wrap align-items-center gap-1 mb-2 py-1 px-1" style="border-bottom:1px solid var(--bs-border-color); font-size:0.82rem;">

  <jsp:include page="/WEB-INF/jsp/monitoring/overview-filter.jsp" />

  <span class="text-muted px-1">|</span>

  <a class="btn btn-sm btn-outline-secondary" href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination"
     title="Go to the List of Destinations">
    <i class="bi bi-diagram-3"></i> Destinations
  </a>
  <a class="btn btn-sm btn-outline-secondary" href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/host"
     title="Go to the List of Hosts">
    <i class="bi bi-hdd-network"></i> Transfer Hosts
  </a>

  <span class="text-muted px-1">|</span>

  <a class="btn btn-sm btn-outline-secondary"
     href="?type=9|10|11|12|13|14|15|16|17|19|21|22|24|25|26|28|29|30&status=&network=&"
     title="Filter only Dissemination Destinations">
    <i class="bi bi-broadcast"></i> Dissemination
  </a>
  <a class="btn btn-sm btn-outline-secondary"
     href="?type=0|1|2|3|4|5|6|7|8|18|20|21|22|23|27&status=&network=&"
     title="Filter only Acquisition Destinations">
    <i class="bi bi-cloud-download"></i> Acquisition
  </a>

  <span class="text-muted px-1">|</span>

  <form action="<c:out value='${pageContext.request.contextPath}'/>/do/monitoring" method="get" class="d-flex align-items-center gap-0 mb-0">
    <div class="input-group input-group-sm" style="width:210px;">
      <span class="input-group-text" title="Filter by product name. Comma-separate multiple patterns; use * or ? as wildcards; prefix a token with ! or - to exclude it (e.g. *ERA5T*, !*TEST*)"><i class="bi bi-box"></i></span>
      <input type="text" name="application" id="productNameInput" class="form-control"
             placeholder="Product name"
             list="productNameList"
             autocomplete="off"
             value="<c:out value='${param.application != null ? param.application : ""}'/>"/>
      <button type="submit" class="btn btn-primary" title="Apply product filter">
        <i class="bi bi-search"></i>
      </button>
    </div>
    <datalist id="productNameList"></datalist>
  </form>

  <div style="position:relative; display:inline-block;">
    <button id="btnManageProducts" type="button" class="btn btn-sm btn-outline-secondary"
            onclick="toggleProductPickerPanel()"
            title="Pick which products to show or discard">
      <i class="bi bi-ui-checks"></i> Products
    </button>
    <div id="productPickerPanel" style="position:absolute; z-index:9999; min-width:280px; max-width:460px;
                                    background:var(--bs-tertiary-bg,#e9ecef); border:1px solid var(--bs-border-color); border-top:3px solid var(--bs-primary,#0d6efd); border-radius:0 0 8px 8px;
                                    box-shadow:0 8px 28px rgba(0,0,0,0.18),0 2px 6px rgba(0,0,0,0.10); padding:12px 14px 10px; display:none;">
      <div class="mb-2" style="font-size:0.78rem; color:var(--bs-body-color);">
        <i class="bi bi-info-circle me-1 text-muted"></i>
        Click a product to toggle it. <span style="color:#155724;">Green</span> = shown,
        <span class="text-muted" style="text-decoration:line-through;">struck-through</span> = discarded.
      </div>
      <div class="d-flex flex-wrap gap-1 mb-1" id="productPickerChips" style="max-height:260px; overflow:auto;"></div>
      <div class="d-flex gap-2 mt-2" style="border-top:1px solid var(--bs-border-color); padding-top:8px;">
        <button type="button" class="btn btn-sm btn-outline-secondary" onclick="productPickerSelectAll(true)">Show All</button>
        <button type="button" class="btn btn-sm btn-outline-secondary" onclick="productPickerSelectAll(false)">Discard All</button>
        <button type="button" class="btn btn-sm btn-primary ms-auto" onclick="applyProductPicker()">
          <i class="bi bi-check2 me-1"></i>Apply
        </button>
      </div>
    </div>
  </div>

  <div id="allProductNamesData" style="display:none;">
    <c:forEach var="pn" items="${reqData.allProductNames}">
    <span class="all-product-name" data-name="<c:out value="${pn}" />"></span>
    </c:forEach>
  </div>

  <script>
  (function() {
    var seen = {}, names = [], dl = document.getElementById('productNameList');
    document.querySelectorAll('#allProductNamesData .all-product-name').forEach(function(el) {
      var p = el.getAttribute('data-name');
      if (p && !seen[p]) { seen[p] = true; names.push(p); var o = document.createElement('option'); o.value = p; dl.appendChild(o); }
    });
    names.sort(function(a, b) { return a.localeCompare(b); });

    /* Parse the current filter value into: literal exclude tokens matching known products (managed by
       the picker), and everything else (wildcard/include tokens, left untouched by the picker). */
    function parseFilter() {
      var raw = document.getElementById('productNameInput').value || '';
      var hiddenSet = {}, otherTokens = [];
      raw.split(',').forEach(function(rawToken) {
        var token = rawToken.trim();
        if (!token) return;
        var exclude = false, name = token;
        if (token.charAt(0) === '!' || token.charAt(0) === '-') {
          exclude = true; name = token.substring(1).trim();
        } else if (/^no-/i.test(token)) {
          exclude = true; name = token.substring(3).trim();
        }
        var isKnownLiteral = exclude && name.indexOf('*') === -1 && name.indexOf('?') === -1
          && names.some(function(n) { return n.toLowerCase() === name.toLowerCase(); });
        if (isKnownLiteral) {
          hiddenSet[name.toLowerCase()] = true;
        } else {
          otherTokens.push(token);
        }
      });
      return { hidden: hiddenSet, other: otherTokens };
    }

    function renderChips() {
      var state = parseFilter();
      var container = document.getElementById('productPickerChips');
      container.innerHTML = '';
      names.forEach(function(name) {
        var chip = document.createElement('span');
        chip.className = 'hdr-chip' + (state.hidden[name.toLowerCase()] ? '' : ' selected');
        chip.setAttribute('data-product', name);
        chip.textContent = name;
        chip.onclick = function() { chip.classList.toggle('selected'); };
        container.appendChild(chip);
      });
    }

    window.toggleProductPickerPanel = function() {
      var panel = document.getElementById('productPickerPanel');
      var btn = document.getElementById('btnManageProducts');
      if (panel.style.display === 'block') { panel.style.display = 'none'; return; }
      renderChips();
      if (panel.parentElement !== document.body) { document.body.appendChild(panel); }
      panel.style.position = 'absolute';
      panel.style.zIndex = '9999';
      panel.style.visibility = 'hidden';
      panel.style.display = 'block';
      var pw = panel.offsetWidth;
      panel.style.display = 'none';
      panel.style.visibility = '';
      var r = btn.getBoundingClientRect();
      var sy = window.pageYOffset || document.documentElement.scrollTop;
      var sx = window.pageXOffset || document.documentElement.scrollLeft;
      panel.style.top = (r.bottom + sy + 4) + 'px';
      panel.style.left = Math.max(sx, r.right + sx - pw) + 'px';
      panel.style.right = 'auto';
      panel.style.display = 'block';
    };

    window.productPickerSelectAll = function(shown) {
      document.querySelectorAll('#productPickerChips .hdr-chip').forEach(function(chip) {
        chip.classList.toggle('selected', shown);
      });
    };

    window.applyProductPicker = function() {
      var state = parseFilter();
      var hidden = [];
      document.querySelectorAll('#productPickerChips .hdr-chip').forEach(function(chip) {
        if (!chip.classList.contains('selected')) { hidden.push('!' + chip.getAttribute('data-product')); }
      });
      var tokens = state.other.concat(hidden);
      var input = document.getElementById('productNameInput');
      input.value = tokens.join(', ');
      input.form.submit();
    };

    document.addEventListener('click', function(e) {
      var panel = document.getElementById('productPickerPanel');
      var btn = document.getElementById('btnManageProducts');
      if (panel && panel.style.display === 'block'
          && !panel.contains(e.target) && btn && !btn.contains(e.target)) {
        panel.style.display = 'none';
      }
    });
  })();
  </script>


  <div style="position:relative; display:inline-block;">
    <button id="btnLegend" class="btn btn-sm btn-outline-secondary"
            onclick="toggleLegendPanel()"
            title="Show colour coding legend for this page">
      <i class="bi bi-palette"></i> Legend
    </button>
    <div id="legendPanel" class="ecpds-help-panel" style="position:absolute; z-index:9999; box-shadow:0 8px 28px rgba(0,0,0,0.18),0 2px 6px rgba(0,0,0,0.10); display:none;">
      <div class="fw-semibold mb-3" style="font-size:0.82rem; color:var(--bs-body-color); border-bottom:1px solid var(--bs-border-color); padding-bottom:6px;">
        <i class="bi bi-palette me-1 text-muted"></i>Colour Legend
      </div>
      <div class="d-flex gap-4 align-items-start">

        <%-- Arrival (a) / Transfer (t) shared colour scale --%>
        <div>
          <div style="font-size:0.7rem; font-weight:700; text-transform:uppercase; letter-spacing:.05em; color:var(--bs-secondary-color); margin-bottom:6px;">
            Arrival &amp; Transfer status
          </div>
          <table style="font-size:0.76rem; border-collapse:collapse;">
            <thead>
              <tr>
                <th style="font-weight:600; padding:0 8px 4px 0; color:var(--bs-body-color); text-align:center;">Color</th>
                <th style="font-weight:600; padding:0 12px 4px 0; color:var(--bs-body-color);">Arrival (<a class="mon-letter mon-letter-s2" style="text-decoration:none;">a</a>)</th>
                <th style="font-weight:600; padding:0 0 4px 0; color:var(--bs-body-color);">Transfer (<a class="mon-letter mon-letter-s2" style="text-decoration:none;">t</a>)</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td style="padding:2px 8px 2px 0; text-align:center;">
                  <a class="mon-letter mon-letter-s0 me-1" style="text-decoration:none;">a</a><a class="mon-letter mon-letter-s0" style="text-decoration:none;">t</a>
                </td>
                <td style="padding:2px 12px 2px 0; color:var(--bs-body-color);">No data yet</td>
                <td style="padding:2px 0; color:var(--bs-body-color);">No data yet</td>
              </tr>
              <tr>
                <td style="padding:2px 8px 2px 0; text-align:center;">
                  <a class="mon-letter mon-letter-s1 me-1" style="text-decoration:none;">a</a><a class="mon-letter mon-letter-s1" style="text-decoration:none;">t</a>
                </td>
                <td style="padding:2px 12px 2px 0;">&gt;75 min ahead of schedule</td>
                <td style="padding:2px 0;">Transferred before target time</td>
              </tr>
              <tr>
                <td style="padding:2px 8px 2px 0; text-align:center;">
                  <a class="mon-letter mon-letter-s2 me-1" style="text-decoration:none;">a</a><a class="mon-letter mon-letter-s2" style="text-decoration:none;">t</a>
                </td>
                <td style="padding:2px 12px 2px 0;">Before predicted time (on time)</td>
                <td style="padding:2px 0;">Before predicted time (on time)</td>
              </tr>
              <tr>
                <td style="padding:2px 8px 2px 0; text-align:center;">
                  <a class="mon-letter mon-letter-s3 me-1" style="text-decoration:none;">a</a><a class="mon-letter mon-letter-s3" style="text-decoration:none;">t</a>
                </td>
                <td style="padding:2px 12px 2px 0;">Behind prediction, &gt;40 min ahead</td>
                <td style="padding:2px 0;">Slightly late (within 2x predicted range)</td>
              </tr>
              <tr>
                <td style="padding:2px 8px 2px 0; text-align:center;">
                  <a class="mon-letter mon-letter-s4 me-1" style="text-decoration:none;">a</a><a class="mon-letter mon-letter-s4" style="text-decoration:none;">t</a>
                </td>
                <td style="padding:2px 12px 2px 0;">25-40 min ahead of schedule (late)</td>
                <td style="padding:2px 0;">Late (beyond 2x predicted range)</td>
              </tr>
              <tr>
                <td style="padding:2px 8px 2px 0; text-align:center;">
                  <a class="mon-letter mon-letter-s5 me-1" style="text-decoration:none;">a</a><a class="mon-letter mon-letter-s5" style="text-decoration:none;">t</a>
                </td>
                <td style="padding:2px 12px 2px 0;">10-25 min ahead of schedule (very late)</td>
                <td style="padding:2px 0;">Very late (beyond 4x predicted range)</td>
              </tr>
              <tr>
                <td style="padding:2px 8px 2px 0; text-align:center;">
                  <a class="mon-letter mon-letter-s6 me-1" style="text-decoration:none;">a</a><a class="mon-letter mon-letter-s6" style="text-decoration:none;">t</a>
                </td>
                <td style="padding:2px 12px 2px 0;">&lt;10 min ahead / overdue (critical)</td>
                <td style="padding:2px 0;">Critical (beyond 6x predicted range)</td>
              </tr>
            </tbody>
          </table>
        </div>

        <%-- Right column: Product Generation + OV --%>
        <div>
          <div style="font-size:0.7rem; font-weight:700; text-transform:uppercase; letter-spacing:.05em; color:var(--bs-secondary-color); margin-bottom:6px;">
            Product Generation
          </div>
          <table style="font-size:0.76rem; border-collapse:collapse; margin-bottom:12px;">
            <tr>
              <td style="padding:2px 8px 2px 0;"><span class="mon-dot mon-dot-0"></span></td>
              <td style="color:var(--bs-body-color);">No data / pending</td>
            </tr>
            <tr>
              <td style="padding:2px 8px 2px 0;"><span class="mon-dot mon-dot-1"></span></td>
              <td>Received &gt;30 min ahead of schedule</td>
            </tr>
            <tr>
              <td style="padding:2px 8px 2px 0;"><span class="mon-dot mon-dot-2"></span></td>
              <td>Received 15-30 min ahead of schedule</td>
            </tr>
            <tr>
              <td style="padding:2px 8px 2px 0;"><span class="mon-dot mon-dot-3"></span></td>
              <td>Received 0-15 min ahead of schedule</td>
            </tr>
            <tr>
              <td style="padding:2px 8px 2px 0;"><span class="mon-dot mon-dot-4"></span></td>
              <td>Slightly late (&le;15 min) or still generating</td>
            </tr>
            <tr>
              <td style="padding:2px 8px 2px 0;"><span class="mon-dot mon-dot-5"></span></td>
              <td>Not received / overdue (&gt;15 min late)</td>
            </tr>
            <tr>
              <td style="padding:2px 8px 2px 0;"><span class="mon-dot mon-dot-6"></span></td>
              <td>Transitional / other status</td>
            </tr>
          </table>

          <div style="font-size:0.7rem; font-weight:700; text-transform:uppercase; letter-spacing:.05em; color:var(--bs-secondary-color); margin-bottom:6px;">
            OV Status
          </div>
          <table style="font-size:0.76rem; border-collapse:collapse;">
            <tr>
              <td style="padding:2px 8px 2px 0;"><span class="mon-dot mon-dot-0"></span></td>
              <td style="color:var(--bs-body-color);">Disabled / not configured</td>
            </tr>
            <tr>
              <td style="padding:2px 8px 2px 0;"><span class="mon-dot mon-dot-bs0"></span></td>
              <td>OK / Success</td>
            </tr>
            <tr>
              <td style="padding:2px 8px 2px 0;"><span class="mon-dot mon-dot-bs1"></span></td>
              <td>Warning</td>
            </tr>
            <tr>
              <td style="padding:2px 8px 2px 0;"><span class="mon-dot mon-dot-bs2"></span></td>
              <td>Critical</td>
            </tr>
            <tr>
              <td style="padding:2px 8px 2px 0;"><span class="mon-dot mon-dot-bs3"></span></td>
              <td>Unknown</td>
            </tr>
          </table>
        </div>

      </div>
    </div>
  </div>

  <span class="text-muted px-1">|</span>

  <div style="position:relative; display:inline-block;">
    <button id="btnHeaderCols" class="btn btn-sm btn-outline-secondary"
            onclick="toggleHeaderColPanel()"
            title="Set number of product columns per row in the header">
      <i class="bi bi-grid"></i> Cols
    </button>
    <div id="headerColPanel" style="position:absolute; z-index:9999; min-width:260px;
                                    background:var(--bs-tertiary-bg,#e9ecef); border:1px solid var(--bs-border-color); border-top:3px solid var(--bs-primary,#0d6efd); border-radius:0 0 8px 8px;
                                    box-shadow:0 8px 28px rgba(0,0,0,0.18),0 2px 6px rgba(0,0,0,0.10); padding:12px 14px 10px; display:none;">
      <div class="mb-2" style="font-size:0.78rem; color:var(--bs-body-color);">
        <i class="bi bi-info-circle me-1 text-muted"></i>
        Product pills per row. <strong>Auto</strong> fits your screen width.
      </div>
      <div class="d-flex flex-wrap gap-1 mb-1" id="headerColChips">
        <span class="hdr-chip" data-hcol="auto"  onclick="setHeaderCols('auto')">Auto</span>
        <span class="hdr-chip" data-hcol="5"     onclick="setHeaderCols(5)">5</span>
        <span class="hdr-chip" data-hcol="8"     onclick="setHeaderCols(8)">8</span>
        <span class="hdr-chip" data-hcol="10"    onclick="setHeaderCols(10)">10</span>
        <span class="hdr-chip" data-hcol="15"    onclick="setHeaderCols(15)">15</span>
        <span class="hdr-chip" data-hcol="20"    onclick="setHeaderCols(20)">20</span>
        <span class="hdr-chip" data-hcol="all"   onclick="setHeaderCols('all')">All</span>
      </div>
      <div style="border-top:1px solid var(--bs-border-color); margin:8px 0 4px; padding-top:8px;">
        <div class="mb-1" style="font-size:0.72rem; color:var(--bs-secondary-color); font-weight:700; text-transform:uppercase; letter-spacing:.05em;">
          <i class="bi bi-sort-down-alt me-1"></i>Sort by
        </div>
        <div class="d-flex flex-wrap gap-1" id="headerSortChips">
          <span class="hdr-chip" data-hsort="natural"    onclick="setHeaderSort('natural')">Natural</span>
          <span class="hdr-chip" data-hsort="product"    onclick="setHeaderSort('product')">Name</span>
          <span class="hdr-chip" data-hsort="time"       onclick="setHeaderSort('time')">Time</span>
          <span class="hdr-chip" data-hsort="scheduled"  onclick="setHeaderSort('scheduled')">Scheduled</span>
          <span class="hdr-chip" data-hsort="lastupdate" onclick="setHeaderSort('lastupdate')">Last update</span>
          <span class="hdr-chip" data-hsort="arrival"    onclick="setHeaderSort('arrival')">Arrival</span>
          <span class="hdr-chip" data-hsort="status"     onclick="setHeaderSort('status')">Status</span>
        </div>
      </div>
    </div>
  </div>

  <span class="text-muted px-1">|</span>

  <button id="btnLayoutToggle" class="btn btn-sm btn-outline-secondary"
          onclick="toggleMonitorLayout()"
          title="Single: all rows in one table. Split: split into side-by-side tables.">
    <i class="bi bi-layout-three-columns"></i> Single
  </button>

  <div style="position:relative; display:inline-block;">
    <button id="btnProductsLimit" class="btn btn-sm btn-outline-secondary"
            onclick="toggleProductLimitPanel()"
            title="Set maximum number of product columns shown per line">
      <i class="bi bi-table"></i> Products
    </button>
    <div id="productLimitPanel" class="filter-panel" style="min-width:260px;">
      <div class="mb-2" style="font-size:0.78rem; color:var(--bs-body-color);">
        <i class="bi bi-info-circle me-1 text-muted"></i>
        Max product columns per line. <strong>Auto</strong> fits your screen width.
      </div>
      <div class="d-flex flex-wrap gap-1 mb-2">
        <div class="filter-chip" data-plimit="auto" onclick="setProductLimit('auto')">Auto</div>
        <c:if test="${fn:length(reqData.productWindow) >= 3}">
          <div class="filter-chip" data-plimit="3"  onclick="setProductLimit(3)">3</div>
        </c:if>
        <c:if test="${fn:length(reqData.productWindow) >= 5}">
          <div class="filter-chip" data-plimit="5"  onclick="setProductLimit(5)">5</div>
        </c:if>
        <c:if test="${fn:length(reqData.productWindow) >= 8}">
          <div class="filter-chip" data-plimit="8"  onclick="setProductLimit(8)">8</div>
        </c:if>
        <c:if test="${fn:length(reqData.productWindow) >= 10}">
          <div class="filter-chip" data-plimit="10" onclick="setProductLimit(10)">10</div>
        </c:if>
        <c:if test="${fn:length(reqData.productWindow) >= 15}">
          <div class="filter-chip" data-plimit="15" onclick="setProductLimit(15)">15</div>
        </c:if>
        <div class="filter-chip" data-plimit="all"  onclick="setProductLimit('all')">All (${fn:length(reqData.productWindow)})</div>
      </div>
    </div>
  </div>

  <span class="text-muted ms-auto" style="font-size:0.75rem; white-space:nowrap;" title="All times displayed on this page are in Coordinated Universal Time (UTC)">
    <i class="bi bi-clock"></i> All times UTC
  </span>

</div>

<table class="toplevel">
	<tr>
		<td class="holder">
		<table class="pagelevel">
			<tr class="titles">
				<jsp:include page="/WEB-INF/jsp/monitoring/overview-destination-titles.jsp" />
				<jsp:include page="/WEB-INF/jsp/monitoring/overview-product-titles.jsp" />
			</tr>

			<% boolean odd = false;	%>

			<c:forEach var="d" items="${reqData.destinations}"
				varStatus="fStatus">
				<c:set var="destStatus" value="${reqData.status[d.name]}" />

				<% odd = !odd; %>

				<tr class='<%=(odd?"odd":"even")%>'>

					<td><c:set var="primaryHost" value="${destStatus.primaryHost}" />
					<a
						title="<c:out value='${primaryHost.networkName}'/>: (P:<c:out value='${primaryHost.name}'/>,C:<c:out value='${destStatus.currentlyUsedHostName}'/>)"
						href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/host/<c:out value='${primaryHost.name}'/>"><c:out value="${primaryHost.networkCode}"/></a><c:if test="${not destStatus.usingPrimaryHost}">*</c:if></td>

					<td style="text-align: right;"><c:if test="${destStatus.queueSize > 0}">
						<c:set var="statusFilter" value="WAIT" />
					</c:if> <c:if test="${destStatus.queueSize == 0}">
						<c:set var="statusFilter" value="DONE" />
					</c:if> <a style="font-weight:bold" href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination/<c:out value='${d.name}'/>?status=${statusFilter}&amp;dataStream=All&amp;disseminationStream=All&amp;fileNameSearch=&amp;date=<fmt:formatDate value='${monSesForm.updated}' pattern='yyyy-MM-dd'/>"
						title="<c:out value='${d.comment}'/>"><c:out value="${d.name}"/></a></td>

					<td><c:if test="${destStatus.badDataTransfersSize gt 0}">
						<a href="<c:out value='${pageContext.request.contextPath}'/>/do/monitoring/unsuccessful/<c:out value='${d.name}'/>"
						   title="<c:out value='${d.name}'/>: ${destStatus.badDataTransfersSize} outstanding transfer(s)">
						   <span class="badge rounded-pill bg-danger" style="font-size:0.68rem;">${destStatus.badDataTransfersSize}</span>
						</a>
					</c:if><c:if test="${destStatus.badDataTransfersSize == 0}">
						<i class="bi bi-check2 text-success" style="font-size:0.85rem;"
						   title="<c:out value='${d.name}'/>: no outstanding transfers"></i>
					</c:if></td>

					<td>${destStatus.queueSize}</td>

					<td><c:set var="transL" value="${d.lastTransfer}" /> <c:if
						test="${not empty transL}">
						<c:catch>
							<a title="<c:out value='${transL.realFinishTime}'/>"
								href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/data/<c:out value='${transL.id}'/>"><fmt:formatDate value="${transL.realFinishTime}" pattern="HH:mm" /></a>
						</c:catch>
					</c:if> <c:if test="${empty transL}">
						<i>None</i>
					</c:if></td>

					<td><c:set var="transE" value="${d.lastError}" /> <c:if
						test="${not empty transE}">
						<c:catch>
							<a title="<c:out value='${transE.failedTime}'/>"
								href="<c:out value='${pageContext.request.contextPath}'/><c:out value='${dataTransferBase}'/>/<c:out value='${transE.id}'/>"><fmt:formatDate value="${transE.failedTime}" pattern="HH:mm" /></a>
						</c:catch>
					</c:if> <c:if test="${empty transE}">
						<i>None</i>
					</c:if></td>

					<td><c:choose>
						<c:when test="${empty destStatus.bigSisterStatusComment}">
							<span class="mon-dot mon-dot-0" title="OV disabled"></span>
						</c:when>
						<c:otherwise>
							<span class="mon-dot mon-dot-bs<c:out value='${destStatus.bigSisterStatus}'/>" title="OV Status: <c:out value='${destStatus.bigSisterStatusComment}'/>"></span>
						</c:otherwise>
					</c:choose></td>

					<!-- End Destination Info -->

					<!-- Per Product Info -->

					<c:forEach var="productStatus" items="${reqData.productWindow}" varStatus="pIdx">

						<c:set var="key"
							value="${d.name}@${productStatus.product}@${productStatus.time}" />
						<c:set var="status" value="${reqData.status[key]}" />

						<c:if test="${not empty status}">
							<c:set var="genStatus" value="${status.generationStatus}" />
							<c:set var="arrStatus" value="${status.arrivalStatus}" />
							<c:set var="tranStatus" value="${status.realTimeTransferStatus}" />

							<c:if test="${genStatus == '1'}">
							<td data-prod-idx="${pIdx.index}"><a class="mon-letter mon-letter-s${arrStatus lt 0 ? '0' : arrStatus}"
								href="<c:out value='${pageContext.request.contextPath}'/>/do/monitoring/arrival/<c:out value='${d.name}'/>/<c:out value='${productStatus.product}'/>/<c:out value='${productStatus.time}'/>?date=<fmt:formatDate value='${productStatus.productTime}' pattern='yyyy-MM-dd'/>"
								title="<c:out value='${d.name}'/>: <c:out value='${productStatus.time}'/>-<c:out value='${productStatus.product}'/> Arrival">a</a></td>
							<td data-prod-idx="${pIdx.index}"><a class="mon-letter mon-letter-s${tranStatus lt 0 ? '0' : tranStatus}"
								href="<c:out value='${pageContext.request.contextPath}'/>/do/monitoring/transfer/<c:out value='${d.name}'/>/<c:out value='${productStatus.product}'/>/<c:out value='${productStatus.time}'/>?date=<fmt:formatDate value='${productStatus.productTime}' pattern='yyyy-MM-dd'/>"
								title="<c:out value='${d.name}'/>: <c:out value='${productStatus.time}'/>-<c:out value='${productStatus.product}'/> Transfer">t</a></td>
							</c:if>
							<c:if test="${genStatus != '1'}">
								<td data-prod-idx="${pIdx.index}">&nbsp;</td>
								<td data-prod-idx="${pIdx.index}">&nbsp;</td>
							</c:if>
						</c:if>
						<c:if test="${empty status}">
							<td data-prod-idx="${pIdx.index}">&nbsp;</td>
							<td data-prod-idx="${pIdx.index}">&nbsp;</td>
						</c:if>

					</c:forEach>


					<!-- End of Per Product Info -->


				</tr>

				<c:if test="${(fStatus.index % reqData.stepsPerColumn) == (reqData.stepsPerColumn - 1) && not fStatus.last}">
					<tr class="titles">
						<jsp:include page="/WEB-INF/jsp/monitoring/overview-destination-titles.jsp" />
						<jsp:include page="/WEB-INF/jsp/monitoring/overview-product-titles.jsp" />
					</tr>
		</table>
		</td>

		<td class="holder">
		<table class="pagelevel">
			<tr class="titles">
				<jsp:include page="/WEB-INF/jsp/monitoring/overview-destination-titles.jsp" />
				<jsp:include page="/WEB-INF/jsp/monitoring/overview-product-titles.jsp" />
			</tr>
			</c:if>

			</c:forEach>


			<tr class="titles">
				<jsp:include page="/WEB-INF/jsp/monitoring/overview-destination-titles.jsp" />
				<jsp:include page="/WEB-INF/jsp/monitoring/overview-product-titles.jsp" />
			</tr>
		</table>

		</td>
	</tr>
</table>