<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<c:set var="base"><c:out value="${pageContext.request.contextPath}"/>/do/user/resource</c:set>
<c:set var="id"><monitor:pathSegment value="${resource.id}"/></c:set>
<c:choose>
<c:when test="${resourceDelete}">
  <monitor:deleteWarning entityLabel="Web Resource" entityName="${resourcePath}"/>
  <form method="post" action="${base}/edit/delete/${id}">
    <input type="hidden" name="csrf" value="<c:out value="${resourceCsrf}"/>">
    <monitor:deleteConfirmation entityLabel="Web Resource" entityName="${resourcePath}"/>
    <button class="btn btn-danger" type="submit"><i class="bi bi-trash me-1"></i>Permanently Delete</button>
    <a class="btn btn-outline-secondary ms-2" href="${base}/${id}"><i class="bi bi-x me-1"></i>Cancel</a>
  </form>
</c:when>
<c:otherwise>
<c:if test="${not empty resourceError}"><div class="alert alert-danger"><c:out value="${resourceError}"/></div></c:if>
<div class="row g-3">
<div class="col-lg-6"><form id="resourceForm" method="post" action="${base}/edit/<c:choose><c:when test="${resourceInsert}">insert</c:when><c:otherwise>update/${id}</c:otherwise></c:choose>">
  <input type="hidden" name="csrf" value="<c:out value="${resourceCsrf}"/>">
  <div class="card">
    <div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)"><i class="bi bi-link-45deg text-primary"></i> <span class="fw-semibold"><c:choose><c:when test="${resourceInsert}">Create</c:when><c:otherwise>Edit</c:otherwise></c:choose> Web Resource</span></div>
    <div class="card-body">
      <div class="row g-2 align-items-center"><div class="col-sm-4"><label class="col-form-label col-form-label-sm fw-semibold text-muted mb-0" for="resourcePath">Path</label></div><div class="col-sm-8">
      <c:choose>
        <c:when test="${resourceInsert}"><div class="d-flex align-items-center gap-2"><input id="resourcePath" name="path" maxlength="255" class="form-control form-control-sm" required pattern="/[a-zA-Z0-9_./\-]*" title="Path must start with '/' and contain only letters, digits, '_', '-', '.' and '/' (e.g. /do/transfer/destination/edit/)" data-char-filter="a-zA-Z0-9_./-" value="<c:out value="${resourcePath}"/>" data-pattern-feedback="resourcePathFeedback" data-availability-status="resourcePathStatus" data-availability-url="${base}" data-availability-label="Resource" data-availability-taken="already exists."><span id="resourcePathFeedback"></span></div><div id="resourcePathStatus" class="small mt-1" aria-live="polite"></div></c:when>
        <c:otherwise><span id="resourcePath"><c:out value="${resourcePath}"/></span></c:otherwise>
      </c:choose>
      </div></div>
    </div>
  </div>
</form></div>
<c:if test="${not resourceInsert}">
<div class="col-lg-6"><div class="card assoc-card" style="max-width:480px">
  <div class="card-header"><i class="bi bi-folder2 text-secondary"></i> <strong>Web Categories</strong>
    <div class="btn-group btn-group-sm ms-auto"><button type="button" class="btn btn-outline-primary" data-bs-toggle="collapse" data-bs-target="#resourceCategoryChooser" aria-expanded="false" aria-controls="resourceCategoryChooser"><i class="bi bi-plus-lg"></i> Add</button>
      <c:if test="${not empty categories}"><button type="button" class="btn btn-outline-secondary dropdown-toggle dropdown-toggle-split" data-bs-toggle="dropdown" aria-expanded="false"><span class="visually-hidden">Toggle dropdown</span></button><ul class="dropdown-menu dropdown-menu-end"><li><form method="post" action="${base}/edit/update/${id}/deleteAllCategories/all" class="mb-0"><input type="hidden" name="csrf" value="<c:out value="${resourceCsrf}"/>"><button type="submit" class="dropdown-item text-danger" data-confirm="Remove all web categories?"><i class="bi bi-trash me-1"></i>Remove All</button></form></li></ul></c:if>
    </div>
  </div>
  <div class="card-body p-2">
    <c:if test="${empty categories}"><p class="text-muted small mb-2"><em>No web categories assigned.</em></p></c:if>
    <c:forEach items="${categories}" var="category">
      <form class="d-inline" method="post" action="${base}/edit/update/${id}/deleteCategory/_">
        <input type="hidden" name="csrf" value="<c:out value="${resourceCsrf}"/>">
        <input type="hidden" name="category" value="<c:out value="${category.id}"/>">
        <span class="assoc-chip" title="<c:out value="${category.description}"/>"><c:out value="${category.name}"/> <button class="assoc-remove" type="submit" title="Remove" aria-label="Remove web category" data-confirm="Remove this web category?"><i class="bi bi-x-lg"></i></button></span>
      </form>
    </c:forEach>
    <div class="collapse" id="resourceCategoryChooser"><c:choose><c:when test="${empty categoryOptions}"><p class="assoc-empty"><i class="bi bi-exclamation-triangle-fill flex-shrink-0"></i> No web categories available to add.</p></c:when><c:otherwise>
      <form method="post" action="${base}/edit/update/${id}/addCategory/_" class="mb-0">
        <input type="hidden" name="csrf" value="<c:out value="${resourceCsrf}"/>">
        <input type="search" class="form-control form-control-sm assoc-search mb-1" placeholder="Search categories..." aria-label="Search categories" oninput="assocSearch(this)" onkeydown="if(event.key==='Enter')event.preventDefault()">
        <div style="max-height:180px;overflow-y:auto"><c:forEach items="${categoryOptions}" var="category"><button type="submit" name="category" value="<c:out value="${category.id}"/>" class="assoc-chooser-item d-flex align-items-center gap-1 px-2 py-1 rounded border-0 w-100 text-start"><i class="bi bi-plus-circle text-success small flex-shrink-0"></i><span title="<c:out value="${category.description}"/>"><c:out value="${category.name}"/></span></button></c:forEach></div>
      </form>
    </c:otherwise></c:choose></div>
  </div>
</div></div>
</c:if>
</div>
<div class="mt-3"><button form="resourceForm" type="submit" class="btn btn-primary"><i class="bi ${resourceInsert ? 'bi-plus-lg' : 'bi-check-lg'} me-1" aria-hidden="true"></i>Process</button>
  <a class="btn btn-outline-secondary ms-2" href="${base}<c:if test="${not resourceInsert}">/${id}</c:if>"><i class="bi bi-x me-1" aria-hidden="true"></i>Cancel</a></div>
</c:otherwise>
</c:choose>
