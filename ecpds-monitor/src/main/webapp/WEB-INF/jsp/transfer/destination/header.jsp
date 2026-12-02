<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<%
    var navigationContext = org.springframework.web.servlet.support.RequestContextUtils.findWebApplicationContext(request);
    pageContext.setAttribute("destinationEditorAvailable", navigationContext != null && navigationContext
            .getBeanNamesForType(ecmwf.ecpds.master.plugin.http.spring.DestinationEditController.class).length > 0);
    pageContext.setAttribute("destinationHistoryAvailable", navigationContext != null && navigationContext
            .getBeanNamesForType(ecmwf.ecpds.master.plugin.http.spring.TransferHistoryPageController.class).length > 0);
    var headerDestination = request.getAttribute("destination");
    pageContext.setAttribute("destinationAssistantAvailable",
            navigationContext != null
            && headerDestination instanceof ecmwf.ecpds.master.plugin.http.model.transfer.Destination
            && ecmwf.ecpds.master.plugin.http.spring.AssistantEmbedController.canOfferDestination(request,
                    navigationContext, ((ecmwf.ecpds.master.plugin.http.model.transfer.Destination) headerDestination).getId()));
    pageContext.setAttribute("destinationPropertyErrors",
            headerDestination instanceof ecmwf.ecpds.master.plugin.http.model.transfer.Destination
            && ecmwf.ecpds.master.plugin.http.spring.DestinationListSupport.hasPropertyErrors(
                    (ecmwf.ecpds.master.plugin.http.model.transfer.Destination) headerDestination));
    if (headerDestination instanceof ecmwf.ecpds.master.plugin.http.dao.transfer.DestinationBean) {
        try {
            pageContext.setAttribute("destinationHasProxy",
                    !((ecmwf.ecpds.master.plugin.http.dao.transfer.DestinationBean) headerDestination)
                            .getProxyHostsAndPriorities().isEmpty());
        } catch (ecmwf.ecpds.master.plugin.http.model.transfer.TransferException ignored) {
            pageContext.setAttribute("destinationHasProxy", false);
        }
    }
%>
<c:set var="destinationUrl"><c:out value="${pageContext.request.contextPath}"/>/do/transfer/destination/<monitor:pathSegment value="${destination.name}"/></c:set>
<c:set var="destinationDate" value="${not empty destinationDetailActionForm.date ? destinationDetailActionForm.date : (not empty selectedDate ? selectedDate : param.date)}"/>
<c:set var="headerStatus" value="${fn:contains(destination.formattedStatus, '-') ? fn:substringBefore(destination.formattedStatus, '-') : destination.formattedStatus}"/>
<c:set var="headerStatusClass" value="${headerStatus == 'Running' ? 'bg-success' : (headerStatus == 'Restarting' or headerStatus == 'Resending' ? 'bg-info text-dark' : (headerStatus == 'Waiting' or headerStatus == 'Retrying' or headerStatus == 'Interrupted' ? 'bg-warning text-dark' : (headerStatus == 'Initialized' or headerStatus == 'Stopped' or headerStatus == 'NoHosts' or headerStatus == 'Failed' ? 'bg-danger' : 'bg-secondary')))}"/>
<div class="dest-page-header mb-3">
  <div class="d-flex align-items-center gap-2 flex-wrap mb-1">
    <c:if test="${not destination.active}"><i class="bi bi-slash-circle-fill text-danger" title="Destination is disabled"></i></c:if>
    <a class="dest-page-name text-decoration-none<c:if test='${not destination.active}'> text-decoration-line-through</c:if>" href="${destinationUrl}"><c:out value="${destination.name}"/></a>
    <div class="d-flex gap-2 align-items-center flex-wrap dest-badge-group">
      <jsp:include page="/WEB-INF/jsp/monitoring/destination-flag.jsp"/>
      <jsp:include page="/WEB-INF/jsp/monitoring/destination-type-badge.jsp"/>
      <c:if test="${not empty destination.formattedStatus}"><span class="badge destination-status ${headerStatusClass}"><c:out value="${destination.formattedStatus}"/></span></c:if>
      <c:if test="${not destination.showInMonitors}"><i class="bi bi-eye-slash text-muted" title="Not shown in Monitor Display"></i></c:if>
      <c:if test="${not empty destination.filterName and destination.filterName ne 'none'}"><jsp:include page="/WEB-INF/jsp/monitoring/compression-icon.jsp"><jsp:param name="name" value="${destination.filterName}"/></jsp:include></c:if>
      <c:if test="${destinationHasProxy}"><i class="bi bi-hdd-network text-secondary" title="Uses a Proxy Host"></i></c:if>
    </div>
    <nav id="destination-pages" class="d-none d-md-flex gap-2 align-items-center ms-auto flex-wrap" aria-label="Destination pages" data-context="<c:out value="${pageContext.request.contextPath}"/>" data-destination="<c:out value="${destination.name}"/>">
      <div class="destination-nav-group d-flex gap-1 align-items-center">
      <a class="btn btn-sm btn-outline-secondary" title="All Destinations" aria-label="All Destinations" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/destination"><i class="bi bi-arrow-left" aria-hidden="true"></i></a>
      <a class="btn btn-sm btn-outline-secondary" title="Destination Main Page" aria-label="Destination Main Page" href="${destinationUrl}"><i class="bi bi-house" aria-hidden="true"></i></a>
      <c:if test="${destinationAssistantAvailable}"><a class="btn btn-sm btn-outline-secondary" title="Ask assistant" aria-label="Ask assistant" href="<c:out value="${pageContext.request.contextPath}"/>/do/assistant?destination=<monitor:queryValue value="${destination.id}"/>"><i class="bi bi-chat-dots" aria-hidden="true"></i></a></c:if>
      </div>
      <div class="destination-nav-group d-flex gap-1 align-items-center">
      <c:if test="${destinationEditorAvailable}"><monitor:authorized basePathKey="destination.basepath" paths="/edit/insert_form">
        <a class="btn btn-sm btn-outline-success" title="Create new destination" aria-label="Create new destination" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/destination/edit/insert_form"><i class="bi bi-plus-circle" aria-hidden="true"></i></a>
      </monitor:authorized>
      <monitor:authorized basePathKey="destination.basepath" paths="/edit/update_form/${destination.name}">
        <a class="btn btn-sm btn-outline-primary" title="Edit this destination" aria-label="Edit this destination" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/destination/edit/update_form/<monitor:pathSegment value="${destination.name}"/>"><i class="bi bi-pencil" aria-hidden="true"></i></a>
      </monitor:authorized></c:if>
      <monitor:authorized basePathKey="destination.basepath" paths="/edit/delete_form/${destination.name}">
        <a class="btn btn-sm btn-outline-danger" title="Delete this destination" aria-label="Delete this destination" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/destination/edit/delete_form/<monitor:pathSegment value="${destination.name}"/>"><i class="bi bi-trash" aria-hidden="true"></i></a>
      </monitor:authorized>
      <c:if test="${destinationEditorAvailable}"><monitor:authorized basePathKey="destination.basepath" paths="/edit/insert_form">
        <a class="btn btn-sm btn-outline-warning" title="Duplicate this destination" aria-label="Duplicate this destination" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/destination/edit/insert_form?fromDestination=<monitor:queryValue value="${destination.name}"/>"><i class="bi bi-copy" aria-hidden="true"></i></a>
      </monitor:authorized></c:if>
      </div>
      <div class="destination-nav-group d-flex gap-1 align-items-center">
      <a class="btn btn-sm btn-outline-secondary position-relative" title="Parameters" aria-label="Parameters" href="${destinationUrl}?mode=parameters"><i class="bi bi-sliders" aria-hidden="true"></i><c:if test="${destinationPropertyErrors}"><span class="position-absolute top-0 start-100 translate-middle badge rounded-pill bg-danger" style="font-size:0.5rem;padding:2px 3px;line-height:1;min-width:0;" title="Properties contain errors"><i class="bi bi-exclamation-circle-fill" aria-hidden="true"></i></span></c:if></a>
      <a class="btn btn-sm btn-outline-secondary position-relative" title="Data Users" aria-label="Data Users" href="${destinationUrl}?mode=datausers"><i class="bi bi-people" aria-hidden="true"></i><span class="position-absolute top-0 start-100 translate-middle badge rounded-pill bg-success" style="font-size:0.6rem;padding:2px 4px;line-height:1;" data-count="dataUsersCount" hidden></span></a>
      <a class="btn btn-sm btn-outline-secondary" title="Traffic" aria-label="Traffic" href="${destinationUrl}?mode=traffic"><i class="bi bi-graph-up" aria-hidden="true"></i></a>
      <a class="btn btn-sm btn-outline-secondary" title="Change Log" aria-label="Change Log" href="${destinationUrl}?mode=changelog"><i class="bi bi-clock-history" aria-hidden="true"></i></a>
      <monitor:authorized basePathKey="monitoring.timeline.basepath" paths="/${destination.name}">
        <a class="btn btn-sm btn-outline-secondary" title="Timeline" aria-label="Timeline" href="<c:out value="${pageContext.request.contextPath}"/>/do/monitoring/timeline/<monitor:pathSegment value="${destination.name}"/><c:if test="${not empty destinationDate}">?date=<monitor:queryValue value="${destinationDate}"/></c:if>"><i class="bi bi-calendar3" aria-hidden="true"></i></a>
      </monitor:authorized>
      <monitor:authorized basePathKey="monitoring.basepath" paths="/unsuccessful/${destination.name}">
        <a class="btn btn-sm btn-outline-secondary position-relative" title="Outstanding" aria-label="Outstanding" href="<c:out value="${pageContext.request.contextPath}"/>/do/monitoring/unsuccessful/<monitor:pathSegment value="${destination.name}"/>"><i class="bi bi-hourglass-split" aria-hidden="true"></i><span class="position-absolute top-0 start-100 translate-middle badge rounded-pill bg-danger" style="font-size:0.6rem;padding:2px 4px;line-height:1;" data-count="badTransfersCount" hidden></span></a>
      </monitor:authorized>
      <c:if test="${destinationHistoryAvailable}"><monitor:authorized basePathKey="transferhistory.basepath" paths="/">
        <a class="btn btn-sm btn-outline-secondary" title="Transfer History" aria-label="Transfer History" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/history?destinationName=<monitor:queryValue value="${destination.name}"/>&amp;fromDestination=true<c:if test="${not empty destinationDate}">&amp;date=<monitor:queryValue value="${destinationDate}"/></c:if>"><i class="bi bi-archive" aria-hidden="true"></i></a>
      </monitor:authorized></c:if>
      <a class="btn btn-sm btn-outline-secondary" title="Metadata" aria-label="Metadata" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/destination/metadata/<monitor:pathSegment value="${destination.name}"/>"><i class="bi bi-paperclip" aria-hidden="true"></i></a>
      </div>
      <div class="destination-nav-group d-flex gap-1 align-items-center">
      <a class="btn btn-sm btn-outline-secondary" title="Alias Graph" aria-label="Alias Graph" href="${destinationUrl}?mode=aliasgraph"><i class="bi bi-diagram-3" aria-hidden="true"></i></a>
      <a class="btn btn-sm btn-outline-secondary" title="Aliases From" aria-label="Aliases From" href="${destinationUrl}?mode=aliasesfrom"><i class="bi bi-arrow-left-circle" aria-hidden="true"></i></a>
      <a class="btn btn-sm btn-outline-secondary" title="Aliases To" aria-label="Aliases To" href="${destinationUrl}?mode=aliasesto"><i class="bi bi-arrow-right-circle" aria-hidden="true"></i></a>
      </div>
    </nav>
    <div class="d-md-none ms-auto dest-mobile-menu">
      <div class="dropdown">
        <button class="btn btn-sm btn-outline-secondary dropdown-toggle" type="button" id="destination-actions-toggle" data-bs-toggle="dropdown" aria-expanded="false" aria-label="Destination actions">
          <i class="bi bi-three-dots" aria-hidden="true"></i>
        </button>
        <ul class="dropdown-menu dropdown-menu-end" id="destination-actions-menu" aria-labelledby="destination-actions-toggle"></ul>
      </div>
    </div>
  </div>
  <c:if test="${not empty destination.comment}"><p class="dest-page-comment"><c:out value="${destination.comment}"/></p></c:if>
  <c:if test="${not empty destination.ecUserName}"><p class="mb-0 small text-muted"><i class="bi bi-person-fill me-1"></i><c:choose><c:when test="${not empty destination.userMail}"><a href="mailto:<c:out value='${destination.userMail}'/>" class="text-muted"><c:out value="${destination.ecUserName}"/></a></c:when><c:otherwise><c:out value="${destination.ecUserName}"/></c:otherwise></c:choose></p></c:if>
</div>
<script>
(function () {
  const nav = document.getElementById('destination-pages');
  const menu = document.getElementById('destination-actions-menu');
  let hasGroup = false;
  nav.querySelectorAll('.destination-nav-group').forEach(function (group) {
    const links = group.querySelectorAll('a');
    if (!links.length) return;
    if (hasGroup) {
      group.classList.add('border-start', 'ps-2');
      const divider = document.createElement('li');
      divider.innerHTML = '<hr class="dropdown-divider m-1">';
      menu.appendChild(divider);
    }
    hasGroup = true;
    links.forEach(function (link) {
    const item = document.createElement('a');
    item.className = 'dropdown-item';
    item.href = link.href;
    const icon = link.querySelector('i').cloneNode(true);
    icon.classList.add('me-2');
    item.append(icon, document.createTextNode(link.title));
    const badge = link.querySelector('.badge');
    if (badge) {
      const copy = badge.cloneNode(true);
      copy.removeAttribute('data-count');
      copy.classList.remove('position-absolute', 'top-0', 'start-100', 'translate-middle');
      copy.classList.add('ms-1');
      item.classList.add('d-flex', 'align-items-center');
      if (copy.querySelector('.bi-exclamation-circle-fill')) {
        copy.style.fontSize = '0.55rem';
        copy.style.padding = '3px 4px';
      }
      item.appendChild(copy);
      link._mobileBadge = copy;
    }
    const li = document.createElement('li');
    li.appendChild(item);
    menu.appendChild(li);
    const target = new URL(link.href);
    if (target.pathname === location.pathname && (target.searchParams.get('mode') || '') === (new URLSearchParams(location.search).get('mode') || '')) {
      link.classList.add('active');
      item.classList.add('active');
    }
    });
  });
  nav.querySelectorAll('[data-count]').forEach(function (badge) {
    const url = nav.dataset.context + '/do/transfer/destination/' + encodeURIComponent(nav.dataset.destination)
        + '?json=' + encodeURIComponent(badge.dataset.count);
    fetch(url, {credentials: 'same-origin', headers: {'X-Requested-With': 'XMLHttpRequest'}})
      .then(function (response) { return response.ok ? response.json() : null; })
      .then(function (data) {
        if (data && Number.isInteger(data.count) && data.count > 0) {
          badge.textContent = String(data.count);
          badge.hidden = false;
          const mobileBadge = badge.closest('a')._mobileBadge;
          mobileBadge.textContent = badge.textContent;
          mobileBadge.hidden = false;
          document.querySelectorAll('[data-destination-count]').forEach(function (sidebarBadge) {
            if (sidebarBadge.dataset.destinationCount === badge.dataset.count) {
              sidebarBadge.textContent = badge.textContent;
              sidebarBadge.hidden = false;
            }
          });
        }
      }).catch(function () {});
  });
})();
</script>
