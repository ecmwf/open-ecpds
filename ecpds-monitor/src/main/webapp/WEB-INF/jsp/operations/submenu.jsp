<%
    var _opsUser = (ecmwf.ecpds.master.plugin.http.model.users.User) session
            .getAttribute(ecmwf.ecpds.master.plugin.http.model.users.User.SESSION_KEY);
    var _opsMessages = org.springframework.web.servlet.support.RequestContextUtils.findWebApplicationContext(request);
    var _opsBase = _opsMessages.getMessage("monitoring.basepath", null, "", request.getLocale());
%>
<%
    if (request.getAttribute("_operationsNavRendered") == null && _opsUser != null
            && (_opsUser.hasAccess("/do/monitoring") || _opsUser.hasAccess("/do/monitoring/"))
            && _opsUser.hasAccess("/do/transfer/history/")) {
        request.setAttribute("_operationsNavRendered", true);
%>
<table class="spareBox2">
    <tr><th><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath())%>/do/operations">Operations</a></th></tr>
    <tr><td style="padding:1px 32px 1px 22px;"><hr style="margin:1px 0;opacity:0.15;border-top:1px solid currentColor;"/></td></tr>
    <% if (!_opsBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_opsUser, request.getServerName(), _opsBase + "")) { %><tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _opsBase + "")%>"><i class="bi bi-grid-3x3-gap-fill"></i> Monitoring Overview</a></td></tr><% } %>
    <% if (!_opsBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_opsUser, request.getServerName(), _opsBase + "")) { %><tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _opsBase + "?type=9|10|11|12|13|14|15|16|17|19|21|22|24|25|26|28|29|30&status=&network=&")%>"><i class="bi bi-broadcast-pin"></i> Dissemination</a></td></tr><% } %>
    <% if (!_opsBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_opsUser, request.getServerName(), _opsBase + "")) { %><tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _opsBase + "?type=0|1|2|3|4|5|6|7|8|18|20|21|22|23|27&status=&network=&")%>"><i class="bi bi-cloud-arrow-down"></i> Acquisition</a></td></tr><% } %>
    <% if (!_opsBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_opsUser, request.getServerName(), _opsBase + "/globe")) { %><tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _opsBase + "/globe")%>"><i class="bi bi-globe2"></i> Live Earth</a></td></tr><% } %>
    <% if (!_opsBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_opsUser, request.getServerName(), _opsBase + "/topology")) { %><tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _opsBase + "/topology")%>"><i class="bi bi-diagram-3"></i> System Topology</a></td></tr><% } %>
    <% if (!_opsBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_opsUser, request.getServerName(), _opsBase + "/mqtt")) { %><tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _opsBase + "/mqtt")%>"><i class="bi bi-broadcast"></i> MQTT Activity</a></td></tr><% } %>
    <jsp:include page="/WEB-INF/jsp/start/eventjournal_menu.jsp">
        <jsp:param name="journalPlacement" value="submenu" />
    </jsp:include>
    <% if (!_opsBase.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation.canAccess(_opsUser, request.getServerName(), _opsBase + "/delaynotification")) { %><tr><td><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _opsBase + "/delaynotification")%>"><i class="bi bi-bell"></i> Delay Notification</a></td></tr><% } %>
</table>
<% } %>
