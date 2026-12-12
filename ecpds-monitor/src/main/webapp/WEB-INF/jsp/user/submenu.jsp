<%@ taglib tagdir="/WEB-INF/tags" prefix="auth" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<table class="spareBox2">
<tr><th><a href="<c:out value='${pageContext.request.contextPath}'/>/do/user">Access Control</a></th></tr>
<tr><td style="padding:1px 32px 1px 22px;"><hr style="margin:1px 0;opacity:0.15;border-top:1px solid currentColor;"/></td></tr>

<auth:authorizedLink basePathKey="user.basepath" href="" wrappingTags="tr,td"><i class="bi bi-people"></i> Web Users</auth:authorizedLink>
<auth:authorizedLink basePathKey="rotationgrants.basepath" href="" wrappingTags="tr,td"><i class="bi bi-shield-lock"></i> Rotation Grants</auth:authorizedLink>
<auth:authorizedLink basePathKey="category.basepath" href="" wrappingTags="tr,td"><i class="bi bi-folder"></i> Web Categories</auth:authorizedLink>
<auth:authorizedLink basePathKey="resource.basepath" href="" wrappingTags="tr,td"><i class="bi bi-files"></i> Web Resources</auth:authorizedLink>
<auth:authorizedLink basePathKey="event.basepath" href="" wrappingTags="tr,td"><i class="bi bi-journal-text"></i> Web Events Log</auth:authorizedLink>
<auth:authorizedLink basePathKey="incoming.basepath" href="" wrappingTags="tr,td"><i class="bi bi-person-badge"></i> Data Users</auth:authorizedLink>
<auth:authorizedLink basePathKey="policy.basepath" href="" wrappingTags="tr,td"><i class="bi bi-shield-check"></i> Data Policies</auth:authorizedLink>
<auth:authorizedLink basePathKey="history.basepath" href="" wrappingTags="tr,td"><i class="bi bi-list-ul"></i> Data Events Log</auth:authorizedLink>
<auth:authorizedLink basePathKey="apiclient.basepath" href="" wrappingTags="tr,td"><i class="bi bi-key"></i> API Clients</auth:authorizedLink>
<auth:authorizedLink basePathKey="apievent.basepath" href="" wrappingTags="tr,td"><i class="bi bi-journal-code"></i> API Events Log</auth:authorizedLink>

</table>
