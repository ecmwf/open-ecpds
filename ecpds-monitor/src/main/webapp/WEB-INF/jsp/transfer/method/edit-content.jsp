<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<c:set var="base" value="${pageContext.request.contextPath}/do/transfer/method" />
<c:if test="${not empty methodError}"><div class="alert alert-danger"><c:out value="${methodError}"/></div></c:if>
<form method="post" action="<c:out value="${base}"/>/edit/<c:choose><c:when test="${methodInsert}">insert</c:when><c:when test="${methodDelete}">delete/<monitor:pathSegment value="${method.id}"/></c:when><c:otherwise>update/<monitor:pathSegment value="${method.id}"/></c:otherwise></c:choose>">
  <input type="hidden" name="csrf" value="<c:out value="${methodCsrf}"/>">
  <c:choose>
    <c:when test="${methodDelete}">
      <monitor:deleteWarning entityLabel="Transfer Method" entityName="${method.name}"/>
    </c:when>
    <c:otherwise>
      <div class="card border-0 shadow-sm mb-3"><div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)"><i class="bi bi-plug text-primary"></i><span class="fw-semibold"><c:choose><c:when test="${methodInsert}">New Transfer Method</c:when><c:otherwise>Edit Transfer Method</c:otherwise></c:choose></span></div>
        <div class="card-body pb-2"><div class="row g-2">
          <div class="col-sm-4"><label class="form-label mb-1" for="method-name">Name</label>
            <c:choose><c:when test="${methodInsert}"><div class="d-flex align-items-center gap-2"><input id="method-name" name="name" maxlength="128" class="form-control form-control-sm" pattern="[a-zA-Z0-9]+" required title="Letters and digits only (e.g. Ftp)" data-char-filter="a-zA-Z0-9" value="<c:out value="${submitted_name}"/>" data-pattern-feedback="method-name-feedback" data-availability-status="method-name-status" data-availability-url="<c:out value="${base}"/>" data-availability-label="Name" data-availability-taken="is already taken."><span id="method-name-feedback"></span></div><div id="method-name-status" class="small mt-1" aria-live="polite"></div></c:when>
            <c:otherwise><div class="form-control-plaintext form-control-sm fw-medium"><c:out value="${method.name}"/></div></c:otherwise></c:choose>
          </div>
          <div class="col-sm-4"><label class="form-label" for="method-value">Value</label><input id="method-value" name="value" class="form-control form-control-sm" value="<c:out value="${methodSubmitted ? submitted_value : method.value}"/>"></div>
          <div class="col-sm-4"><label class="form-label" for="method-module">Transfer Module</label><select id="method-module" name="ecTransModuleName" class="form-select form-select-sm">
            <c:forEach var="module" items="${methodModules}"><option value="<c:out value="${module.name}"/>" <c:if test="${module.name == (methodSubmitted ? submitted_ecTransModuleName : method.ecTransModuleName)}">selected</c:if>><c:out value="${module.name}"/></option></c:forEach>
          </select></div>
          <div class="col-sm-8"><label class="form-label" for="method-comment">Comment</label><input id="method-comment" name="comment" class="form-control form-control-sm" value="<c:out value="${methodSubmitted ? submitted_comment : method.comment}"/>"></div>
          <div class="col-sm-4">
            <label class="form-label mb-1 d-block">&nbsp;</label><div class="d-flex flex-column gap-1 pt-1">
            <div class="form-check form-switch mb-0"><input class="form-check-input" id="method-restrict" type="checkbox" name="restrict" <c:if test="${methodSubmitted ? submitted_restrict == 'on' : method.restrict}">checked</c:if>><label class="form-check-label small" for="method-restrict">Restrict</label></div>
            <div class="form-check form-switch mb-0"><input class="form-check-input" id="method-resolve" type="checkbox" name="resolve" <c:if test="${methodSubmitted ? submitted_resolve == 'on' : method.resolve}">checked</c:if>><label class="form-check-label small" for="method-resolve">Resolve</label></div>
            <div class="form-check form-switch mb-0"><input class="form-check-input" id="method-active" type="checkbox" name="active" <c:if test="${methodSubmitted ? submitted_active == 'on' : method.active}">checked</c:if>><label class="form-check-label small" for="method-active">Enabled</label></div></div>
          </div>
        </div></div>
      </div>
    </c:otherwise>
  </c:choose>
  <c:if test="${methodDelete}"><monitor:deleteConfirmation entityLabel="Transfer Method" entityName="${method.name}"/></c:if>
  <button type="submit" class="btn ${methodDelete ? 'btn-danger' : 'btn-primary'}"><c:choose><c:when test="${methodDelete}"><i class="bi bi-trash me-1"></i>Permanently Delete</c:when><c:otherwise><i class="bi ${methodInsert ? 'bi-plus-lg' : 'bi-check-lg'} me-1" aria-hidden="true"></i>Process</c:otherwise></c:choose></button>
  <a class="btn btn-outline-secondary ms-2" href="<c:out value="${base}"/><c:if test="${not methodInsert}">/<monitor:pathSegment value="${method.id}"/></c:if>"><i class="bi bi-x me-1" aria-hidden="true"></i>Cancel</a>
</form>
