<%@ taglib tagdir="/WEB-INF/tags" prefix="auth" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %> 

<table class="spareBox2">
<tr><th><a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer">Transmission</a></th></tr>
<tr><td style="padding:1px 32px 1px 22px;"><hr style="margin:1px 0;opacity:0.15;border-top:1px solid currentColor;"/></td></tr>
	<auth:authorizedLink basePathKey="datatransfer.basepath" href="" wrappingTags="tr,td"><i class="bi bi-arrow-left-right"></i> Data Transfers</auth:authorizedLink>
	<auth:authorizedLink basePathKey="destination.basepath" href="" wrappingTags="tr,td"><i class="bi bi-geo-alt"></i> Destinations</auth:authorizedLink>
	<auth:authorizedLink basePathKey="host.basepath" href="" wrappingTags="tr,td"><i class="bi bi-pc-display"></i> Transfer Hosts</auth:authorizedLink>
	<auth:authorizedLink basePathKey="transferhistory.basepath" href="" wrappingTags="tr,td"><i class="bi bi-clock-history"></i> Transfer History</auth:authorizedLink>
	<auth:authorizedLink basePathKey="method.basepath" href="" wrappingTags="tr,td"><i class="bi bi-diagram-3"></i> Transfer Methods</auth:authorizedLink>
	<auth:authorizedLink basePathKey="module.basepath" href="" wrappingTags="tr,td"><i class="bi bi-puzzle"></i> Transfer Modules</auth:authorizedLink>
</table>
