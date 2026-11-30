<%@ page session="true" contentType="text/html;charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>

<c:if test="${not empty destination}"><jsp:include page="/WEB-INF/jsp/transfer/destination/header.jsp"/></c:if>
<c:if test="${not empty editError}"><div class="alert alert-danger" role="alert"><c:out value="${editError}"/></div></c:if>
<c:set var="editAction"><c:url value="/do/transfer/destination/edit/${empty destination ? 'insert' : 'update'}"/><c:if test="${not empty destination}">/<monitor:pathSegment value="${destination.name}"/></c:if></c:set>
<div class="row g-3">
<div class="col-lg-7">
  <div class="card border-0 shadow-sm mb-3" id="destination-identity"><div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)"><i class="bi bi-geo-alt text-primary" aria-hidden="true"></i><span class="fw-semibold">Identity</span>
    <button type="button" class="btn btn-link btn-sm text-muted p-0 flex-shrink-0" data-bs-toggle="collapse" data-bs-target="#destIdentityInfo" aria-expanded="false" aria-controls="destIdentityInfo" title="About Identity settings"><i class="bi bi-info-circle"></i></button>
  </div><div class="collapse" id="destIdentityInfo"><div class="ecpds-help-panel">Identify this Destination and record its type, comment, country and owner. The <strong>Transfer Group</strong> determines where queued files are stored when no dissemination Host is active. When creating a Destination, you can also copy an existing configuration or export it to another Master.</div></div><div class="card-body">
    <c:if test="${empty destination}">
    <div id="destination-modes" class="d-flex flex-wrap gap-2 mb-3" role="group" aria-label="Destination creation mode" data-initial-mode="<c:choose><c:when test="${param.actionRequested == 'create' or param.actionRequested == 'copy' or param.actionRequested == 'export'}"><c:out value="${param.actionRequested}"/></c:when><c:when test="${not empty destinations}">copy</c:when><c:otherwise>create</c:otherwise></c:choose>">
      <button type="button" class="btn btn-sm btn-outline-secondary" data-destination-mode="create"><i class="bi bi-plus-circle me-1"></i>Create from Scratch</button>
      <c:if test="${not empty destinations}"><button type="button" class="btn btn-sm btn-outline-secondary" data-destination-mode="copy"><i class="bi bi-copy me-1"></i>Copy from Existing</button></c:if>
      <c:if test="${not empty destinations and not empty masters}"><button type="button" class="btn btn-sm btn-outline-secondary" data-destination-mode="export"><i class="bi bi-box-arrow-up-right me-1"></i>Export to Master</button></c:if>
    </div>
    <form id="destination-copy" method="post" action="<c:url value='/do/transfer/destination/edit/insert'/>">
      <input type="hidden" name="csrf" value="<c:out value="${csrf}"/>"><input type="hidden" name="actionRequested" value="copy">
      <p class="small text-muted">Select a source destination and provide a name for the new copy.</p>
      <label class="form-label" for="copy-source">Source Destination</label>
      <div class="input-group input-group-sm mb-1"><span class="input-group-text"><i class="bi bi-search"></i></span><input type="search" class="form-control form-control-sm" data-filter-select="copy-source" placeholder="Filter destinations..." aria-label="Filter source destinations" autocomplete="off"></div>
      <div class="form-text mt-0 mb-1"><i class="bi bi-hand-index me-1"></i>Type to filter the list, then <strong>click</strong> a destination below to select it.</div>
      <select id="copy-source" class="form-select form-select-sm mb-2" style="max-height:clamp(180px, 40vh, 380px)" name="fromDestination" size="20" required>
        <c:forEach items="${destinations}" var="item"><option value="<c:out value="${item.name}"/>" ${param.fromDestination == item.name ? 'selected' : ''}><c:out value="${item.name}"/></option></c:forEach>
      </select>
      <div class="row g-2"><div class="col-sm-6"><label class="form-label mb-1" for="copy-name">New Name</label><div class="d-flex align-items-center gap-2"><input id="copy-name" class="form-control form-control-sm" name="toDestination" value="<c:out value="${param.toDestination}"/>" maxlength="32" pattern="[a-zA-Z0-9]+((?:-|_)[a-zA-Z0-9]+)*" title="Start and end with a letter or digit; use single underscores or hyphens as separators. Maximum 32 characters." oninput="validatePatternInput(this, 'copy-name-feedback')" required><span id="copy-name-feedback"></span></div></div>
      <label class="col-sm-6">Comment <input class="form-control form-control-sm" name="label" value="<c:out value="${param.label}"/>"></label>
      <div class="col-sm-6"><label class="form-label mb-1" for="copy-shared-host">Clone Shared Hosts <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="If ticked then every Host of the existing Destination which is shared with another Destination will be cloned/renamed and allocated to the new Destination (the new Destination will therefore not use shared Hosts)" tabindex="0"></i></label><div class="form-check mt-1"><input class="form-check-input" id="copy-shared-host" type="checkbox" name="copySharedHost" ${param.copySharedHost == 'on' ? 'checked' : ''}></div></div></div>
      <div class="mt-3"><button class="btn btn-primary" type="submit"><i class="bi bi-plus-lg me-1"></i>Process</button> <a class="btn btn-outline-secondary ms-2" href="<c:url value='/do/transfer/destination'/>"><i class="bi bi-x me-1"></i>Cancel</a></div>
    </form>
    <form id="destination-export" method="post" action="<c:url value='/do/transfer/destination/edit/insert'/>">
      <input type="hidden" name="csrf" value="<c:out value="${csrf}"/>"><input type="hidden" name="actionRequested" value="export">
      <p class="small text-muted">Select a source destination and a target master to export to.</p>
      <label class="form-label" for="export-source">Source Destination</label>
      <div class="input-group input-group-sm mb-1"><span class="input-group-text"><i class="bi bi-search"></i></span><input type="search" class="form-control form-control-sm" data-filter-select="export-source" placeholder="Filter destinations..." aria-label="Filter source destinations" autocomplete="off"></div>
      <div class="form-text mt-0 mb-1"><i class="bi bi-hand-index me-1"></i>Type to filter the list, then <strong>click</strong> a destination below to select it.</div>
      <select id="export-source" class="form-select form-select-sm mb-2" style="max-height:clamp(180px, 40vh, 380px)" name="sourceDestination" size="20" required><c:forEach items="${destinations}" var="item"><option value="<c:out value="${item.name}"/>" ${param.sourceDestination == item.name ? 'selected' : ''}><c:out value="${item.name}"/></option></c:forEach></select>
      <div class="row g-2"><div class="col-sm-6"><label class="form-label mb-1" for="export-name">Alternative Name <span class="text-muted fw-normal">(optional)</span></label><div class="d-flex align-items-center gap-2"><input id="export-name" class="form-control form-control-sm" name="exportToName" value="<c:out value="${param.exportToName}"/>" maxlength="32" pattern="[a-zA-Z0-9]+((?:-|_)[a-zA-Z0-9]+)*" title="Start and end with a letter or digit; use single underscores or hyphens as separators. Maximum 32 characters. Leave blank to keep the source name." oninput="validatePatternInput(this, 'export-name-feedback')"><span id="export-name-feedback"></span></div><div class="form-text mt-1">Leave blank to keep the source name.</div></div>
      <label class="col-sm-6">Master <select class="form-select form-select-sm" name="master" required><option value="">Select a master</option><c:forEach items="${masters}" var="item"><option value="<c:out value="${item.name}"/>" ${param.master == item.name ? 'selected' : ''}><c:out value="${item.value}"/></option></c:forEach></select></label>
      <div class="col-sm-6"><label class="form-label mb-1" for="export-shared-host">Clone Shared Hosts <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="If ticked then every Host associated with the source Destination will be cloned/renamed on the target data store, otherwise a search will be done against the Host nick-name and if it already exists on the target data store then it will be used instead" tabindex="0"></i></label><div class="form-check mt-1"><input class="form-check-input" id="export-shared-host" type="checkbox" name="copySourceSharedHost" ${param.copySourceSharedHost == 'on' ? 'checked' : ''}></div></div></div>
      <div class="mt-3"><button class="btn btn-primary" type="submit"><i class="bi bi-plus-lg me-1"></i>Process</button> <a class="btn btn-outline-secondary ms-2" href="<c:url value='/do/transfer/destination'/>"><i class="bi bi-x me-1"></i>Cancel</a></div>
    </form>
    </c:if>
    <div id="destination-identity-fields" class="row g-2">
    <c:choose>
      <c:when test="${empty destination}">
        <div class="col-sm-6"><label class="form-label mb-1" for="dest-name">Name</label>
          <div class="d-flex align-items-center gap-2"><input form="destination-editor" class="form-control form-control-sm" id="dest-name" name="name" value="<c:out value="${fields.name}"/>" data-check-base="<c:url value='/do/transfer/destination'/>" data-char-filter="a-zA-Z0-9_-" maxlength="32" pattern="[a-zA-Z0-9]+((?:-|_)[a-zA-Z0-9]+)*" title="Start and end with a letter or digit; use single underscores or hyphens as separators. Maximum 32 characters." required><span id="dest-name-feedback"></span></div>
          <div id="dest-name-status" class="small mt-1" aria-live="polite"></div>
        </div>
      </c:when>
      <c:otherwise><div class="col-sm-6"><label class="form-label">Name</label><div class="form-control form-control-sm bg-body-secondary"><c:out value="${destination.name}"/></div></div></c:otherwise>
    </c:choose>
    <div class="col-sm-6"><label class="form-label mb-1" for="dest-type">Type</label><select form="destination-editor" class="form-select form-select-sm" id="dest-type" name="type">
      <c:forEach items="${types}" var="item"><option value="<c:out value="${item.name}"/>" ${fields.type == item.name ? 'selected' : ''}><c:out value="${item.value}"/></option></c:forEach>
    </select></div>
    <div class="col-sm-6"><label class="form-label mb-1" for="dest-comment">Comment</label><input form="destination-editor" class="form-control form-control-sm" id="dest-comment" name="comment" value="<c:out value="${fields.comment}"/>"></div>
    <div class="col-sm-6"><label class="form-label mb-1" for="dest-transferGroup">Transfer Group</label><select form="destination-editor" class="form-select form-select-sm" id="dest-transferGroup" name="transferGroup">
      <option value="">None</option>
      <c:set var="groupFound" value="false"/>
      <c:forEach items="${groups}" var="item"><c:if test="${item.name == fields.transferGroup}"><c:set var="groupFound" value="true"/></c:if><option value="<c:out value="${item.name}"/>" ${item.name == fields.transferGroup ? 'selected' : ''}><c:out value="${item.name}"/></option></c:forEach>
      <c:if test="${not empty fields.transferGroup and not groupFound}"><option selected value="<c:out value="${fields.transferGroup}"/>"><c:out value="${fields.transferGroup}"/></option></c:if>
    </select></div>
    <div class="col-sm-6"><label class="form-label mb-1" for="dest-countryIso">Country</label><select form="destination-editor" class="form-select form-select-sm" id="dest-countryIso" name="countryIso">
      <option value="">None</option>
      <c:set var="countryFound" value="false"/>
      <c:forEach items="${countries}" var="item"><c:if test="${item.iso == fields.countryIso}"><c:set var="countryFound" value="true"/></c:if><option value="<c:out value="${item.iso}"/>" ${item.iso == fields.countryIso ? 'selected' : ''}><c:out value="${item.name}"/></option></c:forEach>
      <c:if test="${not empty fields.countryIso and not countryFound}"><option selected value="<c:out value="${fields.countryIso}"/>"><c:out value="${fields.countryIso}"/></option></c:if>
    </select></div>
    <div class="col-sm-6"><label class="form-label mb-1" for="dest-ecUserName">Owner</label><select form="destination-editor" class="form-select form-select-sm" id="dest-ecUserName" name="ecUserName">
      <option value="">None</option>
      <c:set var="ownerFound" value="false"/>
      <c:forEach items="${users}" var="item"><c:if test="${item.name == fields.ecUserName}"><c:set var="ownerFound" value="true"/></c:if><option value="<c:out value="${item.name}"/>" ${item.name == fields.ecUserName ? 'selected' : ''}><c:out value="${item.name}"/> - <c:out value="${item.comment}"/></option></c:forEach>
      <c:if test="${not empty fields.ecUserName and not ownerFound}"><option selected value="<c:out value="${fields.ecUserName}"/>"><c:out value="${fields.ecUserName}"/></option></c:if>
    </select></div>
  </div></div></div>
<form id="destination-editor" method="post" action="${editAction}" data-dirty="${not empty editError && (empty param.actionRequested || param.actionRequested == 'create')}">
  <input type="hidden" name="csrf" value="<c:out value="${csrf}"/>">
  <c:if test="${empty destination}"><input type="hidden" name="actionRequested" value="create"></c:if>
  <div id="destination-create-common">
  <div class="card border-0 shadow-sm mb-3"><div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)"><i class="bi bi-send text-primary" aria-hidden="true"></i><span class="fw-semibold">Delivery</span>
    <button type="button" class="btn btn-link btn-sm text-muted p-0 flex-shrink-0" data-bs-toggle="collapse" data-bs-target="#destDeliveryInfo" aria-expanded="false" aria-controls="destDeliveryInfo" title="About Delivery settings"><i class="bi bi-info-circle"></i></button>
    <button type="button" class="btn btn-sm btn-outline-info ms-auto" data-bs-toggle="offcanvas" data-bs-target="#destLimitsGuide" aria-controls="destLimitsGuide" title="Open Limits &amp; Failover Guide" aria-label="Open Limits &amp; Failover Guide"><i class="bi bi-book" aria-hidden="true"></i><span class="d-none d-sm-inline ms-1">Limits &amp; Failover Guide</span></button>
  </div><div class="collapse" id="destDeliveryInfo"><div class="ecpds-help-panel">Control delivery behaviour: Host failover, handling of existing remote targets, deletion from the local spool and data compression. <strong>Host For Sources</strong> provides a source for on-the-fly recovery when a file is missing from a Data Mover; this is distinct from scheduled acquisition through the Acquisition Hosts card.</div></div><div class="card-body row g-2">
    <div class="col-sm-6"><label class="form-label mb-1" for="dest-onHostFailure">On Host Failure</label><select class="form-select form-select-sm" id="dest-onHostFailure" name="onHostFailure">
      <c:forEach items="${hostFailures}" var="item" varStatus="s"><option value="${s.index}" ${fields.onHostFailure == s.index ? 'selected' : ''}><c:out value="${item}"/></option></c:forEach>
    </select></div>
    <div class="col-sm-6"><label class="form-label mb-1" for="dest-ifTargetExist">If Target Exists</label><select class="form-select form-select-sm" id="dest-ifTargetExist" name="ifTargetExist">
      <c:forEach items="${targetExists}" var="item" varStatus="s"><option value="${s.index}" ${fields.ifTargetExist == s.index ? 'selected' : ''}><c:out value="${item}"/></option></c:forEach>
    </select></div>
    <div class="col-sm-6"><label class="form-label mb-1" for="dest-keepInSpool">Delete From Spool</label><select class="form-select form-select-sm" id="dest-keepInSpool" name="keepInSpool">
      <c:forEach items="${spoolPolicies}" var="item" varStatus="s"><option value="${s.index}" ${fields.keepInSpool == s.index ? 'selected' : ''}><c:out value="${item}"/></option></c:forEach>
    </select></div>
    <div class="col-sm-6"><label class="form-label mb-1" for="dest-filterName">Data Compression</label><select class="form-select form-select-sm" id="dest-filterName" name="filterName">
      <option value="">None</option>
      <c:set var="filterFound" value="false"/>
      <c:forEach items="${filters}" var="item"><c:if test="${item == fields.filterName}"><c:set var="filterFound" value="true"/></c:if><option value="<c:out value="${item}"/>" ${item == fields.filterName ? 'selected' : ''}><c:out value="${item}"/></option></c:forEach>
      <c:if test="${not empty fields.filterName and not filterFound}"><option selected value="<c:out value="${fields.filterName}"/>"><c:out value="${fields.filterName}"/></option></c:if>
    </select></div>
    <div class="col-sm-6"><label class="form-label mb-1" for="dest-hostForSourceName">Host For Sources</label><select class="form-select form-select-sm" id="dest-hostForSourceName" name="hostForSourceName">
      <option value="">None</option>
      <c:set var="sourceFound" value="false"/>
      <c:forEach items="${hosts}" var="item"><c:if test="${item.type == 'Source'}"><c:if test="${item.name == fields.hostForSourceName}"><c:set var="sourceFound" value="true"/></c:if><option value="<c:out value="${item.name}"/>" ${item.name == fields.hostForSourceName ? 'selected' : ''}><c:out value="${item.nickName}"/></option></c:if></c:forEach>
      <c:if test="${not empty fields.hostForSourceName and not sourceFound}"><option selected value="<c:out value="${fields.hostForSourceName}"/>"><c:out value="${fields.hostForSourceName}"/></option></c:if>
    </select></div>
  </div></div>
  <div class="card border-0 shadow-sm mb-3"><div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)"><i class="bi bi-sliders text-primary" aria-hidden="true"></i><span class="fw-semibold">Limits</span>
    <button type="button" class="btn btn-link btn-sm text-muted p-0 flex-shrink-0" data-bs-toggle="collapse" data-bs-target="#destLimitsInfo" aria-expanded="false" aria-controls="destLimitsInfo" title="About Limits settings"><i class="bi bi-info-circle"></i></button>
    <button type="button" class="btn btn-sm btn-outline-info ms-auto" data-bs-toggle="offcanvas" data-bs-target="#destLimitsGuide" aria-controls="destLimitsGuide" title="Open Limits &amp; Failover Guide" aria-label="Open Limits &amp; Failover Guide"><i class="bi bi-book" aria-hidden="true"></i><span class="d-none d-sm-inline ms-1">Limits &amp; Failover Guide</span></button>
  </div><div class="collapse" id="destLimitsInfo"><div class="ecpds-help-panel"><p class="mb-2"><strong>Max Connections</strong> independently caps outgoing dissemination transfers and, when acquisition is enabled, Master-scheduled file retrievals across the respective Hosts. A value of 5 allows up to <strong>5 retrievals and 5 outgoing transfers</strong>, not 5 combined. Host and scheduler limits still apply; directory listings and Mover-side fallback retrievals are excluded.</p><p class="mb-0">The remaining settings control failure handling and retry delays, queue capacity, maximum file size, returning from a backup Host and inactivity monitoring. Use each field's <strong>?</strong> for its specific effect.</p></div></div><div class="card-body pb-2"><div class="row g-2">
    <monitor:destinationInput name="maxConnections" label="Max Connections" fields="${fields}" type="number" rangeMin="1" rangeMax="150" help="Separate limits apply to outgoing transfers and scheduled retrievals; host and scheduler limits also apply."/>
    <monitor:destinationInput name="retryCount" label="Retry Count" fields="${fields}" type="number" rangeMin="-1" rangeMax="10" help="After this many consecutive unsuccessful transfers, the destination is held until manually restarted. -1 turns this limit off."/>
    <monitor:destinationInput name="retryFrequency" label="Retry Frequency" fields="${fields}" type="number" duration="true" help="Wait before retrying the primary host after all backup hosts fail. 60,000 ms = 1 minute."/>
    <monitor:destinationInput name="maxStart" label="Max Start" fields="${fields}" type="number" rangeMin="0" rangeMax="30" help="After this many consecutive unsuccessful attempts, the transfer is delayed. 0 turns this limit off."/>
    <monitor:destinationInput name="startFrequency" label="Start Frequency" fields="${fields}" type="number" duration="true" help="Delay applied when Max Start is reached. 60,000 ms = 1 minute."/>
    <monitor:destinationInput name="maxRequeue" label="Max Requeue" fields="${fields}" type="number" rangeMin="0" rangeMax="10" help="After Max Start is reached this many times, the transfer is marked failed and must be requeued manually. 0 turns this limit off."/>
    <monitor:destinationInput name="maxPending" label="Max Pending" fields="${fields}" type="number" rangeMin="0" rangeMax="100000" rangeStep="5000" help="Maximum number of queued files; further queue attempts are rejected. 0 turns this limit off."/>
    <monitor:destinationInput name="maxFileSize" label="Max File Size" fields="${fields}" type="number" fileSize="true" help="Files larger than this limit are rejected. Use -1 to turn the limit off; 1,048,576 bytes = 1 MB."/>
    <monitor:destinationInput name="resetFrequency" label="Reset Frequency" fields="${fields}" type="number" duration="true" help="Restart after successfully using a backup host for this duration. 60,000 ms = 1 minute."/>
    <monitor:destinationInput name="maxInactivity" label="Max Inactivity" fields="${fields}" type="number" duration="true" help="Show a monitoring problem after this duration without dissemination activity. 60,000 ms = 1 minute."/>
  </div></div></div>
  <div class="card border-0 shadow-sm mb-3"><div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)"><i class="bi bi-folder text-primary" aria-hidden="true"></i><span class="fw-semibold">Directory</span>
    <button type="button" class="btn btn-link btn-sm text-muted p-0 flex-shrink-0" data-bs-toggle="collapse" data-bs-target="#destDirectoryInfo" aria-expanded="false" aria-controls="destDirectoryInfo" title="About Directory settings"><i class="bi bi-info-circle"></i></button>
  </div><div class="collapse" id="destDirectoryInfo"><div class="ecpds-help-panel">Control the date-directory view presented to incoming FTP/SFTP users. Enable <strong>Group By Date</strong> and choose a Java <code>SimpleDateFormat</code> pattern. Remote acquisition directories and dissemination target paths are configured on the Host.</div></div><div class="card-body row g-2">
    <monitor:destinationCheckbox name="groupByDate" label="Group By Date" fields="${fields}" wide="true" help="If set then incoming FTP/SFTP users will see the files grouped into date directories."/>
    <div class="col-sm-6" id="dateFormatRow"><label class="form-label mb-1" for="dest-dateFormat">Date Format</label> <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="Define the format of the date to display for each directory (Java SimpleDateFormat pattern)." tabindex="0"></i>
      <input class="form-control form-control-sm" id="dest-dateFormat" name="dateFormat" list="dateFormatPresets" value="<c:out value="${fields.dateFormat}"/>">
      <datalist id="dateFormatPresets"><option value="yyyyMMdd"><option value="yyyy-MM-dd"><option value="yyyy/MM/dd"><option value="dd-MM-yyyy"><option value="dd/MM/yyyy"><option value="yyyy"><option value="yyyyMM"><option value="MMM"><option value="MMMM"><option value="MMMM yyyy"><option value="yyyyMMdd-HH"><option value="yyyyMMddHH"></datalist>
      <div id="dateFormatPreview" class="mt-1 small" aria-live="polite"></div>
    </div>
  </div></div>
  <div class="card border-0 shadow-sm mb-3"><div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)"><i class="bi bi-envelope text-primary" aria-hidden="true"></i><span class="fw-semibold">Notifications</span>
    <button type="button" class="btn btn-link btn-sm text-muted p-0 flex-shrink-0" data-bs-toggle="collapse" data-bs-target="#destNotificationsInfo" aria-expanded="false" aria-controls="destNotificationsInfo" title="About Notifications settings"><i class="bi bi-info-circle"></i></button>
  </div><div class="collapse" id="destNotificationsInfo"><div class="ecpds-help-panel">Set email recipients and select which events generate mail: configuration updates, transfer starts, successful completions or failures. Separate multiple addresses with semicolons. Enabling start/end mail on a busy Destination can generate many messages.</div></div><div class="card-body row g-2">
    <div class="col-12"><label class="form-label mb-1" for="dest-userMail">Mail Address</label> <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="One or more email addresses used when sending notifications. Separate multiple addresses with semicolons." tabindex="0"></i>
      <div class="d-flex align-items-center gap-2"><input class="form-control form-control-sm" id="dest-userMail" name="userMail" value="<c:out value="${fields.userMail}"/>" title="Enter one or more email addresses separated by semicolons"><span id="dest-mail-feedback" aria-live="polite"></span></div>
    </div>
    <monitor:destinationCheckbox name="mailOnUpdate" label="Mail on Update" fields="${fields}" wide="true" mailOption="true" help="Send an email when the Destination or its related Hosts change."/>
    <monitor:destinationCheckbox name="mailOnStart" label="Mail on Start" fields="${fields}" wide="true" mailOption="true" help="Send an email when a data transfer starts."/>
    <monitor:destinationCheckbox name="mailOnEnd" label="Mail on End" fields="${fields}" wide="true" mailOption="true" help="Send an email when a data transfer completes successfully."/>
    <monitor:destinationCheckbox name="mailOnError" label="Mail on Error" fields="${fields}" wide="true" mailOption="true" help="Send an email when a data transfer fails."/>
  </div></div>
  <div class="card border-0 shadow-sm mb-3"><div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)"><i class="bi bi-toggles text-primary" aria-hidden="true"></i><span class="fw-semibold">Flags</span>
    <button type="button" class="btn btn-link btn-sm text-muted p-0 flex-shrink-0" data-bs-toggle="collapse" data-bs-target="#destFlagsInfo" aria-expanded="false" aria-controls="destFlagsInfo" title="About Flags settings"><i class="bi bi-info-circle"></i></button>
  </div><div class="collapse" id="destFlagsInfo"><div class="ecpds-help-panel"><strong>Enabled</strong> controls scheduler participation; <strong>Show In Monitor</strong> only controls monitoring visibility. <strong>Acquisition</strong> enables discovery and retrieval and requires at least one Acquisition Host. <strong>Restart on Update</strong> restarts the Destination after Host configuration changes. <strong>Backup</strong> requests backup storage where supported by the file's Transfer Group.</div></div><div class="card-body row g-2">
    <monitor:destinationCheckbox name="stopIfDirty" label="Restart on Update" fields="${fields}" help="Automatically restart the Destination if a change is detected on a Host configuration."/>
    <monitor:destinationCheckbox name="acquisition" label="Acquisition" fields="${fields}" help="Enable acquisition discovery and retrieval; at least one Acquisition Host must be defined."/>
    <monitor:destinationCheckbox name="active" label="Enabled" fields="${fields}" help="Allow the scheduler to use this Destination for transfers and acquisition."/>
    <monitor:destinationCheckbox name="showInMonitors" label="Show In Monitor" fields="${fields}" help="Show this Destination in the monitoring display."/>
    <monitor:destinationCheckbox name="backup" label="Backup" fields="${fields}" help="Request storage on the backup system if available for the Transfer Group."/>
  </div></div>
  </div>
</form>
</div>
<div class="col-lg-5">

<c:if test="${not empty destination}">
<form id="destination-association" class="mb-0" method="post" data-base="<c:url value='/do/transfer/destination/associations'/>/<monitor:pathSegment value="${destination.name}"/>/">
  <input type="hidden" name="csrf" value="<c:out value="${csrf}"/>">
</form>
<c:forEach items="${['Dissemination', 'Acquisition', 'Proxy']}" var="hostType">
<c:set var="hasHosts" value="false"/>
<c:forEach items="${associatedHosts}" var="item"><c:if test="${item.name.type == hostType}"><c:set var="hasHosts" value="true"/></c:if></c:forEach>
<c:set var="hasHostChoices" value="false"/>
<c:forEach items="${hostChoices}" var="item"><c:if test="${item.type == hostType}"><c:set var="hasHostChoices" value="true"/></c:if></c:forEach>
<div class="card assoc-card mb-3"><div class="card-header">
  <i class="bi ${hostType == 'Dissemination' ? 'bi-hdd-network' : hostType == 'Acquisition' ? 'bi-hdd-stack' : 'bi-arrow-left-right'} text-secondary" aria-hidden="true"></i><strong><c:out value="${hostType}"/> Hosts</strong>
  <button type="button" class="btn btn-link btn-sm text-muted p-0" data-bs-toggle="collapse" data-bs-target="#association-host-info-${hostType}" aria-expanded="false" aria-controls="association-host-info-${hostType}" title="About ${hostType} Hosts"><i class="bi bi-info-circle"></i></button>
  <div class="btn-group btn-group-sm ms-auto">
    <button type="button" class="btn btn-outline-primary" data-bs-toggle="collapse" data-bs-target="#association-host-chooser-${hostType}" aria-expanded="false" aria-controls="association-host-chooser-${hostType}"><i class="bi bi-plus-lg" aria-hidden="true"></i> Add</button>
    <c:if test="${hasHosts}"><button type="button" class="btn btn-outline-secondary dropdown-toggle dropdown-toggle-split" data-bs-toggle="dropdown" aria-expanded="false"><span class="visually-hidden">Toggle dropdown</span></button>
      <ul class="dropdown-menu dropdown-menu-end"><li><button type="button" class="dropdown-item text-danger" data-association="deleteAllHosts" data-target="<c:out value="${hostType}"/>"><i class="bi bi-trash me-1" aria-hidden="true"></i>Remove All</button></li></ul></c:if>
  </div>
</div>
<div class="collapse" id="association-host-info-${hostType}"><div class="ecpds-help-panel"><c:choose>
  <c:when test="${hostType == 'Dissemination'}">Assign remote delivery endpoints. Lower priority numbers take precedence; failover and retries determine which Host receives new dispatches. Removing an association does not delete the Host.</c:when>
  <c:when test="${hostType == 'Acquisition'}">Assign Hosts used for scheduled remote discovery and file retrieval, and enable Acquisition in Flags. Eligible acquisition Hosts are processed independently.</c:when>
  <c:otherwise>Associate Proxy Hosts used to replicate queued files to remote storage. Replication and onward dissemination are separate operations.</c:otherwise>
</c:choose></div></div><div class="card-body p-2">
  <c:if test="${not hasHosts}"><p class="text-muted small mb-2"><em>No <c:out value="${hostType.toLowerCase()}"/> hosts assigned.</em></p></c:if>
  <c:if test="${hasHosts}"><div class="table-responsive"><table class="table table-sm assoc-table mb-2"><thead class="table-light"><tr><th>Host</th><th>Priority</th><th></th></tr></thead><tbody>
  <c:forEach items="${associatedHosts}" var="item">
    <c:if test="${item.name.type == hostType}"><tr><td><c:out value="${item.name.nickName}"/></td><td><c:out value="${item.value}"/></td>
      <td class="text-end text-nowrap">
        <button type="button" class="btn btn-link btn-sm p-0" data-association="increaseHostPriority" data-target="<c:out value="${item.name.name}"/>" title="Increase priority" aria-label="Increase priority"><i class="bi bi-chevron-up" aria-hidden="true"></i></button>
        <button type="button" class="btn btn-link btn-sm p-0" data-association="decreaseHostPriority" data-target="<c:out value="${item.name.name}"/>" title="Decrease priority" aria-label="Decrease priority"><i class="bi bi-chevron-down" aria-hidden="true"></i></button>
        <button type="button" class="btn btn-link btn-sm p-0 text-danger ms-1" data-association="deleteHost" data-target="<c:out value="${item.name.name}"/>" title="Remove" aria-label="Remove"><i class="bi bi-trash3" aria-hidden="true"></i></button>
      </td></tr></c:if>
  </c:forEach></tbody></table></div></c:if>
  <div class="collapse" id="association-host-chooser-${hostType}">
  <c:choose><c:when test="${not hasHostChoices}"><p class="assoc-empty"><i class="bi bi-exclamation-triangle-fill flex-shrink-0"></i> No <c:out value="${hostType.toLowerCase()}"/> hosts available to add.</p></c:when>
  <c:otherwise><input type="search" class="form-control form-control-sm assoc-search mb-1" data-filter-associations="association-host-choices-${hostType}" placeholder="Search hosts..." aria-label="Search ${hostType} hosts">
    <div id="association-host-choices-${hostType}" style="max-height:180px;overflow-y:auto">
      <c:forEach items="${hostChoices}" var="item"><c:if test="${item.type == hostType}">
        <button type="button" class="assoc-chooser-item d-flex align-items-center gap-1 px-2 py-1 rounded border-0 w-100 text-start" data-association="addHost" data-target="<c:out value="${item.name}"/>"><i class="bi bi-plus-circle text-success small flex-shrink-0"></i><span title="<c:out value="${item.comment}"/>"><c:out value="${item.nickName}"/></span></button>
      </c:if></c:forEach>
    </div></c:otherwise></c:choose>
  </div>
</div></div>
</c:forEach>
<div class="card assoc-card mb-3"><div class="card-header"><i class="bi bi-people text-secondary" aria-hidden="true"></i><strong>Authorized Web Users</strong>
  <button type="button" class="btn btn-link btn-sm text-muted p-0 flex-shrink-0" data-bs-toggle="collapse" data-bs-target="#destWebUsersInfo" aria-expanded="false" aria-controls="destWebUsersInfo" title="About Authorized Web Users"><i class="bi bi-info-circle"></i></button>
  <div class="btn-group btn-group-sm ms-auto"><button type="button" class="btn btn-outline-primary" data-bs-toggle="collapse" data-bs-target="#association-user-chooser" aria-expanded="false" aria-controls="association-user-chooser"><i class="bi bi-plus-lg"></i> Add</button>
  <c:if test="${not empty associatedUsers}"><button type="button" class="btn btn-outline-secondary dropdown-toggle dropdown-toggle-split" data-bs-toggle="dropdown" aria-expanded="false"><span class="visually-hidden">Toggle dropdown</span></button><ul class="dropdown-menu dropdown-menu-end"><li><button type="button" class="dropdown-item text-danger" data-association="deleteAllEcUsers" data-target="all"><i class="bi bi-trash me-1"></i>Remove All</button></li></ul></c:if></div>
</div><div class="card-body p-2">
  <div class="collapse" id="destWebUsersInfo"><div class="ecpds-help-panel">Associate web users authorized for this Destination. Their roles and application permissions still determine which operations they may perform. This association is separate from the informational Owner field and from Data Portal user access.</div></div>
  <c:if test="${empty associatedUsers}"><p class="text-muted small mb-2"><em>No authorized web users assigned.</em></p></c:if>
  <div class="d-flex flex-wrap mb-2"><c:forEach items="${associatedUsers}" var="item"><span class="assoc-chip"><c:out value="${item.id}"/>
    <button type="button" class="btn btn-link btn-sm p-0 text-danger" data-association="deleteEcUser" data-target="<c:out value="${item.id}"/>" title="Remove" aria-label="Remove"><i class="bi bi-x-lg"></i></button></span></c:forEach></div>
  <div class="collapse" id="association-user-chooser">
  <c:choose><c:when test="${empty userChoices}"><p class="assoc-empty"><i class="bi bi-exclamation-triangle-fill flex-shrink-0"></i> No web users available to add.</p></c:when><c:otherwise>
    <input type="search" class="form-control form-control-sm assoc-search mb-1" data-filter-associations="association-user-choices" placeholder="Search users..." aria-label="Search users">
    <div id="association-user-choices" style="max-height:180px;overflow-y:auto"><c:forEach items="${userChoices}" var="item"><button type="button" class="assoc-chooser-item d-flex align-items-center gap-1 px-2 py-1 rounded border-0 w-100 text-start" data-association="addEcUser" data-target="<c:out value="${item.id}"/>"><i class="bi bi-plus-circle text-success small flex-shrink-0"></i><span title="<c:out value="${item.comment}"/>"><c:out value="${item.id}"/></span></button></c:forEach></div>
  </c:otherwise></c:choose></div>
</div></div>
<div class="card assoc-card mb-3"><div class="card-header"><i class="bi bi-shield-check text-secondary" aria-hidden="true"></i><strong>Authorized Data Policies</strong>
  <button type="button" class="btn btn-link btn-sm text-muted p-0 flex-shrink-0" data-bs-toggle="collapse" data-bs-target="#destPoliciesInfo" aria-expanded="false" aria-controls="destPoliciesInfo" title="About Authorized Data Policies"><i class="bi bi-info-circle"></i></button>
  <div class="btn-group btn-group-sm ms-auto"><button type="button" class="btn btn-outline-primary" data-bs-toggle="collapse" data-bs-target="#association-policy-chooser" aria-expanded="false" aria-controls="association-policy-chooser"><i class="bi bi-plus-lg"></i> Add</button>
  <c:if test="${not empty associatedPolicies}"><button type="button" class="btn btn-outline-secondary dropdown-toggle dropdown-toggle-split" data-bs-toggle="dropdown" aria-expanded="false"><span class="visually-hidden">Toggle dropdown</span></button><ul class="dropdown-menu dropdown-menu-end"><li><button type="button" class="dropdown-item text-danger" data-association="deleteAllPolicies" data-target="all"><i class="bi bi-trash me-1"></i>Remove All</button></li></ul></c:if></div>
</div><div class="card-body p-2">
  <div class="collapse" id="destPoliciesInfo"><div class="ecpds-help-panel">Associate the incoming data policies authorized for this Destination. Policy rules are configured separately; adding a policy here creates an association, not a new policy or a web-user permission.</div></div>
  <c:if test="${empty associatedPolicies}"><p class="text-muted small mb-2"><em>No authorized data policies assigned.</em></p></c:if>
  <div class="d-flex flex-wrap mb-2"><c:forEach items="${associatedPolicies}" var="item"><span class="assoc-chip"><c:out value="${item.id}"/>
    <button type="button" class="btn btn-link btn-sm p-0 text-danger" data-association="deletePolicy" data-target="<c:out value="${item.id}"/>" title="Remove" aria-label="Remove"><i class="bi bi-x-lg"></i></button></span></c:forEach></div>
  <div class="collapse" id="association-policy-chooser">
  <c:choose><c:when test="${empty policyChoices}"><p class="assoc-empty"><i class="bi bi-exclamation-triangle-fill flex-shrink-0"></i> No data policies available to add.</p></c:when><c:otherwise>
    <input type="search" class="form-control form-control-sm assoc-search mb-1" data-filter-associations="association-policy-choices" placeholder="Search policies..." aria-label="Search policies">
    <div id="association-policy-choices" style="max-height:180px;overflow-y:auto"><c:forEach items="${policyChoices}" var="item"><button type="button" class="assoc-chooser-item d-flex align-items-center gap-1 px-2 py-1 rounded border-0 w-100 text-start" data-association="addPolicy" data-target="<c:out value="${item.id}"/>"><i class="bi bi-plus-circle text-success small flex-shrink-0"></i><span title="<c:out value="${item.comment}"/>"><c:out value="${item.id}"/></span></button></c:forEach></div>
  </c:otherwise></c:choose></div>
</div></div>
<div class="card assoc-card mb-3"><div class="card-header"><i class="bi bi-signpost-split text-secondary" aria-hidden="true"></i><strong>Destination Aliases</strong>
  <button type="button" class="btn btn-link btn-sm text-muted p-0 flex-shrink-0" data-bs-toggle="collapse" data-bs-target="#destAliasesInfo" aria-expanded="false" aria-controls="destAliasesInfo" title="About Destination Aliases"><i class="bi bi-info-circle"></i></button>
  <button type="button" class="btn btn-sm btn-outline-info" data-bs-toggle="offcanvas" data-bs-target="#destAliasesGuide" aria-controls="destAliasesGuide" title="Open Alias Routing Guide" aria-label="Open Alias Routing Guide"><i class="bi bi-book" aria-hidden="true"></i><span class="d-none d-sm-inline ms-1">Alias Routing Guide</span></button>
  <div class="btn-group btn-group-sm ms-auto"><button type="button" class="btn btn-outline-primary" data-bs-toggle="collapse" data-bs-target="#association-alias-chooser" aria-expanded="false" aria-controls="association-alias-chooser"><i class="bi bi-plus-lg"></i> Add</button>
  <c:if test="${not empty associatedAliases}"><button type="button" class="btn btn-outline-secondary dropdown-toggle dropdown-toggle-split" data-bs-toggle="dropdown" aria-expanded="false"><span class="visually-hidden">Toggle dropdown</span></button><ul class="dropdown-menu dropdown-menu-end"><li><button type="button" class="dropdown-item text-danger" data-association="deleteAllAliases" data-target="all"><i class="bi bi-trash me-1"></i>Remove All</button></li></ul></c:if></div>
</div><div class="card-body p-2">
  <div class="collapse" id="destAliasesInfo"><div class="ecpds-help-panel">Link Destinations so queued data can also be routed to the associated alias Destinations. Aliases can form chains and may be conditional; review the Destination alias diagram before changing a complex routing setup. Removing a link does not delete the linked Destination.</div></div>
  <c:if test="${empty associatedAliases}"><p class="text-muted small mb-2"><em>No destination aliases assigned.</em></p></c:if>
  <div class="d-flex flex-wrap mb-2"><c:forEach items="${associatedAliases}" var="item"><span class="assoc-chip"><c:out value="${item.name}"/>
    <button type="button" class="btn btn-link btn-sm p-0 text-danger" data-association="deleteAlias" data-target="<c:out value="${item.name}"/>" title="Remove" aria-label="Remove"><i class="bi bi-x-lg"></i></button></span></c:forEach></div>
  <div class="collapse" id="association-alias-chooser">
  <c:choose><c:when test="${empty aliasChoices}"><p class="assoc-empty"><i class="bi bi-exclamation-triangle-fill flex-shrink-0"></i> No destinations available to add as alias.</p></c:when><c:otherwise>
    <input type="search" class="form-control form-control-sm assoc-search mb-1" data-filter-associations="association-alias-choices" placeholder="Search destinations..." aria-label="Search destination aliases">
    <div id="association-alias-choices" style="max-height:180px;overflow-y:auto"><c:forEach items="${aliasChoices}" var="item"><button type="button" class="assoc-chooser-item d-flex align-items-center gap-1 px-2 py-1 rounded border-0 w-100 text-start" data-association="addAlias" data-target="<c:out value="${item.name}"/>"><i class="bi bi-plus-circle text-success small flex-shrink-0"></i><span title="<c:out value="${item.value}"/>"><c:out value="${item.name}"/></span></button></c:forEach></div>
  </c:otherwise></c:choose></div>
</div></div>
<div class="card assoc-card mb-3"><div class="card-header"><i class="bi bi-file-earmark-text text-secondary" aria-hidden="true"></i><strong>Metadata Files</strong>
  <button type="button" class="btn btn-link btn-sm text-muted p-0 flex-shrink-0" data-bs-toggle="collapse" data-bs-target="#destMetadataInfo" aria-expanded="false" aria-controls="destMetadataInfo" title="About Metadata Files"><i class="bi bi-info-circle"></i></button>
</div><div class="card-body p-2">
  <div class="collapse" id="destMetadataInfo"><div class="ecpds-help-panel">Review metadata files associated with this Destination. This card lists existing entries and lets you remove them; it is not the queued data-transfer list or an upload editor.</div></div>
  <c:choose><c:when test="${empty metadataFiles}"><p class="text-muted small mb-0"><em>No metadata files.</em></p></c:when><c:otherwise>
    <table class="table table-sm assoc-table mb-0"><thead class="table-light"><tr><th>Name</th><th></th></tr></thead><tbody><c:forEach items="${metadataFiles}" var="item"><tr><td><c:out value="${item.name}"/></td><td class="text-end">
      <button type="button" class="btn btn-link btn-sm p-0 text-danger" data-association="deleteMetadataFile" data-target="<c:out value="${item.name}"/>" title="Remove" aria-label="Remove"><i class="bi bi-trash3"></i></button></td></tr></c:forEach></tbody></table>
  </c:otherwise></c:choose>
</div></div>
</c:if>
</div>
</div>
<div class="card border-0 shadow-sm mb-3" id="destination-options">
  <div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
    <i class="bi bi-code-square text-primary" aria-hidden="true"></i><span class="fw-semibold">Options</span>
    <button type="button" class="btn btn-link btn-sm text-muted p-0" data-bs-toggle="collapse" data-bs-target="#destOptionsInfo" aria-expanded="false" aria-controls="destOptionsInfo" title="About Options settings"><i class="bi bi-info-circle"></i></button>
  </div>
  <div class="collapse" id="destOptionsInfo"><div class="ecpds-help-panel">
    <strong>Properties</strong> contains advanced Destination options; use the reference for supported keys and defaults.
    <strong>JavaScript</strong> contains custom Destination processing logic. Use the editor's Test action before saving changes.
    Host-specific transfer-module and acquisition-listing options belong in the Host configuration instead.
    <button type="button" class="btn btn-link btn-sm p-0 ms-1" data-bs-toggle="offcanvas" data-bs-target="#destHelpOffcanvas"><i class="bi bi-book me-1"></i>Properties Reference</button>
  </div></div>
  <div class="card-body p-2"><div class="accordion" id="optionsAccordion">
    <div class="accordion-item">
      <h2 class="accordion-header" id="acc-properties-heading" style="position:relative">
        <button class="accordion-button collapsed" id="destAccPropertiesBtn" type="button" data-bs-toggle="collapse" data-bs-target="#acc-properties" aria-expanded="false" aria-controls="acc-properties">Properties</button>
        <span role="button" tabindex="0" class="acc-help-btn" id="destPropsHelpBtn" data-bs-toggle="offcanvas" data-bs-target="#destHelpOffcanvas" onkeydown="if(event.key==='Enter'||event.key===' '){event.preventDefault();this.click()}" title="Open properties reference" aria-label="Open properties reference"><i class="bi bi-question-circle"></i></span>
      </h2>
      <div id="acc-properties" class="accordion-collapse collapse" aria-labelledby="acc-properties-heading" data-bs-parent="#optionsAccordion"><div class="accordion-body p-2">
        <textarea form="destination-editor" class="form-control font-monospace" id="dest-properties" name="properties" rows="10"><c:out value="${fields.properties}"/></textarea>
        <div id="dest-ace-properties" class="ace-panel" style="display:none"></div>
        <div id="dest-tools-properties" class="align-items-center gap-2 mt-1" hidden>
          <button class="btn btn-sm btn-outline-secondary" type="button" data-code-action="format" data-editor="properties">Format</button>
          <button class="btn btn-sm btn-outline-secondary" type="button" data-code-action="clear" data-editor="properties">Clear</button>
          <small class="text-muted ms-auto"><i class="bi bi-keyboard"></i> Ctrl+Space for completions</small>
        </div>
      </div></div>
    </div>
    <div class="accordion-item">
      <h2 class="accordion-header" id="acc-javascript-heading"><button class="accordion-button collapsed" id="destAccJavascriptBtn" type="button" data-bs-toggle="collapse" data-bs-target="#acc-javascript" aria-expanded="false" aria-controls="acc-javascript">JavaScript</button></h2>
      <div id="acc-javascript" class="accordion-collapse collapse" aria-labelledby="acc-javascript-heading" data-bs-parent="#optionsAccordion"><div class="accordion-body p-2">
        <textarea form="destination-editor" class="form-control font-monospace" id="dest-javascript" name="javascript" rows="10"><c:out value="${fields.javascript}"/></textarea>
        <div id="dest-ace-javascript" class="ace-panel" style="display:none"></div>
        <div id="dest-tools-javascript" class="d-flex align-items-center gap-2 mt-1">
          <button class="btn btn-sm btn-outline-secondary" type="button" data-code-action="format" data-editor="javascript" hidden>Format</button>
          <button class="btn btn-sm btn-outline-secondary" type="button" id="dest-test-script">Test</button>
          <button class="btn btn-sm btn-outline-secondary" type="button" data-code-action="clear" data-editor="javascript" hidden>Clear</button>
        </div>
        <iframe id="dest-test-frame" title="Script test sandbox" sandbox="allow-scripts" hidden></iframe>
      </div></div>
    </div>
  </div></div>
</div>
<div id="destination-create-actions"><button form="destination-editor" class="btn btn-primary mb-3" type="submit"><i class="bi ${empty destination ? 'bi-plus-lg' : 'bi-check-lg'} me-1" aria-hidden="true"></i>Process</button>
<a class="btn btn-outline-secondary ms-2 mb-3" href="<c:url value='/do/transfer/destination'/><c:if test="${not empty destination}">/<monitor:pathSegment value="${destination.name}"/></c:if>"><i class="bi bi-x me-1" aria-hidden="true"></i>Cancel</a></div>
<div class="offcanvas offcanvas-end" tabindex="-1" id="destHelpOffcanvas" aria-labelledby="destHelpOffcanvasLabel" style="width:480px;max-width:95vw">
  <div class="offcanvas-header border-bottom py-2 px-3"><h6 class="offcanvas-title mb-0 fw-semibold" id="destHelpOffcanvasLabel"><i class="bi bi-book me-2 text-primary"></i>Properties Reference</h6><button type="button" class="btn-close" data-bs-dismiss="offcanvas" aria-label="Close"></button></div>
  <div class="offcanvas-body p-0" style="display:flex;flex-direction:column;overflow:hidden"><div id="destHelpNav" style="flex:0 0 auto;padding:0 1rem"></div><div id="destHelpContent" style="padding:0.75rem 1rem;overflow-y:auto;flex:1;min-height:0"></div></div>
</div>
<jsp:include page="edit-guides.jsp"/>
<script>
var completions = [${completions}];
(() => {
  const editor = document.getElementById('destination-editor');
  const form = document.getElementById('destination-association');
  const testFrame = document.getElementById('dest-test-frame');
  const nameInput = document.getElementById('dest-name');
  const nameStatus = document.getElementById('dest-name-status');
  const groupByDate = document.getElementById('dest-groupByDate');
  const dateFormat = document.getElementById('dest-dateFormat');
  const dateFormatRow = document.getElementById('dateFormatRow');
  const datePreview = document.getElementById('dateFormatPreview');
  const mailAddress = document.getElementById('dest-userMail');
  const mailFeedback = document.getElementById('dest-mail-feedback');
  const updateMailOptions = () => {
    document.querySelectorAll('[data-destination-mail-option]').forEach(row => { row.hidden = !mailAddress.value.trim(); });
    mailFeedback.replaceChildren();
    if (!mailAddress.value.trim()) return;
    const addresses = mailAddress.value.trim().split(';').map(address => address.trim()).filter(Boolean);
    const invalid = addresses.filter(address => !/^[^\s@;]+@[^\s@;]+\.[^\s@;]+$/.test(address));
    const icon = document.createElement('i');
    icon.className = invalid.length ? 'bi bi-x-circle-fill text-danger' : 'bi bi-check-circle-fill text-success';
    icon.title = invalid.length ? 'Invalid: ' + invalid.join('; ') : addresses.length > 1 ? addresses.length + ' addresses' : 'Valid email address';
    mailFeedback.append(icon);
  };
  mailAddress.addEventListener('input', updateMailOptions);
  updateMailOptions();
  const updateDateGrouping = () => { dateFormatRow.hidden = !groupByDate.checked; };
  const updateDatePreview = () => {
    const pattern = dateFormat.value.trim();
    datePreview.replaceChildren();
    if (!pattern) return;
    const now = new Date();
    const months = ['January','February','March','April','May','June','July','August','September','October','November','December'];
    const days = ['Sunday','Monday','Tuesday','Wednesday','Thursday','Friday','Saturday'];
    const unknown = [];
    const pad = (value, width) => String(value).padStart(width, '0');
    const text = pattern.replace(/(G+|y{1,4}|Y{1,4}|M{1,4}|L{1,4}|w{1,2}|W|D{1,3}|d{1,2}|F|E{1,4}|u|a|H{1,2}|k{1,2}|K{1,2}|h{1,2}|m{1,2}|s{1,2}|S{1,3}|z{1,4}|Z{1,4}|X{1,3}|'[^']*'|.)/g, token => {
      const n = token.length, c = token[0];
      if (c === "'") return token.length === 2 ? "'" : token.slice(1, -1);
      switch (c) {
        case 'G': return now.getFullYear() >= 0 ? 'AD' : 'BC';
        case 'y': case 'Y': return n === 2 ? pad(now.getFullYear() % 100, 2) : pad(now.getFullYear(), Math.min(n, 4));
        case 'M': case 'L': return n >= 4 ? months[now.getMonth()] : n === 3 ? months[now.getMonth()].slice(0, 3) : pad(now.getMonth() + 1, n);
        case 'd': return pad(now.getDate(), n);
        case 'H': return pad(now.getHours(), n);
        case 'h': return pad(now.getHours() % 12 || 12, n);
        case 'K': return pad(now.getHours() % 12, n);
        case 'k': return pad(now.getHours() || 24, n);
        case 'm': return pad(now.getMinutes(), n);
        case 's': return pad(now.getSeconds(), n);
        case 'S': return pad(now.getMilliseconds(), n);
        case 'E': return n >= 4 ? days[now.getDay()] : days[now.getDay()].slice(0, 3);
        case 'a': return now.getHours() < 12 ? 'AM' : 'PM';
        case 'D': return pad(Math.floor((now - new Date(now.getFullYear(), 0, 0)) / 86400000), n);
        case 'w': { const jan1 = new Date(now.getFullYear(), 0, 1); return pad(Math.ceil(((now - jan1) / 86400000 + jan1.getDay() + 1) / 7), n); }
        case 'F': return String(Math.ceil(now.getDate() / 7));
        case 'u': return String(now.getDay() || 7);
        case 'z': case 'Z': case 'X': return '';
        default: if (/^[A-Za-z]$/.test(token) && c !== 'W') unknown.push(token); return token;
      }
    });
    const preview = document.createElement('span');
    preview.className = 'text-secondary';
    const icon = document.createElement('i');
    icon.className = 'bi bi-calendar2-check me-1';
    const code = document.createElement('code');
    code.textContent = text;
    preview.append(icon, 'Preview: ', code);
    datePreview.append(preview);
    if (unknown.length) {
      const warning = document.createElement('span');
      warning.className = 'text-warning ms-2';
      warning.textContent = 'Unknown token(s): ' + unknown.join(', ');
      datePreview.append(warning);
    }
  };
  groupByDate.addEventListener('change', updateDateGrouping);
  dateFormat.addEventListener('input', updateDatePreview);
  dateFormat.addEventListener('change', updateDatePreview);
  updateDateGrouping();
  updateDatePreview();
  const modes = document.getElementById('destination-modes');
  if (modes) {
    const buttons = Array.from(modes.querySelectorAll('[data-destination-mode]'));
    const selectMode = mode => {
      if (!buttons.some(button => button.dataset.destinationMode === mode)) mode = 'create';
      buttons.forEach(button => {
        const selected = button.dataset.destinationMode === mode;
        button.classList.toggle('btn-primary', selected);
        button.classList.toggle('btn-outline-secondary', !selected);
        button.setAttribute('aria-pressed', String(selected));
      });
      document.getElementById('destination-copy').classList.toggle('d-none', mode !== 'copy');
      document.getElementById('destination-export').classList.toggle('d-none', mode !== 'export');
      ['destination-identity-fields', 'destination-create-common', 'destination-options', 'destination-create-actions']
        .forEach(id => document.getElementById(id).classList.toggle('d-none', mode !== 'create'));
    };
    buttons.forEach(button => button.addEventListener('click', () => selectMode(button.dataset.destinationMode)));
    ['copy-source', 'export-source'].forEach(id => {
      const select = document.getElementById(id);
      if (!select.value && select.options.length) select.selectedIndex = 0;
    });
    selectMode(modes.dataset.initialMode);
  }
  const maxStart = document.getElementById('dest-maxStart');
  const updateStartFrequency = () => {
    document.getElementById('startFrequencyRow').hidden = Number(maxStart.value) === 0;
  };
  maxStart.addEventListener('input', updateStartFrequency);
  updateStartFrequency();
  document.querySelectorAll('[data-destination-range]').forEach(slider => {
    const input = document.getElementById(slider.dataset.destinationRange);
    const handle = slider.querySelector('.ui-slider-handle');
    const off = input.name === 'retryCount' ? -1 : ['maxStart', 'maxRequeue', 'maxPending'].includes(input.name) ? 0 : null;
    const updateHandle = () => {
      const value = Number(input.value);
      handle.textContent = input.value !== '' && off !== null && value === off ? 'Off'
        : input.name === 'maxPending' && value >= 1000 ? value / 1000 + 'k' : input.value;
      handle.setAttribute('aria-valuenow', input.value);
      handle.setAttribute('aria-valuetext', handle.textContent);
    };
    handle.setAttribute('aria-valuemin', slider.dataset.min);
    handle.setAttribute('aria-valuemax', slider.dataset.max);
    $(slider).slider({
      min: Number(slider.dataset.min), max: Number(slider.dataset.max), step: Number(slider.dataset.step),
      value: Number(input.value), range: 'min', animate: true,
      slide: (event, ui) => {
        input.value = ui.value;
        input.dispatchEvent(new Event('input', {bubbles: true}));
      }
    });
    updateHandle();
    input.addEventListener('input', () => {
      if (input.value !== '') $(slider).slider('value', Number(input.value));
      updateHandle();
    });
  });
  document.querySelectorAll('[data-destination-duration]').forEach(picker => {
    const input = document.getElementById(picker.dataset.destinationDuration);
    const [hours, minutes] = picker.querySelectorAll('input');
    const updatePicker = () => {
      const value = Number(input.value);
      if (input.value === '' || !Number.isFinite(value) || value < 0) {
        hours.value = '';
        minutes.value = '';
        picker.querySelector('[data-duration-display]').textContent = input.value === '' ? '' : 'Off';
        return;
      }
      hours.value = Math.floor(value / 3600000);
      minutes.value = (value % 3600000) / 60000;
      const parts = [Number(hours.value) ? hours.value + 'h' : '', Number(minutes.value) ? minutes.value + 'm' : ''].filter(Boolean);
      picker.querySelector('[data-duration-display]').textContent = parts.length ? '= ' + parts.join(' ') : '';
    };
    const updateInput = () => {
      if (hours.value === '' || minutes.value === '' || !hours.checkValidity() || !minutes.checkValidity()) return;
      const value = Math.round((Number(hours.value) * 60 + Number(minutes.value)) * 60000);
      if (!Number.isSafeInteger(value)) return;
      input.value = value;
      input.dispatchEvent(new Event('input', {bubbles: true}));
    };
    input.addEventListener('input', updatePicker);
    hours.addEventListener('input', updateInput);
    minutes.addEventListener('input', updateInput);
    updatePicker();
    picker.hidden = false;
    picker.classList.add('d-flex');
  });
  document.querySelectorAll('[data-destination-size]').forEach(picker => {
    const input = document.getElementById(picker.dataset.destinationSize);
    const enabled = picker.querySelector('input[type=checkbox]');
    const amount = picker.querySelector('input[type=number]');
    const unit = picker.querySelector('select');
    let changingPicker = false;
    const updatePicker = () => {
      let value;
      try { value = BigInt(input.value); } catch (e) { value = 0n; }
      enabled.checked = value > 0n;
      amount.disabled = unit.disabled = !enabled.checked;
      picker.querySelector('[data-size-inputs]').classList.toggle('d-none', !enabled.checked);
      if (enabled.checked) {
        const factors = [1073741824n, 1048576n, 1024n, 1n];
        const factor = factors.find(item => value % item === 0n);
        unit.value = String(factor);
        amount.value = String(value / factor);
      }
    };
    const updateInput = () => {
      amount.disabled = unit.disabled = !enabled.checked;
      picker.querySelector('[data-size-inputs]').classList.toggle('d-none', !enabled.checked);
      if (!enabled.checked) input.value = '-1';
      else {
        if (!amount.value || !amount.checkValidity()) return;
        try { input.value = String(BigInt(amount.value) * BigInt(unit.value)); } catch (e) { return; }
      }
      changingPicker = true;
      input.dispatchEvent(new Event('input', {bubbles: true}));
      changingPicker = false;
    };
    enabled.addEventListener('change', () => {
      if (enabled.checked && !amount.value) { amount.value = '1'; unit.value = '1048576'; }
      updateInput();
    });
    amount.addEventListener('input', updateInput);
    unit.addEventListener('change', updateInput);
    input.addEventListener('input', () => { if (!changingPicker) updatePicker(); });
    updatePicker();
    picker.hidden = false;
    picker.classList.add('d-flex');
  });
  document.querySelectorAll('[data-filter-select]').forEach(filter => {
    const select = document.getElementById(filter.dataset.filterSelect);
    filter.addEventListener('input', () => {
      const query = filter.value.trim().toLocaleLowerCase();
      Array.from(select.options).forEach(option => {
        option.hidden = !!option.value && !option.text.toLocaleLowerCase().includes(query);
        if (option.hidden && option.selected) option.selected = false;
      });
    });
  });
  document.querySelectorAll('[data-filter-associations]').forEach(filter => {
    const list = document.getElementById(filter.dataset.filterAssociations);
    filter.addEventListener('input', () => {
      const query = filter.value.trim().toLocaleLowerCase();
      list.querySelectorAll('.assoc-chooser-item').forEach(item => {
        if (item.textContent.toLocaleLowerCase().includes(query)) item.style.removeProperty('display');
        else item.style.setProperty('display', 'none', 'important');
      });
    });
  });
  if (nameInput && nameStatus) {
    let timer, sequence = 0;
    nameInput.addEventListener('input', () => {
      const current = ++sequence;
      clearTimeout(timer);
      nameInput.setCustomValidity('');
      validatePatternInput(nameInput, 'dest-name-feedback');
      nameStatus.textContent = '';
      if (!nameInput.value || !nameInput.checkValidity()) return;
      const name = nameInput.value;
      timer = setTimeout(() => {
        fetch(nameInput.dataset.checkBase + '/' + encodeURIComponent(name) + '?json=checkId', {credentials: 'same-origin'})
          .then(response => {
            if (!response.ok || !(response.headers.get('content-type') || '').includes('application/json'))
              throw new Error('Name check unavailable');
            return response.json();
          }).then(result => {
            if (current !== sequence) return;
            if (!result || typeof result.exists !== 'boolean') throw new Error('Invalid name check');
            const exists = result.exists;
            nameInput.setCustomValidity(exists ? 'Destination name is already taken.' : '');
            const icon = document.createElement('i');
            icon.className = exists ? 'bi bi-x-circle-fill text-danger me-1' : 'bi bi-check-circle-fill text-success me-1';
            const text = document.createElement('span');
            text.className = exists ? 'text-danger' : 'text-success';
            if (exists) {
              const strong = document.createElement('strong');
              strong.textContent = name;
              text.append('Destination ', strong, ' already exists.');
            } else text.textContent = 'Available.';
            nameStatus.replaceChildren(icon, text);
          }).catch(() => {
            if (current === sequence) nameStatus.textContent = 'Name availability could not be checked.';
          });
      }, 400);
    });
  }
  const helpContent = document.getElementById('destHelpContent');
  if (typeof getHelpHtmlContent === 'function') {
    helpContent.innerHTML = getHelpHtmlContent(completions, 'Available Options for this Destination');
    const nav = helpContent.querySelector('.help-nav');
    if (nav) document.getElementById('destHelpNav').appendChild(nav);
  }
  function showDestinationScriptTestResult(message) {
    const modal = document.getElementById('testResultModal');
    const content = document.getElementById('testResultContent');
    if (modal && content && window.bootstrap) {
      content.textContent = message;
      content.style.color = '';
      bootstrap.Modal.getOrCreateInstance(modal).show();
    }
  }
  document.getElementById('dest-test-script').addEventListener('click', () => {
    const source = document.getElementById('dest-javascript').value;
    showDestinationScriptTestResult('Testing...');
    const escaped = source.replace(/<\/script/gi, '<\\/script');
    ecpdsReplaceFrameDocument(testFrame, '<script>window.addEventListener("error",e=>parent.postMessage({destinationScriptTest:String(e.message)},"*"));<\/script>'
      + '<script>(async()=>{try{const result=await (async function(){\n' + escaped
      + '\n})();parent.postMessage({destinationScriptTest:String(result??"No return from script")},"*")}catch(err){parent.postMessage({destinationScriptTest:String(err)},"*")}})();<\/script>');
  });
  window.addEventListener('message', event => {
    if (event.source === testFrame.contentWindow && event.data && typeof event.data.destinationScriptTest === 'string') {
      showDestinationScriptTestResult(event.data.destinationScriptTest.slice(0, 10000));
    }
  });
  let dirty = editor.dataset && editor.dataset.dirty === 'true';
  editor.addEventListener('input', () => { dirty = true; });
  editor.addEventListener('change', () => { dirty = true; });
  editor.addEventListener('submit', () => { dirty = false; });
  document.getElementById('destination-identity-fields').addEventListener('input', () => { dirty = true; });
  document.getElementById('destination-identity-fields').addEventListener('change', () => { dirty = true; });
  for (const name of ['properties', 'javascript']) {
    const input = document.getElementById('dest-' + name);
    input.addEventListener('input', () => { dirty = true; });
    input.addEventListener('change', () => { dirty = true; });
  }
  const codeEditors = {};
  if (window.ace && typeof getEditorProperties === 'function') {
    for (const name of ['properties', 'javascript']) {
      const input = document.getElementById('dest-' + name);
      const pane = document.getElementById('dest-ace-' + name);
      try {
        pane.style.display = '';
        const code = getEditorProperties(false, name === 'properties', pane.id, name === 'properties' ? 'crystal' : 'javascript');
        code.setOptions({minLines: 10, maxLines: 20});
        code.setValue(input.value, -1);
        if (name === 'properties') {
          code.completers = [{ getCompletions(editor, session, position, prefix, callback) {
            const line = session.getLine(position.row);
            callback(null, completions.filter(item => !checkIfExist(editor, item.caption + ' = ""'))
              .filter(item => !line || item.caption.startsWith(line))
              .map(item => ({ ...item, value: prefix + (item.caption + ' = ""').substring(line.length) })));
          } }];
        }
        code.session.on('change', () => {
          input.value = code.getValue();
          dirty = true;
          if (name === 'properties') checkEachLine(code, 'destAccPropertiesBtn');
        });
        input.style.display = 'none';
        const tools = document.getElementById('dest-tools-' + name);
        tools.hidden = false;
        tools.classList.add('d-flex');
        tools.querySelectorAll('[data-code-action]').forEach(button => { button.hidden = false; });
        codeEditors[name] = code;
        if (name === 'properties') checkEachLine(code, 'destAccPropertiesBtn');
        else code.session.on('changeAnnotation', () => {
          const errors = code.session.getAnnotations().some(annotation => annotation.type === 'error');
          document.getElementById('dest-test-script').disabled = errors;
          applyAnnotationMarkers(code, 'destAccJavascriptBtn');
        });
      } catch (e) {
        pane.style.display = 'none';
        input.style.display = '';
        const tools = document.getElementById('dest-tools-' + name);
        if (name === 'properties') {
          tools.hidden = true;
          tools.classList.remove('d-flex');
        } else tools.querySelectorAll('[data-code-action]').forEach(button => { button.hidden = true; });
        delete codeEditors[name];
      }
    }
  }
  for (const name of ['properties', 'javascript']) {
    document.getElementById('acc-' + name).addEventListener('shown.bs.collapse', () => {
      if (codeEditors[name]) codeEditors[name].resize(true);
    });
  }
  const help = document.getElementById('destHelpOffcanvas');
  help.addEventListener('show.bs.offcanvas', () => document.getElementById('destPropsHelpBtn').classList.add('acc-help-active'));
  help.addEventListener('hide.bs.offcanvas', () => document.getElementById('destPropsHelpBtn').classList.remove('acc-help-active'));
  document.addEventListener('click', async event => {
    const anchor = event.target.closest('a[href]');
    if (!dirty || !anchor || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey
      || anchor.target || anchor.hasAttribute('download') || anchor.hasAttribute('data-bs-toggle')) return;
    const href = anchor.getAttribute('href');
    if (!href || href.startsWith('#') || !/^https?:$/.test(anchor.protocol)) return;
    event.preventDefault();
    event.stopImmediatePropagation();
    if (await ecpdsConfirm('Unsaved destination changes will be lost. Continue?', 'Unsaved Changes')) {
      dirty = false;
      window.location.href = anchor.href;
    }
  }, true);
  document.addEventListener('click', async event => {
    const codeButton = event.target.closest('[data-code-action]');
    if (codeButton && codeEditors[codeButton.dataset.editor]) {
      const code = codeEditors[codeButton.dataset.editor];
      if (codeButton.dataset.codeAction === 'format') formatSource(code);
      if (codeButton.dataset.codeAction === 'clear') clearSource(code);
      return;
    }
    const button = event.target.closest('[data-association]');
    if (!button || !form) return;
    const target = button.dataset.select ? document.getElementById(button.dataset.select).value : button.dataset.target;
    if (!target) return;
    if (dirty && !await ecpdsConfirm('Unsaved destination changes will be lost. Continue?', 'Unsaved Changes')) return;
    if (button.dataset.association.startsWith('delete') && !await ecpdsConfirm('Remove this association?')) return;
    form.action = form.dataset.base + encodeURIComponent(button.dataset.association) + '/' + encodeURIComponent(target);
    dirty = false;
    ecpdsSaveAssociationScroll();
    form.submit();
  });
})();
</script>
