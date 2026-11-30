<%@ tag body-content="empty" trimDirectiveWhitespaces="true" %>
<%@ attribute name="value" required="true" type="java.lang.Object" %>
<%@ attribute name="escapeXml" required="false" type="java.lang.Boolean" %>
<%
    var segment = org.springframework.web.util.UriUtils.encodePathSegment(
            value == null ? "" : value.toString(), java.nio.charset.StandardCharsets.UTF_8);
    out.print(Boolean.FALSE.equals(escapeXml) ? segment : org.springframework.web.util.HtmlUtils.htmlEscape(segment));
%>
