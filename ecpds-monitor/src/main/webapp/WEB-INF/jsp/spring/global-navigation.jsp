<%
if (request.getAttribute("_globalNavRendered") == null) {
    request.setAttribute("_globalNavRendered", "true");
    var navUser = (ecmwf.ecpds.master.plugin.http.model.users.User) session
            .getAttribute(ecmwf.ecpds.master.plugin.http.model.users.User.SESSION_KEY);
    var navMessages = org.springframework.web.servlet.support.RequestContextUtils.findWebApplicationContext(request);
    var navLocale = request.getLocale();
    var navHost = request.getServerName();
    var navData = navMessages.getMessage("data.basepath", null, "", navLocale);
    var navTransfer = navMessages.getMessage("transfer.basepath", null, "", navLocale);
    var navAccess = navMessages.getMessage("accesscontrol.basepath", null, "", navLocale);
    var navAdmin = navMessages.getMessage("admin.basepath", null, "", navLocale);
    var navFeedback = navMessages.getMessage("admin.feedback.basepath", null, "", navLocale);
    var navCertificates = navMessages.getBeanNamesForType(
            ecmwf.ecpds.master.plugin.http.spring.admin.CertificatesController.class).length > 0
            && !navAdmin.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.admin.CertificatesController
                    .canNavigate(navUser, navHost, request.getContextPath(), navAdmin + "/certificates");
    var navMonitoring = navMessages.getMessage("monitoring.basepath", null, "", navLocale);
    var navHistory = navMessages.getMessage("transferhistory.basepath", null, "", navLocale);
%>
<table class="spareBox2">
    <tr><th><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath())%>/"><%=System.getProperty("monitor.nickName")%></a></th></tr>
    <tr><td style="padding:1px 32px 1px 22px;"><hr style="margin:1px 0;opacity:0.15;border-top:1px solid currentColor;"/></td></tr>
    <% if (ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(navUser, navHost, navData)) { %>
    <tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + navData)%>"><i class="bi bi-database"></i> Data Storage</a></td></tr>
    <% } %>
    <% if (ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(navUser, navHost, navTransfer)) { %>
    <tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + navTransfer)%>"><i class="bi bi-send"></i> Transmission</a></td></tr>
    <% } %>
    <% if (ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(navUser, navHost, navAccess)) { %>
    <tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + navAccess)%>"><i class="bi bi-shield-lock"></i> Access Control</a></td></tr>
    <% } %>
    <% for (var navCategory : ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.Category.values()) {
        if (ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.visible(navCategory, navAdmin, navFeedback,
                path -> path.equals(navAdmin + "/certificates") ? navCertificates
                        : ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(navUser, navHost, path))) { %>
    <tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + navCategory.href(navAdmin))%>"><i class="bi <%=navCategory.icon()%>"></i> <%=navCategory.title()%></a></td></tr>
    <% } } %>
    <% if (!navMonitoring.isEmpty() && !navHistory.isEmpty()
            && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(navUser, navHost, navMonitoring + "/")
            && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(navUser, navHost, navHistory + "/")) { %>
    <tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath())%>/do/operations"><i class="bi bi-eye"></i> Operations</a></td></tr>
    <% if (ecmwf.ecpds.master.plugin.http.spring.AssistantEmbedController.enabled()) { %>
    <tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath())%>/do/assistant"><i class="bi bi-chat-dots"></i> Assistant</a></td></tr>
    <% } %>
    <% } %>
</table>
<% } %>
