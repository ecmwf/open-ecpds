<%@ taglib uri="jakarta.tags.core" prefix="c"%>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor"%>
<c:if test="${empty hostRestricted}">
  <c:set var="hostRestricted" value="true" scope="request"/>
  <monitor:authorized basePathKey="transferhistory.basepath" paths="/"><c:set var="hostRestricted" value="false" scope="request"/></monitor:authorized>
</c:if>
<div id="hostPreviewConfig" data-id="<c:out value="${host.id}"/>" data-name="<c:out value="${host.nickName}"/>" data-type="<c:out value="${host.type}"/>" data-method="<c:out value="${host.transferMethodName}"/>" data-module="<c:out value="${host.transferMethod.ecTransModuleName}"/>" data-modules="<c:out value="${moduleNamesJson}"/>" data-base="<c:out value="${pageContext.request.contextPath}"/>" data-csrf="<c:out value="${hostCsrf}"/>"></div>
<div class="dest-page-header mb-3">
  <div class="d-flex align-items-center gap-2 flex-wrap">
    <c:if test="${not host.active}"><i class="bi bi-slash-circle-fill text-danger" title="Host is disabled"></i></c:if>
    <a class="dest-page-name text-decoration-none" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/host/<monitor:pathSegment value="${host.id}"/>"><c:out value="${host.nickName}"/></a>
    <c:if test="${host.name != host.nickName}"><code><c:out value="${host.name}"/></code></c:if>
    <c:set var="hostTypeIcon" value="${host.type == 'Dissemination' ? 'bi-send-fill' : (host.type == 'Acquisition' ? 'bi-cloud-download-fill' : (host.type == 'Source' ? 'bi-database-fill' : (host.type == 'Replication' ? 'bi-copy' : (host.type == 'Backup' ? 'bi-archive-fill' : (host.type == 'Proxy' ? 'bi-arrow-left-right' : '')))))}"/>
    <a class="text-decoration-none" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/host?hostType=<monitor:queryValue value="${host.type}"/>&amp;hostSearch=" title="Show hosts of this type"><span class="badge ${host.type == 'Dissemination' ? 'bg-primary' : (host.type == 'Acquisition' ? 'bg-success' : 'bg-secondary')}"><c:if test="${not empty hostTypeIcon}"><i class="bi ${hostTypeIcon}" aria-hidden="true"></i> </c:if><c:out value="${host.type}"/></span></a>
    <c:if test="${not empty host.transferMethodName}"><a class="text-decoration-none" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/host?hostSearch=method%3D<monitor:queryValue value="${host.transferMethodName}"/>&amp;hostType=All" title="Show hosts using this method"><span class="badge bg-info text-dark"><i class="bi bi-hdd-network me-1" aria-hidden="true"></i><c:out value="${host.transferMethodName}"/></span></a></c:if>
    <c:if test="${host.type == 'Acquisition' and host.sizeVerificationBypassConfigured}">
      <span class="badge bg-warning-subtle text-warning-emphasis border border-warning-subtle" title="<c:out value="${host.sizeVerificationBypassExplanation}"/>"><i class="bi bi-exclamation-triangle me-1"></i>Size verification bypassed</span>
    </c:if>
    <div id="host-action-bar" class="ms-auto d-none d-md-flex flex-wrap gap-2 align-items-center">
      <div class="host-action-group d-flex gap-1 align-items-center">
      <a class="btn btn-sm btn-outline-secondary" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/host" title="All Hosts"><i class="bi bi-arrow-left"></i></a>
      <a class="btn btn-sm btn-outline-secondary position-relative" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/host/<monitor:pathSegment value="${host.id}"/>" title="Host Main Page"><i class="bi bi-house"></i><c:if test="${hostPropErrors}"><span class="position-absolute top-0 start-100 translate-middle badge rounded-pill bg-danger" style="font-size:0.5rem;padding:2px 3px;line-height:1;min-width:0;" title="Properties contain errors"><i class="bi bi-exclamation-circle-fill" aria-hidden="true"></i></span></c:if></a>
      </div>
      <div class="host-action-group d-flex gap-1 align-items-center">
      <monitor:authorized basePathKey="host.basepath" paths="/edit/insert_form">
        <a class="btn btn-sm btn-outline-success" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/host/edit/insert_form" title="Create Host"><i class="bi bi-plus-circle"></i></a>
        <a class="btn btn-sm btn-outline-primary" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/host/edit/update_form/<monitor:pathSegment value="${host.id}"/>" title="Edit Host"><i class="bi bi-pencil"></i></a>
        <a class="btn btn-sm btn-outline-danger" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/host/edit/delete_form/<monitor:pathSegment value="${host.id}"/>" title="Delete Host"><i class="bi bi-trash"></i></a>
        <monitor:authorized basePathKey="transferhistory.basepath" paths="/"><button type="button" class="btn btn-sm btn-outline-warning" id="hostDuplicate" title="Duplicate Host"><i class="bi bi-copy"></i></button></monitor:authorized>
      </monitor:authorized>
      </div>
      <div class="host-action-group d-flex gap-1 align-items-center">
      <c:if test="${not (hostRestricted and host.type == 'Proxy')}"><a class="btn btn-sm btn-outline-secondary" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/host/<monitor:pathSegment value="${host.id}"/>?mode=changelog" title="Change Log"><i class="bi bi-clock-history"></i></a></c:if>
      <monitor:authorized basePathKey="host.basepath" paths="/edit/getOutput/"><c:if test="${host.type == 'Acquisition'}"><a class="btn btn-sm btn-outline-secondary" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/host/edit/getOutput/view/<monitor:pathSegment value="${host.id}"/>" title="Acquisition Console"><i class="bi bi-terminal"></i></a></c:if></monitor:authorized>
      <a class="btn btn-sm btn-outline-secondary" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/host/edit/getReport/<monitor:pathSegment value="${host.id}"/>" title="Network Info"><i class="bi bi-wifi"></i></a>
      <c:if test="${not empty moduleGuide}"><button type="button" class="btn btn-sm btn-outline-info" data-bs-toggle="offcanvas" data-bs-target="#moduleGuideOffcanvas" title="Module Guide"><i class="bi bi-book"></i></button></c:if>
      </div>
      <div class="host-action-group d-flex gap-1 align-items-center">
      <monitor:authorized basePathKey="transferhistory.basepath" paths="/">
        <button type="button" class="btn btn-sm btn-outline-warning" data-host-operation="cleanDataWindow" title="Clean Options"><i class="bi bi-sliders"></i></button>
        <button type="button" class="btn btn-sm btn-outline-warning" data-host-operation="resetStats" title="Reset Stats"><i class="bi bi-arrow-counterclockwise"></i></button>
      </monitor:authorized>
      </div>
    </div>
    <div class="d-md-none ms-auto">
      <div class="dropdown">
        <button class="btn btn-sm btn-outline-secondary dropdown-toggle" type="button" id="host-actions-toggle" data-bs-toggle="dropdown" aria-expanded="false" aria-label="Host actions">
          <i class="bi bi-three-dots" aria-hidden="true"></i>
        </button>
        <ul class="dropdown-menu dropdown-menu-end" id="host-actions-menu" aria-labelledby="host-actions-toggle"></ul>
      </div>
    </div>
  </div>
  <c:if test="${not empty host.comment}"><p class="dest-page-comment"><c:out value="${host.comment}"/></p></c:if>
  <c:if test="${not empty host.ECUserName}"><p class="small text-muted"><i class="bi bi-person-fill me-1"></i><c:out value="${host.ECUserName}"/></p></c:if>
</div>
<script>
(function() {
  var config = document.getElementById('hostPreviewConfig').dataset;
  var bar = document.getElementById('host-action-bar');
  var menu = document.getElementById('host-actions-menu');
  var hasGroup = false;
  bar.querySelectorAll('.host-action-group').forEach(function(group) {
    var actions = group.querySelectorAll('a, button');
    if (!actions.length) return;
    if (hasGroup) {
      group.classList.add('border-start', 'ps-2');
      var divider = document.createElement('li');
      divider.innerHTML = '<hr class="dropdown-divider m-1">';
      menu.appendChild(divider);
    }
    hasGroup = true;
    actions.forEach(function(action) {
    var item = document.createElement(action.tagName === 'A' ? 'a' : 'button');
    item.className = 'dropdown-item';
    if (action.tagName === 'A') item.href = action.href;
    else {
      item.type = 'button';
      item.disabled = action.disabled;
      item.addEventListener('click', function() { action.click(); });
    }
    var icon = action.querySelector('i');
    if (icon) {
      var copy = icon.cloneNode(true);
      copy.classList.add('me-2');
      item.appendChild(copy);
    }
    item.appendChild(document.createTextNode(action.title));
    var badge = action.querySelector('.badge');
    if (badge) {
      var badgeCopy = badge.cloneNode(true);
      badgeCopy.classList.remove('position-absolute', 'top-0', 'start-100', 'translate-middle');
      badgeCopy.classList.add('ms-1');
      item.classList.add('d-flex', 'align-items-center');
      badgeCopy.style.fontSize = '0.55rem';
      badgeCopy.style.padding = '3px 4px';
      item.appendChild(badgeCopy);
    }
    var li = document.createElement('li');
    li.appendChild(item);
    menu.appendChild(li);
    });
  });
  function post(operation, values) {
    var form = document.createElement('form');
    form.method = 'post';
    form.action = config.base + '/do/transfer/host/edit/' + operation + '/' + encodeURIComponent(config.id);
    values.csrf = config.csrf;
    Object.keys(values).forEach(function(key) {
      var field = document.createElement('input'); field.type = 'hidden'; field.name = key; field.value = values[key]; form.appendChild(field);
    });
    document.body.appendChild(form); form.submit();
  }
  document.querySelectorAll('[data-host-operation]').forEach(function(button) {
    button.addEventListener('click', function() {
      var operation = button.dataset.hostOperation;
      confirmationDialog({title: operation === 'resetStats' ? 'Reset Stats' : 'Clean Options',
        message: operation === 'resetStats' ? 'Permanently reset transfer statistics for this host?' : 'Remove default option values from this host?',
        allowHtml:false, showLoading:true, onConfirm:function() { post(operation, {}); }});
    });
  });
  var duplicate = document.getElementById('hostDuplicate');
  if (!duplicate) return;
  duplicate.addEventListener('click', function() {
    var supportsDestination = ['Dissemination','Acquisition','Proxy'].indexOf(config.type) >= 0;
    var content = '<label class="form-label">Nickname (optional)</label><input id="hostDuplicateName" class="form-control mb-2">'
      + (supportsDestination ? '<label class="form-label">Destination (optional)</label><select id="hostDuplicateDestination" class="form-select"><option value="">No destination</option></select>' : '');
    confirmationDialog({title:'Duplicate Host', message:content, showLoading:true, onConfirm:function() {
      var dest = document.getElementById('hostDuplicateDestination');
      post('duplicate', {nickName:document.getElementById('hostDuplicateName').value.trim(), destination:dest ? dest.value : ''});
    }});
    if (supportsDestination) fetch(config.base + '/do/transfer/host/' + encodeURIComponent(config.id) + '?json=destinationNames')
      .then(function(response) { if (!response.ok) throw new Error('HTTP ' + response.status); return response.json(); })
      .then(function(data) {
        var select = document.getElementById('hostDuplicateDestination'); if (!select) return;
        [['Related destinations', data.related], ['All other destinations', data.others]].forEach(function(group) {
          if (!group[1] || !group[1].length) return;
          var element = document.createElement('optgroup'); element.label = group[0];
          group[1].forEach(function(name) { var option = document.createElement('option'); option.value = name; option.textContent = name; element.appendChild(option); });
          select.appendChild(element);
        });
      }).catch(function() { showToast('Could not load destinations.', 'danger'); });
  });
}());
</script>
