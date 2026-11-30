<%@ tag body-content="empty" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ attribute name="name" required="true" type="java.lang.String" %>
<%@ attribute name="label" required="true" type="java.lang.String" %>
<%@ attribute name="fields" required="true" type="java.util.Map" %>
<%@ attribute name="type" required="false" type="java.lang.String" %>
<%@ attribute name="help" required="false" type="java.lang.String" %>
<%@ attribute name="rangeMin" required="false" type="java.lang.String" %>
<%@ attribute name="rangeMax" required="false" type="java.lang.String" %>
<%@ attribute name="rangeStep" required="false" type="java.lang.String" %>
<%@ attribute name="duration" required="false" type="java.lang.Boolean" %>
<%@ attribute name="fileSize" required="false" type="java.lang.Boolean" %>
<c:set var="picker" value="${not empty rangeMax or duration or fileSize}"/>
<div class="col-sm-6" <c:if test="${name == 'startFrequency'}">id="startFrequencyRow" hidden</c:if>>
  <label class="form-label mb-1" for="dest-<c:out value="${name}"/>"><c:out value="${label}"/>
    <c:if test="${picker and not empty help}"><button type="button" class="btn btn-link text-muted ms-1 p-0" style="font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="<c:out value="${help}"/>" aria-label="About <c:out value="${label}"/>"><i class="bi bi-question-circle"></i></button></c:if>
  </label>
  <input class="form-control form-control-sm" id="dest-<c:out value="${name}"/>" name="<c:out value="${name}"/>"
    type="<c:out value="${picker ? 'hidden' : empty type ? 'text' : type}"/>" value="<c:out value="${fields[name]}"/>"
    <c:if test="${not picker and not empty help}">aria-describedby="dest-<c:out value="${name}"/>-help"</c:if>>
  <c:if test="${not empty rangeMax}">
    <div class="dest-limit-slider" style="width:210px;max-width:calc(100% - 18px);margin:6px" data-destination-range="dest-<c:out value="${name}"/>"
      data-min="<c:out value="${rangeMin}"/>" data-max="<c:out value="${rangeMax}"/>" data-step="<c:out value="${empty rangeStep ? '1' : rangeStep}"/>">
      <span class="ui-slider-handle" role="slider" aria-label="<c:out value="${label}"/>" style="width:3em;height:1.6em;top:50%;margin-top:-.8em;text-align:center;line-height:1.6em"></span>
    </div>
  </c:if>
  <c:if test="${duration}">
    <div class="dur-picker align-items-center gap-1 flex-wrap" data-destination-duration="dest-<c:out value="${name}"/>" hidden>
      <input type="number" min="0" step="1" class="form-control form-control-sm" style="width:65px" placeholder="0" aria-label="<c:out value="${label}"/> hours">
      <span class="text-muted small">h</span>
      <input type="number" min="0" max="59.999999" step="any" class="form-control form-control-sm" style="width:60px" placeholder="0" aria-label="<c:out value="${label}"/> minutes">
      <span class="text-muted small">m</span>
      <span class="text-muted small ms-1" data-duration-display></span>
    </div>
  </c:if>
  <c:if test="${fileSize}">
    <div class="align-items-center gap-2 flex-wrap" data-destination-size="dest-<c:out value="${name}"/>" hidden>
      <label class="form-check form-switch mb-0 d-flex align-items-center gap-2"><input type="checkbox" class="form-check-input mt-0"><span class="small text-muted">Limit file size</span></label>
      <div class="d-flex align-items-center gap-1" data-size-inputs>
      <input type="number" min="1" step="1" class="form-control form-control-sm" style="width:90px" aria-label="File size limit">
      <select class="form-select form-select-sm" style="width:80px" aria-label="File size unit">
        <option value="1">B</option><option value="1024">KB</option><option value="1048576">MB</option><option value="1073741824">GB</option>
      </select>
      </div>
    </div>
  </c:if>
  <c:if test="${not picker and not empty help}"><div class="form-text" id="dest-<c:out value="${name}"/>-help"><c:out value="${help}"/></div></c:if>
</div>
