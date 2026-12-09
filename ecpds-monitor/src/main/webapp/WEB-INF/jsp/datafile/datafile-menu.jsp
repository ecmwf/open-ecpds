<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="nav" %>
<c:if test="${not empty datafile.id}">
  <c:set var="datafileId"><nav:pathSegment value="${datafile.id}" escapeXml="false"/></c:set>
  <nav:authorized basePathKey="datafile.basepath" paths="/edit/delete_form/${datafileId}">
    <table class="editSpareBox">
      <tr><th>Edit</th></tr>
      <c:choose>
        <c:when test="${not datafile.deleted}">
          <nav:authorizedLink basePathKey="datafile.basepath" href="/edit/delete_form/${datafileId}" wrappingTags="tr,td"><img src="<c:out value='${pageContext.request.contextPath}'/>/assets/icons/webapp/kde31/delete_small.gif" alt=""/> &nbsp;Delete</nav:authorizedLink>
        </c:when>
        <c:otherwise>
          <tr><td><span class="sidebar-disabled-item" aria-disabled="true" title="Already deleted"><i class="bi bi-trash sidebar-icon"></i> Delete</span></td></tr>
        </c:otherwise>
      </c:choose>
    </table>
  </nav:authorized>
</c:if>
