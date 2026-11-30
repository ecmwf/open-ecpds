<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<div class="card border-0 shadow-sm mb-3">
  <div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
    <i class="bi bi-plug text-primary"></i><span class="fw-semibold">Transfer Method: <c:out value="${method.name}"/></span>
    <div class="d-flex gap-1 ms-auto flex-shrink-0">
      <monitor:authorized basePathKey="method.basepath" paths="/edit/insert_form">
        <a href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/method/edit/insert_form" class="btn btn-sm btn-outline-success" title="Create new transfer method"><i class="bi bi-plus-circle"></i></a>
      </monitor:authorized>
        <c:if test="${not empty method.id}">
        <monitor:authorized basePathKey="method.basepath" paths="/edit/update_form/${method.id}">
          <a href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/method/edit/update_form/<monitor:pathSegment value="${method.id}"/>" class="btn btn-sm btn-outline-primary" title="Edit this transfer method"><i class="bi bi-pencil"></i></a>
        </monitor:authorized>
        <monitor:authorized basePathKey="method.basepath" paths="/edit/delete_form/${method.id}">
          <a href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/method/edit/delete_form/<monitor:pathSegment value="${method.id}"/>" class="btn btn-sm btn-outline-danger" title="Delete this transfer method"><i class="bi bi-trash"></i></a>
        </monitor:authorized>
        </c:if>
      <c:choose><c:when test="${not empty moduleGuide}"><button class="btn btn-sm btn-outline-info" type="button" data-bs-toggle="offcanvas" data-bs-target="#moduleGuideOffcanvas" title="Open Module Guide" aria-label="Open Module Guide"><i class="bi bi-book"></i></button></c:when>
      <c:otherwise><button class="btn btn-sm btn-outline-secondary" type="button" title="No module guide available" aria-label="Module Guide unavailable" disabled><i class="bi bi-book"></i></button></c:otherwise></c:choose>
    </div>
  </div>
  <div class="card-body py-0"><div class="field-grid">
    <div class="field-row"><div class="field-label">Name</div><div class="field-value"><span class="val-code"><c:out value="${method.name}"/></span></div></div>
    <div class="field-row"><div class="field-label">Value</div><div class="field-value"><c:choose><c:when test="${not empty method.value}"><span class="val-code"><c:out value="${method.value}"/></span></c:when><c:otherwise><span class="badge rounded-pill border fw-normal bg-body-tertiary text-muted fst-italic">None</span></c:otherwise></c:choose></div></div>
    <div class="field-row"><div class="field-label">Transfer Module</div><div class="field-value"><c:choose><c:when test="${not empty method.ecTransModule and not empty method.ecTransModule.id}"><a href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/module/<monitor:pathSegment value="${method.ecTransModule.id}"/>"><c:out value="${method.ecTransModule.name}"/></a></c:when><c:otherwise><span class="badge rounded-pill border fw-normal bg-body-tertiary text-muted fst-italic">None</span></c:otherwise></c:choose></div></div>
    <div class="field-row"><div class="field-label">Comment</div><div class="field-value"><c:choose><c:when test="${not empty method.comment}"><c:out value="${method.comment}"/></c:when><c:otherwise><span class="badge rounded-pill border fw-normal bg-body-tertiary text-muted fst-italic">None</span></c:otherwise></c:choose></div></div>
    <div class="field-row"><div class="field-label">Restrict</div><div class="field-value"><span class="badge rounded-pill border fw-normal ${method.restrict ? 'bg-success-subtle text-success-emphasis' : 'bg-secondary-subtle text-secondary-emphasis'}"><i class="bi ${method.restrict ? 'bi-check-circle-fill' : 'bi-x-circle-fill'} me-1"></i>${method.restrict ? 'Yes' : 'No'}</span></div></div>
    <div class="field-row"><div class="field-label">Resolve</div><div class="field-value"><span class="badge rounded-pill border fw-normal ${method.resolve ? 'bg-success-subtle text-success-emphasis' : 'bg-secondary-subtle text-secondary-emphasis'}"><i class="bi ${method.resolve ? 'bi-check-circle-fill' : 'bi-x-circle-fill'} me-1"></i>${method.resolve ? 'Yes' : 'No'}</span></div></div>
    <div class="field-row"><div class="field-label">Enabled</div><div class="field-value"><span class="badge rounded-pill border fw-normal ${method.active ? 'bg-success-subtle text-success-emphasis' : 'bg-secondary-subtle text-secondary-emphasis'}"><i class="bi ${method.active ? 'bi-check-circle-fill' : 'bi-x-circle-fill'} me-1"></i>${method.active ? 'Yes' : 'No'}</span></div></div>
  </div></div>
</div>
<c:if test="${not empty moduleGuide}"><jsp:include page="${moduleGuide}"><jsp:param name="guideId" value="moduleGuideOffcanvas"/></jsp:include></c:if>
<div class="mt-3 detail-list-return">
  <monitor:authorizedLink basePathKey="method.basepath" href="" styleClass="btn btn-outline-primary"><i class="bi bi-arrow-left me-1" aria-hidden="true"></i>All Transfer Methods</monitor:authorizedLink>
</div>
