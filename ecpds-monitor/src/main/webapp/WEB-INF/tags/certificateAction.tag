<%@ tag body-content="empty" pageEncoding="UTF-8" %>
<%@ attribute name="action" required="true" %>
<%@ attribute name="label" required="true" %>
<%@ attribute name="csrf" required="true" %>
<%@ attribute name="targetName" required="false" %>
<%@ attribute name="targetType" required="false" %>
<%@ attribute name="confirm" required="false" %>
<%@ attribute name="confirmation" required="false" %>
<%@ attribute name="icon" required="false" %>
<%@ attribute name="primary" required="false" %>
<%@ attribute name="iconOnly" required="false" %>
<%@ attribute name="title" required="false" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<form method="post" action="<c:out value='${pageContext.request.contextPath}'/>/do/admin/certificates" style="display:contents"
  <c:if test="${confirm}">data-confirm="<c:out value='${confirmation}'/>" data-target="<c:out value='${targetName}'/>"</c:if>>
  <input type="hidden" name="csrf" value="<c:out value='${csrf}'/>"/>
  <input type="hidden" name="action" value="<c:out value='${action}'/>"/>
  <c:if test="${not empty targetName}"><input type="hidden" name="targetName" value="<c:out value='${targetName}'/>"/></c:if>
  <c:if test="${not empty targetType}"><input type="hidden" name="targetType" value="<c:out value='${targetType}'/>"/></c:if>
  <button type="submit" class="btn btn-sm ${primary ? 'btn-outline-primary' : 'btn-outline-secondary'}"<c:if test="${not empty title}"> title="<c:out value='${title}'/>"</c:if><c:if test="${iconOnly}"> aria-label="<c:out value='${label}'/>"</c:if>><c:if test="${not empty icon}"><i class="bi <c:out value='${icon}'/>${iconOnly ? '' : ' me-1'}"></i></c:if><c:if test="${not iconOnly}"><c:out value="${label}"/></c:if></button>
</form>
