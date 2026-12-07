<%@ page import="ecmwf.ecpds.master.MasterManager" %>
<%
    var _adminMenuUser = (ecmwf.ecpds.master.plugin.http.model.users.User) session
            .getAttribute(ecmwf.ecpds.master.plugin.http.model.users.User.SESSION_KEY);
    var _adminMenuMessages = org.springframework.web.servlet.support.RequestContextUtils.findWebApplicationContext(request);
    var _adminMenuBase = _adminMenuMessages.getMessage("admin.basepath", null, "", request.getLocale());
    var _adminFeedbackBase = _adminMenuMessages.getMessage("admin.feedback.basepath", null, "", request.getLocale());
    var _adminMenuForwardedUri = (String) request.getAttribute("jakarta.servlet.forward.request_uri");
    var _adminMenuCategory = ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.forPath(
            _adminMenuForwardedUri != null ? _adminMenuForwardedUri : request.getRequestURI(),
            request.getContextPath() + _adminMenuBase);
    if (_adminMenuCategory == null)
        _adminMenuCategory = ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.selected(request.getParameter("category"));
    final boolean _adminMenuCertLink = _adminMenuMessages.getBeanNamesForType(
            ecmwf.ecpds.master.plugin.http.spring.admin.CertificatesController.class).length > 0
            && !_adminMenuBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.admin.CertificatesController
                    .canNavigate(_adminMenuUser, request.getServerName(), request.getContextPath(), _adminMenuBase + "/certificates");
    // Resolve cert status - use pre-set request attribute if available (set by AdminFormAction / StartAction),
    // otherwise fetch directly so the decorators show on every admin page regardless of which action handled it.
    String _sm_certStatus = (String) request.getAttribute("certStatus");
    if (_sm_certStatus == null) {
        try { _sm_certStatus = MasterManager.getMI().getOverallCertStatus(); }
        catch (final Exception _e) { _sm_certStatus = "UNKNOWN"; }
    }
    final boolean _sm_certError   = "ERROR".equals(_sm_certStatus);
    final boolean _sm_certWarning = "WARNING".equals(_sm_certStatus);
    final String _sm_certIconClass = "bi-shield-lock" + (_sm_certError ? " text-danger" : _sm_certWarning ? " text-warning" : "");

    // Resolve cap status similarly.
    Boolean _sm_capNotSetAttr = (Boolean) request.getAttribute("criticalPasswordNotSet");
    boolean _sm_capNotSet;
    if (_sm_capNotSetAttr != null) {
        _sm_capNotSet = _sm_capNotSetAttr;
    } else {
        try { _sm_capNotSet = !MasterManager.getDB().hasCriticalActionPassword(); }
        catch (final Exception _e) { _sm_capNotSet = false; }
    }
    final String _sm_capIconClass = "bi-key-fill" + (_sm_capNotSet ? " text-warning" : "");

    // Resolve unreviewed-feedback status.
    Boolean _sm_feedbackAttr = (Boolean) request.getAttribute("hasUnreviewedFeedback");
    boolean _sm_hasFeedback;
    if (_sm_feedbackAttr != null) {
        _sm_hasFeedback = _sm_feedbackAttr;
    } else {
        try { _sm_hasFeedback = MasterManager.getMI().hasUnreviewedFeedback(); }
        catch (final Exception _e) { _sm_hasFeedback = false; }
    }
    final String _sm_feedbackIconClass = "bi-chat-left-text" + (_sm_hasFeedback ? " text-warning" : "");

    // Resolve outstanding (bad) transfers status - reads in-memory cache, zero DB cost.
    Boolean _sm_badAttr = (Boolean) request.getAttribute("hasBadTransfers");
    boolean _sm_hasBad;
    if (_sm_badAttr != null) {
        _sm_hasBad = _sm_badAttr;
    } else {
        try { _sm_hasBad = MasterManager.hasBadDataTransfers(); }
        catch (final Exception _e) { _sm_hasBad = false; }
    }
    final String _sm_badIconClass = "bi-hourglass-split" + (_sm_hasBad ? " text-danger" : "");

    // Resolve origin-location status (used to place the MasterServer's own marker on the Live Earth globe).
    Boolean _sm_originAttr = (Boolean) request.getAttribute("originLocationNotResolved");
    boolean _sm_originNotResolved;
    if (_sm_originAttr != null) {
        _sm_originNotResolved = _sm_originAttr;
    } else {
        try { _sm_originNotResolved = MasterManager.getMI().getLiveTransferOrigin() == null; }
        catch (final Exception _e) { _sm_originNotResolved = false; }
    }
    final String _sm_originIconClass = "bi-geo-alt" + (_sm_originNotResolved ? " text-warning" : "");
%>

<% if ((_adminMenuCategory == null || _adminMenuCategory == ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.Category.TOOLS)
        && ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.visible(ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.Category.TOOLS,
        _adminMenuBase, _adminFeedbackBase, path -> path.equals(_adminMenuBase + "/certificates") ? _adminMenuCertLink
                : ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation
                .canAccess(_adminMenuUser, request.getServerName(), path))) { %>
<table class="spareBox2">
    <tr><th><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.Category.TOOLS.href(_adminMenuBase))%>">Administrative Tools</a></th></tr>
    <tr><td style="padding:1px 32px 1px 22px;"><hr style="margin:1px 0;opacity:0.15;border-top:1px solid currentColor;"/></td></tr>
<% if (!_adminMenuBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminMenuUser, request.getServerName(), _adminMenuBase + "/requeue")) { %>
<tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminMenuBase + "/requeue")%>"><i class="bi <%=_sm_badIconClass%>"></i> Outstanding Transfers</a></td></tr>
<% } %>
<% if (!_adminMenuBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminMenuUser, request.getServerName(), _adminMenuBase + "/schedulertraffic")) { %>
<tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminMenuBase + "/schedulertraffic")%>"><i class="bi bi-arrow-left-right"></i> Scheduler Traffic</a></td></tr>
<% } %>
<% if (!_adminMenuBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminMenuUser, request.getServerName(), _adminMenuBase + "/networkweather")) { %>
<tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminMenuBase + "/networkweather")%>"><i class="bi bi-cloud-sun"></i> Network Weather</a></td></tr>
<% } %>
<% if (!_adminMenuBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminMenuUser, request.getServerName(), _adminMenuBase + "/upload")) { %>
<tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminMenuBase + "/upload")%>"><i class="bi bi-upload"></i> Upload Files</a></td></tr>
<% } %>
<% if (!_adminMenuBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminMenuUser, request.getServerName(), _adminMenuBase + "/filter")) { %>
<tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminMenuBase + "/filter")%>"><i class="bi bi-file-zip"></i> Compress Files</a></td></tr>
<% } %>
<% if (!_adminFeedbackBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminMenuUser, request.getServerName(), _adminFeedbackBase + "")) { %>
<tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminFeedbackBase + "")%>"><i class="bi <%=_sm_feedbackIconClass%>"></i> User Feedback</a></td></tr>
<% } %>
<% if (!_adminMenuBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminMenuUser, request.getServerName(), _adminMenuBase + "/purge")) { %>
<tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminMenuBase + "/purge")%>"><i class="bi bi-trash3-fill"></i> Purge All Data</a></td></tr>
<% } %>
</table>
<% } %>
<% if ((_adminMenuCategory == null || _adminMenuCategory == ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.Category.CONFIGURATION)
        && ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.visible(ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.Category.CONFIGURATION,
        _adminMenuBase, _adminFeedbackBase, path -> path.equals(_adminMenuBase + "/certificates") ? _adminMenuCertLink
                : ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation
                .canAccess(_adminMenuUser, request.getServerName(), path))) { %>
<table class="spareBox2">
    <tr><th><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.Category.CONFIGURATION.href(_adminMenuBase))%>">System Configuration</a></th></tr>
    <tr><td style="padding:1px 32px 1px 22px;"><hr style="margin:1px 0;opacity:0.15;border-top:1px solid currentColor;"/></td></tr>
<% if (!_adminMenuBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminMenuUser, request.getServerName(), _adminMenuBase + "/metafields")) { %>
<tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminMenuBase + "/metafields")%>"><i class="bi bi-list-check"></i> Metadata Fields</a></td></tr>
<% } %>
<% if (!_adminMenuBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminMenuUser, request.getServerName(), _adminMenuBase + "/storagepolicies")) { %>
<tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminMenuBase + "/storagepolicies")%>"><i class="bi bi-hdd-stack-fill"></i> Storage Lifecycle Policies</a></td></tr>
<% } %>
<% if (_adminMenuCertLink) { %>
<tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminMenuBase + "/certificates")%>"><i class="bi <%=_sm_certIconClass%>"></i> TLS Certificates</a></td></tr>
<% } %>
<% if (!_adminMenuBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminMenuUser, request.getServerName(), _adminMenuBase + "/criticalpassword")) { %>
<tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminMenuBase + "/criticalpassword")%>"><i class="bi <%=_sm_capIconClass%>"></i> Critical Password</a></td></tr>
<% } %>
<% if (!_adminMenuBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminMenuUser, request.getServerName(), _adminMenuBase + "/origin")) { %>
<tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminMenuBase + "/origin")%>"><i class="bi <%=_sm_originIconClass%>"></i> Origin Location</a></td></tr>
<% } %>
<% if (!_adminMenuBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminMenuUser, request.getServerName(), _adminMenuBase + "/productdescriptions")) { %>
<tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminMenuBase + "/productdescriptions")%>"><i class="bi bi-card-list"></i> Product Descriptions</a></td></tr>
<% } %>
<% if (!_adminMenuBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminMenuUser, request.getServerName(), _adminMenuBase + "/productmessages")) { %>
<tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminMenuBase + "/productmessages")%>"><i class="bi bi-envelope-paper-fill"></i> Product Messages</a></td></tr>
<% } %>
<% if (!_adminMenuBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminMenuUser, request.getServerName(), _adminMenuBase + "/monitoringcolors")) { %>
<tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminMenuBase + "/monitoringcolors")%>"><i class="bi bi-palette-fill"></i> Monitoring Status Colors</a></td></tr>
<% } %>
<% if (!_adminMenuBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminMenuUser, request.getServerName(), _adminMenuBase + "/eventrouting")) { %>
<tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminMenuBase + "/eventrouting")%>"><i class="bi bi-signpost-split"></i> Operational Event Routing</a></td></tr>
<% } %>
<% if (!_adminMenuBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminMenuUser, request.getServerName(), _adminMenuBase + "/systemmessages")) { %>
<tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminMenuBase + "/systemmessages")%>"><i class="bi bi-megaphone-fill"></i> System Messages</a></td></tr>
<% } %>
<% if (!_adminMenuBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminMenuUser, request.getServerName(), _adminMenuBase + "/logincontent")) { %>
<tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminMenuBase + "/logincontent")%>"><i class="bi bi-chat-quote"></i> Login Page Content</a></td></tr>
<% } %>
</table>
<% } %>
