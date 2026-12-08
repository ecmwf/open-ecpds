<%@ tag body-content="empty" %>
<%@ attribute name="transfer" required="true" type="ecmwf.ecpds.master.plugin.http.model.transfer.DataTransfer" %>
<%@ attribute name="placement" required="false" type="java.lang.String" %>
<%
    var messages = org.springframework.web.servlet.support.RequestContextUtils.findWebApplicationContext(request);
    if (("toolbar".equals(placement) || "sidebar".equals(placement))
            && ecmwf.ecpds.master.plugin.http.spring.DestinationTransferRows.canShowInspector(transfer, request, messages)) {
        var available = ecmwf.ecpds.master.plugin.http.spring.DestinationTransferRows.canInspect(transfer, request, messages);
        out.print(ecmwf.ecpds.master.plugin.http.spring.DestinationTransferRows.buildInspectorAction(transfer,
                request.getContextPath(), available, "sidebar".equals(placement)));
    } else if (placement == null && ecmwf.ecpds.master.plugin.http.spring.DestinationTransferRows.canInspect(transfer, request, messages)) {
        out.print(ecmwf.ecpds.master.plugin.http.spring.DestinationTransferRows.buildInspectorButton(transfer,
                request.getContextPath()));
    }
%>
