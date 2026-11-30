<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<div class="alert">
  <span class="closebtn" onclick="history.back();">&times;</span>
  This operation will remove:
  <ul>
    <li>The Destination <c:out value="${destination.name}"/></li>
    <li>All its Associations to Hosts</li>
    <li>All its Hosts (unless shared with at least one other Destination)</li>
    <li>All its Data Transfers, including monitoring information. Transfers currently in progress will be stopped and removed.</li>
    <li>All physical files from all Data Movers.</li>
  </ul>
  If you are completely sure this is what you want, click <span class="danger-action">Permanently Delete</span> to proceed.
</div>
<form method="post" action="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/destination/edit/delete/<monitor:pathSegment value="${destination.id}"/>">
  <input type="hidden" name="csrf" value="<c:out value="${csrf}"/>">
  <monitor:deleteConfirmation entityLabel="Destination" entityName="${destination.name}"/>
  <button type="submit" class="btn btn-danger"><i class="bi bi-trash me-1"></i>Permanently Delete</button>
  <a class="btn btn-outline-secondary ms-2" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/destination/<monitor:pathSegment value="${destination.id}"/>"><i class="bi bi-x me-1"></i>Cancel</a>
</form>
