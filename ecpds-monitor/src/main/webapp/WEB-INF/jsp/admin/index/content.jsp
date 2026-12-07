<%@ taglib uri="jakarta.tags.core" prefix="c"%>
<%
    var _adminUser = (ecmwf.ecpds.master.plugin.http.model.users.User) session
            .getAttribute(ecmwf.ecpds.master.plugin.http.model.users.User.SESSION_KEY);
    var _adminMessages = org.springframework.web.servlet.support.RequestContextUtils.findWebApplicationContext(request);
    var _adminBase = _adminMessages.getMessage("admin.basepath", null, "", request.getLocale());
    var _feedbackBase = _adminMessages.getMessage("admin.feedback.basepath", null, "", request.getLocale());
    final boolean certLink = _adminMessages.getBeanNamesForType(
            ecmwf.ecpds.master.plugin.http.spring.admin.CertificatesController.class).length > 0
            && !_adminBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.admin.CertificatesController
                    .canNavigate(_adminUser, request.getServerName(), request.getContextPath(), _adminBase + "/certificates");
    final String certStatus = (String) request.getAttribute("certStatus");
    final boolean certError   = "ERROR".equals(certStatus);
    final boolean certWarning = "WARNING".equals(certStatus);
    final String certIconClass = "bi-shield-lock";
    final String certCardBorder = certError   ? " border border-danger-subtle\" style=\"background:rgba(220,53,69,0.05);"
                                 : certWarning ? " border border-warning-subtle\" style=\"background:rgba(255,193,7,0.05);"
                                               : "";
    final String certTitleClass = "tool-title";
    final String certBadge = certError   ? "<span class=\"badge bg-danger ms-2\">Expired</span>"
                           : certWarning ? "<span class=\"badge bg-warning text-dark ms-2\">Attention</span>"
                                         : "";
    final boolean capNotSet = Boolean.TRUE.equals(request.getAttribute("criticalPasswordNotSet"));
    final boolean hasFeedback = Boolean.TRUE.equals(request.getAttribute("hasUnreviewedFeedback"));
    final boolean hasBadTransfers = Boolean.TRUE.equals(request.getAttribute("hasBadTransfers"));
    final boolean originNotResolved = Boolean.TRUE.equals(request.getAttribute("originLocationNotResolved"));
%>

<div class="mb-4 px-3 py-3 rounded" style="background:rgba(108,117,125,0.07); border-left:4px solid #6c757d; font-size:0.85rem; color:var(--bs-body-color);">
    <div class="d-flex align-items-start gap-2">
        <i class="bi bi-gear text-secondary flex-shrink-0 mt-1"></i>
        <span>
            Administrative tools and system configuration for
            <strong><%=System.getProperty("monitor.nickName")%></strong>.
            These actions may affect live data flows, use with care.
        </span>
    </div>
</div>

<jsp:include page="/WEB-INF/jsp/start/system_messages_banner.jsp" />

<% if (capNotSet) { %>
<div class="alert alert-warning d-flex align-items-start gap-3 mb-4" role="alert">
    <i class="bi bi-key-fill flex-shrink-0 mt-1" style="font-size:1.2rem;"></i>
    <div>
        <strong>Critical Password not configured.</strong>
        This password is required to perform irreversible administrative actions such as <em>Purge All Data</em>.
        <a href="<c:out value='${pageContext.request.contextPath}'/>/do/admin/criticalpassword" class="alert-link ms-1">Set it now &rarr;</a>
    </div>
</div>
<% } %>
<% if (certError) { %>
<div class="alert alert-danger d-flex align-items-start gap-3 mb-4" role="alert">
    <i class="bi bi-shield-x flex-shrink-0 mt-1" style="font-size:1.2rem;"></i>
    <div>
        <strong>One or more TLS certificates have expired.</strong>
        Expired certificates may prevent secure connections to Monitor Servers or Data Movers.
        <% if (certLink) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminBase + "/certificates")%>" class="alert-link ms-1">Review certificates &rarr;</a><% } %>
    </div>
</div>
<% } else if (certWarning) { %>
<div class="alert alert-warning d-flex align-items-start gap-3 mb-4" role="alert">
    <i class="bi bi-shield-exclamation flex-shrink-0 mt-1" style="font-size:1.2rem;"></i>
    <div>
        <strong>TLS certificate attention required.</strong>
        One or more certificates are self-signed or expiring within 30 days.
        <% if (certLink) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminBase + "/certificates")%>" class="alert-link ms-1">Review certificates &rarr;</a><% } %>
    </div>
</div>
<% } %>
<% if (originNotResolved) { %>
<div class="alert alert-warning d-flex align-items-start gap-3 mb-4" role="alert">
    <i class="bi bi-geo-alt flex-shrink-0 mt-1" style="font-size:1.2rem;"></i>
    <div>
        <strong>Origin Location not configured.</strong>
        The origin marker cannot be placed on the Live Earth globe because this server's location could not be resolved.
        <a href="<c:out value='${pageContext.request.contextPath}'/>/do/admin/origin" class="alert-link ms-1">Configure it now &rarr;</a>
    </div>
</div>
<% } %>

<%
    var _selectedCategory = ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.selected(request.getParameter("category"));
%>
<% if ((_selectedCategory == null || _selectedCategory == ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.Category.TOOLS)
        && ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.visible(ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.Category.TOOLS, _adminBase, _feedbackBase,
                path -> path.equals(_adminBase + "/certificates") ? certLink
                        : ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminUser, request.getServerName(), path))) { %>
<section class="mb-4" aria-labelledby="admin-tools-title">
<h2 id="admin-tools-title" class="h5"><i class="bi bi-tools"></i> Administrative Tools</h2>
<div class="row row-cols-1 row-cols-md-2 g-3">
    <% if (!_adminBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminUser, request.getServerName(), _adminBase + "/requeue")) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminBase + "/requeue")%>">
    <div class="col">
    <% if (hasBadTransfers) { %>
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3 border border-danger-subtle"
         style="background:rgba(220,53,69,0.05);">
        <i class="bi bi-hourglass-split text-danger flex-shrink-0" style="font-size:1.6rem; margin-top:0.1rem;"></i>
        <div>
            <span class="tool-title">Outstanding Transfers <span class="badge bg-danger ms-1">Attention</span></span>
            <p class="tool-desc">There are transfers that are stuck or failed and need attention. View and manage files
            that are queued but have not yet been transferred, and requeue them for processing.</p>
        </div>
    </div>
    <% } else { %>
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3">
        <i class="bi bi-hourglass-split text-secondary flex-shrink-0" style="font-size:1.6rem; margin-top:0.1rem;"></i>
        <div>
            <span class="tool-title">Outstanding Transfers</span>
            <p class="tool-desc">View and manage files that are queued but have not yet been transferred. Use this tool
            to identify stuck or failed transfers matching a given file pattern, and requeue them for processing.</p>
        </div>
    </div>
    <% } %>
    </div>
    </a><% } %>

    <% if (!_adminBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminUser, request.getServerName(), _adminBase + "/schedulertraffic")) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminBase + "/schedulertraffic")%>">
    <div class="col">
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3">
        <i class="bi bi-arrow-left-right text-primary flex-shrink-0" style="font-size:1.6rem; margin-top:0.1rem;"></i>
        <div>
            <span class="tool-title">Scheduler Traffic</span>
            <p class="tool-desc">Monitor current Proxy, Backup and Replication workers, their processing state,
            transfer status and elapsed time. A read-only view of background traffic managed by the Master.</p>
        </div>
    </div>
    </div>
    </a><% } %>

    <% if (!_adminBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminUser, request.getServerName(), _adminBase + "/networkweather")) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminBase + "/networkweather")%>">
    <div class="col">
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3">
        <i class="bi bi-cloud-sun text-secondary flex-shrink-0" style="font-size:1.6rem;"></i>
        <div>
            <span class="tool-title">Network Weather</span>
            <p class="tool-desc">Monitor delivery conditions between Data Movers and dissemination Hosts:
            choose paths, activate collection, schedule probes and view measurements.</p>
        </div>
    </div>
    </div>
    </a><% } %>

    <% if (!_adminBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminUser, request.getServerName(), _adminBase + "/upload")) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminBase + "/upload")%>">
    <div class="col">
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3">
        <i class="bi bi-upload text-secondary flex-shrink-0" style="font-size:1.6rem; margin-top:0.1rem;"></i>
        <div>
            <span class="tool-title">Upload Files</span>
            <p class="tool-desc">Upload a text-based configuration or data file directly to a Transfer Host.
            Useful for deploying scripts, property files or other assets to remote hosts without manual intervention.</p>
        </div>
    </div>
    </div>
    </a><% } %>

    <% if (!_adminBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminUser, request.getServerName(), _adminBase + "/filter")) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminBase + "/filter")%>">
    <div class="col">
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3">
        <i class="bi bi-file-zip text-secondary flex-shrink-0" style="font-size:1.6rem; margin-top:0.1rem;"></i>
        <div>
            <span class="tool-title">Compress Files</span>
            <p class="tool-desc">Run a compression simulation against a Destination to test filter rules before applying them
            to live data flows. Allows verifying file patterns and compression ratios without affecting production.</p>
        </div>
    </div>
    </div>
    </a><% } %>

    <% if (!_feedbackBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminUser, request.getServerName(), _feedbackBase + "")) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _feedbackBase + "")%>">
    <div class="col">
    <% if (hasFeedback) { %>
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3 border border-warning-subtle"
         style="background:rgba(255,193,7,0.06);">
        <i class="bi bi-chat-left-text-fill text-warning flex-shrink-0" style="font-size:1.6rem; margin-top:0.1rem;"></i>
        <div>
            <span class="tool-title">User Feedback <span class="badge bg-warning text-dark ms-1">Pending</span></span>
            <p class="tool-desc">There is unreviewed feedback awaiting acknowledgement. Review, acknowledge and manage
            feedback submitted by users of the monitoring interface.</p>
        </div>
    </div>
    <% } else { %>
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3">
        <i class="bi bi-chat-left-text text-secondary flex-shrink-0" style="font-size:1.6rem; margin-top:0.1rem;"></i>
        <div>
            <span class="tool-title">User Feedback</span>
            <p class="tool-desc">Review, acknowledge and manage feedback submitted by users of the monitoring interface.
            Includes ratings, comments, feature requests and contact information where provided.</p>
        </div>
    </div>
    <% } %>
    </div>
    </a><% } %>

</div>
    <% if (!_adminBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminUser, request.getServerName(), _adminBase + "/purge")) { %>
<h6 class="text-muted fw-semibold mb-2 mt-4 d-flex align-items-center gap-2">
    <i class="bi bi-exclamation-triangle text-danger"></i> Destructive action
</h6>
<div class="row row-cols-1 row-cols-md-2 g-3">
    <a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminBase + "/purge")%>">
    <div class="col">
    <div class="admin-tool border border-danger-subtle h-100 p-3 d-flex align-items-start gap-3">
        <i class="bi bi-trash3-fill text-danger flex-shrink-0" style="font-size:1.6rem; margin-top:0.1rem;"></i>
        <div>
            <span class="tool-title text-danger">Purge All Data</span>
            <p class="tool-desc">
                Permanently cancels all pending transfers and removes all files from every data mover's disk.
                Protected by a two-step confirmation and the Critical Password.
            </p>
        </div>
    </div>
    </div>
    </a>
</div>
    <% } %>
</section>
<% } %>
<% if ((_selectedCategory == null || _selectedCategory == ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.Category.CONFIGURATION)
        && ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.visible(ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.Category.CONFIGURATION, _adminBase, _feedbackBase,
                path -> path.equals(_adminBase + "/certificates") ? certLink
                        : ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminUser, request.getServerName(), path))) { %>
<section class="mb-4" aria-labelledby="admin-configuration-title">
<h2 id="admin-configuration-title" class="h5"><i class="bi bi-gear"></i> System Configuration</h2>
<div class="row row-cols-1 row-cols-md-2 g-3">
    <% if (!_adminBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminUser, request.getServerName(), _adminBase + "/metafields")) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminBase + "/metafields")%>">
    <div class="col">
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3">
        <i class="bi bi-list-check text-secondary flex-shrink-0" style="font-size:1.6rem; margin-top:0.1rem;"></i>
        <div>
            <span class="tool-title">Metadata Fields</span>
            <p class="tool-desc">Define, edit, and activate destination metadata fields. These definitions drive the
            auto-generated metadata forms on each destination page. Add new fields without any code changes.</p>
        </div>
    </div>
    </div>
    </a><% } %>

    <% if (!_adminBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminUser, request.getServerName(), _adminBase + "/storagepolicies")) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminBase + "/storagepolicies")%>">
    <div class="col">
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3">
        <i class="bi bi-hdd-stack-fill text-secondary flex-shrink-0" style="font-size:1.6rem; margin-top:0.1rem;"></i>
        <div>
            <span class="tool-title">Storage Lifecycle Policies</span>
            <p class="tool-desc">Define how long data files are kept on the Data Movers per destination, destination
            type or transfer group, and whether replicas are dropped. Policies never extend the transfer lifetime.</p>
        </div>
    </div>
    </div>
    </a><% } %>

    <% if (certLink) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminBase + "/certificates")%>">
    <div class="col">
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3<%= certCardBorder %>">
        <i class="bi <%= certIconClass %> flex-shrink-0" style="font-size:1.6rem; margin-top:0.1rem;"></i>
        <div>
            <span class="<%= certTitleClass %>">TLS Certificates<%=certBadge%></span>
            <p class="tool-desc">Manage TLS certificates for the Monitor HTTPS server and all Data Movers.
            Generate, import, and deploy certificates from a single location without service interruption.</p>
        </div>
    </div>
    </div>
    </a><% } %>

    <% if (!_adminBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminUser, request.getServerName(), _adminBase + "/criticalpassword")) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminBase + "/criticalpassword")%>">
    <div class="col">
    <% if (capNotSet) { %>
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3 border border-warning-subtle"
         style="background:rgba(255,193,7,0.06);">
        <i class="bi bi-key-fill text-secondary flex-shrink-0" style="font-size:1.6rem; margin-top:0.1rem;"></i>
        <div>
            <span class="tool-title">Critical Password <span class="badge bg-warning text-dark ms-1">Not Set</span></span>
            <p class="tool-desc">Set the Critical Password required to authorize irreversible
            administrative operations. This password is stored as a secure hash and is separate from your login
            credentials.</p>
        </div>
    </div>
    <% } else { %>
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3">
        <i class="bi bi-key-fill text-secondary flex-shrink-0" style="font-size:1.6rem; margin-top:0.1rem;"></i>
        <div>
            <span class="tool-title">Critical Password</span>
            <p class="tool-desc">Renew the Critical Password required to authorize irreversible
            administrative operations. This password is stored as a secure hash and is separate from your login
            credentials.</p>
        </div>
    </div>
    <% } %>
    </div>
    </a><% } %>

    <% if (!_adminBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminUser, request.getServerName(), _adminBase + "/origin")) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminBase + "/origin")%>">
    <div class="col">
    <% if (originNotResolved) { %>
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3 border border-warning-subtle"
         style="background:rgba(255,193,7,0.06);">
        <i class="bi bi-geo-alt text-secondary flex-shrink-0" style="font-size:1.6rem; margin-top:0.1rem;"></i>
        <div>
            <span class="tool-title">Origin Location <span class="badge bg-warning text-dark ms-1">Not Resolved</span></span>
            <p class="tool-desc">Configure the geographic location of this server, used to place its marker on the
            Live Earth globe. Automatic (GeoIP) or manual coordinates.</p>
        </div>
    </div>
    <% } else { %>
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3">
        <i class="bi bi-geo-alt text-secondary flex-shrink-0" style="font-size:1.6rem; margin-top:0.1rem;"></i>
        <div>
            <span class="tool-title">Origin Location</span>
            <p class="tool-desc">Configure the geographic location of this server, used to place its marker on the
            Live Earth globe. Automatic (GeoIP) or manual coordinates.</p>
        </div>
    </div>
    <% } %>
    </div>
    </a><% } %>

    <% if (!_adminBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminUser, request.getServerName(), _adminBase + "/productdescriptions")) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminBase + "/productdescriptions")%>">
    <div class="col">
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3">
        <i class="bi bi-card-list text-secondary flex-shrink-0" style="font-size:1.6rem; margin-top:0.1rem;"></i>
        <div>
            <span class="tool-title">Product Descriptions</span>
            <p class="tool-desc">Add or remove a short text description for each product, made available as the
            <code>{{DESCRIPTION}}</code> placeholder inside the Product Messages.</p>
        </div>
    </div>
    </div>
    </a><% } %>

    <% if (!_adminBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminUser, request.getServerName(), _adminBase + "/productmessages")) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminBase + "/productmessages")%>">
    <div class="col">
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3">
        <i class="bi bi-envelope-paper-fill text-secondary flex-shrink-0" style="font-size:1.6rem; margin-top:0.1rem;"></i>
        <div>
            <span class="tool-title">Product Messages</span>
            <p class="tool-desc">Customize the "Products Delay" and "Products Resumed" email templates
            pre-filled on the Product Status page, instead of relying on the built-in default text.</p>
        </div>
    </div>
    </div>
    </a><% } %>

    <% if (!_adminBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminUser, request.getServerName(), _adminBase + "/monitoringcolors")) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminBase + "/monitoringcolors")%>">
    <div class="col">
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3">
        <i class="bi bi-palette-fill text-secondary flex-shrink-0" style="font-size:1.6rem; margin-top:0.1rem;"></i>
        <div>
            <span class="tool-title">Monitoring Status Colors</span>
            <p class="tool-desc">Customize the shared colors used for product generation, arrival, transfer and
            OpenView status indicators, legends and charts.</p>
        </div>
    </div>
    </div>
    </a><% } %>

    <% if (!_adminBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminUser, request.getServerName(), _adminBase + "/eventrouting")) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminBase + "/eventrouting")%>">
    <div class="col">
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3">
        <i class="bi bi-signpost-split text-secondary flex-shrink-0" style="font-size:1.6rem;"></i>
        <div>
            <span class="tool-title">Operational Event Routing</span>
            <p class="tool-desc">Enable or disable each operational event category independently for Splunk and
            OpenTelemetry, with centrally saved settings.</p>
        </div>
    </div>
    </div>
    </a><% } %>

    <% if (!_adminBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminUser, request.getServerName(), _adminBase + "/systemmessages")) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminBase + "/systemmessages")%>">
    <div class="col">
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3">
        <i class="bi bi-megaphone-fill text-secondary flex-shrink-0" style="font-size:1.6rem; margin-top:0.1rem;"></i>
        <div>
            <span class="tool-title">System Messages</span>
            <p class="tool-desc">Define time-bounded warning/maintenance banners shown to every user on the
            Monitor UI landing page and the Data Portal. They appear and disappear automatically based on the
            configured start/end time.</p>
        </div>
    </div>
    </div>
    </a><% } %>

    <% if (!_adminBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_adminUser, request.getServerName(), _adminBase + "/logincontent")) { %><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _adminBase + "/logincontent")%>">
    <div class="col">
    <div class="admin-tool h-100 p-3 d-flex align-items-start gap-3">
        <i class="bi bi-chat-quote text-secondary flex-shrink-0" style="font-size:1.6rem;"></i>
        <div>
            <span class="tool-title">Login Page Content</span>
            <div class="text-muted small">Manage public phrases and documentation links for both login pages.</div>
        </div>
    </div>
    </div>
    </a><% } %>

</div>
</section>
<% } %>
