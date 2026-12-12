<%@ tag body-content="empty" trimDirectiveWhitespaces="true" %>
<%@ attribute name="host" required="true" type="ecmwf.ecpds.master.plugin.http.model.transfer.Host" %>
<%@ attribute name="destinationName" required="true" type="java.lang.String" %>
<%@ attribute name="var" required="true" rtexprvalue="false" %>
<%@ variable name-from-attribute="var" alias="reason" variable-class="java.lang.String" scope="AT_END" %>
<%
    jspContext.setAttribute("reason",
            destinationName == null || destinationName.isEmpty()
                    ? ecmwf.ecpds.master.plugin.http.spring.HostRotationEligibility.UNKNOWN
                    : ecmwf.ecpds.master.plugin.http.spring.HostRotationEligibility.reason(host, destinationName));
%>
