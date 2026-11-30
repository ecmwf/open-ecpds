<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<c:set var="base"><c:out value="${pageContext.request.contextPath}"/>/do/user/category</c:set>
<c:set var="id"><monitor:pathSegment value="${category.id}"/></c:set>
<div class="card" style="max-width:700px">
  <div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
    <i class="bi bi-folder text-primary"></i><span class="fw-semibold">Web Category: <c:out value="${category.name}"/></span>
    <c:if test="${canCreateCategory}">
      <div class="d-flex gap-1 ms-auto flex-shrink-0">
        <a href="${base}/edit/insert_form" class="btn btn-sm btn-outline-success" title="Create new web category"><i class="bi bi-plus-circle"></i></a>
        <a href="${base}/edit/update_form/${id}" class="btn btn-sm btn-outline-primary" title="Edit this web category"><i class="bi bi-pencil"></i></a>
        <a href="${base}/edit/delete_form/${id}" class="btn btn-sm btn-outline-danger" title="Delete this web category"><i class="bi bi-trash"></i></a>
      </div>
    </c:if>
  </div>
  <div class="card-body py-0"><div class="field-grid">
    <div class="field-row"><div class="field-label">Name</div><div class="field-value"><span class="val-code"><c:out value="${category.name}"/></span></div></div>
    <div class="field-row"><div class="field-label">Description</div><div class="field-value"><c:choose><c:when test="${not empty category.description}"><c:out value="${category.description}"/></c:when><c:otherwise><span class="badge rounded-pill border fw-normal bg-body-tertiary text-muted fst-italic">None</span></c:otherwise></c:choose></div></div>
  </div></div>
</div>
<div class="row g-2 mt-3" style="max-width:700px">
  <div class="col-12 col-md-6"><div class="card assoc-card"><div class="card-header"><i class="bi bi-globe text-secondary"></i> <strong>Associated Web Resources</strong></div>
    <div class="card-body p-2"><c:choose>
      <c:when test="${empty category.accessibleResources}"><p class="text-muted small mb-0"><em>No web resources assigned.</em></p></c:when>
      <c:otherwise><div class="d-flex flex-wrap"><c:forEach var="resource" items="${category.accessibleResources}">
        <span class="assoc-chip"><a href="<c:out value="${pageContext.request.contextPath}"/>/do/user/resource/<monitor:pathSegment value="${resource.id}"/>" class="text-decoration-none text-body"><c:out value="${resource.path}"/></a></span>
      </c:forEach></div></c:otherwise>
    </c:choose></div>
  </div></div>
  <div class="col-12 col-md-6"><div class="card assoc-card"><div class="card-header"><i class="bi bi-person text-secondary"></i> <strong>Associated Web Users</strong></div>
    <div class="card-body p-2"><c:choose>
      <c:when test="${empty category.usersWithProfile}"><p class="text-muted small mb-0"><em>No web users assigned.</em></p></c:when>
      <c:otherwise><div class="d-flex flex-wrap"><c:forEach var="user" items="${category.usersWithProfile}">
        <span class="assoc-chip"><a href="<c:out value="${pageContext.request.contextPath}"/>/do/user/user/<monitor:pathSegment value="${user.id}"/>" title="<c:out value="${user.commonName}"/>" class="text-decoration-none text-body"><c:out value="${user.id}"/></a></span>
      </c:forEach></div></c:otherwise>
    </c:choose></div>
  </div></div>
</div>
<div class="mt-3"><a href="${base}" class="btn btn-outline-primary"><i class="bi bi-arrow-left me-1"></i>All Web Categories</a></div>
