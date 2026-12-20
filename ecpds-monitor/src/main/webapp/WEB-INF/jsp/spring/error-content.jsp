<%@ page pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<c:choose>
  <c:when test="${errorStatus == 404}">
    <jsp:include page="/WEB-INF/jsp/spring/not-found-content.jsp"/>
  </c:when>
  <c:otherwise>
    <c:set var="errorDanger" value="${errorStatus == 401 or errorStatus == 403 or errorStatus == 500}"/>
    <c:set var="errorIcon" value="${errorStatus == 401 or errorStatus == 403 ? 'bi-shield-exclamation' : (errorStatus == 500 ? 'bi-bug-fill' : 'bi-exclamation-triangle-fill')}"/>
    <div class="alert ${errorDanger ? 'alert-danger' : 'alert-warning'} d-flex align-items-start gap-2 mt-3" role="alert">
      <i class="bi ${errorIcon} flex-shrink-0 mt-1" style="font-size:1.1rem;"></i>
      <div data-ecpds-error-message><c:choose><c:when test="${errorStatus == 401 or errorStatus == 403}">Access denied<c:choose><c:when test="${not empty errorRequestUri}"> &mdash; you are not authorised to view <code><c:out value="${errorRequestUri}"/></code>.</c:when><c:otherwise>.</c:otherwise></c:choose><c:if test="${not empty errorDetail}"><div class="mt-2"><c:out value="${errorDetail}"/></div></c:if></c:when><c:otherwise><c:out value="${errorMessage}"/></c:otherwise></c:choose></div>
    </div>
  </c:otherwise>
</c:choose>
<c:if test="${retryErrorPage}"><script>setTimeout(function() { window.location.reload(); }, 30000);</script></c:if>
