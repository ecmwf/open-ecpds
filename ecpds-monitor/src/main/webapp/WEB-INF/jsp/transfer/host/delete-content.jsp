<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<c:if test="${not empty hostDeleteError}">
  <div class="alert alert-danger" role="alert"><c:out value="${hostDeleteError}"/></div>
</c:if>
<div class="alert alert-warning">
  <p>This operation will remove the Host <strong><c:out value="${host.nickName}"/></strong>.</p>
  <c:if test="${not empty hostDestinations}">
    <p>Affected Destinations:</p>
    <ul><c:forEach var="destination" items="${hostDestinations}">
      <li><c:out value="${destination.name}"/></li>
    </c:forEach></ul>
  </c:if>
  <p>If you are completely sure, click Permanently Delete to proceed.</p>
  <form method="post" action="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/host/edit/delete/<monitor:pathSegment value="${host.id}"/>">
    <input type="hidden" name="csrf" value="<c:out value="${hostCsrf}"/>">
    <monitor:deleteConfirmation entityLabel="Host" entityName="${host.nickName}"/>
    <button type="submit" class="btn btn-danger"><i class="bi bi-trash me-1"></i>Permanently Delete</button>
    <a class="btn btn-outline-secondary ms-2" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/host/<monitor:pathSegment value="${host.id}"/>"><i class="bi bi-x me-1"></i>Cancel</a>
  </form>
</div>
