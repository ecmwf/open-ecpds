<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<c:set var="base" value="${pageContext.request.contextPath}/do/transfer/module" />
<c:if test="${not empty moduleError}"><div class="alert alert-danger"><c:out value="${moduleError}"/></div></c:if>
<form method="post" action="<c:out value="${base}"/>/edit/<c:choose><c:when test="${moduleInsert}">insert</c:when><c:when test="${moduleDelete}">delete/<monitor:pathSegment value="${module.id}"/></c:when><c:otherwise>update/<monitor:pathSegment value="${module.id}"/></c:otherwise></c:choose>">
  <input type="hidden" name="csrf" value="<c:out value="${moduleCsrf}"/>">
  <c:choose>
    <c:when test="${moduleDelete}">
      <monitor:deleteWarning entityLabel="Transfer Module" entityName="${module.name}"/>
    </c:when>
    <c:otherwise>
      <div class="card border-0 shadow-sm mb-3"><div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)"><i class="bi bi-puzzle text-primary"></i><span class="fw-semibold"><c:choose><c:when test="${moduleInsert}">New Transfer Module</c:when><c:otherwise>Edit Transfer Module</c:otherwise></c:choose></span></div>
        <div class="card-body pb-2"><div class="row g-2">
          <div class="col-sm-4"><label class="form-label mb-1" for="module-name">Name</label>
            <c:choose><c:when test="${moduleInsert}"><div class="d-flex align-items-center gap-2"><input id="module-name" name="name" maxlength="128" class="form-control form-control-sm" pattern="[a-zA-Z0-9]+" required title="Letters and digits only (e.g. FtpModule)" data-char-filter="a-zA-Z0-9" value="<c:out value="${submitted_name}"/>" data-pattern-feedback="module-name-feedback" data-availability-status="module-name-status" data-availability-url="<c:out value="${base}"/>" data-availability-label="Name" data-availability-taken="is already taken."><span id="module-name-feedback"></span></div><div id="module-name-status" class="small mt-1" aria-live="polite"></div></c:when>
            <c:otherwise><div class="form-control-plaintext form-control-sm fw-medium"><c:out value="${module.name}"/></div></c:otherwise></c:choose>
          </div>
          <div class="col-sm-8"><label class="form-label mb-1" for="module-classe">Class Name</label><div class="d-flex align-items-center gap-2"><input id="module-classe" name="classe" class="form-control form-control-sm" pattern="[a-zA-Z0-9]+(\.[a-zA-Z0-9]+)*" title="Fully qualified class name (e.g. com.example.FtpModule)" oninput="validatePatternInput(this, 'module-classe-feedback')" value="<c:out value="${moduleSubmitted ? submitted_classe : module.classe}"/>"><span id="module-classe-feedback"></span></div></div>
          <div class="col-sm-8"><label class="form-label" for="module-archive">Class Path</label><input id="module-archive" name="archive" class="form-control form-control-sm" value="<c:out value="${moduleSubmitted ? submitted_archive : module.archive}"/>"></div>
          <div class="col-sm-4"><label class="form-label mb-1 d-block">&nbsp;</label><div class="form-check form-switch pt-1"><input class="form-check-input" id="module-active" type="checkbox" name="active" <c:if test="${moduleSubmitted ? submitted_active == 'on' : module.active}">checked</c:if>><label class="form-check-label small" for="module-active">Enabled</label></div></div>
        </div></div>
      </div>
    </c:otherwise>
  </c:choose>
  <c:if test="${moduleDelete}"><monitor:deleteConfirmation entityLabel="Transfer Module" entityName="${module.name}"/></c:if>
  <button type="submit" class="btn ${moduleDelete ? 'btn-danger' : 'btn-primary'}"><c:choose><c:when test="${moduleDelete}"><i class="bi bi-trash me-1"></i>Permanently Delete</c:when><c:otherwise><i class="bi ${moduleInsert ? 'bi-plus-lg' : 'bi-check-lg'} me-1" aria-hidden="true"></i>Process</c:otherwise></c:choose></button>
  <a class="btn btn-outline-secondary ms-2" href="<c:out value="${base}"/><c:if test="${not moduleInsert}">/<monitor:pathSegment value="${module.id}"/></c:if>"><i class="bi bi-x me-1" aria-hidden="true"></i>Cancel</a>
</form>
