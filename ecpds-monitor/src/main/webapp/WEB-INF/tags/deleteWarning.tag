<%@ tag body-content="empty" pageEncoding="UTF-8" %>
<%@ attribute name="entityLabel" required="true" %>
<%@ attribute name="entityName" required="true" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<div class="alert">
  <span class="closebtn" onclick="history.back();">&times;</span>
  This operation will remove:
  <ul><li>The <c:out value="${entityLabel}"/> <c:out value="${entityName}"/></li></ul>
  If you are completely sure this is what you want, click <span class="danger-action">Permanently Delete</span> to proceed.
</div>
