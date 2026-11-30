<%@ tag body-content="empty" pageEncoding="UTF-8" %>
<%@ attribute name="entityLabel" required="true" %>
<%@ attribute name="entityName" required="true" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<div class="modal fade" id="confirmDialog" tabindex="-1" aria-labelledby="confirmDialogLabel" aria-hidden="true" data-entity-name="<c:out value='${entityName}'/>">
  <div class="modal-dialog"><div class="modal-content">
    <div class="modal-header"><h5 class="modal-title" id="confirmDialogLabel">Confirm Deletion of <c:out value="${entityLabel}"/> <c:out value="${entityName}"/></h5><button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button></div>
    <div class="modal-body">
      <p>This action cannot be undone. If you are unsure, please click the Cancel button and carefully review the red warning above.</p>
      <p>If you understand the implications and wish to proceed, type <strong><c:out value="${entityName}"/></strong> in the box below to confirm the action:</p>
      <input type="text" id="confirmInput" class="form-control" autocomplete="off" aria-label="Confirmation name"/>
      <div id="confirmError" class="alert alert-danger mt-2" role="alert" style="display:none"><span id="confirmErrorText"></span></div>
    </div>
    <div class="modal-footer"><button type="button" class="btn btn-secondary" data-bs-dismiss="modal">Cancel</button><button type="button" class="btn btn-danger" id="confirmDialogSubmitBtn">Confirm</button></div>
  </div></div>
</div>
<script>
(function () {
    var modalElement = document.currentScript.previousElementSibling;
    var form = modalElement.closest('form');
    var input = modalElement.querySelector('#confirmInput');
    var error = modalElement.querySelector('#confirmError');
    var expected = modalElement.dataset.entityName;
    var confirmed = false;
    form.addEventListener('submit', function (event) {
        if (confirmed) return;
        event.preventDefault();
        input.value = '';
        error.style.display = 'none';
        bootstrap.Modal.getOrCreateInstance(modalElement).show();
    });
    modalElement.querySelector('#confirmDialogSubmitBtn').addEventListener('click', function () {
        if (input.value.trim() !== expected) {
            modalElement.querySelector('#confirmErrorText').textContent = 'Incorrect confirmation. Please type "' + expected + '".';
            error.style.display = '';
            return;
        }
        bootstrap.Modal.getOrCreateInstance(modalElement).hide();
        confirmed = true;
        try { form.requestSubmit(); } finally { confirmed = false; }
    });
})();
</script>
