<%@ page session="true"%>
<%@ taglib uri="jakarta.tags.core" prefix="c"%>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor"%>
<c:if test="${not hostInsert and not empty host}">
<jsp:include page="/WEB-INF/jsp/transfer/host/header.jsp"/>
<c:if test="${not empty moduleGuide}"><jsp:include page="${moduleGuide}"><jsp:param name="guideId" value="moduleGuideOffcanvas"/></jsp:include></c:if>
</c:if>
<c:if test="${not empty hostError}"><div class="alert alert-danger"><c:out value="${hostError}"/></div></c:if>
<div id="hostEditConfig" data-id="<c:out value="${host.id}"/>" data-type="<c:out value="${fields.type}"/>" data-modules="<c:out value="${moduleNamesJson}"/>" data-guides="<c:out value="${guideMapJson}"/>" data-base="<c:out value="${pageContext.request.contextPath}"/>" data-csrf="<c:out value="${hostCsrf}"/>" data-max-connections="<c:out value="${fields.maxConnections}"/>" data-retry-count="<c:out value="${fields.retryCount}"/>"></div>
<form id="hostEditForm" method="post" action="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/host/edit/<c:choose><c:when test="${hostInsert}">insert</c:when><c:otherwise>update/<monitor:pathSegment value="${host.id}"/></c:otherwise></c:choose>">
<input type="hidden" name="csrf" value="<c:out value="${hostCsrf}"/>">
<%@ page session="true"%>


<style>
table.fields {
	width: 100%;
	min-width: 600px;
}

table.fields > tbody > tr > th {
	width: 1%;
	white-space: nowrap;
}

#dir {
	width: 100%;
	min-width: 300px;
	height: 375px;
	resize: vertical;
	overflow: hidden;
}

#maxConnectionsHandle {
	width: 3em;
	height: 1.6em;
	top: 50%;
	margin-top: -.8em;
	text-align: center;
	line-height: 1.6em;
}

#retryCountHandle {
	width: 3em;
	height: 1.6em;
	top: 50%;
	margin-top: -.8em;
	text-align: center;
	line-height: 1.6em;
}


.scrollable-tab {
	height: 300px;
	overflow-y: auto;
	border: solid 1px lightgray;
	border-radius: 4px;
	padding: 8px;
	position: relative;
}
/* OL zoom buttons: flex centering for +/−/fit icons */
.ol-zoom button {
    display: flex !important; align-items: center !important;
    justify-content: center !important; line-height: 1 !important;
}
</style>



<c:if test="${not hostInsert}">
<c:if test="${fields.type == 'Proxy'}">
<div class="alert">
<b>THIS CONFIGURATION CONTROLS THE BEHAVIOR OF THE PROXY HOST.<br>
DO NOT MODIFY IT UNLESS YOU FULLY UNDERSTAND THE CONSEQUENCES.<br>
ANY CHANGES MAY DIRECTLY AFFECT REPLICATION TO THIS PROXY AND<br>
COULD IMPACT ALL ALLOCATED DESTINATIONS.
<p>
PROCEED ONLY IF YOU ARE CERTAIN OF THE IMPACT!!!!</b>
</div>
</c:if>
</c:if>

<div class="card border-0 shadow-sm mb-3">
<div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
<i class="bi bi-tag text-primary"></i>
<span class="fw-semibold">Identity</span>
<span id="hostTypeIconBadge" class="ms-1"></span>
<button type="button" class="btn btn-link btn-sm text-muted p-0 flex-shrink-0"
  data-bs-toggle="collapse" data-bs-target="#hostTypeInfoPanel"
  aria-expanded="false" title="About Host Types">
  <i class="bi bi-info-circle"></i>
</button>
</div>
<div class="collapse" id="hostTypeInfoPanel">
<div class="ecpds-help-panel">
  <strong><i class="bi bi-info-circle-fill me-1"></i>Host Types &amp; Destination Relationships</strong>
  <dl class="mt-2 mb-0 row g-0" style="row-gap:0.5rem">
    <dt class="col-sm-3"><span class="badge bg-primary"><i class="bi bi-send-fill me-1"></i>Dissemination</span></dt>
    <dd class="col-sm-9 mb-0 ps-sm-2">Pushes data files to external recipients. A single host can serve multiple Destinations with configurable priorities.</dd>
    <dt class="col-sm-3"><span class="badge bg-success"><i class="bi bi-cloud-download-fill me-1"></i>Acquisition</span></dt>
    <dd class="col-sm-9 mb-0 ps-sm-2">Retrieves data from remote sources on behalf of a Destination. The Directory field holds the listing specification (paths, wildcards, or scripts) used to discover files.</dd>
    <dt class="col-sm-3"><span class="badge bg-secondary"><i class="bi bi-database-fill me-1"></i>Source</span></dt>
    <dd class="col-sm-9 mb-0 ps-sm-2">Provides a fallback retrieval path — if a file needs to be resent but is no longer in local storage, this host is contacted to re-fetch it. Can be associated with one or more Destinations.</dd>
    <dt class="col-sm-3"><span class="badge bg-secondary"><i class="bi bi-copy me-1"></i>Replication</span></dt>
    <dd class="col-sm-9 mb-0 ps-sm-2">Used internally to replicate data between Data Movers within the platform. <strong>Not associated with any Destination</strong> — managed at the infrastructure level.</dd>
    <dt class="col-sm-3"><span class="badge bg-secondary"><i class="bi bi-archive-fill me-1"></i>Backup</span></dt>
    <dd class="col-sm-9 mb-0 ps-sm-2">Secondary storage target within a Transfer Group, used when primary Data Movers are unavailable. Not directly linked to a Destination.</dd>
    <dt class="col-sm-3"><span class="badge bg-secondary"><i class="bi bi-arrow-left-right me-1"></i>Proxy</span></dt>
    <dd class="col-sm-9 mb-0 ps-sm-2">Associates a <strong>Continental Data Mover</strong> with a Destination for pre-replication — data is pushed to the Continental Data Mover ahead of scheduled dissemination to reduce latency for geographically distributed users.</dd>
  </dl>
</div>
</div>
<div class="card-body">
<div class="row g-3">
<c:if test="${not hostInsert}">
<div class="col-sm-6">
<label class="form-label mb-1">ID</label>
<div class="form-control form-control-sm bg-body-secondary"><c:out value="${host.name}"/></div>

</div>
</c:if>
<div class="col-sm-6">
<label for="comment" class="form-label mb-1">Comment</label>
<input type="text" name="comment" id="comment" class="form-control form-control-sm" value="<c:out value="${fields.comment}"/>"/>
</div>
<c:if test="${hostInsert}">
<div class="col-sm-6">
<label for="type" class="form-label mb-1">Type <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="Select the Host Type" tabindex="0"></i></label>
<select id="type" name="type" class="form-select form-select-sm" onchange="updateProxyLocationLock()">
<c:forEach var="hostType"
items="${hostTypes}">
<c:choose>
<c:when
test="${hostType == fields.type}">
<option value="<c:out value="${hostType}"/>" selected="selected"><c:out value="${hostType}"/></option>
</c:when>
<c:otherwise>
<option value="<c:out value="${hostType}"/>"><c:out value="${hostType}"/></option>
</c:otherwise>
</c:choose>
</c:forEach>
</select>
</div>
</c:if>
<c:if test="${not hostInsert}">
<div class="col-sm-6">
<label class="form-label mb-1">Type</label>
<div class="form-control form-control-sm bg-body-secondary"><c:out value="${fields.type}"/></div>
<input type="hidden" name="type" value="<c:out value="${fields.type}"/>"/>
</div>
</c:if>
<div class="col-sm-6">
<label for="networkCode" class="form-label mb-1">Label/Network <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="This is only used for the monitoring display (shown in the Host column)" tabindex="0"></i></label>
<select name="networkCode" id="networkCode" class="form-select form-select-sm"><c:set var="_found_networkCode" value="false"/><c:forEach var="item" items="${networks}"><option value="<c:out value="${item.name}"/>" <c:if test="${item.name == fields.networkCode}">selected<c:set var="_found_networkCode" value="true"/></c:if>><c:out value="${item.value}"/></option></c:forEach><c:if test="${not _found_networkCode and not empty fields.networkCode}"><option selected value="<c:out value="${fields.networkCode}"/>"><c:out value="${fields.networkCode}"/></option></c:if></select>
</div>
<div class="col-sm-6">
<label for="transferGroup" class="form-label mb-1">Transfer Group <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="From which Data Movers this host can be accessed?" tabindex="0"></i></label>
<select name="transferGroup" id="transferGroup" class="form-select form-select-sm"><c:set var="_found_transferGroup" value="false"/><c:forEach var="item" items="${groups}"><option value="<c:out value="${item.name}"/>" <c:if test="${item.name == fields.transferGroup}">selected<c:set var="_found_transferGroup" value="true"/></c:if>><c:out value="${item.name}"/></option></c:forEach><c:if test="${not _found_transferGroup and not empty fields.transferGroup}"><option selected value="<c:out value="${fields.transferGroup}"/>"><c:out value="${fields.transferGroup}"/></option></c:if></select>
</div>
</div>
</div>
</div>

<div class="card border-0 shadow-sm mb-3">
<div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
<i class="bi bi-ethernet text-primary"></i>
<span class="fw-semibold">Connection</span>
<button type="button" class="btn btn-link btn-sm text-muted p-0 flex-shrink-0"
  data-bs-toggle="collapse" data-bs-target="#connectionInfoPanel"
  aria-expanded="false" title="About Connection settings">
  <i class="bi bi-info-circle"></i>
</button>
</div>
<div class="collapse" id="connectionInfoPanel">
  <div class="ecpds-help-panel">
    <i class="bi bi-info-circle-fill me-1"></i>
    The <strong>Connection</strong> settings define how OpenECPDS connects to the remote server for
    both data transfers and directory operations. The <strong>Transfer Protocol</strong> selects the
    ECtrans module (e.g. FTP, SFTP, S3) &mdash; use the <em>Module Guide</em> button for
    module-specific options. The <strong>Hostname/IP</strong>, <strong>Login</strong>, and
    <strong>Password</strong> are passed directly to the transfer module when opening a connection.
    The <strong>Nickname</strong> is the human-readable label shown in the monitoring UI.
    These same credentials and protocol are also used when running <strong>Test on Server</strong>
    in the Directory panel, so the test executes in the exact same environment as a real transfer.
  </div>
</div>
<div class="card-body">
<div class="row g-3">
<div class="col-sm-6">
<label for="transferMethod" class="form-label mb-1 d-flex align-items-center gap-1">
  Transfer Protocol
  <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="Select the Transfer Protocol to connect to the remote site" tabindex="0"></i>
</label>
<select id="transferMethod" name="transferMethod" class="form-select form-select-sm">
<c:set var="_found_method" value="false"/>
<c:forEach var="method"
items="${methods}">
<c:choose>
<c:when
test="${method.name == fields.transferMethod}">
<c:set var="_found_method" value="true"/>
<option value="<c:out value="${method.name}"/>" selected="selected"><c:out value="${method.name}"/>
(<c:out value="${method.ecTransModuleName}"/>.*)</option>
</c:when>
<c:otherwise>
<option value="<c:out value="${method.name}"/>"><c:out value="${method.name}"/>
(<c:out value="${method.ecTransModuleName}"/>.*)</option>
</c:otherwise>
</c:choose>
</c:forEach>
<c:if test="${not _found_method and not empty fields.transferMethod}">
<option selected value="<c:out value="${fields.transferMethod}"/>"><c:out value="${fields.transferMethod}"/></option>
</c:if>
</select>
</div>
<div class="col-sm-6">
<label for="host" class="form-label mb-1">Hostname/IP <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="DNS hostname or IPv4/IPv6 address" tabindex="0"></i></label>
<div class="d-flex align-items-center gap-2">
<input id="host" name="host" type="text" maxlength="255"
class="form-control form-control-sm"
value="<c:out value="${fields.host}"/>"
oninput="validateHostInput(this)" />
<span id="hostFeedback"></span>
</div>
</div>
<div class="col-sm-6">
<label for="nickName" class="form-label mb-1">Nickname <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="As it will appear on the Destination page. Alphanumeric only; '-', '_' and '.' may be used as separators (e.g. 'test_file', 'host.name'), not at the start, end, or consecutively." tabindex="0"></i></label>
<div class="d-flex align-items-center gap-2">
<input id="nickName" name="nickName" type="text" maxlength="128"
class="form-control form-control-sm"
value="<c:out value="${fields.nickName}"/>"
pattern="[A-Za-z0-9]+([_\-\.][A-Za-z0-9]+)*"
title="Use alphanumeric characters, with '-', '_' or '.' as separators only (e.g. 'test_file', 'host.name', not '.test' or 'test.'). Maximum 128 characters."
maxlength="128"
required
oninput="validatePatternInput(this,'nickNameFeedback')" />
<span id="nickNameFeedback"></span>
</div>
</div>
<div class="col-sm-6">
<label for="login" class="form-label mb-1">Login</label>
<input type="text" name="login" id="login" maxlength="64" class="form-control form-control-sm" value="<c:out value="${fields.login}"/>"/>
</div>
<div class="col-sm-6">
<label for="passwd" class="form-label mb-1">Password</label>
<input type="text" name="passwd" id="passwd" maxlength="64" class="form-control form-control-sm" value="<c:out value="${fields.passwd}"/>"/>
</div>
</div>
</div>
</div>

<div class="card border-0 shadow-sm mb-3">
<div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
<i class="bi bi-speedometer2 text-primary"></i>
<span class="fw-semibold">Throughput</span>
<button type="button" class="btn btn-link btn-sm text-muted p-0 flex-shrink-0"
  data-bs-toggle="collapse" data-bs-target="#throughputInfoPanel"
  aria-expanded="false" aria-controls="throughputInfoPanel" title="About Throughput settings">
  <i class="bi bi-info-circle"></i>
</button>
</div>
<div class="collapse" id="throughputInfoPanel">
  <div class="ecpds-help-panel">
    <i class="bi bi-info-circle-fill me-1"></i>
    <strong>Max Connections</strong> applies separately per Destination for acquisition and
    dissemination Hosts by default. To share this Host's limit across all Destinations on the
    same Master, set <code>ectrans.sharedConnectionLimit="true"</code> in
    <strong>Options &rarr; Properties</strong>. The Destination's own Max Connections limit
    still applies. The shared limit counts active file transfers, not directory listings or
    idle connections.
  </div>
</div>
<div class="card-body">
<div class="row g-3">
<div class="col-sm-6">
<label class="form-label mb-1">Max Connections</label>
<div id="maxConnectionsSlider" style="width: 210px; margin: 6px;">
<input type="hidden" name="maxConnections" id="maxConnections">
<div
title="Maximum number of parallel connections authorized at a time on this specific host"
id="maxConnectionsHandle" class="ui-slider-handle"></div>
</div>
</div>
<div class="col-sm-6">
<label class="form-label mb-1">Retry Count</label>
<div id="retryCountSlider" style="width: 210px; margin: 6px;">
<input type="hidden" name="retryCount" id="retryCount">
<div
title="Maximum number of consecutive unsuccessful transfers before to move to the next host and declare this host not valid"
id="retryCountHandle" class="ui-slider-handle"></div>
</div>
</div>
<div class="col-sm-6">
<label for="retryFrequency" class="form-label mb-1">Retry Frequency <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="Time to wait before to retry a failed transfer on this host" tabindex="0"></i></label>
<input type="hidden" name="retryFrequency" id="retryFrequency"
value='<c:out value="${fields.retryFrequency}"/>'>
<div class="dur-picker d-flex align-items-center gap-1 flex-wrap" data-target="retryFrequency">
<input type="number" class="form-control form-control-sm dur-h" min="0" style="width:65px" placeholder="0">
<span class="text-muted small">h</span>
<input type="number" class="form-control form-control-sm dur-m" min="0" max="59" style="width:60px" placeholder="0">
<span class="text-muted small">m</span>
<span class="text-muted small ms-1 dur-display"></span>
</div>
</div>
<div class="col-sm-6">
<label for="filterName" class="form-label mb-1">Data Compression</label>
<div class="d-flex align-items-center gap-2">
<select name="filterName" id="filterName" class="form-select form-select-sm w-auto"><c:set var="_found_filterName" value="false"/><c:forEach var="item" items="${filters}"><option value="<c:out value="${item}"/>" <c:if test="${item == fields.filterName}">selected<c:set var="_found_filterName" value="true"/></c:if>><c:out value="${item}"/></option></c:forEach><c:if test="${not _found_filterName and not empty fields.filterName}"><option selected value="<c:out value="${fields.filterName}"/>"><c:out value="${fields.filterName}"/></option></c:if></select>
</div>
</div>
</div>
</div>
</div>

<jsp:include page="/WEB-INF/jsp/transfer/host/directory-guide.jsp">
  <jsp:param name="actionFormName" value="fields" />
</jsp:include>

<div class="card border-0 shadow-sm mb-3">
<div class="card-header d-flex align-items-center gap-2" id="hostDirCardHeader" style="background:var(--bs-secondary-bg)">
<i class="bi bi-folder2-open text-primary"></i>
<span class="fw-semibold">Directory</span>
<button type="button" class="btn btn-link btn-sm text-muted p-0 flex-shrink-0"
  data-bs-toggle="collapse" data-bs-target="#testDirInfoPanel"
  aria-expanded="false" title="About Test on Server">
  <i class="bi bi-info-circle"></i>
</button>
<button class="btn btn-sm btn-outline-info ms-1 flex-shrink-0"
  data-bs-toggle="offcanvas" data-bs-target="#directoryGuideOffcanvas"
  title="Open Directory Guide" aria-label="Open Directory Guide" type="button">
  <i class="bi bi-book"></i><span class="d-none d-sm-inline ms-1">Directory Guide</span>
</button>
<span class="ms-auto d-flex align-items-center gap-1">
<span style="position:relative;display:inline-block">
<button type="button" id="testDir" name="testDir" data-host-type="<c:out value="${fields.type}"/>" class="btn btn-sm btn-outline-secondary">Test on Server</button>
<span id="testDirOverlay" style="display:none;position:absolute;inset:0;cursor:not-allowed"
  data-bs-toggle="tooltip" data-bs-title="Fix the errors in the editor before testing"></span>
</span>
</span>
</div>
<div class="collapse" id="testDirInfoPanel">
  <div class="ecpds-help-panel" id="testDirInfoScriptable">
    <i class="bi bi-info-circle-fill me-1"></i>
    <strong>Test on Server</strong> sends the current Directory script to the host server and runs it
    in the same environment used during real transfers. The result &mdash; the resolved directory path &mdash;
    is displayed in a panel below the editor. Use this to verify that your Plain Text, JavaScript,
    or Python expression returns the expected path before saving. The button is disabled while the
    editor contains errors.
  </div>
  <div class="alert alert-warning border-0 rounded-0 mb-0 py-2 px-3" style="font-size:0.85rem;display:none" id="testDirInfoNotScriptable">
    <i class="bi bi-exclamation-triangle-fill me-1"></i>
    <strong>Test on Server</strong> is <strong>deactivated</strong> for this host type: the Directory field
    here is a plain, static base path &mdash; there is no scripting and no variable substitution to test
    (see the <em>Directory Guide</em> button above for details). It is only available for
    <strong>Acquisition</strong> and <strong>Dissemination</strong> hosts.
  </div>
</div>
<div class="card-body">
<div class="row g-3">
<div class="col-12">
<div id='dirType'>
<span class="dirTypeOpt" style="margin-right:0.75em"><input type='radio' id='istext' name='dirType' />Plain Text</span>
<span class="dirTypeOpt dirTypeScriptOpt" style="margin-right:0.75em"><input type='radio' id='isjs' name='dirType' />JavaScript</span>
<span class="dirTypeOpt dirTypeScriptOpt"><input type='radio' id='ispython' name='dirType' />Python</span>
</div>
<small id="dirTypeMismatchWarning" style="display:none;color:var(--bs-warning-text-emphasis)">
  <i class="bi bi-exclamation-triangle-fill"></i> <span id="dirTypeMismatchText"></span>
</small>
<div class="ace-panel">
<pre id="dir">
<c:out value="${fields.dir}" />
</pre> <textarea id="dir" name="dir" style="display: none;"></textarea>
</div>
<div class="d-flex align-items-center gap-2 mt-2 flex-wrap justify-content-between">
<div class="d-flex align-items-center gap-2 flex-wrap">
<button type="button" class="btn btn-sm btn-outline-secondary" onclick="clearSource(editorDir); return false">Clear</button>

<select name="dirParametersAcq" id="dirParametersAcq" class="form-select form-select-sm" style="width:auto">
<option disabled selected>Insert parameter at cursor</option>
<optgroup label="Host">
<option>$host[name]</option>
<option>$host[comment]</option>
<option>$host[host]</option>
<option>$host[login]</option>
<option>$host[passwd]</option>
<option>$host[userMail]</option>
<option>$host[networkCode]</option>
<option>$host[networkName]</option>
<option>$host[nickname]</option>
</optgroup>
<optgroup label="Transfer Method">
<option>$transferMethod[name]</option>
<option>$transferMethod[comment]</option>
</optgroup>
</select>
<select name="dirParametersDiss" id="dirParametersDiss" class="form-select form-select-sm" style="width:auto">
<option disabled selected>Insert parameter at cursor</option>
<optgroup label="Country">
<option>$country[name]</option>
<option>$country[iso]</option>
</optgroup>
<optgroup label="Data File">
<option>$dataFile[timeStep]</option>
<option>$dataFile[arrivedTime]</option>
<option>$dataFile[id]</option>
<option>$dataFile[original]</option>
<option>$dataFile[source]</option>
<option>$dataFile[formatSize]</option>
<option>$dataFile[size]</option>
<option>$dataFile[timeBase]</option>
<option>$dataFile[timeFile]</option>
<option>$dataFile[metaTime]</option>
<option>$dataFile[metaStream]</option>
<option>$dataFile[checksum]</option>
</optgroup>
<optgroup label="Data Transfer">
<option>$dataTransfer[target]</option>
<option>$dataTransfer[id]</option>
<option>$dataTransfer[comment]</option>
<option>$dataTransfer[identity]</option>
<option>$dataTransfer[priority]</option>
<option>$dataTransfer[scheduled]</option>
<option>$dataTransfer[statusCode]</option>
<option>$dataTransfer[name]</option>
<option>$dataTransfer[path]</option>
<option>$dataTransfer[parent]</option>
<option>$dataTransfer[asap]</option>
</optgroup>
<optgroup label="Destination">
<option>$destination[name]</option>
<option>$destination[comment]</option>
<option>$destination[userMail]</option>
</optgroup>
<optgroup label="ECtrans Module">
<option>$ectransModule[name]</option>
</optgroup>
<optgroup label="Host">
<option>$host[name]</option>
<option>$host[comment]</option>
<option>$host[host]</option>
<option>$host[login]</option>
<option>$host[passwd]</option>
<option>$host[userMail]</option>
<option>$host[networkCode]</option>
<option>$host[networkName]</option>
<option>$host[nickname]</option>
</optgroup>
<optgroup label="Transfer Group">
<option>$transferGroup[name]</option>
<option>$transferGroup[comment]</option>
</optgroup>
<optgroup label="Transfer Method">
<option>$transferMethod[name]</option>
<option>$transferMethod[comment]</option>
</optgroup>
<optgroup label="Data Mover">
<option>$transferServer[name]</option>
<option>$transferServer[host]</option>
<option>$transferServer[port]</option>
<option>$moverName</option>
</optgroup>
</select>
</div>
<div class="d-flex align-items-center gap-2 flex-wrap">
<button type="button" id="formatDir" name="formatDir" class="btn btn-sm btn-outline-secondary"
onclick="formatSource(editorDir); return false">Format</button>
</div>
</div>
</div>
</div>
</div>
</div>

<div class="card border-0 shadow-sm mb-3">
<div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
<i class="bi bi-sliders text-primary"></i>
<span class="fw-semibold">Options</span>
<button id="formGuideBtn" type="button"
        class="btn btn-sm btn-outline-info ms-1 flex-shrink-0"
        title="Open Module Guide" aria-label="Open Module Guide">
  <i class="bi bi-book"></i><span class="d-none d-sm-inline ms-1">Module Guide</span>
</button>
<button id="formMemEstimateBtn" type="button"
        class="btn btn-sm btn-outline-warning ms-1 flex-shrink-0 d-none"
        onclick="openMemoryEstimatorForm(); return false;"
        title="Estimate memory usage for the current options">
  <i class="bi bi-cpu me-1"></i><span class="d-none d-sm-inline">Memory </span>Estimator
</button>
</div>
<div class="card-body">
<div class="row g-3">
<div class="col-12">
<div class="accordion" id="hostOptionsAccordion">
<div class="accordion-item">
<h2 class="accordion-header" id="hostAccHeadProperties" style="position:relative;">
<button class="accordion-button collapsed" id="hostAccPropertiesBtn" type="button" data-bs-toggle="collapse" data-bs-target="#hostAccProperties" aria-expanded="false" aria-controls="hostAccProperties">
Properties
</button>
<span role="button" tabindex="0" class="acc-help-btn" id="hostEditPropsHelpBtn"
onclick="openHostEditHelp();" onkeydown="if(event.key==='Enter'||event.key===' ')openHostEditHelp();" title="Open properties reference">
<i class="bi bi-question-circle"></i>
</span>
</h2>
<div id="hostAccProperties" class="accordion-collapse collapse" aria-labelledby="hostAccHeadProperties" data-bs-parent="#hostOptionsAccordion">
<div class="accordion-body p-2">
<div class="ace-panel">
<pre id="properties"><c:out value="${fields.properties}" /></pre>
<textarea id="properties" name="properties" style="display: none;"></textarea>
</div>
<div class="d-flex align-items-center gap-2 mt-2">
<button type="button" class="btn btn-sm btn-outline-secondary" onclick="formatSource(editorProperties); return false">Format</button>
<button type="button" class="btn btn-sm btn-outline-secondary" onclick="clearSource(editorProperties); return false">Clear</button>
<small class="text-muted ms-auto"><i class="bi bi-keyboard"></i> Ctrl+Space for completions</small>
</div>
</div>
</div>
</div>
<div class="accordion-item">
<h2 class="accordion-header" id="hostAccHeadJavascript">
<button class="accordion-button collapsed" id="hostAccJavascriptBtn" type="button" data-bs-toggle="collapse" data-bs-target="#hostAccJavascript" aria-expanded="false" aria-controls="hostAccJavascript">
JavaScript
</button>
</h2>
<div id="hostAccJavascript" class="accordion-collapse collapse" aria-labelledby="hostAccHeadJavascript" data-bs-parent="#hostOptionsAccordion">
<div class="accordion-body p-2">
<div class="ace-panel">
<pre id="javascript"><c:out value="${fields.javascript}" /></pre>
<textarea id="javascript" name="javascript" style="display: none;"></textarea>
</div>
<div class="d-flex align-items-center gap-2 mt-2">
<button type="button" class="btn btn-sm btn-outline-secondary" onclick="formatSource(editorJavascript); return false">Format</button>
<span style="position:relative;display:inline-block">
<button type="button" id="testJs" class="btn btn-sm btn-outline-secondary" onclick="testSource(editorJavascript); return false">Test</button>
<span id="testJsOverlay" style="display:none;position:absolute;inset:0;cursor:not-allowed"
  data-bs-toggle="tooltip" data-bs-title="Fix the errors in the editor before testing"></span>
</span>
<button type="button" class="btn btn-sm btn-outline-secondary" onclick="clearSource(editorJavascript); return false">Clear</button>
</div>
</div>
</div>
</div>
</div>
</div>
</div>
</div>
</div>

<div class="card border-0 shadow-sm mb-3">
<div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
<i class="bi bi-geo-alt text-primary"></i>
<span class="fw-semibold">Location</span>
<button type="button" class="btn btn-link btn-sm text-muted p-0 flex-shrink-0"
  data-bs-toggle="collapse" data-bs-target="#editLocationInfoPanel"
  aria-expanded="false" title="About the Location">
  <i class="bi bi-info-circle"></i>
</button>
</div>
<div class="collapse" id="editLocationInfoPanel">
<div class="ecpds-help-panel">
  <strong><i class="bi bi-geo-alt me-1"></i>Host Location</strong><br>
  The location (latitude &amp; longitude) is used to render this host as a pin on the world map, giving a quick visual overview of where your remote servers are geographically situated.<br><br>
  <strong>Automatic mode</strong> &mdash; when enabled, OpenECPDS attempts to resolve the host&rsquo;s coordinates automatically by performing a GeoIP lookup against the host&rsquo;s hostname or IP address. The result is shown as the <em>Estimated Location</em> in the host view. This lookup is best-effort and may not be available for private/internal IP ranges.<br><br>
  <strong>Manual mode</strong> &mdash; uncheck <em>Automatic Location</em> to supply exact coordinates. You can type the latitude and longitude directly, or click <em>Pick on map</em> to select a point interactively on the world map.<br><br>
  <strong>Network Info page</strong> &mdash; the location is also used in the <em>Network Info</em> page when displaying MTR (My Traceroute) results on the map, allowing you to visualise the network path from the ECPDS server to this host and identify where latency or packet loss occurs along the route.
</div>
</div>
<div class="card-body" data-host-type="<c:out value="${fields.type}"/>">
<div class="row g-3 align-items-end">
<div class="col-sm-4">
<div class="d-flex align-items-center gap-2 flex-wrap">
<div class="form-check form-switch mb-0">
<input type="checkbox" name="automaticLocation" id="automaticLocation" class="form-check-input" <c:if test="${fields.automaticLocation == 'on' or fields.automaticLocation == 'true' or fields.automaticLocation == 'yes'}">checked</c:if>/>
<label class="form-check-label" for="automaticLocation">Automatic Location</label>
</div>
<i class="bi bi-question-circle text-muted" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="Try to get the latitude/longitude from the IP address" tabindex="0"></i>
</div>
<small id="proxyLocationNote" class="text-muted d-none">Not available for Proxy Hosts &mdash; a Continental Data Mover is typically reachable only by a short identifier that cannot be geo-resolved automatically, so its location is always set manually.</small>
</div>
<div class="col-sm-3">
<label for="latitudeField" class="form-label mb-1">Latitude (&deg;)</label>
<input type="text" name="latitude" id="latitudeField" class="form-control form-control-sm" value="<c:out value="${fields.latitude}"/>"/>
</div>
<div class="col-sm-3">
<label for="longitudeField" class="form-label mb-1">Longitude (&deg;)</label>
<input type="text" name="longitude" id="longitudeField" class="form-control form-control-sm" value="<c:out value="${fields.longitude}"/>"/>
</div>
<div class="col-sm-2">
<label class="form-label mb-1">&nbsp;</label>
<button type="button" id="pickOnMapBtn" class="btn btn-sm btn-outline-secondary w-100"
        onclick="openMapPicker()"
        title="Click a point on the map to set coordinates">
    <i class="bi bi-map me-1"></i>Pick on map
</button>
</div>
</div>
</div>
</div>

<%-- Map coordinate picker modal --%>
<div class="modal fade" id="mapPickerModal" tabindex="-1" aria-labelledby="mapPickerModalLabel" aria-hidden="true">
<div class="modal-dialog modal-lg modal-dialog-centered">
<div class="modal-content">
<div class="modal-header py-2">
    <h6 class="modal-title" id="mapPickerModalLabel"><i class="bi bi-geo-alt-fill me-2 text-primary"></i>Pick Location on Map</h6>
    <button type="button" class="btn-close" data-bs-dismiss="modal"></button>
</div>
<div class="modal-body p-0" style="position:relative;">
    <div id="mapPickerMap" style="height:420px; width:100%;"></div>
    <div id="mapPickerCoords" style="
        position:absolute; bottom:10px; left:50%; transform:translateX(-50%);
        background:rgba(20,20,20,0.82); color:#e8e8e8; border-radius:6px;
        padding:0.3rem 0.75rem; font-size:0.78rem; font-family:monospace;
        pointer-events:none; backdrop-filter:blur(4px);
        border:1px solid rgba(255,255,255,0.1);
        white-space:nowrap;">
        Click anywhere to set location
    </div>
</div>
<div class="modal-footer py-2">
    <span class="text-muted small me-auto"><i class="bi bi-info-circle me-1"></i>Click anywhere on the map to place the pin</span>
    <button type="button" class="btn btn-sm btn-secondary" data-bs-dismiss="modal">Cancel</button>
    <button type="button" class="btn btn-sm btn-primary" id="mapPickerConfirm" onclick="_confirmMapPicker()" disabled>
        <i class="bi bi-check-lg me-1"></i>Confirm
    </button>
</div>
</div>
</div>
</div>

<div class="card border-0 shadow-sm mb-3">
<div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
<i class="bi bi-bell text-primary"></i>
<span class="fw-semibold">Monitoring</span>
</div>
<div class="card-body">
<div class="row g-3">
<div class="col-sm-6">
<div class="form-check form-switch">
<input type="checkbox" name="check" id="checkFlag" class="form-check-input" onchange="toggleCheckRows()" <c:if test="${fields.check == 'on' or fields.check == 'true' or fields.check == 'yes'}">checked</c:if>/>
<label class="form-check-label" for="checkFlag">Check <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="Allow automatically checking the host by transferring a test file on a regular schedule." tabindex="0"></i></label>
</div>
</div>
<div class="col-sm-6" id="notifyOnceRow">
<div class="form-check form-switch">
<input type="checkbox" name="notifyOnce" id="notifyOnce" class="form-check-input" <c:if test="${fields.notifyOnce == 'on' or fields.notifyOnce == 'true' or fields.notifyOnce == 'yes'}">checked</c:if>/>
<label class="form-check-label" for="notifyOnce">Notify Once <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="Only notify once for consecutive errors." tabindex="0"></i></label>
</div>
</div>
<div class="col-sm-6" id="checkFrequencyRow">
<label for="checkFrequency" class="form-label mb-1">Check Frequency <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="Define the delay in ms between two checks." tabindex="0"></i></label>
<input type="hidden" name="checkFrequency" id="checkFrequency"
value='<c:out value="${fields.checkFrequency}"/>'>
<div class="dur-picker d-flex align-items-center gap-1 flex-wrap" data-target="checkFrequency">
<input type="number" class="form-control form-control-sm dur-h" min="0" style="width:65px" placeholder="0">
<span class="text-muted small">h</span>
<input type="number" class="form-control form-control-sm dur-m" min="0" max="59" style="width:60px" placeholder="0">
<span class="text-muted small">m</span>
<span class="text-muted small ms-1 dur-display"></span>
</div>
</div>
<div class="col-sm-6" id="checkFilenameRow">
<label for="checkFilename" class="form-label mb-1">Check Filename <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="Define the name for the temporary test file." tabindex="0"></i></label>
<input type="text" name="checkFilename" id="checkFilename" maxlength="255" class="form-control form-control-sm" value="<c:out value="${fields.checkFilename}"/>"/>
</div>
<div class="col-12" id="acquisitionFrequencySpacer"></div>
<div class="col-sm-6" id="acquisitionFrequencyRow">
<label for="acquisitionFrequency" class="form-label mb-1">Acquisition Frequency <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="If this host is for acquisition then define the delay in ms between two listings of remote files" tabindex="0"></i></label>
<input type="hidden" name="acquisitionFrequency" id="acquisitionFrequency"
value='<c:out value="${fields.acquisitionFrequency}"/>'>
<div class="dur-picker d-flex align-items-center gap-1 flex-wrap" data-target="acquisitionFrequency">
<input type="number" class="form-control form-control-sm dur-h" min="0" style="width:65px" placeholder="0">
<span class="text-muted small">h</span>
<input type="number" class="form-control form-control-sm dur-m" min="0" max="59" style="width:60px" placeholder="0">
<span class="text-muted small">m</span>
<span class="text-muted small ms-1 dur-display"></span>
</div>
</div>
</div>
</div>
</div>

<div class="card border-0 shadow-sm mb-3">
<div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
<i class="bi bi-envelope text-primary"></i>
<span class="fw-semibold">Notifications</span>
</div>
<div class="card-body">
<div class="row g-3">
<div class="col-sm-6">
<label for="owner" class="form-label mb-1">Owner <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="For the record" tabindex="0"></i></label>
<select name="owner" id="owner" class="form-select form-select-sm w-100"><c:set var="_found_owner" value="false"/><c:forEach var="item" items="${users}"><option value="<c:out value="${item.name}"/>" <c:if test="${item.name == fields.owner}">selected<c:set var="_found_owner" value="true"/></c:if>><c:out value="${item.comment}"/></option></c:forEach><c:if test="${not _found_owner and not empty fields.owner}"><option selected value="<c:out value="${fields.owner}"/>"><c:out value="${fields.owner}"/></option></c:if></select>
</div>
<div class="col-sm-6">
<label for="userMailInput" class="form-label mb-1">Mail Address <i class="bi bi-question-circle text-muted ms-1" style="cursor:pointer;font-size:0.8em" data-bs-toggle="popover" data-bs-placement="right" data-bs-content="One or more email addresses used when sending notifications. Separate multiple addresses with ';' (e.g. 'a@example.com;b@example.com')." tabindex="0"></i></label>
<div class="d-flex align-items-center gap-2">
<input type="text" name="userMail" id="userMailInput" maxlength="64"
class="form-control form-control-sm"
value='<c:out value="${fields.userMail}"/>'
title="Enter one or more email addresses separated by ';'"
oninput="validateMailInput(this); toggleMailRows()" />
<span id="userMailFeedback"></span>
</div>
</div>
<div class="col-sm-6" id="mailOnSuccessRow">
<div class="form-check form-switch">
<input type="checkbox" name="mailOnSuccess" id="mailOnSuccess" class="form-check-input" <c:if test="${fields.mailOnSuccess == 'on' or fields.mailOnSuccess == 'true' or fields.mailOnSuccess == 'yes'}">checked</c:if>/>
<label class="form-check-label" for="mailOnSuccess">Mail on Success</label>
</div>
</div>
<div class="col-sm-6" id="mailOnErrorRow">
<div class="form-check form-switch">
<input type="checkbox" name="mailOnError" id="mailOnError" class="form-check-input" <c:if test="${fields.mailOnError == 'on' or fields.mailOnError == 'true' or fields.mailOnError == 'yes'}">checked</c:if>/>
<label class="form-check-label" for="mailOnError">Mail on Error</label>
</div>
</div>
</div>
</div>
</div>

<div class="card border-0 shadow-sm mb-3">
<div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
<i class="bi bi-toggles text-primary"></i>
<span class="fw-semibold">Status</span>
</div>
<div class="card-body">
<div class="row g-3">
<div class="col-sm-4">
<div class="form-check form-switch">
<input type="checkbox" name="active" id="active" class="form-check-input" <c:if test="${fields.active == 'on' or fields.active == 'true' or fields.active == 'yes'}">checked</c:if>/>
<label class="form-check-label" for="active">Enabled</label>
</div>
</div>
</div>
</div>
</div>


<%-- Help offcanvas panel --%>
<div class="offcanvas offcanvas-end" tabindex="-1" id="hostEditHelpOffcanvas"
     aria-labelledby="hostEditHelpOffcanvasLabel" style="width:480px;max-width:95vw;">
    <div class="offcanvas-header border-bottom py-2 px-3">
        <h6 class="offcanvas-title mb-0 fw-semibold" id="hostEditHelpOffcanvasLabel">
            <i class="bi bi-book me-2 text-primary"></i>Properties Reference
        </h6>
        <button type="button" class="btn-close" data-bs-dismiss="offcanvas" aria-label="Close"></button>
    </div>
    <div class="offcanvas-body p-0" style="display:flex; flex-direction:column; overflow:hidden;">
        <div id="hostEditHelpNav" style="flex:0 0 auto; padding:0 1rem;"></div>
        <div id="hostEditHelpContent" style="padding:0.75rem 1rem; overflow-y:auto; flex:1; min-height:0;"></div>
    </div>
</div>

<link rel="stylesheet" href="<c:out value="${pageContext.request.contextPath}"/>/openlayer/ol.css"/>
<script src="<c:out value="${pageContext.request.contextPath}"/>/openlayer/ol.js"></script>
<script>
	var editorDir = getEditorProperties(false, true, "dir", "toml");
	var editConfig = document.getElementById('hostEditConfig').dataset;
	var _testDirHostId = editConfig.id;
	var editorProperties = getEditorProperties(false, true, "properties", "crystal");
	editorProperties.setOptions({minLines: 10, maxLines: 20});
	
	// Get the completions from the bean!
	var transferModuleNames = JSON.parse(editConfig.modules || '[]');
    var completions = [
    	${completions}
    ];
    
	$(document).ready(function() {
		populateHelpTab();
		toggleCheckRows();
		toggleAcquisitionRow();
		toggleMailRows();

		// Compression icon next to select
		(function() {
			var ICONS = {
				'zip':    'bi-file-zip',
				'gzip':   'bi-file-earmark-zip',
				'lzma':   'bi-box-seam',
				'bzip2a': 'bi-archive',
				'lbzip2': 'bi-cpu',
				'lz4':    'bi-lightning',
				'snappy': 'bi-lightning-charge',
				'zstd':   'bi-stack'
			};
			var $sel = $('#filterName');
			var $icon = $('<i class="bi text-muted ms-2" style="font-size:1.2em;vertical-align:middle"></i>');
			$sel.after($icon);
			function updateIcon() {
				var cls = ICONS[$sel.val()];
				if (cls) { $icon.attr('class', 'bi ' + cls + ' text-muted ms-2').css('display', 'inline'); }
				else { $icon.hide(); }
			}
			$sel.on('change', updateIcon);
			updateIcon();
		})();
	});
	
	function toggleCheckRows() {
		var show = document.getElementById('checkFlag').checked;
		['notifyOnceRow','checkFrequencyRow','checkFilenameRow'].forEach(function(id) {
			document.getElementById(id).style.display = show ? '' : 'none';
		});
	}

	function toggleMailRows() {
		var show = document.getElementById('userMailInput').value.trim() !== '';
		['mailOnSuccessRow','mailOnErrorRow'].forEach(function(id) {
			document.getElementById(id).style.display = show ? '' : 'none';
		});
	}

	function toggleAcquisitionRow() {
		var show = getHostType() === 'Acquisition';
		['acquisitionFrequencyRow','acquisitionFrequencySpacer'].forEach(function(id) {
			document.getElementById(id).style.display = show ? '' : 'none';
		});
	}
	
	function isInvalidModuleName(moduleName) {
		var hostType = getHostType();
		return ((!["Acquisition", "Source"].includes(hostType) && moduleName === "retrieval")
  			|| (!["Dissemination", "Proxy", "Backup", "Replication"].includes(hostType) && moduleName === "upload")
  			|| (hostType !== "Acquisition"  && moduleName === "acquisition")
  			|| (hostType !== "Proxy" && moduleName === "proxy"));
	}
    
	// Lets' populate the help tab!
	function populateHelpTab() {
		var transferModuleName = getTransferModuleName();
		$('#hostEditHelpContent').html(getHelpHtmlContent(
				completions.filter(function(item) {
	           		var moduleName = item.caption.split(".")[0];
	       	    	if (transferModuleName !== "ecaccess" && transferModuleNames.includes(moduleName) && moduleName !== transferModuleName) {
	       	    		return false;
	       	    	} else {
	       	    		return !isInvalidModuleName(moduleName);
	       	    	}
	    	    }), 'Available Options for Host of Type ' + getHostType() + ' with Transfer Method ' + getTransferMethodName()))
		/* Move the group nav pills to the fixed slot above the scrollable area */
		var navEl = document.querySelector('#hostEditHelpContent .help-nav');
		var navContainer = document.getElementById('hostEditHelpNav');
		navContainer.replaceChildren();
		if (navEl) navContainer.appendChild(navEl);
	}
    
	// Create a custom completer
	var customCompleter = {
  		getCompletions: function(editor, session, pos, prefix, callback) {
      		// Get the current line of text
      		var line = session.getLine(editor.getCursorPosition().row);
   			completions.forEach(function(completion) {
      			completion.value = completion.caption + ' = ""';
    		});
           	var selectedModuleName = getTransferModuleName();
           	var matchingCompletions = completions.filter(function(completion) {
  				var moduleName = completion.caption.split(".")[0];
   	    		if (isInvalidModuleName(moduleName))
       	    		return false;
      			if (!checkIfExist(editor, completion.value) && (line.length === 0 || completion.value.startsWith(line))) {
           	    	return !(selectedModuleName !== "ecaccess" && transferModuleNames.includes(moduleName) && moduleName !== selectedModuleName);
      			}
      			return false;
    		}).map(function(completion) {
      			completion.value = prefix + completion.value.substring(line.length);
      			return completion;
    		});

      		if (matchingCompletions.length > 0) {
        		callback(null, matchingCompletions);
      		} else {
        		callback(null, []);
      		}
    	}
	};

	// Set the custom completer for the editor
	editorProperties.completers = [customCompleter];
	
    function extractModuleName(inputString) {
  		const regex = /\((.*?)\)/;
  		const matchResult = inputString.match(regex);
  		if (matchResult && matchResult[1]) {
    		return matchResult[1].split(".")[0];
  		} else {
    		return "";
  		}
	}
    
    // Get the selected host type
    function getHostType() {
       	var selectElement = document.getElementById("type");
       	if (selectElement && selectElement.tagName === "SELECT") {
       		var selectedOption = selectElement.options[selectElement.selectedIndex];    		
       		return selectedOption ? selectedOption.textContent : editConfig.type;
       	} else {
       		return document.querySelector('input[name="type"]').value;
       	}
	}

    // Get the selected transfer module name
    function getTransferModuleName() {
       	var selectElement = document.getElementById("transferMethod");
       	var selectedOption = selectElement.options[selectElement.selectedIndex];    		
       	var methodValue = selectedOption ? selectedOption.textContent : '';
       	var moduleName = extractModuleName(methodValue);
       	return moduleName;
    }
    
    // Get the selected transfer module name
    function getTransferMethodName() {
       	var selectElement = document.getElementById("transferMethod");
       	var selectedOption = selectElement.options[selectElement.selectedIndex];    		
       	var methodName = selectedOption ? selectedOption.value : '';
       	return methodName;
    }

	// Overwrite the original method to deal with the specificities of the host
	function getAnnotations(aceEditor, row) {
        return getAnnotationsWith(aceEditor, row, getTransferModuleName());
    }

	function getPropertyDependencyAnnotations(aceEditor) {
		if (aceEditor !== editorProperties) return [];
		return checkOptionDependencies(aceEditor.getValue(), completions,
			typeof editorJavascript === 'undefined' ? '' : editorJavascript.getValue(), getTransferModuleName());
	}

	function getAnnotationsWith(aceEditor, row, transferModuleName) {
    	const pattern = /^[^\s.]+\.[^\s.]+\s*=(.*)$/;
  		var currentLine = aceEditor.session.getLine(row).replace(/^\t+/, '');
    	for (var j = 0; j < completions.length; j++) {
    		var tipObject = completions[j];
    		var withoutSpace = currentLine.replace(/\s/g, "");
       		if (withoutSpace === tipObject.caption || withoutSpace.startsWith(tipObject.caption + "=")) {
       		    var moduleName = tipObject.caption.split(".")[0];
       	    	var tipsText;
       	    	var tipsType;
       	    	if (transferModuleName !== "ecaccess" && transferModuleNames.includes(moduleName) && moduleName !== transferModuleName) {
       	    		tipsText = "Ignored as \"" + moduleName + "\" is not the selected transfer method. The selected transfer method is \"" + transferModuleName + "\".";
       	    		tipsType = "warning"
       	    	} else {
       	    		if (isInvalidModuleName(moduleName)) {
               	    	tipsText = "Ignored as \"" + moduleName + "\" parameters are not valid for " + getHostType() + " hosts.";
           	    		tipsType = "warning";
          			} else {
           	    		var error = checkValueForType(tipObject.type, tipObject.choices, currentLine, tipObject.subOptions, tipObject.freeForm);
           	    		if (error != null) {
           	    			tipsText = error;
           	    			tipsType = "error";
           	    		} else {
           	    			tipsText = tipObject.tips;
           	    			tipsType = "info";
           	    		}
          			}
       	    	}
        		return [{
           			row: row,
           		    column: 0,
           		    text: tipsText,
           			type: tipsType,
           	   	 	module: moduleName
           		}];
        	}
    	}
    	// If no match found let's put a tips if it looks like a parameter!
    	if (currentLine.length > 0 && pattern.test(currentLine) && !currentLine.startsWith('#')) {
    		return [{
        		row: row,
            	column: 0,
            	text: "This option is not recognized.",
            	type: "error"
        	}];
    	}
    	return [];	
	}
   	
	document.getElementById("transferMethod").addEventListener("change", function() {
    	bootstrap.Collapse.getOrCreateInstance(document.getElementById('hostAccProperties')).show();
    	checkEachLine(editorProperties, 'hostAccPropertiesBtn');
    	populateHelpTab();
    	_updateFormGuideBtn(this.value);
	});
	
   	var selectElement = document.getElementById("type");
   	if (selectElement && selectElement.tagName === "SELECT") {
		document.getElementById("type").addEventListener("change", function() {
    		bootstrap.Collapse.getOrCreateInstance(document.getElementById('hostAccProperties')).show();
    		checkEachLine(editorProperties, 'hostAccPropertiesBtn');
    		populateHelpTab();
    		toggleAcquisitionRow();
		});
   	};

	// Update annotations and markers on cursor movement
    editorProperties.addEventListener("changeSelection", function (event) {
    	checkEachLine(editorProperties, 'hostAccPropertiesBtn');
    	/* Live-track help offcanvas when open */
    	var _oc = document.getElementById('hostEditHelpOffcanvas');
    	if (_oc && _oc.classList.contains('show')) {
    		_scrollEditHelpToCursor();
    	}
    });
    
	// Track changes in the editor's content
	editorProperties.getSession().on("change", function(e) {
  		// Check if the change was due to completion
  		if (e.action === "insert" && e.lines.length == 1 && e.lines[0] !== '"' && e.lines[0].endsWith('"')) {
    		setTimeout(function() {
				// Move the cursor between the double quotes
    			editorProperties.moveCursorTo(e.end.row, e.end.column - 1);
    			editorProperties.selection.clearSelection();
    		}, 0);
  		}
  		checkEachLine(editorProperties, 'hostAccPropertiesBtn');
	});
	
	var editorJavascript = getEditorProperties(false, false, "javascript", "javascript");
	editorJavascript.setOptions({minLines: 10, maxLines: 20});
	editorJavascript.getSession().on("change", function() {
		checkEachLine(editorProperties, 'hostAccPropertiesBtn');
	});

	document.getElementById('hostAccProperties').addEventListener('shown.bs.collapse', function() {
		editorProperties.resize(true);
	});
	document.getElementById('hostAccJavascript').addEventListener('shown.bs.collapse', function() {
		editorJavascript.resize(true);
	});
	/* Help offcanvas */
	function _scrollEditHelpToCursor() {
		var row = editorProperties.selection.getCursor().row;
		var line = editorProperties.session.getLine(row) || '';
		line = line.trim();
		if (line && !line.startsWith('#') && !line.startsWith('//')) {
			var eqIdx = line.indexOf('=');
			var paramName = (eqIdx > 0 ? line.substring(0, eqIdx) : line).trim();
			if (paramName) scrollHelpToParam('hostEditHelpContent', paramName);
		}
	}
	window.openHostEditHelp = function() {
		var el = document.getElementById('hostEditHelpOffcanvas');
		if (el) bootstrap.Offcanvas.getOrCreateInstance(el).show();
	};
	var _editHelpOffcanvasEl = document.getElementById('hostEditHelpOffcanvas');
	if (_editHelpOffcanvasEl) {
		_editHelpOffcanvasEl.addEventListener('show.bs.offcanvas', function() {
			var btn = document.getElementById('hostEditPropsHelpBtn');
			if (btn) btn.classList.add('acc-help-active');
		});
		_editHelpOffcanvasEl.addEventListener('shown.bs.offcanvas', function() {
			_scrollEditHelpToCursor();
		});
		_editHelpOffcanvasEl.addEventListener('hide.bs.offcanvas', function() {
			var btn = document.getElementById('hostEditPropsHelpBtn');
			if (btn) btn.classList.remove('acc-help-active');
		});
	}

	var textareaDir = $('textarea[name="dir"]');
	textareaDir.closest('form').submit(
			function() {
				var type;
				if ($("#istext").is(":checked")) {
					type = "";
				} else if ($("#ispython").is(":checked")) {
					type = "python:";
				} else {
					type = "js:"
				}
				textareaDir.val((type.length > 0 ? "$(" + type : "")
						+ editorDir.getSession().getValue()
						+ (type.length > 0 ? ")" : ""));
			});

	var textareaProperties = $('textarea[name="properties"]');
	textareaProperties.closest('form').submit(function() {
		textareaProperties.val(editorProperties.getSession().getValue());
	});

	var textareaJavascript = $('textarea[name="javascript"]');
	textareaJavascript.closest('form').submit(function() {
		textareaJavascript.val(editorJavascript.getSession().getValue());
	});

	makeResizable(editorDir);
	makeResizable(editorProperties);
	makeResizable(editorJavascript);
	// Initial full validation pass — highlights all errors/warnings on page load
	checkEachLine(editorProperties, 'hostAccPropertiesBtn');

	function updateTestJsBtn() {
		var hasError = editorJavascript.getSession().getAnnotations().some(function(a) { return a.type === 'error'; });
		$('#testJs').prop('disabled', hasError).toggleClass('disabled', hasError);
		$('#testJsOverlay').toggle(hasError);
		applyAnnotationMarkers(editorJavascript, 'hostAccJavascriptBtn');
	}
	editorJavascript.getSession().on('changeAnnotation', updateTestJsBtn);

	window.addEventListener('resize', function() {
		editorDir.resize(true);
		editorProperties.resize(true);
		editorJavascript.resize(true);
	});

	// Type icon in Identity card header
	var _typeIconMap = {
		'Dissemination': '<span class="badge bg-primary" style="font-size:0.7rem;"><i class="bi bi-send-fill"></i> Dissemination</span>',
		'Acquisition':   '<span class="badge bg-success" style="font-size:0.7rem;"><i class="bi bi-cloud-download-fill"></i> Acquisition</span>',
		'Source':        '<span class="badge bg-secondary" style="font-size:0.7rem;"><i class="bi bi-database-fill"></i> Source</span>',
		'Replication':   '<span class="badge bg-secondary" style="font-size:0.7rem;"><i class="bi bi-copy"></i> Replication</span>',
		'Backup':        '<span class="badge bg-secondary" style="font-size:0.7rem;"><i class="bi bi-archive-fill"></i> Backup</span>',
		'Proxy':         '<span class="badge bg-secondary" style="font-size:0.7rem;"><i class="bi bi-arrow-left-right"></i> Proxy</span>'
	};
	function _updateHostTypeIcon(t) {
		document.getElementById('hostTypeIconBadge').innerHTML = _typeIconMap[t] || '';
	}

	$('select[name="type"]').on(
			'change',
			function() {
				var str = $(this).find(":selected").val();
				$('#dirParametersDiss').toggle(str === "" || str === "Dissemination");
				$('#dirParametersAcq').toggle(str === "Acquisition");
				_updateHostTypeIcon(str);
				updateDirModeForHostType();
			});
	_updateHostTypeIcon($('select[name="type"]').find(":selected").val());

	$('#is' + getEditorType(editorDir)).prop('checked', true);

	// The Directory field is only ever templated/scripted for Acquisition and Dissemination hosts;
	// for Replication/Source/Backup/Proxy (and an as-yet-unselected type) it is used as a static,
	// literal base path (see MoverServer.getMSUser()) - no variables, no script evaluation - so
	// JavaScript/Python mode and Test on Server are not meaningful there.
	function _isDirScriptableHostType(type) {
		return type === "" || type === "Acquisition" || type === "Dissemination";
	}

	function _setTestDirOverlayTitle(title) {
		var overlayEl = document.getElementById('testDirOverlay');
		if (!overlayEl) return;
		overlayEl.setAttribute('data-bs-title', title);
		if (typeof bootstrap !== 'undefined' && bootstrap.Tooltip) {
			var tt = bootstrap.Tooltip.getInstance(overlayEl);
			if (tt) tt.dispose();
			bootstrap.Tooltip.getOrCreateInstance(overlayEl);
		}
	}

	function updateDirModeForHostType() {
		var scriptable = _isDirScriptableHostType(getHostType());
		$('.dirTypeScriptOpt').toggle(scriptable);
		if (!scriptable && !$('#istext').is(':checked')) {
			$('#istext').prop('checked', true).trigger('change');
		}
		$('#testDirInfoScriptable').toggle(scriptable);
		$('#testDirInfoNotScriptable').toggle(!scriptable);
		updateTestDirBtn();
	}

	function updateTestDirBtn() {
		if (typeof _testDirRunning !== 'undefined' && _testDirRunning) return;
		var scriptable = _isDirScriptableHostType(getHostType());
		var hasError = editorDir.getSession().getAnnotations().some(function(a) { return a.type === 'error'; });
		var disabled = hasError || !scriptable || !_testDirHostId;
		$('#testDir').prop('disabled', disabled).toggleClass('disabled', disabled);
		$('#testDirOverlay').toggle(disabled);
		_setTestDirOverlayTitle(!_testDirHostId ? 'Save the host before testing on the server' : scriptable
			? 'Fix the errors in the editor before testing'
			: 'Test on Server is not available for this host type — the Directory field is a static base path and is not evaluated');
		applyAnnotationMarkers(editorDir, 'hostDirCardHeader');
	}
	editorDir.getSession().on('changeAnnotation', updateTestDirBtn);
	updateDirModeForHostType();

	// Wire up Test on Server button via event listener (more reliable than onclick attribute)
	(function() {
		var btn = document.getElementById('testDir');
		if (!btn) return;
		btn.addEventListener('click', function(e) {
			e.preventDefault();
			try {
				if (document.getElementById('istext') && document.getElementById('istext').checked) {
					testDirTextOnServerPreflight(editorDir, _testDirHostId);
				} else {
					var lang = document.getElementById('ispython') && document.getElementById('ispython').checked ? 'python' : 'js';
					testSourceServerPreflight(editorDir, _testDirHostId, lang);
				}
			} catch(err) {
				showToast('Test error: ' + err.message, 'danger');
			}
		});
	})();

	// For Python mode: check syntax on every edit (Skulpt, no built-in worker)
	// For Plain Text / JS modes: check for accidental content mismatch on every edit
	var _dirMismatchTimer = null;
	editorDir.session.on('change', function() {
		var modeId = editorDir.session.getMode().$id;
		if (modeId === 'ace/mode/python') {
			debouncedCheckPythonSyntax(editorDir, 'hostDirCardHeader');
			clearTimeout(_dirMismatchTimer);
			_dirMismatchTimer = setTimeout(function() {
				updateDirTypeMismatchWarning('dirTypeMismatchWarning', 'dirTypeMismatchText', editorDir, 'python');
			}, 600);
		} else if (modeId === 'ace/mode/toml') {
			clearTimeout(_dirMismatchTimer);
			_dirMismatchTimer = setTimeout(function() {
				updateDirTypeMismatchWarning('dirTypeMismatchWarning', 'dirTypeMismatchText', editorDir, 'text');
			}, 600);
		} else if (modeId === 'ace/mode/javascript') {
			clearTimeout(_dirMismatchTimer);
			_dirMismatchTimer = setTimeout(function() {
				updateDirTypeMismatchWarning('dirTypeMismatchWarning', 'dirTypeMismatchText', editorDir, 'js');
			}, 600);
		}
	});

	$("#dirType").on('change', function() {
		if ($("#istext").is(":checked")) {
			editorDir.session.setMode("ace/mode/toml");
			editorDir.session.clearAnnotations();
			applyAnnotationMarkers(editorDir, 'hostDirCardHeader');
			updateDirTypeMismatchWarning('dirTypeMismatchWarning', 'dirTypeMismatchText', editorDir, 'text');
			$('#formatDir').prop('style', "display: none;");
			$('#testDir').prop('style', "");
		} else if ($("#ispython").is(":checked")) {
			editorDir.session.setMode("ace/mode/python");
			editorDir.session.clearAnnotations();
			checkPythonSyntax(editorDir, 'hostDirCardHeader');
			updateDirTypeMismatchWarning('dirTypeMismatchWarning', 'dirTypeMismatchText', editorDir, 'python');
			$('#formatDir').prop('style', "");
			$('#testDir').prop('style', "");
		} else {
			editorDir.session.setMode("ace/mode/javascript");
			updateDirTypeMismatchWarning('dirTypeMismatchWarning', 'dirTypeMismatchText', editorDir, 'js');
			$('#formatDir').prop('style', "");
			$('#testDir').prop('style', "");
		}
	}).triggerHandler('change');

	var type = editConfig.type;
	$('#dirParametersDiss').toggle(type === "" || type === "Dissemination");
	$('#dirParametersAcq').toggle(type === "Acquisition");
	$('#dirParametersDiss').on('change', function() {
		var str = $(this).find(":selected").val();
		$(this).prop("selectedIndex", 0);
		editorDir.insert(str);
		editorDir.focus();
	});
	$('#dirParametersAcq').on('change', function() {
		var str = $(this).find(":selected").val();
		$(this).prop("selectedIndex", 0);
		editorDir.insert(str);
		editorDir.focus();
	});
	$(function() {
		$("#maxConnectionsSlider")
				.slider(
						{
							min : 1,
							max : 150,
							value : (Number(editConfig.maxConnections) || 1),
							range : "min",
							animate : true,
							create : function() {
								var value = $(this).slider("value");
								$("#maxConnectionsHandle").text(value);
								$("#maxConnections").val(value);
							},
							slide : function(event, ui) {
								$("#maxConnectionsHandle").text(ui.value);
								$("#maxConnections").val(ui.value);
							}
						});
		$("#retryCountSlider")
				.slider(
						{
							min : 1,
							max : 20,
							value : (Number(editConfig.retryCount) || 1),
							range : "min",
							animate : true,
							create : function() {
								var value = $(this).slider("value");
								$("#retryCountHandle").text(value);
								$("#retryCount").val(value);
							},
							slide : function(event, ui) {
								$("#retryCountHandle").text(ui.value);
								$("#retryCount").val(ui.value);
							}
						});
	// Duration picker: h + m only. Rounds existing ms value to nearest minute (min 1m unless 0).
	(function() {
		function msToHM(ms) {
			ms = parseInt(ms) || 0;
			if (ms === 0) return {h: 0, m: 0};
			var totalMin = Math.round(ms / 60000);
			if (totalMin < 1) totalMin = 1;
			return {h: Math.floor(totalMin / 60), m: totalMin % 60};
		}
		function hmToMs(h, m) {
			return ((parseInt(h) || 0) * 60 + (parseInt(m) || 0)) * 60000;
		}
		function fmtHM(h, m) {
			var parts = [];
			if (h) parts.push(h + 'h');
			if (m) parts.push(m + 'm');
			return parts.length ? '= ' + parts.join(' ') : (h === 0 && m === 0 ? '= 0 (disabled)' : '');
		}
		$('.dur-picker').each(function() {
			var $picker = $(this);
			var $hidden = $('#' + $picker.data('target'));
			var p = msToHM($hidden.val());
			$picker.find('.dur-h').val(p.h || '');
			$picker.find('.dur-m').val(p.m || '');
			$picker.find('.dur-display').text(fmtHM(p.h, p.m));
			$picker.find('.dur-h, .dur-m').on('input change', function() {
				var h = parseInt($picker.find('.dur-h').val()) || 0;
				var m = parseInt($picker.find('.dur-m').val()) || 0;
				$hidden.val(hmToMs(h, m));
				$picker.find('.dur-display').text(fmtHM(h, m));
			});
		});
	})();
	});	$('#nickName').on('input', function() {
		const regex = /^[a-zA-Z0-9_-]+$/;
		const $this = $(this);
		const value = $this.val();
		if (!regex.test(value)) {
			// Remove all invalid characters
			$this.val(value.replace(/[^a-zA-Z0-9_-]/g, ''));
		}
	});
	$('#host').on('input', function() {
		const regex = /^[a-zA-Z0-9-.]+$/;
		const $this = $(this);
		const value = $this.val();
		if (!regex.test(value)) {
			// Remove all invalid characters
			$this.val(value.replace(/[^a-zA-Z0-9-.]/g, ''));
		}
	});
	function toggleLocationFields() {
		var checkbox = document.getElementById("automaticLocation");
    	var latitude = document.getElementById("latitudeField");
    	var longitude = document.getElementById("longitudeField");
    	var pickBtn  = document.getElementById("pickOnMapBtn");
    	var disabled = checkbox.checked;
    	latitude.readOnly = disabled;
    	longitude.readOnly = disabled;
    	if (pickBtn) pickBtn.disabled = disabled;
    }
    // A Proxy Host fronts a Continental Data Mover, typically reachable only by a short identifier that plain
    // DNS/GeoIP can never place (see MasterServer#updateLocation()) - so "Automatic Location" never applies to one,
    // and is forced off/disabled here to match what the server itself now always does for this Host type.
    function updateProxyLocationLock() {
        var sel = document.getElementById("type");
        var card = document.querySelector("[data-host-type]");
        var currentType = sel ? sel.value : (card ? card.getAttribute("data-host-type") : "");
        var isProxy = currentType === "Proxy";
        var autoChk = document.getElementById("automaticLocation");
        var note = document.getElementById("proxyLocationNote");
        if (autoChk) {
            if (isProxy) {
                autoChk.checked = false;
            }
            autoChk.disabled = isProxy;
        }
        if (note) note.classList.toggle("d-none", !isProxy);
        toggleLocationFields();
    }
    /* ---- Map coordinate picker -------------------------------- */
    var _pickerMap = null, _pickerPin = null, _pickerSrc = null, _pickedLat = null, _pickedLon = null;

    function _pickerUpdateDisplay(lat, lon) {
        var el = document.getElementById('mapPickerCoords');
        if (el) el.textContent = '\uD83D\uDCCD  ' + lat.toFixed(6) + '\u00b0,  ' + lon.toFixed(6) + '\u00b0';
    }

    function openMapPicker() {
        var autoChk = document.getElementById('automaticLocation');
        if (autoChk && autoChk.checked) return;

        var modalEl = document.getElementById('mapPickerModal');
        bootstrap.Modal.getOrCreateInstance(modalEl).show();

        /* Init map after Bootstrap's fade animation (350ms) */
        setTimeout(function() {
            if (!window.ol) return;
            if (_pickerMap) { _pickerMap.updateSize(); return; }

            _pickerSrc = new ol.source.Vector();
            _pickerPin = new ol.Feature();
            _pickerPin.setStyle(new ol.style.Style({
                image: new ol.style.Circle({
                    radius: 8,
                    fill: new ol.style.Fill({ color: '#0d6efd' }),
                    stroke: new ol.style.Stroke({ color: '#fff', width: 2.5 })
                })
            }));

            var initLat = parseFloat(document.getElementById('latitudeField').value);
            var initLon = parseFloat(document.getElementById('longitudeField').value);
            var hasInit = isFinite(initLat) && isFinite(initLon) && (initLat !== 0 || initLon !== 0);
            if (hasInit) {
                _pickerPin.setGeometry(new ol.geom.Point(ol.proj.fromLonLat([initLon, initLat])));
                _pickerSrc.addFeature(_pickerPin);
                _pickedLat = initLat; _pickedLon = initLon;
                _pickerUpdateDisplay(initLat, initLon);
                document.getElementById('mapPickerConfirm').disabled = false;
            }

            _pickerMap = new ol.Map({
                target: 'mapPickerMap',
                controls: ol.control.defaults.defaults({ rotate: false }),
                layers: [
                    new ol.layer.Tile({ source: new ol.source.OSM({ attributions: [] }) }),
                    new ol.layer.Vector({ source: _pickerSrc, zIndex: 10 })
                ],
                view: new ol.View({
                    center: hasInit ? ol.proj.fromLonLat([initLon, initLat]) : ol.proj.fromLonLat([10, 48]),
                    zoom: hasInit ? 8 : 3
                })
            });
            _pickerMap.getTargetElement().style.cursor = 'crosshair';
            _pickerMap.on('click', function(evt) {
                var lonLat = ol.proj.toLonLat(evt.coordinate);
                _pickedLon = Math.round(lonLat[0] * 1e6) / 1e6;
                _pickedLat = Math.round(lonLat[1] * 1e6) / 1e6;
                _pickerPin.setGeometry(new ol.geom.Point(evt.coordinate));
                if (_pickerSrc.getFeatures().length === 0) _pickerSrc.addFeature(_pickerPin);
                _pickerUpdateDisplay(_pickedLat, _pickedLon);
                document.getElementById('mapPickerConfirm').disabled = false;
            });
        }, 350);
    }

    function _confirmMapPicker() {
        if (_pickedLat === null) return;
        document.getElementById('latitudeField').value  = _pickedLat.toFixed(6);
        document.getElementById('longitudeField').value = _pickedLon.toFixed(6);
        bootstrap.Modal.getInstance(document.getElementById('mapPickerModal')).hide();
    }

    updateProxyLocationLock();
    document.getElementById('automaticLocation').addEventListener('change', toggleLocationFields);
    window.onload = function() {
    	var mailInput = document.getElementById('userMailInput');
    	if (mailInput) validateMailInput(mailInput);
    	var hostInput = document.getElementById('host');
    	if (hostInput) validateHostInput(hostInput);
    	var nickInput = document.getElementById('nickName');
    	if (nickInput) validatePatternInput(nickInput, 'nickNameFeedback');
	};

	// Module Guide button — tracks the selected Transfer Method
	var _formGuideMap = JSON.parse(editConfig.guides || '{}');
	function _updateFormGuideBtn(methodName) {
		var btn = document.getElementById('formGuideBtn');
		if (!btn) return;
		var key = _formGuideMap[methodName];
		if (key) {
			btn.setAttribute('data-bs-toggle', 'offcanvas');
			btn.setAttribute('data-bs-target', '#mgocForm-' + key);
			btn.setAttribute('title', 'Open Module Guide');
			btn.setAttribute('aria-label', 'Open Module Guide');
			btn.classList.remove('btn-outline-secondary', 'disabled');
			btn.classList.add('btn-outline-info');
			btn.disabled = false;
		} else {
			btn.removeAttribute('data-bs-toggle');
			btn.removeAttribute('data-bs-target');
			btn.setAttribute('title', 'No module guide available');
			btn.setAttribute('aria-label', 'Module Guide unavailable');
			btn.classList.remove('btn-outline-info');
			btn.classList.add('btn-outline-secondary', 'disabled');
			btn.disabled = true;
		}
	}
	_updateFormGuideBtn(document.getElementById('transferMethod').value);

	// Memory Estimator button — only shown while the S3 or Azure module is selected
	function _updateMemEstimateBtn(moduleName) {
		var btn = document.getElementById('formMemEstimateBtn');
		if (!btn) return;
		btn.classList.toggle('d-none', moduleName !== 's3' && moduleName !== 'azure');
	}
	_updateMemEstimateBtn(getTransferModuleName());
	document.getElementById("transferMethod").addEventListener("change", function() {
		_updateMemEstimateBtn(getTransferModuleName());
	});

	window.openMemoryEstimatorForm = function() {
		var concurrentInput = document.getElementById('memEstimatorConcurrentForm');
		var moduleName = getTransferModuleName();
		var renderFn = moduleName === 'azure' ? renderAzureMemoryEstimate : renderS3MemoryEstimate;
		var titleEl = document.getElementById('memEstimatorTitleModuleForm');
		if (titleEl) titleEl.textContent = moduleName === 'azure' ? 'Azure' : 'S3';
		var noteEl = document.getElementById('memEstimatorNoteForm');
		if (noteEl) {
			noteEl.innerHTML = 'Estimates the <strong>peak JVM heap used by this Mover to upload a single file</strong> with the ' +
				'<code>' + moduleName + '.*</code> options currently in the <em>Properties</em> editor below (unsaved edits are ' +
				'included live). This is an approximation of the code path in <code>' +
				(moduleName === 'azure' ? 'AzureModule' : 'AmazonS3Module') + '</code> &mdash; actual usage can vary slightly with JVM/GC behaviour.';
		}
		function render() {
			renderFn(editorProperties.getValue(), 'memEstimatorConfigSummaryForm', 'memEstimatorTableForm', 'memEstimatorConcurrentForm');
		}
		concurrentInput.oninput = render;
		render();
		bootstrap.Modal.getOrCreateInstance(document.getElementById('memoryEstimatorModalForm')).show();
	};

</script>

<%-- Memory Estimator modal (S3/Azure, edit form context) --%>
<div class="modal fade" id="memoryEstimatorModalForm" tabindex="-1" aria-labelledby="memoryEstimatorModalFormLabel" aria-hidden="true">
<div class="modal-dialog modal-lg modal-dialog-scrollable">
<div class="modal-content">
<div class="modal-header py-2">
<h6 class="modal-title fw-semibold" id="memoryEstimatorModalFormLabel"><i class="bi bi-cpu me-2 text-warning"></i><span id="memEstimatorTitleModuleForm">S3</span> Upload Memory Estimator</h6>
<button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
</div>
<div class="modal-body">
<div class="alert alert-secondary py-2 px-3 mb-3" style="font-size:0.82rem;" id="memEstimatorNoteForm"></div>
<div id="memEstimatorConfigSummaryForm" class="mb-3" style="font-size:0.82rem;"></div>
<div class="row g-2 align-items-end mb-3">
<div class="col-auto">
<label for="memEstimatorConcurrentForm" class="form-label mb-1" style="font-size:0.8rem;">Concurrent transfers on this host</label>
<input type="number" min="1" step="1" value="1" id="memEstimatorConcurrentForm" class="form-control form-control-sm" style="width:120px;">
</div>
</div>
<div class="table-responsive">
<table class="table table-sm table-striped align-middle mb-0" id="memEstimatorTableForm">
<thead><tr><th>File size</th><th>Upload path used</th><th class="text-end">Peak per transfer</th><th class="text-end">Total (all concurrent)</th></tr></thead>
<tbody></tbody>
</table>
</div>
</div>
</div>
</div>
</div>

<%-- Guide offcanvases (all modules with guides, unique IDs for the form context) --%>
<c:set var="_allGuideKeys" value="http,s3,ftp,sftp,gcs,azure,ftps,portal,test,ecauth,webdav"/>
<c:forTokens var="_gKey" items="${_allGuideKeys}" delims=",">
    <c:catch><jsp:include page="/WEB-INF/jsp/pds/transfer/module/guide/${_gKey}.jsp">
        <jsp:param name="guideId" value="mgocForm-${_gKey}"/>
    </jsp:include></c:catch>
</c:forTokens>

<jsp:include page="/WEB-INF/jsp/transfer/host/test-variable-modals.jsp"/>

<div class="d-flex gap-2 mb-3">
  <button type="submit" class="btn btn-primary">Save</button>
  <a class="btn btn-secondary" href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/host<c:if test="${not hostInsert}">/<monitor:pathSegment value="${host.id}"/></c:if>">Cancel</a>
</div>
</form>
