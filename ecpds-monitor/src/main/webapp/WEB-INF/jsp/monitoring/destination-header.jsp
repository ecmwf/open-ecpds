<%@ page  %>
<%@ taglib uri="jakarta.tags.core" prefix="c"%>
<%@ taglib prefix="fn" uri="jakarta.tags.functions"%>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor"%>
<%
    var messages = org.springframework.web.servlet.support.RequestContextUtils.findWebApplicationContext(request);
    pageContext.setAttribute("destinationBase", messages.getMessage("destination.basepath", null, "", request.getLocale()));
    pageContext.setAttribute("timelineBase", messages.getMessage("monitoring.timeline.basepath", null, "", request.getLocale()));
    pageContext.setAttribute("historyBase", messages.getMessage("transferhistory.basepath", null, "", request.getLocale()));
    var assistantDestination = request.getAttribute("destination");
    pageContext.setAttribute("destinationAssistantAvailable",
            assistantDestination instanceof ecmwf.ecpds.master.plugin.http.model.transfer.Destination
            && ecmwf.ecpds.master.plugin.http.spring.AssistantEmbedController.canOfferDestination(request,
                    messages, ((ecmwf.ecpds.master.plugin.http.model.transfer.Destination) assistantDestination).getId()));
%>
<c:set var="_ds" value="${destination.formattedStatus}"/>
<c:set var="_dsb" value="${fn:contains(_ds, '-') ? fn:substringBefore(_ds, '-') : _ds}"/>
<c:if test="${not empty destinationDetailActionForm}">
    <c:set var="_destDate" value="${destinationDetailActionForm.date}" />
</c:if>
<c:if test="${empty destinationDetailActionForm}">
    <c:set var="_destDate" value="${param['date']}" />
</c:if>
<div class="dest-page-header mb-3" data-destination="<c:out value='${destination.name}'/>" data-context="<c:out value='${pageContext.request.contextPath}'/>">
    <div class="d-flex align-items-center gap-2 flex-wrap mb-1">
        <c:if test="${not destination.active}"><i class="bi bi-slash-circle-fill text-danger" title="Destination is disabled" style="font-size:0.9rem;align-self:center;"></i></c:if>
        <a class="dest-page-name text-decoration-none" href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination/<monitor:pathSegment value="${destination.name}"/>"<c:if test="${not destination.active}"> style="text-decoration:line-through !important;color:var(--bs-secondary-color)"</c:if>><c:out value="${destination.name}"/></a>
        <div class="d-flex gap-2 align-items-center flex-wrap dest-badge-group">
        <jsp:include page="/WEB-INF/jsp/monitoring/destination-flag.jsp"/>
        <jsp:include page="/WEB-INF/jsp/monitoring/destination-type-badge.jsp"/>
        <c:choose>
            <c:when test="${_dsb == 'Idle'}">
                <a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination?destinationStatus=<c:out value="${_dsb}"/>&amp;destinationSearch=" class="dest-type-link" title="Show all <c:out value="${_dsb}"/> destinations"><span class="badge bg-secondary fs-status"><c:out value="${_ds}"/></span></a>
            </c:when>
            <c:when test="${_dsb == 'Running'}">
                <a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination?destinationStatus=<c:out value="${_dsb}"/>&amp;destinationSearch=" class="dest-type-link" title="Show all <c:out value="${_dsb}"/> destinations"><span class="badge bg-success fs-status"><c:out value="${_ds}"/></span></a>
            </c:when>
            <c:when test="${_dsb == 'Restarting' or _dsb == 'Resending'}">
                <a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination?destinationStatus=<c:out value="${_dsb}"/>&amp;destinationSearch=" class="dest-type-link" title="Show all <c:out value="${_dsb}"/> destinations"><span class="badge bg-info text-dark fs-status"><c:out value="${_ds}"/></span></a>
            </c:when>
            <c:when test="${_dsb == 'Waiting' or _dsb == 'Retrying' or _dsb == 'Interrupted'}">
                <a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination?destinationStatus=<c:out value="${_dsb}"/>&amp;destinationSearch=" class="dest-type-link" title="Show all <c:out value="${_dsb}"/> destinations"><span class="badge bg-warning text-dark fs-status"><c:out value="${_ds}"/></span></a>
            </c:when>
            <c:when test="${_dsb == 'Initialized' or _dsb == 'Stopped' or _dsb == 'NoHosts' or _dsb == 'Failed'}">
                <a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination?destinationStatus=<c:out value="${_dsb}"/>&amp;destinationSearch=" class="dest-type-link" title="Show all <c:out value="${_dsb}"/> destinations"><span class="badge bg-danger fs-status"><c:out value="${_ds}"/></span></a>
            </c:when>
            <c:otherwise>
                <a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination?destinationStatus=<c:out value="${_dsb}"/>&amp;destinationSearch=" class="dest-type-link" title="Show all <c:out value="${_dsb}"/> destinations"><span class="badge bg-secondary fs-status"><c:out value="${_ds}"/></span></a>
            </c:otherwise>
        </c:choose>
        <c:if test="${not destination.showInMonitors}">
            <i class="bi bi-eye-slash text-muted" title="Not shown in Monitor Display" style="font-size:0.85rem;"></i>
        </c:if>
        <c:if test="${not empty destination.filterName and destination.filterName ne 'none'}">
            <jsp:include page="/WEB-INF/jsp/monitoring/compression-icon.jsp"><jsp:param name="name" value="${destination.filterName}"/></jsp:include>
        </c:if>
        <c:if test="${not empty destination.proxyHostsAndPriorities}">
            <i class="bi bi-hdd-network text-secondary" title="Uses a Proxy Host" style="font-size:0.9rem;"></i>
        </c:if>
        </div>
        <%-- Desktop: full icon bar, hidden on mobile --%>
        <div id="_destIconBar" class="d-none d-md-flex gap-2 align-items-center ms-auto">
        <monitor:authorized basePathKey="destination.basepath" paths="">
        <div class="d-flex gap-1 align-items-center">
        <a href='<c:out value="${pageContext.request.contextPath}"/><c:out value="${destinationBase}"/>' class="btn btn-sm btn-outline-secondary" title="All Destinations"><i class="bi bi-arrow-left"></i></a>
        <c:if test="${not empty destination.id}">
        <a id="_destMainPageBtn" href='<c:out value="${pageContext.request.contextPath}"/><c:out value="${destinationBase}"/>/<monitor:pathSegment value="${destination.id}"/>'
           class="btn btn-sm btn-outline-secondary" title="Destination Main Page"><i class="bi bi-house"></i></a>
        </c:if>
        <c:if test="${destinationAssistantAvailable}"><a href='<c:out value="${pageContext.request.contextPath}"/>/do/assistant?destination=<monitor:queryValue value="${destination.id}"/>' class="btn btn-sm btn-outline-secondary" title="Ask assistant" aria-label="Ask assistant"><i class="bi bi-chat-dots"></i></a></c:if>
        </div>
        <div style="border-left:1px solid var(--bs-border-color);height:1.5rem;"></div>

        </monitor:authorized>
        <c:set var="_destCanCreate" value="false"/>
        <c:set var="_destCanEdit" value="false"/>
        <c:set var="_destCanDelete" value="false"/>
        <monitor:authorized basePathKey="destination.basepath" paths="/edit/insert_form"><c:set var="_destCanCreate" value="true"/></monitor:authorized>
        <c:if test="${not empty destination.id}">
          <monitor:authorized basePathKey="destination.basepath" paths="/edit/update_form/${destination.id}"><c:set var="_destCanEdit" value="true"/></monitor:authorized>
          <monitor:authorized basePathKey="destination.basepath" paths="/edit/delete_form/${destination.id}"><c:set var="_destCanDelete" value="true"/></monitor:authorized>
        </c:if>
        <c:set var="_destHasEditGroup" value="${_destCanCreate or _destCanEdit or _destCanDelete}"/>
        <c:if test="${_destHasEditGroup}">
        <div class="d-flex gap-1 align-items-center">
            <c:if test="${_destCanCreate}">
            <a href='<c:out value="${pageContext.request.contextPath}"/><c:out value="${destinationBase}"/>/edit/insert_form'
               class="btn btn-sm btn-outline-success" title="Create new destination"><i class="bi bi-plus-circle"></i></a>
            </c:if>
            <c:if test="${_destCanEdit}">
            <a href='<c:out value="${pageContext.request.contextPath}"/><c:out value="${destinationBase}"/>/edit/update_form/<monitor:pathSegment value="${destination.id}"/>'
               class="btn btn-sm btn-outline-primary" title="Edit this destination"><i class="bi bi-pencil"></i></a>
            </c:if>
            <c:if test="${_destCanDelete}">
            <a href='<c:out value="${pageContext.request.contextPath}"/><c:out value="${destinationBase}"/>/edit/delete_form/<monitor:pathSegment value="${destination.id}"/>'
               class="btn btn-sm btn-outline-danger" title="Delete this destination"><i class="bi bi-trash"></i></a>
            </c:if>
            <c:if test="${_destCanCreate and not empty destination.id}">
            <a href='<c:out value="${pageContext.request.contextPath}"/><c:out value="${destinationBase}"/>/edit/insert_form?fromDestination=<monitor:queryValue value="${destination.name}"/>'
               class="btn btn-sm btn-outline-warning" title="Duplicate this destination"><i class="bi bi-copy"></i></a>
            </c:if>
        </div>
        </c:if>
        <c:if test="${not empty destination.id}">
        <div class="d-flex gap-1 align-items-center"<c:if test="${_destHasEditGroup}"> style="border-left:1px solid var(--bs-border-color);padding-left:0.5rem;"</c:if>>
            <monitor:authorized basePathKey="destination.basepath" paths="/${destination.id}">
            <a href='<c:out value="${pageContext.request.contextPath}"/><c:out value="${destinationBase}"/>/<monitor:pathSegment value="${destination.id}"/>?mode=parameters'
               class="btn btn-sm btn-outline-secondary position-relative" title="Parameters"<c:if test="${destPropErrors}"> data-prop-errors="true"</c:if>><i class="bi bi-sliders"></i><c:if test="${destPropErrors}"><span class="position-absolute top-0 start-100 translate-middle badge rounded-pill bg-danger" style="font-size:0.5rem;padding:2px 3px;line-height:1;min-width:0;" title="Properties contain errors"><i class="bi bi-exclamation-circle-fill"></i></span></c:if></a>

            </monitor:authorized>
            <a href='<c:out value="${pageContext.request.contextPath}"/><c:out value="${destinationBase}"/>/<monitor:pathSegment value="${destination.id}"/>?mode=datausers'
               id="_destDataUsersBtn"
               class="btn btn-sm btn-outline-secondary position-relative" title="Data Users"><i class="bi bi-people"></i></a>
            <a href='<c:out value="${pageContext.request.contextPath}"/><c:out value="${destinationBase}"/>/<monitor:pathSegment value="${destination.id}"/>?mode=traffic'
               class="btn btn-sm btn-outline-secondary" title="Data Rates"><i class="bi bi-graph-up"></i></a>
            <a href='<c:out value="${pageContext.request.contextPath}"/><c:out value="${destinationBase}"/>/<monitor:pathSegment value="${destination.id}"/>?mode=changelog'
               class="btn btn-sm btn-outline-secondary" title="Changes Log"><i class="bi bi-clock-history"></i></a>
            <a href='<c:out value="${pageContext.request.contextPath}"/><c:out value="${timelineBase}"/>/<monitor:pathSegment value="${destination.id}"/><c:if test="${not empty _destDate}">?date=<monitor:queryValue value="${_destDate}"/></c:if>'
               class="btn btn-sm btn-outline-secondary" title="Transfer Timeline"><i class="bi bi-calendar3"></i></a>
            <a href='<c:out value="${pageContext.request.contextPath}"/>/do/monitoring/unsuccessful/<monitor:pathSegment value="${destination.id}"/>'
               id="_destOutstandingBtn"
               class="btn btn-sm btn-outline-secondary position-relative" title="Outstanding"><i class="bi bi-hourglass-split"></i></a>
            <monitor:authorized basePathKey="transferhistory.basepath" paths="/">
            <a href='<c:out value="${pageContext.request.contextPath}"/><c:out value="${historyBase}"/>?destinationName=<monitor:queryValue value="${destination.id}"/><c:if test="${not empty _destDate}">&amp;date=<monitor:queryValue value="${_destDate}"/></c:if>&amp;fromDestination=true'
               class="btn btn-sm btn-outline-secondary" title="Transfer History"><i class="bi bi-archive"></i></a>

            </monitor:authorized>
            <monitor:authorized basePathKey="destination.basepath" paths="/metadata/${destination.id}">
            <a href='<c:out value="${pageContext.request.contextPath}"/><c:out value="${destinationBase}"/>/metadata/<monitor:pathSegment value="${destination.id}"/>'
               class="btn btn-sm btn-outline-secondary" title="Metadata"><i class="bi bi-paperclip"></i></a>

            </monitor:authorized>
        </div>
        <%-- Alias group: Graph / Aliased From / Aliases To --%>
        <div class="d-flex gap-1 align-items-center" style="border-left:1px solid var(--bs-border-color);padding-left:0.5rem;">
            <a href='<c:out value="${pageContext.request.contextPath}"/><c:out value="${destinationBase}"/>/<monitor:pathSegment value="${destination.id}"/>?mode=aliasgraph'
               class="btn btn-sm btn-outline-secondary" title="Alias Graph"><i class="bi bi-diagram-3"></i></a>
            <a href='<c:out value="${pageContext.request.contextPath}"/><c:out value="${destinationBase}"/>/<monitor:pathSegment value="${destination.id}"/>?mode=aliasesfrom'
               class="btn btn-sm btn-outline-secondary" title="Aliased From"><i class="bi bi-arrow-left-circle"></i></a>
            <a href='<c:out value="${pageContext.request.contextPath}"/><c:out value="${destinationBase}"/>/<monitor:pathSegment value="${destination.id}"/>?mode=aliasesto'
               class="btn btn-sm btn-outline-secondary" title="Aliases To"><i class="bi bi-arrow-right-circle"></i></a>
        </div>
        </c:if>
        </div><%-- end #_destIconBar --%>

        <%-- Mobile: ⋯ dropdown, hidden on md+ --%>
        <div class="d-md-none ms-auto dest-mobile-menu">
            <div class="dropdown">
                <button class="btn btn-sm btn-outline-secondary dropdown-toggle" type="button"
                        id="_destActionsToggle" data-bs-toggle="dropdown" aria-expanded="false"
                        title="Actions">
                    <i class="bi bi-three-dots"></i>
                </button>
                <ul class="dropdown-menu dropdown-menu-end" id="_destActionsMenu" aria-labelledby="_destActionsToggle"></ul>
            </div>
        </div>
        <script>
        (function() {
            document.addEventListener('DOMContentLoaded', function() {
                var bar  = document.getElementById('_destIconBar');
                var menu = document.getElementById('_destActionsMenu');
                if (!bar || !menu) return;
                function addItem(a) {
                    var li   = document.createElement('li');
                    var item = document.createElement('a');
                    item.className = 'dropdown-item';
                    item.href = a.getAttribute('href');
                    var ic = a.querySelector('i[class]');
                    if (ic) {
                        var icon = document.createElement('i');
                        icon.className = ic.className + ' me-2';
                        item.appendChild(icon);
                    }
                    item.appendChild(document.createTextNode(a.getAttribute('data-label') || a.title || a.textContent.trim()));
                    if (a.getAttribute('data-prop-errors') === 'true') {
                        item.style.display = 'flex';
                        item.style.alignItems = 'center';
                        item.style.gap = '0.5rem';
                        var eb = document.createElement('span');
                        eb.className = 'badge rounded-pill bg-danger ms-auto';
                        eb.style.cssText = 'font-size:0.55rem;padding:3px 4px;line-height:1;';
                        eb.innerHTML = '<i class="bi bi-exclamation-circle-fill"></i>';
                        eb.title = 'Properties contain errors';
                        item.appendChild(eb);
                    }
                    li.appendChild(item);
                    menu.appendChild(li);
                }
                function addDivider() {
                    if (menu.children.length === 0) return;
                    var li = document.createElement('li');
                    li.innerHTML = '<hr class="dropdown-divider m-1">';
                    menu.appendChild(li);
                }
                Array.from(bar.children).forEach(function(child) {
                    if (child.tagName === 'A') {
                        addItem(child);
                    } else if (child.tagName === 'DIV' && child.querySelector('a')) {
                        addDivider();
                        Array.from(child.querySelectorAll('a')).forEach(addItem);
                    }
                    /* <div style="border-left:..."> separators: skip, handled by addDivider() */
                });
                // Mark the active page icon on both the desktop bar and mobile menu.
                // Matching rules:
                //  - Icons with ?mode=X  → active only when current URL also has ?mode=X
                //  - Icons without mode= → active when pathname matches AND current URL
                //    has no mode= (covers status/date filter params on the main page)
                var curPath   = window.location.pathname;
                var curParams = new URLSearchParams(window.location.search);
                var curMode   = curParams.get('mode') || '';
                function isActive(a) {
                    if (a.pathname !== curPath) return false;
                    var aMode = new URLSearchParams(a.search).get('mode') || '';
                    return aMode === curMode;
                }
                Array.from(bar.querySelectorAll('a.btn')).forEach(function(a) {
                    if (isActive(a)) a.classList.add('active');
                });
                Array.from(menu.querySelectorAll('a.dropdown-item')).forEach(function(item) {
                    var u = new URL(item.href, window.location.origin);
                    var aMode = new URLSearchParams(u.search).get('mode') || '';
                    if (u.pathname === curPath && aMode === curMode) item.classList.add('active');
                });
            });
        })();
        (function() {
            var header = document.querySelector('.dest-page-header');
            var destName = header.dataset.destination;
            if (!destName) return;
            // Shared state so whichever runs last (fetch or DOMContentLoaded) can apply the badge.
            var _duCount = 0;
            function applyMobileBadge() {
                if (!_duCount) return;
                var menu = document.getElementById('_destActionsMenu');
                if (!menu) return;
                Array.from(menu.querySelectorAll('a.dropdown-item')).forEach(function(item) {
                    if (item.href && item.href.indexOf('mode=datausers') !== -1
                            && !item.querySelector('.du-mobile-badge')) {
                        var b = document.createElement('span');
                        b.className = 'badge rounded-pill bg-success ms-auto du-mobile-badge';
                        b.style.cssText = 'font-size:0.6rem;padding:2px 4px;line-height:1;';
                        b.textContent = _duCount;
                        item.style.display = 'flex';
                        item.style.alignItems = 'center';
                        item.appendChild(b);
                    }
                });
            }
            document.addEventListener('DOMContentLoaded', applyMobileBadge);
            fetch(header.dataset.context + '/do/transfer/destination/' + encodeURIComponent(destName) + '?json=dataUsersCount')
                .then(function(r) { return r.ok ? r.json() : null; })
                .then(function(data) {
                    if (!data || !data.count) return;
                    _duCount = data.count;
                    var btn = document.getElementById('_destDataUsersBtn');
                    if (btn) {
                        var badge = document.createElement('span');
                        badge.className = 'position-absolute top-0 start-100 translate-middle badge rounded-pill bg-success';
                        badge.style.cssText = 'font-size:0.6rem;padding:2px 4px;line-height:1;';
                        badge.textContent = _duCount;
                        btn.appendChild(badge);
                    }
                    var sidebar = document.getElementById('_destDataUsersSidebarBadge');
                    if (sidebar) {
                        sidebar.className = 'badge rounded-pill bg-success ms-1';
                        sidebar.style.cssText = 'font-size:0.6rem;padding:2px 4px;line-height:1;vertical-align:middle;';
                        sidebar.textContent = _duCount;
                    }
                    applyMobileBadge();
                })
                .catch(function() {});
        })();
        (function() {
            var header = document.querySelector('.dest-page-header');
            var destName = header.dataset.destination;
            if (!destName) return;
            var _badCount = 0;
            function applyOutstandingMobileBadge() {
                if (!_badCount) return;
                var menu = document.getElementById('_destActionsMenu');
                if (!menu) return;
                Array.from(menu.querySelectorAll('a.dropdown-item')).forEach(function(item) {
                    if (item.href && item.href.indexOf('/do/monitoring/unsuccessful/') !== -1
                            && !item.querySelector('.outstanding-mobile-badge')) {
                        var b = document.createElement('span');
                        b.className = 'badge rounded-pill bg-danger ms-auto outstanding-mobile-badge';
                        b.style.cssText = 'font-size:0.6rem;padding:2px 4px;line-height:1;';
                        b.textContent = _badCount;
                        item.style.display = 'flex';
                        item.style.alignItems = 'center';
                        item.appendChild(b);
                    }
                });
            }
            document.addEventListener('DOMContentLoaded', applyOutstandingMobileBadge);
            fetch(header.dataset.context + '/do/transfer/destination/' + encodeURIComponent(destName) + '?json=badTransfersCount')
                .then(function(r) { return r.ok ? r.json() : null; })
                .then(function(data) {
                    if (!data || !data.count) return;
                    _badCount = data.count;
                    var btn = document.getElementById('_destOutstandingBtn');
                    if (btn) {
                        var badge = document.createElement('span');
                        badge.className = 'position-absolute top-0 start-100 translate-middle badge rounded-pill bg-danger';
                        badge.style.cssText = 'font-size:0.6rem;padding:2px 4px;line-height:1;';
                        badge.textContent = _badCount;
                        btn.appendChild(badge);
                    }
                    var sidebar = document.getElementById('_destOutstandingSidebarBadge');
                    if (sidebar) {
                        sidebar.className = 'badge rounded-pill bg-danger ms-1';
                        sidebar.style.cssText = 'font-size:0.6rem;padding:2px 4px;line-height:1;vertical-align:middle;';
                        sidebar.textContent = _badCount;
                    }
                    applyOutstandingMobileBadge();
                })
                .catch(function() {});
        })();
        </script>
    </div>
    <c:if test="${not empty destination.comment}">
        <p class="dest-page-comment"><c:out value="${destination.comment}"/></p>
    </c:if>
    <c:if test="${not empty destination.ecUserName}">
        <p class="mb-0 small text-muted">
            <i class="bi bi-person-fill me-1"></i><c:choose>
                <c:when test="${not empty destination.userMail}"><a href="mailto:<c:out value='${destination.userMail}'/>" class="text-muted"><c:out value="${destination.ecUserName}"/></a></c:when>
                <c:otherwise><c:out value="${destination.ecUserName}"/></c:otherwise>
            </c:choose>
        </p>
    </c:if>
</div>
