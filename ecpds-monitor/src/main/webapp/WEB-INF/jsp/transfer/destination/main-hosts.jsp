<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<table id="${destinationHostType}HostsTable" class="table table-sm table-hover table-striped align-middle" style="width:100%">
  <thead class="table-light"><tr><th>Name</th><th>Priority</th><c:if test="${ecpdsCanHandleHosts}"><th class="text-center">Actions</th></c:if></tr></thead>
  <tbody>
  <c:forEach var="pair" items="${destinationHosts}">
    <tr data-host-name="<c:out value="${pair.name.name}"/>" data-host-id="<c:out value="${pair.name.id}"/>" data-host-type="<c:out value="${destinationHostType}"/>">
      <td class="host-cell"><div class="host-line"><i class="host-dot bi ${pair.name.active ? 'bi-circle-fill text-success' : 'bi-slash-circle-fill text-danger'}" title="${pair.name.active ? 'Host is activated' : 'Host is disabled'}" aria-label="${pair.name.active ? 'Host is activated' : 'Host is disabled'}"></i>
        <c:set var="hostPath">/<c:out value="${pair.name.name}"/></c:set>
        <c:set var="canViewDestinationHost" value="false" scope="request"/>
        <monitor:authorized basePathKey="host.basepath" paths="${hostPath}">
          <c:set var="canViewDestinationHost" value="true" scope="request"/>
        </monitor:authorized>
        <c:choose><c:when test="${canViewDestinationHost}"><a class="${pair.name.active ? '' : 'text-decoration-line-through text-body-secondary'}" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/host/<monitor:pathSegment value="${pair.name.name}"/>" title="Host details"><c:out value="${pair.name.nickName}"/></a></c:when><c:otherwise><span class="${pair.name.active ? '' : 'text-decoration-line-through text-body-secondary'}"><c:out value="${pair.name.nickName}"/></span></c:otherwise></c:choose>
        <c:if test="${destinationHostType == 'acquisition'}">
          <c:if test="${pair.name.active}"><span class="acquisition-discovery visually-hidden" aria-live="polite">Discovery status loading</span></c:if>
          <span class="host-action-slot">
            <c:choose><c:when test="${pair.name.active}">
              <c:choose><c:when test="${ecpdsCanHandleHosts}"><button type="button" class="btn btn-link btn-sm p-0 border-0 acquisition-action" hidden onclick="changeAcquisition(this)" aria-label="Run discovery"><i class="bi bi-play-fill" aria-hidden="true"></i></button></c:when><c:otherwise><span class="acquisition-running spinner-grow text-success" style="width:.75rem;height:.75rem" hidden title="Directory listing and file discovery are running"></span></c:otherwise></c:choose>
            </c:when><c:otherwise><i class="bi bi-play-fill text-body-secondary opacity-25" title="Host is disabled" aria-hidden="true"></i></c:otherwise></c:choose>
          </span>
        </c:if>
        <c:set var="hostLimitWarning" value="${destination.maxConnections eq 0 or pair.name.maxConnections eq 0 or (pair.name.maxConnections ge 0 and (destination.maxConnections lt 0 or pair.name.maxConnections lt destination.maxConnections))}"/>
        <i class="bi ${hostLimitWarning ? 'bi-exclamation-triangle-fill text-warning' : 'bi-info-circle-fill text-info'} ms-1" tabindex="0" title="<c:out value="${pair.name.connectionLimitDescription(destination.maxConnections)}"/>" aria-label="File-transfer connection limits"></i>
        <c:if test="${destinationHostType == 'dissemination' and ecpdsCanOpenPendingPassword}">
          <monitor:hostRotationEligibility host="${pair.name}" destinationName="${destination.name}" var="rotationReason"/>
          <c:choose><c:when test="${rotationReason != null and rotationReason == ''}">
            <button type="button" class="btn btn-link p-0 border-0 text-info host-rotation-action" title="Rotate credential" aria-label="Rotate credential" data-bs-toggle="modal" data-bs-target="#pendingHostPasswordModal" data-rotation-host="<c:out value="${pair.name.name}"/>"><i class="bi bi-key-fill" aria-hidden="true"></i></button>
          </c:when><c:otherwise>
            <span class="d-inline-block host-rotation-action text-body-secondary" role="button" aria-disabled="true" tabindex="0" title="<c:out value="${empty rotationReason ? 'Credential rotation is unavailable because Host eligibility could not be determined.' : rotationReason}"/>" aria-label="Rotate credential unavailable: <c:out value="${empty rotationReason ? 'Host eligibility could not be determined.' : rotationReason}"/>"><i class="bi bi-key-fill" aria-hidden="true"></i></span>
          </c:otherwise></c:choose>
        </c:if>
        </div>
        <c:if test="${not empty pair.name.host}"><div class="host-addr"><c:out value="${pair.name.host}"/></div></c:if>
        <div class="host-pills host-live-status"></div>
      </td>
      <td><c:out value="${pair.value}"/></td>
      <c:if test="${ecpdsCanHandleHosts}">
        <td class="text-center text-nowrap">
          <button type="button" class="btn btn-link btn-sm p-0 border-0 mx-1" data-host="<c:out value="${pair.name.id}"/>" data-action="${pair.name.active ? 'deactivateHost' : 'activateHost'}" onclick="hostAction(this)" title="${pair.name.active ? 'Deactivate host' : 'Activate host'}" aria-label="${pair.name.active ? 'Deactivate host' : 'Activate host'}"><i class="bi ${pair.name.active ? 'bi-stop-circle-fill text-danger' : 'bi-arrow-clockwise text-primary'} action-icon" aria-hidden="true"></i></button>
          <button type="button" class="btn btn-link btn-sm p-0 border-0 mx-1" data-host="<c:out value="${pair.name.id}"/>" data-action="increaseHostPriority" onclick="hostAction(this)" title="Increase priority" aria-label="Increase priority"><i class="bi bi-arrow-up-circle action-icon text-success" aria-hidden="true"></i></button>
          <button type="button" class="btn btn-link btn-sm p-0 border-0 mx-1" data-host="<c:out value="${pair.name.id}"/>" data-action="decreaseHostPriority" onclick="hostAction(this)" title="Decrease priority" aria-label="Decrease priority"><i class="bi bi-arrow-down-circle action-icon text-warning" aria-hidden="true"></i></button>
          <monitor:authorized basePathKey="transferhistory.basepath" paths="/">
            <button type="button" class="btn btn-link btn-sm p-0 border-0 mx-1" data-host="<c:out value="${pair.name.id}"/>" data-action="duplicateHost" onclick="hostAction(this)" title="Duplicate host" aria-label="Duplicate host"><i class="bi bi-copy action-icon text-secondary" aria-hidden="true"></i></button>
          </monitor:authorized>
        </td>
      </c:if>
    </tr>
  </c:forEach>
  </tbody>
</table>
