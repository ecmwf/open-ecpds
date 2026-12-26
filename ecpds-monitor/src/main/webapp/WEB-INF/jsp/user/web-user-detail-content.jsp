<%@ page session="true"%>

<%@ taglib uri="jakarta.tags.core" prefix="c"%>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<c:set var="base"><c:out value="${pageContext.request.contextPath}"/>/do/user/user</c:set>

	<div class="row g-3">
		<div class="col-lg-6">
			<div class="card">
				<div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
					<i class="bi bi-person text-primary"></i>
					<span class="fw-semibold">Web User: <c:out value="${user.uid}" /></span>
					<button class="btn btn-link btn-sm text-muted p-0 ms-1" type="button"
							data-bs-toggle="collapse" data-bs-target="#webUserViewInfo"
							aria-expanded="false" title="About Web Users">
						<i class="bi bi-info-circle"></i>
					</button>
					<a href="#" class="btn btn-sm btn-outline-info flex-shrink-0"
					   onclick="var el=document.getElementById('aiApiGuideOffcanvas');if(el)bootstrap.Offcanvas.getOrCreateInstance(el).show();return false;"
					   title="Open AI &amp; API Guide" aria-label="Open AI &amp; API Guide"><i class="bi bi-book"></i><span class="d-none d-sm-inline ms-1">AI &amp; API Guide</span></a>
					<c:if test="${canCreateWebUser}">
					<div class="d-flex gap-1 ms-auto flex-shrink-0 align-items-center">
						<a href='${base}'
						   class="btn btn-sm btn-outline-secondary" title="Back to Web Users list"><i class="bi bi-arrow-left"></i></a>
						<span class="border-start mx-1" style="height:1.4em;"></span>
						<a href='${base}/edit/insert_form'
						   class="btn btn-sm btn-outline-success" title="Create new web user"><i class="bi bi-plus-circle"></i></a>
						<c:if test="${not empty user.id}">
						<a href='${base}/edit/update_form/<monitor:pathSegment value="${user.id}"/>'
						   class="btn btn-sm btn-outline-primary" title="Edit this web user"><i class="bi bi-pencil"></i></a>
						<a href='${base}/edit/delete_form/<monitor:pathSegment value="${user.id}"/>'
						   class="btn btn-sm btn-outline-danger" title="Delete this web user"><i class="bi bi-trash"></i></a>
						<span class="border-start mx-1" style="height:1.4em;"></span>
						<a href="${base}/apitraffic/<monitor:pathSegment value="${user.id}"/>"
						   class="btn btn-sm btn-outline-secondary" title="AI &amp; API Traffic"><i class="bi bi-robot"></i></a>
						</c:if>
					</div>
					</c:if>
				</div>
				<div class="collapse" id="webUserViewInfo">
					<div class="ecpds-help-panel">
						<strong class="d-block mb-1">Web User &mdash; overview</strong>
						<p class="mb-1">A <em>Web User</em> is an account that can log in to the <strong>OpenECPDS Monitoring UI</strong>. Access to individual sections of the UI is controlled by the <strong>Web Categories</strong> assigned to the account.</p>
						<ul class="mb-0 ps-3">
							<li><strong>Web Login</strong> &mdash; the unique username used to log in.</li>
							<li><strong>Comment</strong> &mdash; a free-text label to identify the account (e.g. full name or team).</li>
							<li><strong>Enabled</strong> &mdash; when disabled, the user cannot log in regardless of authentication mode.</li>
							<li><strong>Password</strong> &mdash; used when no external authentication provider is configured. When a provider is active, credentials are validated externally and the local password is not a fallback.</li>
						</ul>
					</div>
				</div>
				<div class="card-body py-0">
					<div class="field-grid">
						<div class="field-row"><div class="field-label">Web Login</div><div class="field-value"><span class="val-code"><c:out value="${user.uid}" /></span></div></div>
						<div class="field-row"><div class="field-label">Comment</div><div class="field-value"><c:choose><c:when test="${not empty user.commonName}"><c:out value="${user.commonName}" /></c:when><c:otherwise><span class="badge rounded-pill border fw-normal bg-body-tertiary text-muted fst-italic">None</span></c:otherwise></c:choose></div></div>
						<div class="field-row"><div class="field-label">Enabled</div><div class="field-value"><c:choose><c:when test="${user.active}"><span class="badge rounded-pill border fw-normal bg-success-subtle text-success-emphasis"><i class="bi bi-check-circle-fill me-1"></i>Yes</span></c:when><c:otherwise><span class="badge rounded-pill border fw-normal bg-secondary-subtle text-secondary-emphasis"><i class="bi bi-x-circle-fill me-1"></i>No</span></c:otherwise></c:choose></div></div>
					</div>
				</div>
			</div>
		</div>
		<div class="col-lg-6">
			<div class="card assoc-card">
			  <div class="card-header">
			    <i class="bi bi-folder text-secondary"></i>
			    <strong>Associated Web Categories</strong>
			  </div>
			  <div class="card-body p-2">
			    <c:choose>
			      <c:when test="${empty user.categories}">
			        <p class="text-muted small mb-0"><em>No web categories assigned.</em></p>
			      </c:when>
			      <c:otherwise>
			        <div class="d-flex flex-wrap">
			          <c:forEach var="category" items="${user.categories}">
			            <span class="assoc-chip">
			              <a href="<c:out value="${pageContext.request.contextPath}"/>/do/user/category/<monitor:pathSegment value="${category.id}"/>" title="<c:out value="${category.description}"/>" class="text-decoration-none text-body"><c:out value="${category.name}"/></a>
			            </span>
			          </c:forEach>
			        </div>
			      </c:otherwise>
			    </c:choose>
			  </div>
			</div>
		</div>

		<%-- Access tokens (AI & API): metadata only, never a secret --%>
		<c:if test="${canViewTokens}">
		<div class="col-12">
			<div class="card">
				<div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
					<i class="bi bi-key text-success"></i>
					<span class="fw-semibold">Access Tokens (AI &amp; API)</span>
					<c:if test="${canRevokeTokens and tokenActive > 0}">
					<form method="post" action="${base}/apitokens/<monitor:pathSegment value="${user.id}"/>/revoke" class="ms-auto mb-0"
					      onsubmit="return confirm('Revoke all the active tokens of this user? Their clients stop working within a few seconds.');">
						<input type="hidden" name="csrf" value="<c:out value="${tokenCsrf}"/>"/><input type="hidden" name="token" value=""/>
						<button type="submit" class="btn btn-sm btn-outline-danger"><i class="bi bi-slash-circle me-1"></i>Revoke all</button>
					</form>
					</c:if>
				</div>
				<div class="card-body p-2">
					<c:if test="${not empty tokenNotice}"><div class="alert alert-info py-1 px-2 small"><c:out value="${tokenNotice}"/></div></c:if>
					<c:choose>
					<c:when test="${not empty tokenError}"><p class="text-muted small mb-0"><c:out value="${tokenError}"/></p></c:when>
					<c:otherwise>
					<p class="small text-muted mb-2">
						Access: <strong><c:out value="${tokenEnabled ? 'enabled' : 'disabled'}"/></strong>
						&middot; up to <strong><c:out value="${tokenMaxConcurrent}"/></strong> calls at once
						&middot; <strong><c:out value="${tokenActive}"/></strong> of <strong><c:out value="${tokenMaxActive}"/></strong> active tokens
						&middot; lifetime up to <strong><c:out value="${tokenMaxDays}"/></strong> days
						&middot; last 24 hours: <strong><c:out value="${tokenCalls}"/></strong> calls,
						<strong><c:out value="${tokenErrors}"/></strong> failed, <strong><c:out value="${tokenLimited}"/></strong> refused
						(<a href="${base}/apitraffic/<monitor:pathSegment value="${user.id}"/>">AI &amp; API Traffic</a>)
					</p>
					<c:choose>
					<c:when test="${empty tokenRows}"><p class="text-muted small mb-0"><em>This user has no access tokens.</em></p></c:when>
					<c:otherwise>
					<div class="table-responsive">
					<table class="table table-sm table-striped align-middle mb-0">
						<thead><tr><th>Name</th><th>Created</th><th>Expires</th><th>Last used</th><th>Status</th><c:if test="${canRevokeTokens}"><th></th></c:if></tr></thead>
						<tbody>
						<c:forEach var="t" items="${tokenRows}">
						<tr>
							<td><c:out value="${t.name}"/></td>
							<td class="text-nowrap"><c:out value="${t.created}"/></td>
							<td class="text-nowrap"><c:out value="${t.expires}"/></td>
							<td class="text-nowrap"><c:out value="${t.lastUsed}"/></td>
							<td><span class="badge rounded-pill border fw-normal ${t.status == 'Active' ? 'bg-success-subtle text-success-emphasis' : 'bg-secondary-subtle text-secondary-emphasis'}"><c:out value="${t.status}"/></span></td>
							<c:if test="${canRevokeTokens}">
							<td class="text-end">
								<c:if test="${t.status == 'Active'}">
								<form method="post" action="${base}/apitokens/<monitor:pathSegment value="${user.id}"/>/revoke" class="mb-0"
								      onsubmit="return confirm('Revoke this token? Its client stops working within a few seconds.');">
									<input type="hidden" name="csrf" value="<c:out value="${tokenCsrf}"/>"/><input type="hidden" name="token" value="<c:out value="${t.id}"/>"/>
									<button type="submit" class="btn btn-sm btn-outline-danger py-0" title="Revoke this token"><i class="bi bi-slash-circle"></i></button>
								</form>
								</c:if>
							</td>
							</c:if>
						</tr>
						</c:forEach>
						</tbody>
					</table>
					</div>
					</c:otherwise>
					</c:choose>
					</c:otherwise>
					</c:choose>
				</div>
			</div>
		</div>
		</c:if>

		<%-- Options card: full-width below both columns --%>
		<div class="col-12">
			<div class="card">
				<div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
					<i class="bi bi-sliders text-warning"></i>
					<span class="fw-semibold">Options</span>
				</div>
				<div class="card-body p-2">
					<div class="accordion" id="webUserViewOptionsAccordion">
					<div class="accordion-item">
						<h2 class="accordion-header" id="webUserViewAccHeadProperties" style="position:relative;">
							<button class="accordion-button collapsed" id="webUserViewAccPropertiesBtn" type="button" data-bs-toggle="collapse" data-bs-target="#webUserViewAccProperties" aria-expanded="false" aria-controls="webUserViewAccProperties">
								Properties
							</button>
							<span role="button" tabindex="0" class="acc-help-btn" id="webUserViewPropsHelpBtn"
								onclick="openWebUserViewHelp();" onkeydown="if(event.key==='Enter'||event.key===' ')openWebUserViewHelp();" title="Open properties reference">
								<i class="bi bi-question-circle"></i>
							</span>
						</h2>
						<div id="webUserViewAccProperties" class="accordion-collapse collapse" aria-labelledby="webUserViewAccHeadProperties" data-bs-parent="#webUserViewOptionsAccordion">
						<div class="accordion-body p-2">
							<pre id="properties" class="ace-panel"><c:out value="${user.userData}" /></pre>
						</div>
						</div>
					</div>
					</div>
				</div>
			</div>
		</div>

</div>

	<%-- Help offcanvas panel --%>
	<div class="offcanvas offcanvas-end" tabindex="-1" id="webUserViewHelpOffcanvas"
	     aria-labelledby="webUserViewHelpOffcanvasLabel" style="width:480px;max-width:95vw;">
		<div class="offcanvas-header border-bottom py-2 px-3">
			<h6 class="offcanvas-title mb-0 fw-semibold" id="webUserViewHelpOffcanvasLabel">
				<i class="bi bi-book me-2 text-warning"></i>Properties Reference
			</h6>
			<button type="button" class="btn-close" data-bs-dismiss="offcanvas" aria-label="Close"></button>
		</div>
		<div class="offcanvas-body p-0" style="display:flex; flex-direction:column; overflow:hidden;">
			<div id="webUserViewHelpNav" style="flex:0 0 auto; padding:0 1rem;"></div>
			<div id="webUserViewHelpContent" style="padding:0.75rem 1rem; overflow-y:auto; flex:1; min-height:0;"></div>
		</div>
	</div>

	<script>
		var editorProperties = getEditorProperties(true, false, "properties", "crystal");
		editorProperties.setOptions({minLines: 10, maxLines: 20});

		var completions = [
			${user.completions}
		];

		$(document).ready(function() {
			$('#webUserViewHelpContent').html(getHelpHtmlContent(completions, 'Available Options for this Web User'));
			var navEl = document.querySelector('#webUserViewHelpContent .help-nav');
			if (navEl) document.getElementById('webUserViewHelpNav').appendChild(navEl);
		});

		// Call the function to process each line
		checkEachLine(editorProperties, 'webUserViewAccPropertiesBtn');

		function _scrollWebUserViewHelpToCursor() {
			var row = editorProperties.selection.getCursor().row;
			var line = editorProperties.session.getLine(row) || '';
			line = line.trim();
			if (line && !line.startsWith('#') && !line.startsWith('//')) {
				var eqIdx = line.indexOf('=');
				var paramName = (eqIdx > 0 ? line.substring(0, eqIdx) : line).trim();
				if (paramName) scrollHelpToParam('webUserViewHelpContent', paramName);
			}
		}

		editorProperties.addEventListener("changeSelection", function (event) {
			checkEachLine(editorProperties, 'webUserViewAccPropertiesBtn');
			var _oc = document.getElementById('webUserViewHelpOffcanvas');
			if (_oc && _oc.classList.contains('show')) _scrollWebUserViewHelpToCursor();
		});

		document.getElementById('webUserViewAccProperties').addEventListener('shown.bs.collapse', function() {
			setTimeout(function() { editorProperties.resize(true); }, 50);
		});

		window.openWebUserViewHelp = function() {
			var el = document.getElementById('webUserViewHelpOffcanvas');
			if (el) bootstrap.Offcanvas.getOrCreateInstance(el).show();
		};

		makeResizable(editorProperties);
	</script>
<div class="mt-3 d-flex gap-2 flex-wrap">
  <a href="${base}" class="btn btn-outline-primary"><i class="bi bi-arrow-left me-1"></i>All Web Users</a>
  <c:if test="${canViewUserEvents}"><a href="<c:out value="${pageContext.request.contextPath}"/>/do/user/event/<monitor:pathSegment value="${user.id}"/>" class="btn btn-outline-primary">Web Event Logs for <c:out value="${user.id}"/></a></c:if>
</div>

<%-- AI & API Guide offcanvas --%>
<jsp:include page="/WEB-INF/jsp/user/ai-api-guide.jsp"/>
