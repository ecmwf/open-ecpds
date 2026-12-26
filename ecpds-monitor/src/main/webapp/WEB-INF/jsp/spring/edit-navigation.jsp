<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="http://www.springframework.org/tags" prefix="spring" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="nav" %>
<c:set var="editBaseKey" value="${layoutEditBean}.basepath"/>
<c:set var="editLabelKey" value="ecpds.${layoutEditBean}"/>
<c:set var="editEntity" value="${requestScope[layoutEditBean]}"/>
<spring:message code="${editBaseKey}" var="editBase"/>
<spring:message code="${editLabelKey}" var="editLabel"/>
<c:set var="editCanCreate" value="false"/>
<c:set var="editCanUpdate" value="false"/>
<c:set var="editCanDelete" value="false"/>
<c:set var="editCanTraffic" value="false"/>
<c:set var="editCanList" value="false"/>
<nav:authorized basePathKey="${editBaseKey}" paths=""><c:set var="editCanList" value="true"/></nav:authorized>
<nav:authorized basePathKey="${editBaseKey}" paths="/edit/insert_form"><c:set var="editCanCreate" value="true"/></nav:authorized>
<c:if test="${not empty editEntity.id}">
  <c:set var="editId"><nav:pathSegment value="${editEntity.id}" escapeXml="false"/></c:set>
  <nav:authorized basePathKey="${editBaseKey}" paths="/edit/update_form/${editId}"><c:set var="editCanUpdate" value="true"/></nav:authorized>
  <nav:authorized basePathKey="${editBaseKey}" paths="/edit/delete_form/${editId}"><c:set var="editCanDelete" value="true"/></nav:authorized>
  <c:if test="${layoutEditBean == 'incoming'}"><nav:authorized basePathKey="${editBaseKey}" paths="/portaltraffic/${editId}"><c:set var="editCanTraffic" value="true"/></nav:authorized></c:if>
  <c:if test="${layoutEditBean == 'user'}"><nav:authorized basePathKey="${editBaseKey}" paths="/apitraffic/${editId}"><c:set var="editCanTraffic" value="true"/></nav:authorized></c:if>
</c:if>
<c:if test="${editCanCreate or editCanUpdate or editCanDelete or editCanTraffic}">
  <table class="editSpareBox">
    <tr><th><c:choose><c:when test="${not editCanList or layoutEditBean == 'destination' or layoutEditBean == 'host'}"><c:out value="${editLabel}"/></c:when><c:otherwise><a href="<c:out value='${pageContext.request.contextPath}'/><c:out value='${editBase}'/>"><c:out value="${editLabel}"/></a></c:otherwise></c:choose></th></tr>
    <tr><td style="padding:1px 32px 1px 22px;"><hr style="margin:1px 0;opacity:0.15;border-top:1px solid currentColor;"/></td></tr>
    <nav:authorizedLink basePathKey="${editBaseKey}" href="/edit/insert_form" wrappingTags="tr,td"><img src="<c:out value='${pageContext.request.contextPath}'/>/assets/icons/webapp/kde31/new_small.gif" alt=""/> &nbsp;Create</nav:authorizedLink>
    <c:if test="${not empty editEntity.id}">
      <nav:authorizedLink basePathKey="${editBaseKey}" href="/edit/update_form/${editId}" wrappingTags="tr,td"><img src="<c:out value='${pageContext.request.contextPath}'/>/assets/icons/webapp/kde31/update_small.gif" alt=""/> &nbsp;Edit</nav:authorizedLink>
      <nav:authorizedLink basePathKey="${editBaseKey}" href="/edit/delete_form/${editId}" wrappingTags="tr,td"><img src="<c:out value='${pageContext.request.contextPath}'/>/assets/icons/webapp/kde31/delete_small.gif" alt=""/> &nbsp;Delete</nav:authorizedLink>
      <c:if test="${editCanTraffic}">
        <tr><td style="padding:1px 32px 1px 22px;"><hr style="margin:1px 0;opacity:0.15;border-top:1px solid currentColor;"/></td></tr>
        <c:if test="${layoutEditBean == 'incoming'}"><nav:authorizedLink basePathKey="${editBaseKey}" href="/portaltraffic/${editId}" wrappingTags="tr,td"><i class="bi bi-graph-up-arrow"></i>&nbsp;&nbsp;Portal Traffic</nav:authorizedLink></c:if>
        <c:if test="${layoutEditBean == 'user'}"><nav:authorizedLink basePathKey="${editBaseKey}" href="/apitraffic/${editId}" wrappingTags="tr,td"><i class="bi bi-robot"></i>&nbsp;&nbsp;AI &amp; API Traffic</nav:authorizedLink></c:if>
      </c:if>
    </c:if>
  </table>
</c:if>
