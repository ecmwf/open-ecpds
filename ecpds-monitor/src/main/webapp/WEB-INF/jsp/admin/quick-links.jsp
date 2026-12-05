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
<% if (ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.visible(ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.Category.TOOLS,
        _startPath.apply("admin.basepath"), _startPath.apply("admin.feedback.basepath"),
        path -> path.equals(_certBase + "/certificates") ? _certLink
                : ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), path))) { %>
<div class="col-xl-4 col-md-6 d-flex flex-column">
    <div class="home-section-card">
        <div class="home-section-hdr" style="background:#f3f4f6;">
            <a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.Category.TOOLS.href(_startPath.apply("admin.basepath")))%>" class="home-section-hdr-link"><i class="bi bi-tools text-secondary"></i> Administrative Tools</a>
        </div>
        <ul class="home-menu">
            <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/requeue")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/requeue")%>"><i class="bi <%=_badIconClass%>"></i>Outstanding Transfers</a></li><% } %>
            <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/schedulertraffic")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/schedulertraffic")%>"><i class="bi bi-arrow-left-right"></i>Scheduler Traffic</a></li><% } %>
            <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/networkweather")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/networkweather")%>"><i class="bi bi-cloud-sun"></i>Network Weather</a></li><% } %>
            <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/upload")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/upload")%>"><i class="bi bi-upload"></i>Upload Files</a></li><% } %>
            <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/filter")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/filter")%>"><i class="bi bi-file-zip"></i>Compress Files</a></li><% } %>
            <% if (!_startPath.apply("admin.feedback.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.feedback.basepath") + "")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.feedback.basepath") + "")%>"><i class="bi <%=_feedbackIconClass%>"></i>User Feedback</a></li><% } %>
            <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/purge")) { %><li class="border-top mt-2 pt-2"><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/purge")%>"><i class="bi bi-trash3-fill text-danger"></i> Purge All Data</a></li><% } %>
        </ul>
    </div>
</div>
<% } %>
<% if (ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.visible(ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.Category.CONFIGURATION,
        _startPath.apply("admin.basepath"), _startPath.apply("admin.feedback.basepath"),
        path -> path.equals(_certBase + "/certificates") ? _certLink
                : ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), path))) { %>
<div class="col-xl-4 col-md-6 d-flex flex-column">
    <div class="home-section-card">
        <div class="home-section-hdr" style="background:#f3f4f6;">
            <a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.Category.CONFIGURATION.href(_startPath.apply("admin.basepath")))%>" class="home-section-hdr-link"><i class="bi bi-gear text-secondary"></i> System Configuration</a>
        </div>
        <ul class="home-menu">
            <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/metafields")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/metafields")%>"><i class="bi bi-list-check"></i>Metadata Fields</a></li><% } %>
            <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/storagepolicies")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/storagepolicies")%>"><i class="bi bi-hdd-stack-fill"></i>Storage Lifecycle Policies</a></li><% } %>
            <% if (_certLink) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _certBase + "/certificates")%>"><i class="bi <%=_certIconClass%>"></i>TLS Certificates</a></li><% } %>
            <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/criticalpassword")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/criticalpassword")%>"><i class="bi <%=_capIconClass%>"></i>Critical Password</a></li><% } %>
            <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/origin")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/origin")%>"><i class="bi <%=_originIconClass%>"></i>Origin Location</a></li><% } %>
            <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/productdescriptions")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/productdescriptions")%>"><i class="bi bi-card-list"></i>Product Descriptions</a></li><% } %>
            <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/productmessages")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/productmessages")%>"><i class="bi bi-envelope-paper-fill"></i>Product Messages</a></li><% } %>
            <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/monitoringcolors")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/monitoringcolors")%>"><i class="bi bi-palette-fill"></i>Monitoring Status Colors</a></li><% } %>
            <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/eventrouting")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/eventrouting")%>"><i class="bi bi-signpost-split"></i>Operational Event Routing</a></li><% } %>
            <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/systemmessages")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/systemmessages")%>"><i class="bi bi-megaphone-fill"></i>System Messages</a></li><% } %>
            <% if (!_startPath.apply("admin.basepath").isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_startUser, request.getServerName(), _startPath.apply("admin.basepath") + "/logincontent")) { %><li><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _startPath.apply("admin.basepath") + "/logincontent")%>"><i class="bi bi-chat-quote"></i>Login Page Content</a></li><% } %>
        </ul>
    </div>
</div>
<% } %>
