<%
    var _breadcrumbMessages = org.springframework.web.servlet.support.RequestContextUtils.findWebApplicationContext(request);
    var _breadcrumbBase = _breadcrumbMessages.getMessage("admin.basepath", null, "", request.getLocale());
    var _forwardedUri = (String) request.getAttribute("jakarta.servlet.forward.request_uri");
    var _breadcrumbCategory = ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.forPath(
            _forwardedUri != null ? _forwardedUri : request.getRequestURI(), request.getContextPath() + _breadcrumbBase);
    if (_breadcrumbCategory == null)
        _breadcrumbCategory = ecmwf.ecpds.master.plugin.http.spring.AdminNavigation.selected(request.getParameter("category"));
%>
<nav aria-label="breadcrumb"><ol class="breadcrumb">
<li class="breadcrumb-item"><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath())%>/"><i class="bi bi-house-fill"></i></a></li>
<% if (_breadcrumbCategory != null) { %>
<li class="breadcrumb-item"><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _breadcrumbCategory.href(_breadcrumbBase))%>"><%=_breadcrumbCategory.title()%></a></li>
<% } else { %>
<li class="breadcrumb-item"><a href="<%=org.springframework.web.util.HtmlUtils.htmlEscape(request.getContextPath() + _breadcrumbBase)%>">Administration</a></li>
<% } %>
</ol></nav>
