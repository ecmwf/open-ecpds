<%@ page session="true" contentType="text/html;charset=UTF-8"%>
<%@ taglib uri="jakarta.tags.core" prefix="c"%>
<%
    final String pdError = (String) request.getAttribute("pdError");
%>

<div class="d-flex align-items-center gap-2 mb-3 px-3 py-2 rounded"
style="background:rgba(108,117,125,0.06); color:var(--bs-body-color); border-left:4px solid #6c757d;">
<i class="bi bi-card-text text-secondary flex-shrink-0"></i>
<span>Descriptions and tips for products, optionally per type.</span>
<a href="#" class="btn btn-sm btn-outline-info ms-auto flex-shrink-0" onclick="var el=document.getElementById('pdGuideOffcanvas');if(el)bootstrap.Offcanvas.getOrCreateInstance(el).show();return false;" title="Open Product Description Guide" aria-label="Open Product Description Guide"><i class="bi bi-book"></i><span class="d-none d-sm-inline ms-1">Product Description Guide</span></a>
</div>

<% if (pdError != null) { %>
<div class="alert alert-danger d-flex gap-2 mb-4" role="alert">
    <i class="bi bi-exclamation-circle-fill flex-shrink-0 mt-1"></i>
    <span><c:out value="${pdError}"/></span>
</div>
<% } %>

<div id="pdSuccessAlertHolder"></div>
<div id="pdSettings" data-base="<c:out value='${pageContext.request.contextPath}'/>/do/admin/productdescriptions"
     data-csrf="<c:out value='${pdCsrf}'/>"></div>

<style>
.pd-desc-cell {
    display: -webkit-box;
    -webkit-line-clamp: 2;
    -webkit-box-orient: vertical;
    overflow: hidden;
    max-width: 420px;
    white-space: pre-wrap;
}
.pm-picker .dropdown-toggle {
    white-space: normal;
    overflow-wrap: anywhere;
}
</style>

<%
    @SuppressWarnings("unchecked")
    final java.util.Map<String, java.util.List<String>> pdModels = (java.util.Map<String, java.util.List<String>>) request.getAttribute("productModels");
    @SuppressWarnings("unchecked")
    final java.util.Set<String> pdDescribed = (java.util.Set<String>) request.getAttribute("describedProductNames");
%>
<%!
    private static String pmPicker(final java.util.Collection<String> described, final java.util.Collection<String> selected) {
        final java.util.TreeSet<String> sel = new java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        if (selected != null) { sel.addAll(selected); }
        final java.util.TreeSet<String> all = new java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        if (described != null) { all.addAll(described); }
        all.addAll(sel);
        final StringBuilder b = new StringBuilder();
        b.append("<div class=\"dropdown pm-picker\"><button type=\"button\" class=\"btn btn-sm btn-outline-secondary dropdown-toggle w-100 text-start\" data-bs-toggle=\"dropdown\" data-bs-auto-close=\"outside\"><span class=\"pm-label\"></span></button>");
        b.append("<div class=\"dropdown-menu p-2\" style=\"max-height:280px;overflow:auto;min-width:260px\">");
        if (all.isEmpty()) { b.append("<span class=\"text-muted small\">No product description yet.</span>"); }
        for (final String n : all) {
            final String e = n.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
            final boolean stale = described == null || !described.contains(n);
            b.append("<div class=\"form-check\"><label class=\"form-check-label w-100\"><input type=\"checkbox\" class=\"form-check-input pm-opt\" value=\"").append(e).append("\"");
            if (sel.contains(n)) { b.append(" checked"); }
            b.append("> ").append(e);
            if (stale) { b.append(" <span class=\"text-danger small\">(no description)</span>"); }
            b.append("</label></div>");
        }
        b.append("</div></div>");
        return b.toString();
    }
%>
<div class="card border-0 shadow-sm mt-3">
<div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
  <i class="bi bi-diagram-3 text-primary"></i>
  <span class="fw-semibold">Product Models</span>
  <span class="text-muted small">Group products per model (e.g. IFS, AIFS); used by the Delay Notification page. A product belongs to one model at most.</span>
</div>
<div class="card-body p-0">
<table class="table table-sm align-middle mb-0" id="pmTable">
<thead><tr><th style="width:20%">Model</th><th>Products</th><th style="width:140px"></th></tr></thead>
<tbody>
<% if (pdModels != null) for (final java.util.Map.Entry<String, java.util.List<String>> e : pdModels.entrySet()) { %>
<tr data-old="<c:out value='<%=e.getKey()%>'/>">
 <td><input type="text" class="form-control form-control-sm pm-name" maxlength="64" value="<c:out value='<%=e.getKey()%>'/>"></td>
 <td><%= pmPicker(pdDescribed, e.getValue()) %></td>
 <td class="text-nowrap">
  <button type="button" class="btn btn-sm btn-outline-primary" onclick="pmSave(this)" title="Save"><i class="bi bi-check-lg"></i></button>
  <button type="button" class="btn btn-sm btn-outline-danger" onclick="pmDelete(this)" title="Delete (its products become unassigned)"><i class="bi bi-trash"></i></button>
 </td>
</tr>
<% } %>
<tr data-old="">
 <td><input type="text" class="form-control form-control-sm pm-name" maxlength="64" placeholder="New model name"></td>
 <td><%= pmPicker(pdDescribed, null) %></td>
 <% final boolean pmNone = pdDescribed == null || pdDescribed.isEmpty(); %>
 <td><span class="d-inline-block"<% if (pmNone) { %> title="Disabled: no product description exists yet. Create a product description below first, then it can be selected in a model."<% } %>><button type="button" class="btn btn-sm btn-outline-success" onclick="pmSave(this)"<% if (pmNone) { %> disabled style="pointer-events:none"<% } %>><i class="bi bi-plus-circle"></i> Add</button></span></td>
</tr>
</tbody>
</table>
</div>
</div>
<script>
function pmPost(url, payload) {
  return fetch(url, {method:'POST', headers:{'Content-Type':'application/json','X-Requested-With':'XMLHttpRequest', 'X-CSRF-Token':document.getElementById('pdSettings').dataset.csrf},
    body: JSON.stringify(payload)}).then(function(r){ return r.json(); }).then(function(d) {
      if (!d.success) { throw new Error(d.error || 'Failed'); }
    });
}
function pmSave(btn) {
  var tr = btn.closest('tr');
  var products = Array.prototype.map.call(tr.querySelectorAll('.pm-opt:checked'), function(x){ return x.value; });
  pmPost(document.getElementById('pdSettings').dataset.base + '/modelsave',
    {oldName: tr.dataset.old, name: tr.querySelector('.pm-name').value.trim(), products: products})
    .then(function(){ location.reload(); }).catch(function(e){ ecpdsAlert('Save failed', e.message); });
}
function pmLabel(tr) {
  var sel = Array.prototype.map.call(tr.querySelectorAll('.pm-opt:checked'), function(x){ return x.value; });
  tr.querySelector('.pm-label').textContent = sel.length ? sel.join(', ') : 'Select products...';
}
document.querySelectorAll('#pmTable tbody tr').forEach(function(tr) {
  pmLabel(tr);
  tr.addEventListener('change', function(){ pmLabel(tr); });
});
function pmDelete(btn) {
  var tr = btn.closest('tr');
  var name = tr.dataset.old;
  confirmationDialog({
    title: 'Delete product model',
    message: "Delete model '" + name + "'? Its products will be left without model.",
    confirmText: 'Delete',
    allowHtml: false,
    showLoading: false,
    onConfirm: function() {
      pmPost(document.getElementById('pdSettings').dataset.base + '/modeldelete', {name: name})
        .then(function(){ location.reload(); }).catch(function(e){ ecpdsAlert('Delete failed', e.message); });
    }
  });
}
</script>

<div class="card border-0 shadow-sm mt-3">
<div class="card-header d-flex flex-wrap align-items-center gap-2" style="background:var(--bs-secondary-bg)">
  <i class="bi bi-card-list text-primary"></i>
  <span class="fw-semibold">Product Descriptions</span>
  <button id="pdUnknownBtn" type="button" class="btn btn-sm btn-outline-secondary"
          onclick="pdToggleUnknown()" title="Show only products that do not exist in the monitoring interface">
    <i class="bi bi-exclamation-triangle-fill me-1"></i>Unknown only
  </button>
  <button id="pdImportBtn" type="button" class="btn btn-sm btn-outline-info"
          onclick="pdImport()" title="Import all product/type pairs currently seen in the monitoring interface that are not yet configured here">
    <i class="bi bi-cloud-download me-1"></i>Import from Monitoring
  </button>
  <div class="ms-auto d-flex flex-wrap align-items-center gap-2">
    <div class="input-group input-group-sm" style="width:auto">
      <span class="input-group-text"><i class="bi bi-search"></i></span>
      <input type="text" id="pdSearch" class="form-control" placeholder="Search product, type or text..." style="min-width:220px">
    </div>
    <div class="input-group flex-nowrap" style="width:auto" title="Page size">
      <span class="input-group-text px-2"><i class="bi bi-list-ol"></i></span>
      <select id="pdPageLen" class="form-select form-select-sm" style="width:auto">
        <option value="10">10</option>
        <option value="25" selected>25</option>
        <option value="50">50</option>
        <option value="100">100</option>
        <option value="-1">All</option>
      </select>
    </div>
    <button type="button" class="btn btn-sm btn-outline-success" onclick="pdOpenAdd()">
      <i class="bi bi-plus-circle"></i> Create
    </button>
  </div>
</div>

<div class="card-body p-0">
<div class="table-responsive">
<table class="table table-sm table-hover table-striped align-middle mb-0 dataTable" id="pdTable" style="width:100%">
  <thead class="table-warning">
    <tr>
      <th style="width:140px;">Product</th>
      <th style="width:100px;">Type</th>
      <th>Description</th>
      <th>Tips</th>
      <th style="width:100px;" class="text-end">Actions</th>
    </tr>
  </thead>
  <tbody id="pdTableBody">
    <c:forEach var="entry" items="${productDescriptions}">
    <tr data-pd-product="<c:out value="${entry.product}" />" data-pd-type="<c:out value="${entry.type}" />"
        data-pd-description="<c:out value="${entry.description}" />"
        data-pd-tips="<c:out value="${entry.tips}" />"
        data-pd-known="${entry.known ? 1 : 0}"
        data-pd-group-times="${entry.groupTimes ? 1 : 0}"
        data-pd-delay-notification="${entry.delayNotification ? 1 : 0}">
      <td>
        <code><c:out value="${entry.product}" /></code>
        <c:if test="${!entry.known}">
        <i class="bi bi-exclamation-triangle-fill text-warning ms-1"
           title="This product does not currently exist in the monitoring interface (/do/monitoring)."></i>
        </c:if>
        <c:if test="${entry.generic && entry.groupTimes}">
        <i class="bi bi-layers-fill text-primary ms-1 pd-group-times-icon"
           title="All cycles/times of this product are grouped into a single monitoring page."></i>
        </c:if>
        <c:if test="${entry.generic && !entry.delayNotification}">
        <i class="bi bi-bell-slash-fill text-secondary ms-1 pd-delay-notification-icon"
           title="This product is never listed on the Delay Notification page (/do/monitoring/delaynotification)."></i>
        </c:if>
      </td>
      <td>
        <c:choose>
          <c:when test="${entry.generic}"><span class="text-muted fst-italic">all types</span></c:when>
          <c:otherwise><code><c:out value="${entry.type}" /></code></c:otherwise>
        </c:choose>
      </td>
      <td><div class="pd-desc-cell" title="<c:out value="${entry.description}" />"><c:out value="${entry.description}" /></div></td>
      <td><div class="pd-desc-cell" title="<c:out value="${entry.tips}" />"><c:out value="${entry.tips}" /></div></td>
      <td class="text-end">
        <button type="button" class="btn btn-sm btn-outline-secondary me-1"
                onclick="pdOpenEdit(this.closest('tr').dataset.pdProduct, this.closest('tr').dataset.pdType)" title="Edit">
          <i class="bi bi-pencil-fill"></i>
        </button>
        <button type="button" class="btn btn-sm btn-outline-danger"
                onclick="pdConfirmDelete(this.closest('tr').dataset.pdProduct, this.closest('tr').dataset.pdType)" title="Delete">
          <i class="bi bi-trash-fill"></i>
        </button>
      </td>
    </tr>
    </c:forEach>
    <tr id="pdEmptyRow" style="display:none;">
      <td colspan="5" class="dt-empty">No matching records found.</td>
    </tr>
  </tbody>
</table>
<div class="d-flex align-items-center mt-2 px-3 pb-2 dataTables_info dt-info" id="pdDtInfo"></div>
</div>
</div>
</div>

<div class="mt-3 mb-3" id="pdDeleteAllUnknownWrapper" style="display:none">
    <button id="pdDeleteAllUnknownBtn" type="button" class="btn btn-outline-danger"
            title="Delete all product entries for products that do not exist in the monitoring interface">
        <i class="bi bi-trash-fill me-1"></i>Delete All Unknown (0)
    </button>
</div>

<!-- Known product names, for the datalist suggestion on the "Product" field. -->
<datalist id="pdKnownProducts">
    <c:forEach var="pn" items="${knownProductNames}">
    <option value="<c:out value="${pn}" />"></option>
    </c:forEach>
</datalist>

<!-- Add/Edit modal -->
<div class="modal fade" id="pdModal" tabindex="-1" aria-hidden="true">
    <div class="modal-dialog">
        <div class="modal-content">
            <div class="modal-header">
                <h5 class="modal-title" id="pdModalTitle">Add Description</h5>
                <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
            </div>
            <div class="modal-body">
                <div class="alert alert-danger d-none" id="pdSaveError"></div>
                <div class="d-flex gap-2 mb-2">
                  <div style="flex:1 1 0; min-width:0;">
                    <label for="pdProduct" class="form-label fw-semibold">Product</label>
                    <input type="text" class="form-control w-100" id="pdProduct" list="pdKnownProducts"
                           placeholder="e.g. GOPER" autocomplete="off">
                    <div class="form-text text-muted">Letters, digits, underscores, dots or hyphens only.</div>
                  </div>
                  <div style="flex:1 1 0; min-width:0;">
                    <label for="pdType" class="form-label fw-semibold">Type</label>
                    <input type="text" class="form-control w-100" id="pdType"
                           placeholder="e.g. AN" autocomplete="off">
                    <div class="form-text text-muted">Blank applies to all types.</div>
                  </div>
                </div>
                <div class="form-check mb-3" id="pdGroupTimesWrapper">
                    <input type="checkbox" class="form-check-input" id="pdGroupTimes">
                    <label class="form-check-label" for="pdGroupTimes">Group all cycles/times into one page</label>
                    <div class="form-text text-muted" id="pdGroupTimesHint">
                        Only applies when Type is blank. When enabled, the pill for this product on
                        <code>/do/monitoring</code> shows all cycles/times together and links to
                        <code>/do/monitoring/summary/PRODUCT</code> instead of one page per cycle/time.
                    </div>
                </div>
                <div class="form-check mb-3" id="pdDelayNotificationWrapper">
                    <input type="checkbox" class="form-check-input" id="pdDelayNotification" checked>
                    <label class="form-check-label" for="pdDelayNotification">Show in Delay Notification</label>
                    <div class="form-text text-muted">
                        Only applies when Type is blank. When disabled, this product is never listed in the matrix of
                        <code>/do/monitoring/delaynotification</code>.
                    </div>
                </div>
                <div class="mb-3">
                    <label for="pdDescription" class="form-label fw-semibold">Description</label>
                    <textarea class="form-control" id="pdDescription" rows="3"
                              placeholder="Used to build the {{DESCRIPTION}} placeholder"></textarea>
                </div>
                <div class="mb-1">
                    <label for="pdTips" class="form-label fw-semibold">Tips</label>
                    <textarea class="form-control" id="pdTips" rows="3"
                              placeholder="Shown as an info card on the product's monitoring page"></textarea>
                </div>
            </div>
            <div class="modal-footer">
                <button type="button" class="btn btn-outline-secondary" data-bs-dismiss="modal">Cancel</button>
                <button type="button" class="btn btn-warning" id="pdSaveBtn" onclick="pdSave()">
                    <i class="bi bi-save-fill me-1"></i>Save
                </button>
            </div>
        </div>
    </div>
</div>

<script>
var _pdModal = null;
var _pdEditingKey = null; // null = adding a new entry; otherwise "product\u0001type" of the entry being edited
var _pdDeleteProduct = null;
var _pdDeleteType = null;
var _pdData = {}; // key "product\u0001type" -> {description, tips}
var _pdAllRows = [];
var _pdPage = 0;
var _pdPageLen = 25;
var _PD_LEN_KEY = 'pdPageLen';
var _pdUnknownOnly = false;

function _pdKey(product, type) { return product + '\u0001' + (type || ''); }

document.addEventListener('DOMContentLoaded', function() {
  _pdModal = new bootstrap.Modal(document.getElementById('pdModal'));

  try {
    var v = parseInt(localStorage.getItem(_PD_LEN_KEY), 10);
    if ([10, 25, 50, 100, -1].indexOf(v) >= 0) _pdPageLen = v;
  } catch (e) {}
  document.getElementById('pdPageLen').value = _pdPageLen;

  document.getElementById('pdSearch').addEventListener('input', function() { _pdPage = 0; _pdRender(); });
  document.getElementById('pdPageLen').addEventListener('change', function() {
    _pdPageLen = parseInt(this.value, 10);
    try { localStorage.setItem(_PD_LEN_KEY, _pdPageLen); } catch (e) {}
    _pdPage = 0;
    _pdRender();
  });

  _pdRefreshRows();
  _pdRender();

  document.getElementById('pdDeleteAllUnknownBtn').addEventListener('click', function() {
    var n = _pdAllRows.filter(function(tr) { return tr.dataset.pdKnown === '0'; }).length;
    confirmationDialog({
      title: 'Delete All Unknown Products',
      message: 'Delete all <strong>' + n + '</strong> entr' + (n !== 1 ? 'ies' : 'y')
             + ' whose product does not currently exist in the monitoring interface?<br><br>'
             + '<span class="text-danger">This action cannot be undone.</span>',
      confirmText: 'Delete All',
      showLoading: true,
      onConfirm: function() {
        fetch(document.getElementById('pdSettings').dataset.base + '/deleteUnknown', {
          method: 'POST',
          headers: {'Content-Type': 'application/json', 'X-Requested-With': 'XMLHttpRequest', 'X-CSRF-Token': document.getElementById('pdSettings').dataset.csrf},
          body: '{}'
        }).then(function(r) { return r.json(); })
          .then(function(data) {
            $("#loadingBackdrop").hide(); $("#loadingDiv").hide();
            if (data.success) {
              _pdAllRows = _pdAllRows.filter(function(tr) {
                if (tr.dataset.pdKnown === '0') { tr.remove(); return false; }
                return true;
              });
              _pdPage = 0;
              _pdRefreshRows();
              _pdRender();
              pdShowSuccess('Deleted ' + data.deleted + ' unknown entr' + (data.deleted !== 1 ? 'ies' : 'y') + '.');
            } else {
              ecpdsAlert('Error', data.error || 'unknown');
            }
          }).catch(function() {
            $("#loadingBackdrop").hide(); $("#loadingDiv").hide();
            ecpdsAlert('Network error', 'Please check your connection and try again.');
          });
      }
    });
  });
});

function _pdRefreshRows() {
  var tbody = document.getElementById('pdTableBody');
  _pdAllRows = Array.from(tbody.querySelectorAll('tr[data-pd-product]'));
  // Rebuild the (product,type) -> {description,tips,groupTimes} lookup used by the Edit modal from the rendered rows' data attributes.
  _pdData = {};
  _pdAllRows.forEach(function(tr) {
    _pdData[_pdKey(tr.dataset.pdProduct, tr.dataset.pdType)] = {
      description: tr.dataset.pdDescription || '',
      tips: tr.dataset.pdTips || '',
      groupTimes: tr.dataset.pdGroupTimes === '1',
      delayNotification: tr.dataset.pdDelayNotification !== '0'
    };
  });
}

function pdToggleUnknown() {
  _pdUnknownOnly = !_pdUnknownOnly;
  var btn = document.getElementById('pdUnknownBtn');
  btn.classList.toggle('btn-outline-secondary', !_pdUnknownOnly);
  btn.classList.toggle('btn-warning', _pdUnknownOnly);
  _pdPage = 0;
  _pdRender();
}

function pdImport() {
  var btn = document.getElementById('pdImportBtn');
  btn.disabled = true;
  var original = btn.innerHTML;
  btn.innerHTML = '<span class="spinner-border spinner-border-sm me-1"></span>Importing...';
  fetch(document.getElementById('pdSettings').dataset.base + '/import', {
    method: 'POST',
    headers: {'Content-Type': 'application/json', 'X-Requested-With': 'XMLHttpRequest', 'X-CSRF-Token': document.getElementById('pdSettings').dataset.csrf},
    body: '{}'
  }).then(function(r) { return r.json(); })
    .then(function(data) {
      btn.disabled = false;
      btn.innerHTML = original;
      if (data.success) {
        (data.entries || []).forEach(function(e) { pdRenderRow(e.product, e.type, '', ''); });
        pdUpdateEmptyMessage();
        if (data.imported > 0) {
          pdShowSuccess('Imported ' + data.imported + ' product/type pair' + (data.imported !== 1 ? 's' : '')
                      + ' from the monitoring interface. Edit each entry to add a Description and/or Tips.');
        } else {
          pdShowSuccess('No new product/type pairs found \u2014 everything currently seen in the monitoring interface is already configured.');
        }
      } else {
        ecpdsAlert('Import failed', data.error || 'unknown');
      }
    }).catch(function(e) {
      btn.disabled = false;
      btn.innerHTML = original;
      ecpdsAlert('Network error', e.message);
    });
}

function _pdUpdateDeleteAllBtn(unknownCount) {
  var wrapper = document.getElementById('pdDeleteAllUnknownWrapper');
  var btn = document.getElementById('pdDeleteAllUnknownBtn');
  if (_pdUnknownOnly && unknownCount > 0) {
    wrapper.style.display = '';
    btn.innerHTML = '<i class="bi bi-trash-fill me-1"></i>Delete All Unknown (' + unknownCount + ')';
  } else {
    wrapper.style.display = 'none';
  }
}

function _pdRender() {
  var q = (document.getElementById('pdSearch').value || '').toLowerCase();
  var totalUnknown = _pdAllRows.filter(function(tr) { return tr.dataset.pdKnown === '0'; }).length;
  _pdUpdateDeleteAllBtn(totalUnknown);

  var visible = _pdAllRows.filter(function(tr) {
    if (_pdUnknownOnly && tr.dataset.pdKnown !== '0') return false;
    if (!q) return true;
    return (tr.dataset.pdProduct || '').toLowerCase().indexOf(q) >= 0
        || (tr.dataset.pdType || '').toLowerCase().indexOf(q) >= 0
        || (tr.dataset.pdDescription || '').toLowerCase().indexOf(q) >= 0
        || (tr.dataset.pdTips || '').toLowerCase().indexOf(q) >= 0;
  });

  var total = visible.length;
  var pageLen = _pdPageLen === -1 ? total : _pdPageLen;
  var pages = pageLen > 0 ? Math.ceil(total / pageLen) : 1;
  if (_pdPage >= pages) _pdPage = Math.max(0, pages - 1);
  var start = _pdPage * pageLen;
  var end = _pdPageLen === -1 ? total : Math.min(start + pageLen, total);

  _pdAllRows.forEach(function(tr) { tr.style.display = 'none'; });
  var tbody = document.getElementById('pdTableBody');
  for (var i = start; i < end; i++) { visible[i].style.display = ''; tbody.appendChild(visible[i]); }

  var emptyRow = document.getElementById('pdEmptyRow');
  emptyRow.style.display = total === 0 ? '' : 'none';
  tbody.appendChild(emptyRow);

  var info = document.getElementById('pdDtInfo');
  if (total === 0) {
    info.innerHTML = '<span>Showing 0 to 0 of 0 entries</span>';
    return;
  }
  var showing = 'Showing ' + (start + 1) + ' to ' + end + ' of ' + total
              + ' entr' + (total !== 1 ? 'ies' : 'y');
  var pager = '';
  if (pages > 1) {
    pager += '<nav class="ms-auto"><ul class="pagination pagination-sm mb-0">';
    pager += '<li class="page-item' + (_pdPage === 0 ? ' disabled' : '') + '"><a class="page-link" href="#" onclick="pdGoPage(' + (_pdPage - 1) + ');return false;">&laquo;</a></li>';
    for (var p = 0; p < pages; p++) {
      pager += '<li class="page-item' + (p === _pdPage ? ' active' : '') + '"><a class="page-link" href="#" onclick="pdGoPage(' + p + ');return false;">' + (p + 1) + '</a></li>';
    }
    pager += '<li class="page-item' + (_pdPage === pages - 1 ? ' disabled' : '') + '"><a class="page-link" href="#" onclick="pdGoPage(' + (_pdPage + 1) + ');return false;">&raquo;</a></li>';
    pager += '</ul></nav>';
  }
  info.innerHTML = '<span>' + showing + '</span>' + pager;
}

function pdGoPage(p) { _pdPage = p; _pdRender(); }

function pdShowSuccess(msg) {
  // Built on demand (instead of always present-but-hidden in the DOM) so it never reserves
  // any layout space before an action actually happens.
  var holder = document.getElementById('pdSuccessAlertHolder');
  holder.innerHTML = '';
  var el = document.createElement('div');
  el.className = 'alert alert-success alert-dismissible fade show d-flex gap-2 mb-4';
  el.setAttribute('role', 'alert');
  el.innerHTML = '<i class="bi bi-check-circle-fill flex-shrink-0 mt-1"></i>'
               + '<span></span>'
               + '<button type="button" class="btn-close ms-auto" data-bs-dismiss="alert" aria-label="Close"></button>';
  el.querySelector('span').textContent = msg;
  holder.appendChild(el);
  bootstrap.Alert.getOrCreateInstance(el);
  setTimeout(function() {
    if (el.parentNode) { bootstrap.Alert.getOrCreateInstance(el).close(); }
  }, 4000);
}

function pdUpdateEmptyMessage() {
  _pdRefreshRows();
  _pdRender();
}

function _pdUpdateGroupTimesState() {
  var type = document.getElementById('pdType').value.trim();
  var chk = document.getElementById('pdGroupTimes');
  var wrapper = document.getElementById('pdGroupTimesWrapper');
  var applies = !type;
  chk.disabled = !applies;
  if (!applies) {
    chk.checked = false;
  }
  wrapper.classList.toggle('text-muted', !applies);
  var delayChk = document.getElementById('pdDelayNotification');
  delayChk.disabled = !applies;
  if (!applies) {
    delayChk.checked = true;
  }
  document.getElementById('pdDelayNotificationWrapper').classList.toggle('text-muted', !applies);
}

function pdOpenAdd() {
  _pdEditingKey = null;
  document.getElementById('pdModalTitle').textContent = 'Add Description';
  document.getElementById('pdProduct').value = '';
  document.getElementById('pdProduct').disabled = false;
  document.getElementById('pdType').value = '';
  document.getElementById('pdType').disabled = false;
  document.getElementById('pdDescription').value = '';
  document.getElementById('pdTips').value = '';
  document.getElementById('pdGroupTimes').checked = false;
  document.getElementById('pdDelayNotification').checked = true;
  _pdUpdateGroupTimesState();
  document.getElementById('pdSaveError').classList.add('d-none');
  _pdModal.show();
}

function pdOpenEdit(product, type) {
  _pdEditingKey = _pdKey(product, type);
  document.getElementById('pdModalTitle').textContent = 'Edit Description';
  document.getElementById('pdProduct').value = product;
  document.getElementById('pdProduct').disabled = true;
  document.getElementById('pdType').value = type || '';
  document.getElementById('pdType').disabled = true;
  var entry = _pdData[_pdEditingKey] || {};
  document.getElementById('pdDescription').value = entry.description || '';
  document.getElementById('pdTips').value = entry.tips || '';
  document.getElementById('pdGroupTimes').checked = !!entry.groupTimes;
  document.getElementById('pdDelayNotification').checked = entry.delayNotification !== false;
  _pdUpdateGroupTimesState();
  document.getElementById('pdSaveError').classList.add('d-none');
  _pdModal.show();
}

document.getElementById('pdType').addEventListener('input', _pdUpdateGroupTimesState);

function pdSave() {
  var btn = document.getElementById('pdSaveBtn');
  var errEl = document.getElementById('pdSaveError');
  errEl.classList.add('d-none');

  var product = document.getElementById('pdProduct').value.trim();
  var type = document.getElementById('pdType').value.trim();
  var description = document.getElementById('pdDescription').value;
  var tips = document.getElementById('pdTips').value;
  var groupTimes = !type && document.getElementById('pdGroupTimes').checked;
  var delayNotification = !!type || document.getElementById('pdDelayNotification').checked;

  if (!product) {
    errEl.textContent = 'Product name is required.';
    errEl.classList.remove('d-none');
    return;
  }
  if (!/^[A-Za-z0-9_.-]+$/.test(product)) {
    errEl.textContent = 'Product name must contain only letters, digits, underscores, dots or hyphens.';
    errEl.classList.remove('d-none');
    return;
  }
  if (type && !/^[A-Za-z0-9_.-]+$/.test(type)) {
    errEl.textContent = 'Product type must contain only letters, digits, underscores, dots or hyphens.';
    errEl.classList.remove('d-none');
    return;
  }

  btn.disabled = true;
  fetch(document.getElementById('pdSettings').dataset.base + '/save', {
    method: 'POST',
    headers: {'Content-Type': 'application/json', 'X-Requested-With': 'XMLHttpRequest', 'X-CSRF-Token': document.getElementById('pdSettings').dataset.csrf},
    body: JSON.stringify({ product: product, type: type, description: description, tips: tips, groupTimes: groupTimes, delayNotification: delayNotification })
  }).then(function(r){ return r.json(); })
    .then(function(data) {
      btn.disabled = false;
      if (data.success) {
        _pdModal.hide();
        _pdData[_pdKey(product, type)] = { description: description, tips: tips, groupTimes: groupTimes, delayNotification: delayNotification };
        pdRenderRow(product, type, description, tips, groupTimes, delayNotification);
        pdUpdateEmptyMessage();
        pdShowSuccess('Product description saved successfully.');
      } else {
        errEl.textContent = data.error || 'Save failed';
        errEl.classList.remove('d-none');
      }
    }).catch(function(e) {
      btn.disabled = false;
      errEl.textContent = 'Network error: ' + e.message;
      errEl.classList.remove('d-none');
    });
}

function _pdFindRow(product, type) {
  return document.querySelector('#pdTableBody tr[data-pd-product="' + CSS.escape(product) + '"][data-pd-type="' + CSS.escape(type || '') + '"]');
}

function pdRenderRow(product, type, description, tips, groupTimes, delayNotification) {
  delayNotification = delayNotification !== false;
  var existing = _pdFindRow(product, type);
  if (existing) {
    var cells = existing.querySelectorAll('.pd-desc-cell');
    cells[0].textContent = description; cells[0].title = description;
    cells[1].textContent = tips; cells[1].title = tips;
    existing.dataset.pdDescription = description;
    existing.dataset.pdTips = tips;
    existing.dataset.pdGroupTimes = groupTimes ? '1' : '0';
    existing.dataset.pdDelayNotification = delayNotification ? '1' : '0';
    _pdUpdateGroupTimesIcon(existing, !type, groupTimes);
    _pdUpdateDelayNotificationIcon(existing, !type, delayNotification);
    return;
  }
  var row = document.createElement('tr');
  row.dataset.pdProduct = product;
  row.dataset.pdType = type || '';
  row.dataset.pdDescription = description;
  row.dataset.pdTips = tips;
  row.dataset.pdKnown = '1'; // newly-added rows are assumed known until the page is reloaded
  row.dataset.pdGroupTimes = groupTimes ? '1' : '0';
  row.dataset.pdDelayNotification = delayNotification ? '1' : '0';
  row.innerHTML =
    '<td><code></code></td>' +
    '<td class="pd-type-cell"></td>' +
    '<td><div class="pd-desc-cell"></div></td>' +
    '<td><div class="pd-desc-cell"></div></td>' +
    '<td class="text-end">' +
      '<button type="button" class="btn btn-sm btn-outline-secondary me-1" title="Edit">' +
        '<i class="bi bi-pencil-fill"></i></button>' +
      '<button type="button" class="btn btn-sm btn-outline-danger" title="Delete">' +
        '<i class="bi bi-trash-fill"></i></button>' +
    '</td>';
  row.querySelector('code').textContent = product;
  var typeCell = row.querySelector('.pd-type-cell');
  if (type) {
    var code = document.createElement('code');
    code.textContent = type;
    typeCell.appendChild(code);
  } else {
    var span = document.createElement('span');
    span.className = 'text-muted fst-italic';
    span.textContent = 'all types';
    typeCell.appendChild(span);
  }
  _pdUpdateGroupTimesIcon(row, !type, groupTimes);
  _pdUpdateDelayNotificationIcon(row, !type, delayNotification);
  var cells = row.querySelectorAll('.pd-desc-cell');
  cells[0].textContent = description; cells[0].title = description;
  cells[1].textContent = tips; cells[1].title = tips;
  row.querySelector('.btn-outline-secondary').addEventListener('click', function() { pdOpenEdit(product, type); });
  row.querySelector('.btn-outline-danger').addEventListener('click', function() { pdConfirmDelete(product, type); });
  document.getElementById('pdTableBody').appendChild(row);
}

function _pdUpdateGroupTimesIcon(row, generic, groupTimes) {
  var existingIcon = row.querySelector('.pd-group-times-icon');
  if (existingIcon) { existingIcon.remove(); }
  if (generic && groupTimes) {
    var icon = document.createElement('i');
    icon.className = 'bi bi-layers-fill text-primary ms-1 pd-group-times-icon';
    icon.title = 'All cycles/times of this product are grouped into a single monitoring page (/do/monitoring/summary/' + row.dataset.pdProduct + ').';
    row.querySelector('td code').after(icon);
  }
}

function _pdUpdateDelayNotificationIcon(row, generic, delayNotification) {
  var existingIcon = row.querySelector('.pd-delay-notification-icon');
  if (existingIcon) { existingIcon.remove(); }
  if (generic && !delayNotification) {
    var icon = document.createElement('i');
    icon.className = 'bi bi-bell-slash-fill text-secondary ms-1 pd-delay-notification-icon';
    icon.title = 'This product is never listed on the Delay Notification page (/do/monitoring/delaynotification).';
    row.querySelector('td').appendChild(icon);
  }
}

function pdConfirmDelete(product, type) {
  _pdDeleteProduct = product;
  _pdDeleteType = type || '';
  var label = type ? (product + ' / ' + type) : (product + ' (all types)');
  confirmationDialog({
    title: 'Delete Product Description',
    allowHtml: false,
    message: 'Delete the entry configured for ' + label + '? '
           + 'The {{DESCRIPTION}} placeholder will no longer include it until a new entry is added.',
    confirmText: 'Delete',
    showLoading: false,
    onConfirm: pdDelete
  });
}

function pdDelete() {
  fetch(document.getElementById('pdSettings').dataset.base + '/delete', {
    method: 'POST',
    headers: {'Content-Type': 'application/json', 'X-Requested-With': 'XMLHttpRequest', 'X-CSRF-Token': document.getElementById('pdSettings').dataset.csrf},
    body: JSON.stringify({ product: _pdDeleteProduct, type: _pdDeleteType })
  }).then(function(r){ return r.json(); })
    .then(function(data) {
      if (data.success) {
        var row = _pdFindRow(_pdDeleteProduct, _pdDeleteType);
        if (row) row.remove();
        delete _pdData[_pdKey(_pdDeleteProduct, _pdDeleteType)];
        pdUpdateEmptyMessage();
        pdShowSuccess('Product description deleted successfully.');
      } else {
        ecpdsAlert('Delete failed', data.error || 'unknown');
      }
    }).catch(function(e) {
      ecpdsAlert('Network error', e.message);
    });
}
</script>

<jsp:include page="/WEB-INF/jsp/admin/productdescriptions/guide.jsp"/>
