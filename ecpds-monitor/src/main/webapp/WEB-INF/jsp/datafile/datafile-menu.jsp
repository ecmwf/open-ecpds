<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="nav" %>
<c:if test="${not empty datafile.id and not datafile.deleted}">
  <c:set var="datafileId"><nav:pathSegment value="${datafile.id}" escapeXml="false"/></c:set>
  <nav:authorized basePathKey="datafile.basepath" paths="/edit/delete_form/${datafileId}">
    <table class="editSpareBox">
      <tr><th>Edit</th></tr>
      <nav:authorizedLink basePathKey="datafile.basepath" href="/edit/delete_form/${datafileId}" wrappingTags="tr,td"><img src="<c:out value='${pageContext.request.contextPath}'/>/assets/icons/webapp/kde31/delete_small.gif" alt=""/> &nbsp;Delete</nav:authorizedLink>
    </table>
  </nav:authorized>
</c:if>
