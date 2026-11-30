<%@ tag body-content="scriptless" %>
<%@ attribute name="basePathKey" required="true" type="java.lang.String" %>
<%@ attribute name="paths" required="true" type="java.lang.String" %>
<%
    var user = (ecmwf.ecpds.master.plugin.http.model.users.User) session
            .getAttribute(ecmwf.ecpds.master.plugin.http.model.users.User.SESSION_KEY);
    var messages = org.springframework.web.servlet.support.RequestContextUtils.findWebApplicationContext(request);
    var base = messages.getMessage(basePathKey, null, "", request.getLocale());
    if (!base.isEmpty() && ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation
            .canAccess(user, request.getServerName(), base + paths)) {
%><jsp:doBody/><% } %>
