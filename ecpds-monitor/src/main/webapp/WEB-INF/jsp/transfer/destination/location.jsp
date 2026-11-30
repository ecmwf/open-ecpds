<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<nav aria-label="breadcrumb">
  <ol class="breadcrumb">
    <li class="breadcrumb-item"><a href="<c:out value='${pageContext.request.contextPath}'/>/" aria-label="Home"><i class="bi bi-house-fill" aria-hidden="true"></i></a></li>
    <li class="breadcrumb-item"><a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer">Transmission</a></li>
    <li class="breadcrumb-item"><a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination">Destinations</a></li>
    <c:if test="${not empty destination}"><li class="breadcrumb-item active" aria-current="page"><c:out value="${destination.name}"/></li></c:if>
  </ol>
</nav>
