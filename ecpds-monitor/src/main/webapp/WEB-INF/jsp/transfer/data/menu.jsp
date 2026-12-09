<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="nav" %>
<c:set var="transferId"><nav:pathSegment value="${datatransfer.id}" escapeXml="false"/></c:set>
<c:set var="transferDestination"><nav:pathSegment value="${datatransfer.destinationName}" escapeXml="false"/></c:set>
<table class="spareBox2">
  <tr><th>Data Transfer</th></tr>
  <tr><td style="padding:1px 32px 1px 22px;"><hr style="margin:1px 0;opacity:0.15;border-top:1px solid currentColor;"/></td></tr>
  <c:choose>
    <c:when test="${not datatransfer.deleted}">
      <nav:authorizedLink basePathKey="destination.basepath" href="/deletions/${transferDestination}/deleteTransferForm/${transferId}" wrappingTags="tr,td"><i class="bi bi-trash sidebar-icon"></i> Delete</nav:authorizedLink>
    </c:when>
    <c:otherwise>
      <nav:authorized basePathKey="destination.basepath" paths="/deletions/${transferDestination}/deleteTransferForm/${transferId}">
        <tr><td><button type="button" class="sidebar-action" disabled title="Already deleted"><i class="bi bi-trash sidebar-icon"></i> Delete</button></td></tr>
      </nav:authorized>
    </c:otherwise>
  </c:choose>
  <c:choose>
    <c:when test="${datatransfer.canBeDownloaded}">
      <nav:authorizedLink basePathKey="destination.basepath" href="/operations/${transferDestination}/download/${transferId}" wrappingTags="tr,td"><i class="bi bi-download sidebar-icon"></i> Download</nav:authorizedLink>
    </c:when>
    <c:otherwise>
      <nav:authorized basePathKey="destination.basepath" paths="/operations/${transferDestination}/download/${transferId}">
        <tr><td><button type="button" class="sidebar-action" disabled title="Not available for download"><i class="bi bi-download sidebar-icon"></i> Download</button></td></tr>
      </nav:authorized>
    </c:otherwise>
  </c:choose>
  <nav:inspectTransfer transfer="${datatransfer}" placement="sidebar"/>
  <tr><td style="padding:1px 32px 1px 22px;"><hr style="margin:1px 0;opacity:0.15;border-top:1px solid currentColor;"/></td></tr>
  <c:forEach var="operation" items="${transferActions}">
    <nav:authorized basePathKey="destination.basepath" paths="${operation.path}">
      <tr><td>
        <form method="post" class="mb-0" action="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination/operations/<nav:pathSegment value='${datatransfer.destinationName}'/>/<nav:pathSegment value='${operation.name}'/>/<nav:pathSegment value='${datatransfer.id}'/>">
          <input type="hidden" name="csrf" value="<c:out value='${csrf}'/>"><input type="hidden" name="from" value="transfer">
          <button type="submit" class="sidebar-action" ${operation.enabled ? '' : 'disabled'} title="<c:out value='${operation.label}'/>${operation.enabled ? '' : ' not available'}"><i class="bi <c:out value='${operation.icon}'/> sidebar-icon"></i> <c:out value="${operation.label}"/></button>
        </form>
      </td></tr>
    </nav:authorized>
  </c:forEach>
</table>
