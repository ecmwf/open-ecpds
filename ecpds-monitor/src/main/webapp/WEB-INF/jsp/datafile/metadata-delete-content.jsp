<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<c:url var="deleteUrl" value="/do/datafile/metadata/edit/delete/${metadataEncodedName}" />
<c:url var="cancelUrl" value="/do/datafile/metadata" />
<div class="card">
    <div class="card-body">
        <p>Delete metadata attribute <strong><c:out value="${metadata.name}" /></strong>?</p>
        <form method="post" action="<c:out value="${deleteUrl}" />">
            <input type="hidden" name="csrf" value="<c:out value="${metadataCsrf}" />" />
            <button type="submit" class="btn btn-danger">Delete</button>
            <a class="btn btn-secondary" href="<c:out value="${cancelUrl}" />">Cancel</a>
        </form>
    </div>
</div>
