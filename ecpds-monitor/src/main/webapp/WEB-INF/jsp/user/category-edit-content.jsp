<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<c:set var="base"><c:out value="${pageContext.request.contextPath}"/>/do/user/category</c:set>
<c:set var="id"><monitor:pathSegment value="${category.id}"/></c:set>
<c:choose>
<c:when test="${categoryDelete}">
  <monitor:deleteWarning entityLabel="Web Category" entityName="${fields.name}"/>
  <form method="post" action="${base}/edit/delete/${id}">
    <input type="hidden" name="csrf" value="<c:out value="${categoryCsrf}"/>">
    <monitor:deleteConfirmation entityLabel="Web Category" entityName="${fields.name}"/>
    <button class="btn btn-danger" type="submit"><i class="bi bi-trash me-1"></i>Permanently Delete</button>
    <a class="btn btn-outline-secondary ms-2" href="${base}/${id}"><i class="bi bi-x me-1"></i>Cancel</a>
  </form>
</c:when>
<c:otherwise>
<c:if test="${not empty categoryError}"><div class="alert alert-danger"><c:out value="${categoryError}"/></div></c:if>
<div class="row g-3">
<div class="col-lg-6"><form id="categoryForm" method="post" action="${base}/edit/<c:choose><c:when test="${categoryInsert}">insert</c:when><c:otherwise>update/${id}</c:otherwise></c:choose>">
  <input type="hidden" name="csrf" value="<c:out value="${categoryCsrf}"/>">
  <div class="card">
    <div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)"><i class="bi bi-folder2 text-primary"></i> <span class="fw-semibold"><c:choose><c:when test="${categoryInsert}">Create</c:when><c:otherwise>Edit</c:otherwise></c:choose> Web Category</span></div>
    <div class="card-body">
      <div class="d-flex flex-column gap-2"><div class="row g-2 align-items-center"><div class="col-sm-4"><label class="col-form-label col-form-label-sm fw-semibold text-muted mb-0" for="categoryName">Name</label></div><div class="col-sm-8">
      <c:choose>
        <c:when test="${categoryInsert}"><div class="d-flex align-items-center gap-2"><input id="categoryName" name="name" maxlength="255" class="form-control form-control-sm" required pattern="[a-zA-Z0-9]+([_\-][a-zA-Z0-9]+)*" title="Must start and end with a letter or digit; '_' or '-' allowed as single separators (e.g. admin-users)" value="<c:out value="${fields.name}"/>" data-pattern-feedback="categoryNameFeedback" data-availability-status="categoryNameStatus" data-availability-url="${base}" data-availability-label="Category" data-availability-taken="already exists."><span id="categoryNameFeedback"></span></div><div id="categoryNameStatus" class="small mt-1" aria-live="polite"></div></c:when>
        <c:otherwise><span id="categoryName"><c:out value="${fields.name}"/></span></c:otherwise>
      </c:choose>
      </div></div><div class="row g-2 align-items-center"><div class="col-sm-4"><label class="col-form-label col-form-label-sm fw-semibold text-muted mb-0" for="categoryDescription">Description</label></div><div class="col-sm-8">
      <input id="categoryDescription" name="description" class="form-control form-control-sm" value="<c:out value="${fields.description}"/>"></div></div></div>
    </div>
  </div>
</form></div>
<c:if test="${not categoryInsert}">
<div class="col-lg-6"><div class="card assoc-card" style="max-width:480px">
  <div class="card-header"><i class="bi bi-files text-secondary"></i> <strong>Web Resources</strong>
    <div class="btn-group btn-group-sm ms-auto"><button type="button" class="btn btn-outline-primary" data-bs-toggle="collapse" data-bs-target="#categoryResourceChooser" aria-expanded="false" aria-controls="categoryResourceChooser"><i class="bi bi-plus-lg"></i> Add</button>
      <c:if test="${not empty resources}"><button type="button" class="btn btn-outline-secondary dropdown-toggle dropdown-toggle-split" data-bs-toggle="dropdown" aria-expanded="false"><span class="visually-hidden">Toggle dropdown</span></button><ul class="dropdown-menu dropdown-menu-end"><li><form method="post" action="${base}/edit/update/${id}/deleteAllResources/all" class="mb-0"><input type="hidden" name="csrf" value="<c:out value="${categoryCsrf}"/>"><button type="submit" class="dropdown-item text-danger" data-confirm="Remove all web resources?"><i class="bi bi-trash me-1"></i>Remove All</button></form></li></ul></c:if>
    </div>
  </div>
  <div class="card-body p-2">
    <c:if test="${empty resources}"><p class="text-muted small mb-2"><em>No web resources assigned.</em></p></c:if>
    <c:forEach items="${resources}" var="resource">
      <form class="d-inline" method="post" action="${base}/edit/update/${id}/deleteResource/_">
        <input type="hidden" name="csrf" value="<c:out value="${categoryCsrf}"/>">
        <input type="hidden" name="resource" value="<c:out value="${resource.id}"/>">
        <span class="assoc-chip"><c:out value="${resource.path}"/> <button class="assoc-remove" type="submit" title="Remove" aria-label="Remove web resource" data-confirm="Remove this web resource?"><i class="bi bi-x-lg"></i></button></span>
      </form>
    </c:forEach>
    <div class="collapse" id="categoryResourceChooser"><c:choose><c:when test="${empty resourceOptions}"><p class="assoc-empty"><i class="bi bi-exclamation-triangle-fill flex-shrink-0"></i> No web resources available to add.</p></c:when><c:otherwise>
      <form method="post" action="${base}/edit/update/${id}/addResource/_" class="mb-0">
        <input type="hidden" name="csrf" value="<c:out value="${categoryCsrf}"/>">
        <input type="search" class="form-control form-control-sm assoc-search mb-1" placeholder="Search resources..." aria-label="Search resources" oninput="assocSearch(this)" onkeydown="if(event.key==='Enter')event.preventDefault()">
        <div style="max-height:180px;overflow-y:auto"><c:forEach items="${resourceOptions}" var="resource"><button type="submit" name="resource" value="<c:out value="${resource.id}"/>" class="assoc-chooser-item d-flex align-items-center gap-1 px-2 py-1 rounded border-0 w-100 text-start"><i class="bi bi-plus-circle text-success small flex-shrink-0"></i><span><c:out value="${resource.path}"/></span></button></c:forEach></div>
      </form>
    </c:otherwise></c:choose></div>
  </div>
</div></div>
</c:if>
</div>
<div class="mt-3"><button form="categoryForm" type="submit" class="btn btn-primary"><i class="bi ${categoryInsert ? 'bi-plus-lg' : 'bi-check-lg'} me-1" aria-hidden="true"></i>Process</button>
  <a class="btn btn-outline-secondary ms-2" href="${base}<c:if test="${not categoryInsert}">/${id}</c:if>"><i class="bi bi-x me-1" aria-hidden="true"></i>Cancel</a></div>
</c:otherwise>
</c:choose>
