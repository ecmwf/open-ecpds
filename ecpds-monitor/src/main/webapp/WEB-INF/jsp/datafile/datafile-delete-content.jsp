<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<div class="alert alert-danger"><strong>This action is permanent and cannot be undone.</strong>
<p>Data File <strong><c:out value="${datafile.id}"/></strong> and all related Data Transfers across all Destinations will be marked deleted; physical files will be removed from all Data Movers.</p></div>
<form method="post" action="<c:out value="${pageContext.request.contextPath}"/>/do/datafile/datafile/edit/delete/<monitor:pathSegment value="${datafile.id}"/>">
<input type="hidden" name="csrf" value="<c:out value="${csrf}"/>">
<monitor:deleteConfirmation entityLabel="Data File" entityName="${datafile.id}"/>
<button type="submit" class="btn btn-danger"><i class="bi bi-trash me-1"></i>Permanently Delete</button>
<a class="btn btn-outline-secondary ms-2" href="<c:out value="${pageContext.request.contextPath}"/>/do/datafile/datafile/<monitor:pathSegment value="${datafile.id}"/>"><i class="bi bi-x me-1"></i>Cancel</a>
</form>
