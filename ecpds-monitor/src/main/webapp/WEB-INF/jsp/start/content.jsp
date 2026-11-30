<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%
    var _startUser = (ecmwf.ecpds.master.plugin.http.model.users.User) session
            .getAttribute(ecmwf.ecpds.master.plugin.http.model.users.User.SESSION_KEY);
    var _startMessages = org.springframework.web.servlet.support.RequestContextUtils.findWebApplicationContext(request);
    java.util.function.Function<String, String> _startPath = key ->
            _startMessages.getMessage(key, null, "", request.getLocale());
    final String _certBase = _startPath.apply("admin.basepath");
    final boolean _certLink = _startMessages.getBeanNamesForType(
            ecmwf.ecpds.master.plugin.http.spring.admin.CertificatesController.class).length > 0
            && !_certBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.admin.CertificatesController
                    .canNavigate(_startUser, request.getServerName(), request.getContextPath(), _certBase + "/certificates");
    final String _certStatus  = (String) request.getAttribute("certStatus");
    final boolean _certError   = "ERROR".equals(_certStatus);
    final boolean _certWarning = "WARNING".equals(_certStatus);
    final String _certIconClass = "bi-shield-lock" + (_certError ? " text-danger" : _certWarning ? " text-warning" : "");
    final boolean _capNotSet = Boolean.TRUE.equals(request.getAttribute("criticalPasswordNotSet"));
    final String _capIconClass = "bi-key-fill" + (_capNotSet ? " text-warning" : "");
    final boolean _hasFeedback = Boolean.TRUE.equals(request.getAttribute("hasUnreviewedFeedback"));
    final String _feedbackIconClass = "bi-chat-left-text" + (_hasFeedback ? " text-warning" : "");
    final boolean _hasBadTransfers = Boolean.TRUE.equals(request.getAttribute("hasBadTransfers"));
    final String _badIconClass = "bi-hourglass-split" + (_hasBadTransfers ? " text-danger" : "");
    final boolean _originNotResolved = Boolean.TRUE.equals(request.getAttribute("originLocationNotResolved"));
    final String _originIconClass = "bi-geo-alt" + (_originNotResolved ? " text-warning" : "");
%>

<%-- Critical Password setup banner (shown to admins only when not yet configured) --%>
<%-- TLS certificate status banner (shown to admins only when action is needed) --%>

<%-- Page intro: system description + Data Portal + login notice --%>
<div class="mb-4 px-3 py-3 rounded" style="background:rgba(13,110,253,0.05); border-left:4px solid #0d6efd; font-size:0.85rem; color:var(--bs-body-color);">

    <%-- Block 1: system description --%>
    <div class="d-flex align-items-start gap-2">
        <i class="bi bi-info-circle text-primary flex-shrink-0 mt-1"></i>
        <span>
            The <%=System.getProperty("monitor.title")%> (<strong><%=System.getProperty("monitor.nickName")%></strong>)
            is a persistent repository for retrieving observational data and distributing meteorological products
            using protocols such as:
            <span class="d-inline-flex flex-wrap gap-1 ms-1 align-items-center">
                <span class="badge bg-primary">FTP</span>
                <span class="badge bg-primary">SFTP</span>
                <span class="badge bg-primary">FTPS</span>
                <span class="badge bg-primary">HTTP/S</span>
                <span class="badge bg-primary">Amazon S3</span>
                <span class="badge bg-primary">Azure</span>
                <span class="badge bg-primary">Google Cloud Storage</span>
                <span class="badge bg-primary">WebDAV</span>
            </span>
        </span>
    </div>

    <div style="border-top:1px dashed rgba(13,110,253,0.2); margin:0.65rem 0;"></div>

    <%-- Block 2: Data Portal --%>
    <div class="d-flex align-items-start gap-2">
        <i class="bi bi-cloud-arrow-down text-secondary flex-shrink-0 mt-1"></i>
        <span>
            It also implements a <strong>Data Portal</strong> accessible via:
            <span class="d-inline-flex flex-wrap gap-1 ms-1 align-items-center">
                <span class="badge bg-secondary">FTP</span>
                <span class="badge bg-secondary">SFTP</span>
                <span class="badge bg-secondary">SCP</span>
                <span class="badge bg-secondary">HTTPS</span>
                <span class="badge bg-secondary">Amazon S3</span>
                <span class="badge bg-secondary">WebDAV</span>
            </span>
            <span class="d-block mt-1" style="color:var(--bs-secondary-color);">
                <i class="bi bi-person-badge text-secondary"></i>
                Data User credentials are required to access this service.
                Key-Based Authentication is allowed with <strong>SFTP</strong> and <strong>SCP</strong>.
            </span>
        </span>
    </div>

    <div style="border-top:1px dashed rgba(13,110,253,0.2); margin:0.65rem 0;"></div>

    <%-- Block 3: login notice --%>
    <div class="d-flex align-items-start gap-2">
        <i class="bi bi-person-circle text-secondary flex-shrink-0 mt-1"></i>
        <span>
            You are logged in as <strong><c:out value="${sessionScope.ecmwf_user.commonName}"/></strong> (<c:out value="${sessionScope.ecmwf_user.uid}"/>).
            <span class="d-block mt-1" style="color:var(--bs-secondary-color);">
                <i class="bi bi-lock text-secondary"></i>
                The sections and menu items displayed below reflect your access permissions; options you are not authorised to use are automatically hidden.
            </span>
        </span>
    </div>

</div>

<jsp:include page="/WEB-INF/jsp/start/system_messages_banner.jsp" />
<jsp:include page="/WEB-INF/jsp/start/eventjournal_banner.jsp" />

<% if (_capNotSet) { %>
<div class="alert alert-warning d-flex align-items-start gap-3 mb-4" role="alert">
    <i class="bi bi-key-fill flex-shrink-0 mt-1" style="font-size:1.2rem;"></i>
    <div>
        <strong>Critical Password not configured.</strong>
        This password is required to perform irreversible administrative actions.
        <a href="<c:out value='${pageContext.request.contextPath}'/>/do/admin/criticalpassword" class="alert-link ms-1">Set it now &rarr;</a>
    </div>
</div>
<% } %>
<% if (_certError) { %>
<div class="alert alert-danger d-flex align-items-start gap-3 mb-4" role="alert">
    <i class="bi bi-shield-x flex-shrink-0 mt-1" style="font-size:1.2rem;"></i>
    <div>
        <strong>One or more TLS certificates have expired.</strong>
        Expired certificates may prevent secure connections to Monitor Servers or Data Movers.
        <% if (_certLink) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _certBase + "/certificates")%>" class="alert-link ms-1">Review certificates &rarr;</a><% } %>
    </div>
</div>
<% } else if (_certWarning) { %>
<div class="alert alert-warning d-flex align-items-start gap-3 mb-4" role="alert">
    <i class="bi bi-shield-exclamation flex-shrink-0 mt-1" style="font-size:1.2rem;"></i>
    <div>
        <strong>TLS certificate attention required.</strong>
        One or more certificates are self-signed or expiring within 30 days.
        <% if (_certLink) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _certBase + "/certificates")%>" class="alert-link ms-1">Review certificates &rarr;</a><% } %>
    </div>
</div>
<% } %>

<div class="row g-3">

    <%-- Data Storage --%>
    <c:if test="${hasDataStorage}">
    <div class="col-xl-4 col-md-6 d-flex flex-column">
        <div class="home-section-card">
            <div class="home-section-hdr" style="background:#e8f4fd;">
                <a href="<c:out value='${pageContext.request.contextPath}'/>/do/datafile" class="home-section-hdr-link"><i class="bi bi-database text-primary"></i> Data Storage</a>
            </div>
            <ul class="home-menu">
                <% if (!_startPath.apply("datafile.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("datafile.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("datafile.basepath") + "")%>"><i class="bi bi-file-earmark-text"></i>Data Files</a></li><% } %>
                <% if (!_startPath.apply("metadata.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("metadata.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("metadata.basepath") + "")%>"><i class="bi bi-tags"></i>Meta Data</a></li><% } %>
                <% if (!_startPath.apply("transfergroup.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("transfergroup.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("transfergroup.basepath") + "")%>"><i class="bi bi-collection"></i>Transfer Groups</a></li><% } %>
                <% if (!_startPath.apply("transferserver.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("transferserver.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("transferserver.basepath") + "")%>"><i class="bi bi-server"></i>Data Movers</a></li><% } %>
                <% if (!_startPath.apply("retrievalmonitoring.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("retrievalmonitoring.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("retrievalmonitoring.basepath") + "")%>"><i class="bi bi-speedometer2"></i>Retrieval Rates</a></li><% } %>
                <% if (!_startPath.apply("moverdownloads.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("moverdownloads.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("moverdownloads.basepath") + "")%>"><i class="bi bi-grid-3x3"></i>Download Activity</a></li><% } %>
                <% if (!_startPath.apply("datarates.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("datarates.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("datarates.basepath") + "")%>"><i class="bi bi-bar-chart-line"></i>Data Rates</a></li><% } %>
                <% if (!_startPath.apply("portaltraffic.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("portaltraffic.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("portaltraffic.basepath") + "")%>"><i class="bi bi-graph-up-arrow"></i>Portal Traffic</a></li><% } %>
            </ul>
        </div>
    </div>
	</c:if>

    <%-- Transmission --%>
    <c:if test="${hasTransmission}">
    <div class="col-xl-4 col-md-6 d-flex flex-column">
        <div class="home-section-card">
            <div class="home-section-hdr" style="background:#e9f7ef;">
                <a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer" class="home-section-hdr-link"><i class="bi bi-send"></i> Transmission</a>
            </div>
            <ul class="home-menu">
                <% if (!_startPath.apply("datatransfer.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("datatransfer.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("datatransfer.basepath") + "")%>"><i class="bi bi-arrow-left-right"></i>Data Transfers</a></li><% } %>
                <% if (!_startPath.apply("destination.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("destination.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("destination.basepath") + "?destinationType=-1")%>"><i class="bi bi-geo-alt"></i>Destinations</a></li><% } %>
                <% if (!_startPath.apply("transferhistory.basepath").isEmpty()
                        && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(
                        _startUser, request.getServerName(), _startPath.apply("transferhistory.basepath") + "/")) { %>
                        <% if (!_startPath.apply("destination.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("destination.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("destination.basepath") + "?destinationType=-2")%>"><i class="bi bi-broadcast"></i>Dissemination</a></li><% } %>
                        <% if (!_startPath.apply("destination.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("destination.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("destination.basepath") + "?destinationType=-3")%>"><i class="bi bi-cloud-download"></i>Acquisition</a></li><% } %>
                <% } %>
                <% if (!_startPath.apply("host.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("host.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("host.basepath") + "")%>"><i class="bi bi-pc-display"></i>Transfer Hosts</a></li><% } %>
                <% if (!_startPath.apply("transferhistory.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("transferhistory.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("transferhistory.basepath") + "")%>"><i class="bi bi-clock-history"></i>Transfer History</a></li><% } %>
                <% if (!_startPath.apply("method.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("method.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("method.basepath") + "")%>"><i class="bi bi-diagram-3"></i>Transfer Methods</a></li><% } %>
                <% if (!_startPath.apply("module.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("module.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("module.basepath") + "")%>"><i class="bi bi-puzzle"></i>Transfer Modules</a></li><% } %>
            </ul>
        </div>
    </div>
	</c:if>

    <%-- Access Control --%>
    <c:if test="${hasAccessControl}">
    <div class="col-xl-4 col-md-6 d-flex flex-column">
        <div class="home-section-card">
            <div class="home-section-hdr" style="background:#fff8e6;">
                <a href="<c:out value='${pageContext.request.contextPath}'/>/do/user" class="home-section-hdr-link"><i class="bi bi-shield-lock text-warning"></i> Access Control</a>
            </div>
            <ul class="home-menu">
                <% if (!_startPath.apply("user.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("user.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("user.basepath") + "")%>"><i class="bi bi-people"></i>Web Users</a></li><% } %>
                <% if (!_startPath.apply("category.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("category.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("category.basepath") + "")%>"><i class="bi bi-folder"></i>Web Categories</a></li><% } %>
                <% if (!_startPath.apply("resource.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("resource.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("resource.basepath") + "")%>"><i class="bi bi-files"></i>Web Resources</a></li><% } %>
                <% if (!_startPath.apply("event.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("event.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("event.basepath") + "")%>"><i class="bi bi-journal-text"></i>Web Events Log</a></li><% } %>
                <% if (!_startPath.apply("incoming.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("incoming.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("incoming.basepath") + "")%>"><i class="bi bi-person-badge"></i>Data Users</a></li><% } %>
                <% if (!_startPath.apply("policy.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("policy.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("policy.basepath") + "")%>"><i class="bi bi-shield-check"></i>Data Policies</a></li><% } %>
                <% if (!_startPath.apply("history.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("history.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("history.basepath") + "")%>"><i class="bi bi-list-ul"></i>Data Events Log</a></li><% } %>
                <% if (!_startPath.apply("apiclient.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("apiclient.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("apiclient.basepath") + "")%>"><i class="bi bi-key"></i>API Clients</a></li><% } %>
                <% if (!_startPath.apply("apievent.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("apievent.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("apievent.basepath") + "")%>"><i class="bi bi-journal-code"></i>API Events Log</a></li><% } %>
            </ul>
        </div>
    </div>
    </c:if>

    <%-- Admin Tasks --%>
    <c:if test="${hasAdmin}">
    <div class="col-xl-4 col-md-6 d-flex flex-column">
        <div class="home-section-card">
            <div class="home-section-hdr" style="background:#f3f4f6;">
                <a href="<c:out value='${pageContext.request.contextPath}'/>/do/admin" class="home-section-hdr-link"><i class="bi bi-gear text-secondary"></i> Admin Tasks</a>
            </div>
            <ul class="home-menu">
                <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/filter")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/filter")%>"><i class="bi bi-file-zip"></i>Compress Files</a></li><% } %>
                <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/requeue")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/requeue")%>"><i class="bi <%=_badIconClass%>"></i>Outstanding Transfers</a></li><% } %>
                <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/schedulertraffic")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/schedulertraffic")%>"><i class="bi bi-arrow-left-right"></i>Scheduler Traffic</a></li><% } %>
                <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/upload")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/upload")%>"><i class="bi bi-upload"></i>Upload Files</a></li><% } %>
                <% if (!_startPath.apply("admin.feedback.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.feedback.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.feedback.basepath") + "")%>"><i class="bi <%=_feedbackIconClass%>"></i>User Feedback</a></li><% } %>
                <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/metafields")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/metafields")%>"><i class="bi bi-list-check"></i>Metadata Fields</a></li><% } %>
                <% if (_certLink) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _certBase + "/certificates")%>"><i class="bi <%=_certIconClass%>"></i>TLS Certificates</a></li><% } %>
                <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/criticalpassword")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/criticalpassword")%>"><i class="bi <%=_capIconClass%>"></i>Critical Password</a></li><% } %>
                <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/origin")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/origin")%>"><i class="bi <%=_originIconClass%>"></i>Origin Location</a></li><% } %>
                <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/productmessages")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/productmessages")%>"><i class="bi bi-envelope-paper-fill"></i>Product Messages</a></li><% } %>
                <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/monitoringcolors")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/monitoringcolors")%>"><i class="bi bi-palette-fill"></i>Monitoring Status Colors</a></li><% } %>
                <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/storagepolicies")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/storagepolicies")%>"><i class="bi bi-hdd-stack-fill"></i>Storage Lifecycle Policies</a></li><% } %>
                <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/networkweather")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/networkweather")%>"><i class="bi bi-cloud-sun"></i>Network Weather</a></li><% } %>
                <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/productdescriptions")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/productdescriptions")%>"><i class="bi bi-card-list"></i>Product Descriptions</a></li><% } %>
                <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/systemmessages")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/systemmessages")%>"><i class="bi bi-megaphone-fill"></i>System Messages</a></li><% } %>
                <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/logincontent")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/logincontent")%>"><i class="bi bi-chat-quote"></i>Login Page Content</a></li><% } %>
                <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/purge")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/purge")%>"><i class="bi bi-trash3-fill"></i> Purge All Data</a></li><% } %>
            </ul>
        </div>
    </div>
    </c:if>

    <%-- Operations --%>
    <c:if test="${hasOperations}">
            <div class="col-xl-4 col-md-6 d-flex flex-column">
                <div class="home-section-card">
                    <div class="home-section-hdr" style="background:#e8f7f7;">
                        <a href="<c:out value='${pageContext.request.contextPath}'/>/do/operations" class="home-section-hdr-link"><i class="bi bi-eye text-info"></i> Operations</a>
                    </div>
                    <ul class="home-menu">
                        <% if (!_startPath.apply("monitoring.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("monitoring.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("monitoring.basepath") + "")%>"><i class="bi bi-grid-3x3-gap-fill"></i>Monitoring Overview</a></li><% } %>
                        <% if (!_startPath.apply("monitoring.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("monitoring.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("monitoring.basepath") + "?type=9|10|11|12|13|14|15|16|17|19|21|22|24|25|26|28|29|30&status=&network=&")%>"><i class="bi bi-broadcast-pin"></i>Dissemination</a></li><% } %>
                        <% if (!_startPath.apply("monitoring.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("monitoring.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("monitoring.basepath") + "?type=0|1|2|3|4|5|6|7|8|18|20|21|22|23|27&status=&network=&")%>"><i class="bi bi-cloud-arrow-down"></i>Acquisition</a></li><% } %>
                        <% if (!_startPath.apply("monitoring.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("monitoring.basepath") + "/globe")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("monitoring.basepath") + "/globe")%>"><i class="bi bi-globe2"></i>Live Earth</a></li><% } %>
                        <% if (!_startPath.apply("monitoring.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("monitoring.basepath") + "/topology")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("monitoring.basepath") + "/topology")%>"><i class="bi bi-diagram-3"></i>System Topology</a></li><% } %>
                        <% if (!_startPath.apply("monitoring.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("monitoring.basepath") + "/mqtt")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("monitoring.basepath") + "/mqtt")%>"><i class="bi bi-broadcast"></i>MQTT Activity</a></li><% } %>
                        <jsp:include page="/WEB-INF/jsp/start/eventjournal_menu.jsp" />
                        <% if (!_startPath.apply("monitoring.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("monitoring.basepath") + "/delaynotification")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("monitoring.basepath") + "/delaynotification")%>"><i class="bi bi-bell"></i>Delay Notification</a></li><% } %>
                    </ul>
                </div>
            </div>
    </c:if>

</div>
