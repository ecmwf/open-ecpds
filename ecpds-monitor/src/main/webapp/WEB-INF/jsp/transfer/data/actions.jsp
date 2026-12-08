<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<div class="dest-page-header mb-3">
<div class="d-flex align-items-center gap-2 flex-wrap mb-1">
  <i class="bi bi-arrow-left-right text-success flex-shrink-0"></i>
  <span class="fw-semibold">Data Transfer:&nbsp;<strong><c:out value="${datatransfer.id}"/></strong></span>
  <div id="transfer-detail-actions" class="ms-auto d-none d-sm-flex flex-wrap gap-2 align-items-center">
    <div class="transfer-action-group d-flex gap-1 align-items-center">
    <c:if test="${canListTransfers}"><a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/data" class="btn btn-sm btn-outline-secondary" title="All Data Transfers"><i class="bi bi-arrow-left"></i></a></c:if>
    </div>
    <div class="transfer-action-group d-flex gap-1 align-items-center">
    <c:set var="deletePath" value="/deletions/${datatransfer.destinationName}/deleteTransferForm/${datatransfer.id}"/>
    <monitor:authorized basePathKey="destination.basepath" paths="${deletePath}">
      <c:choose><c:when test="${not datatransfer.deleted}"><a class="btn btn-sm btn-outline-danger" title="Delete this Data Transfer" data-label="Delete" href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination/deletions/<monitor:pathSegment value='${datatransfer.destinationName}'/>/deleteTransferForm/<monitor:pathSegment value='${datatransfer.id}'/>"><i class="bi bi-trash"></i></a></c:when><c:otherwise><button class="btn btn-sm btn-outline-danger" disabled title="Already deleted" data-label="Delete"><i class="bi bi-trash"></i></button></c:otherwise></c:choose>
    </monitor:authorized>
    <c:set var="downloadPath" value="/operations/${datatransfer.destinationName}/download/${datatransfer.id}"/>
    <monitor:authorized basePathKey="destination.basepath" paths="${downloadPath}">
      <c:choose><c:when test="${datatransfer.canBeDownloaded}"><a class="btn btn-sm btn-outline-primary" title="Download" href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination/operations/<monitor:pathSegment value='${datatransfer.destinationName}'/>/download/<monitor:pathSegment value='${datatransfer.id}'/>"><i class="bi bi-cloud-download"></i></a></c:when><c:otherwise><button class="btn btn-sm btn-outline-primary" disabled title="Not available for download" data-label="Download"><i class="bi bi-cloud-download"></i></button></c:otherwise></c:choose>
    </monitor:authorized>
    <monitor:inspectTransfer transfer="${datatransfer}" placement="toolbar"/>
    </div>
    <div class="transfer-action-group d-flex gap-1 align-items-center">
    <c:forEach var="operation" items="${transferActions}">
      <monitor:authorized basePathKey="destination.basepath" paths="${operation.path}">
        <form method="post" class="d-flex mb-0" action="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination/operations/<monitor:pathSegment value='${datatransfer.destinationName}'/>/<monitor:pathSegment value='${operation.name}'/>/<monitor:pathSegment value='${datatransfer.id}'/>">
          <input type="hidden" name="csrf" value="<c:out value='${csrf}'/>"><input type="hidden" name="from" value="transfer">
          <button type="submit" class="btn btn-sm btn-outline-${operation.color}" title="<c:out value='${operation.label}'/>" ${operation.enabled ? '' : 'disabled'}><i class="bi ${operation.icon}"></i><span class="visually-hidden"><c:out value="${operation.label}"/></span></button>
        </form>
      </monitor:authorized>
    </c:forEach>
    </div>
  </div>
  <div class="ms-auto d-sm-none">
  <div id="transfer-detail-mobile" class="dropdown">
    <button class="btn btn-sm btn-outline-secondary dropdown-toggle" id="transfer-detail-toggle" type="button" data-bs-toggle="dropdown" aria-expanded="false" aria-label="Transfer actions"><i class="bi bi-three-dots"></i></button>
    <ul id="transfer-detail-menu" class="dropdown-menu dropdown-menu-end" aria-labelledby="transfer-detail-toggle"></ul>
  </div>
  </div>
</div>
</div>
<script>
document.addEventListener('DOMContentLoaded', function() {
    var bar = document.getElementById('transfer-detail-actions');
    var menu = document.getElementById('transfer-detail-menu');
    function addAction(element) {
        var copy = element.cloneNode(true);
        var action = copy.tagName === 'FORM' ? copy.querySelector('button') : copy;
        if (!action || (action.tagName !== 'A' && action.tagName !== 'BUTTON')) return;
        var icon = action.querySelector('i');
        var label = action.dataset.label || action.getAttribute('title') || action.textContent.trim();
        action.className = 'dropdown-item' + (action.classList.contains('ecpds-inspect-action') ? ' ecpds-inspect ecpds-inspect-action' : '');
        action.replaceChildren();
        if (icon) {
            icon.classList.add('me-2');
            action.appendChild(icon);
        }
        action.appendChild(document.createTextNode(label));
        if (copy.tagName === 'FORM') copy.className = 'mb-0';
        var item = document.createElement('li');
        item.appendChild(copy);
        menu.appendChild(item);
    }
    Array.from(bar.querySelectorAll('.transfer-action-group')).forEach(function(group) {
        var actions = Array.from(group.children).filter(function(element) {
            return element.tagName === 'A' || element.tagName === 'BUTTON' || element.tagName === 'FORM';
        });
        if (!actions.length) return;
        if (menu.children.length) {
            group.classList.add('border-start', 'ps-2');
            var divider = document.createElement('li');
            divider.innerHTML = '<hr class="dropdown-divider m-1">';
            menu.appendChild(divider);
        }
        actions.forEach(addAction);
    });
    if (!menu.children.length) document.getElementById('transfer-detail-mobile').hidden = true;
});
</script>
