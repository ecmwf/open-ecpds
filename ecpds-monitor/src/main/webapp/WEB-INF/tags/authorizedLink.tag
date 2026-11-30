<%@ tag body-content="scriptless" %>
<%@ attribute name="basePathKey" required="true" type="java.lang.String" %>
<%@ attribute name="href" required="true" type="java.lang.String" %>
<%@ attribute name="wrappingTags" required="false" type="java.lang.String" %>
<%@ attribute name="styleClass" required="false" type="java.lang.String" %>
<%@ attribute name="title" required="false" type="java.lang.String" %>
<%
    var user = (ecmwf.ecpds.master.plugin.http.model.users.User) session
            .getAttribute(ecmwf.ecpds.master.plugin.http.model.users.User.SESSION_KEY);
    var messages = org.springframework.web.servlet.support.RequestContextUtils.findWebApplicationContext(request);
    var base = messages.getMessage(basePathKey, null, "", request.getLocale());
    var target = ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation
            .link(user, request.getServerName(), request.getContextPath(), base, href);
    if (target != null) {
        var wrapped = "tr,td".equals(wrappingTags);
        var listItem = "li".equals(wrappingTags);
        if (wrapped) out.print("<tr><td>");
        if (listItem) out.print("<li>");
        out.print("<a href=\"" + target + "\"");
        if (styleClass != null) out.print(" class=\"" + org.springframework.web.util.HtmlUtils.htmlEscape(styleClass) + "\"");
        if (title != null) out.print(" title=\"" + org.springframework.web.util.HtmlUtils.htmlEscape(title) + "\"");
        out.print(">");
%><jsp:doBody/><%
        out.print("</a>");
        if (wrapped) out.print("</td></tr>");
        if (listItem) out.print("</li>");
    }
%>
