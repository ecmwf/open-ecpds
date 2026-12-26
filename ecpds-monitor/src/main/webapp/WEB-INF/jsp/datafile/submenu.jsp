<%@ taglib tagdir="/WEB-INF/tags" prefix="auth" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<table class="spareBox2">
<tr><th><a href="<c:out value='${pageContext.request.contextPath}'/>/do/datafile">Data Storage</a> </th></tr>
<tr><td style="padding:1px 32px 1px 22px;"><hr style="margin:1px 0;opacity:0.15;border-top:1px solid currentColor;"/></td></tr>
   <auth:authorizedLink basePathKey="datafile.basepath" href="" wrappingTags="tr,td"><i class="bi bi-file-earmark-text"></i> Data Files</auth:authorizedLink>
   <auth:authorizedLink basePathKey="metadata.basepath" href="" wrappingTags="tr,td"><i class="bi bi-tags"></i> Meta Data</auth:authorizedLink>
   <auth:authorizedLink basePathKey="transfergroup.basepath" href="" wrappingTags="tr,td"><i class="bi bi-collection"></i> Transfer Groups</auth:authorizedLink>
   <auth:authorizedLink basePathKey="transferserver.basepath" href="" wrappingTags="tr,td"><i class="bi bi-server"></i> Data Movers</auth:authorizedLink>
   <auth:authorizedLink basePathKey="retrievalmonitoring.basepath" href="" wrappingTags="tr,td"><i class="bi bi-speedometer2"></i> Retrieval Rates</auth:authorizedLink>
   <auth:authorizedLink basePathKey="moverdownloads.basepath" href="" wrappingTags="tr,td"><i class="bi bi-grid-3x3"></i> Download Activity</auth:authorizedLink>
   <auth:authorizedLink basePathKey="datarates.basepath" href="" wrappingTags="tr,td"><i class="bi bi-bar-chart-line"></i> Data Rates</auth:authorizedLink>
   <auth:authorizedLink basePathKey="portaltraffic.basepath" href="" wrappingTags="tr,td"><i class="bi bi-graph-up-arrow"></i> Portal Traffic</auth:authorizedLink>
   <auth:authorizedLink basePathKey="apitraffic.basepath" href="" wrappingTags="tr,td"><i class="bi bi-robot"></i> AI &amp; API Traffic</auth:authorizedLink>
</table>
