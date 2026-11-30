<%@ tag body-content="empty" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ attribute name="name" required="true" type="java.lang.String" %>
<%@ attribute name="label" required="true" type="java.lang.String" %>
<%@ attribute name="fields" required="true" type="java.util.Map" %>
<%@ attribute name="help" required="false" type="java.lang.String" %>
<%@ attribute name="wide" required="false" type="java.lang.Boolean" %>
<%@ attribute name="mailOption" required="false" type="java.lang.Boolean" %>
<div class="col-sm-6 ${wide ? '' : 'col-lg-4'}"<c:if test="${mailOption}"> data-destination-mail-option</c:if>>
  <label class="form-label mb-1" for="dest-<c:out value="${name}"/>"><c:out value="${label}"/></label>
  <c:if test="${not empty help}"><i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="<c:out value="${help}"/>" tabindex="0"></i></c:if>
  <div class="form-check mt-1">
    <input class="form-check-input" type="checkbox" id="dest-<c:out value="${name}"/>" name="<c:out value="${name}"/>" ${fields[name] == 'on' ? 'checked' : ''}>
  </div>
</div>
