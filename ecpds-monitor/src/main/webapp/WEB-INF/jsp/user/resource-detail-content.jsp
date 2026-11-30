<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<c:set var="base"><c:out value="${pageContext.request.contextPath}"/>/do/user/resource</c:set>
<c:set var="id"><monitor:pathSegment value="${resource.id}"/></c:set>
<div class="row g-3">
  <div class="col-lg-6"><div class="card">
    <div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
      <i class="bi bi-globe text-primary"></i><span class="fw-semibold">Web Resource: <c:out value="${resource.path}"/></span>
      <c:if test="${canCreateResource}"><div class="d-flex gap-1 ms-auto flex-shrink-0">
        <a href="${base}/edit/insert_form" class="btn btn-sm btn-outline-success" title="Create new web resource"><i class="bi bi-plus-circle"></i></a>
        <a href="${base}/edit/update_form/${id}" class="btn btn-sm btn-outline-primary" title="Edit this web resource"><i class="bi bi-pencil"></i></a>
        <a href="${base}/edit/delete_form/${id}" class="btn btn-sm btn-outline-danger" title="Delete this web resource"><i class="bi bi-trash"></i></a>
      </div></c:if>
    </div>
    <div class="card-body py-0"><div class="field-grid">
      <div class="field-row"><div class="field-label">Path</div><div class="field-value"><span class="val-code"><c:out value="${resource.path}"/></span></div></div>
      <c:if test="${canUseDetailer}"><div class="field-row"><div class="field-label">Access Detailer</div><div class="field-value">
        <a href="<c:out value="${pageContext.request.contextPath}"/>/do/user/detailer?page=<monitor:queryValue value="${resource.id}"/>"><i class="bi bi-file-text"></i></a>
      </div></div></c:if>
    </div></div>
  </div></div>
  <div class="col-lg-6"><div class="card assoc-card" style="max-width:480px">
    <div class="card-header"><i class="bi bi-folder text-secondary"></i> <strong>Associated Web Categories</strong></div>
    <div class="card-body p-2"><c:choose>
      <c:when test="${empty resource.categories}"><p class="text-muted small mb-0"><em>No web categories assigned.</em></p></c:when>
      <c:otherwise><div class="d-flex flex-wrap"><c:forEach items="${resource.categories}" var="category">
        <span class="assoc-chip"><a href="<c:out value="${pageContext.request.contextPath}"/>/do/user/category/<monitor:pathSegment value="${category.id}"/>" title="<c:out value="${category.description}"/>" class="text-decoration-none text-body"><c:out value="${category.name}"/></a></span>
      </c:forEach></div></c:otherwise>
    </c:choose></div>
  </div></div>
</div>
<div class="mt-3"><a href="${base}" class="btn btn-outline-primary"><i class="bi bi-arrow-left me-1"></i>All Web Resources</a></div>
