<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<div class="alert alert-warning">
  <p>This operation will set Data Transfer <strong><c:out value="${datatransfer.id}"/></strong> for Destination <strong><c:out value="${datatransfer.destinationName}"/></strong> to Deleted.</p>
  <p>If no other Data Transfer is attached to the related Data File, physical files will be removed from the Data Movers in the background.</p>
  <p class="mb-0"><strong>No further confirmation will be requested.</strong></p>
</div>
<form method="post" action="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination/deletions/<monitor:pathSegment value='${datatransfer.destinationName}'/>/deleteTransfer/<monitor:pathSegment value='${datatransfer.id}'/>">
  <input type="hidden" name="csrf" value="<c:out value='${csrf}'/>">
  <button type="submit" class="btn btn-danger">Permanently Delete</button>
  <a class="btn btn-outline-secondary" href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/data/<monitor:pathSegment value='${datatransfer.id}'/>">Cancel</a>
</form>
