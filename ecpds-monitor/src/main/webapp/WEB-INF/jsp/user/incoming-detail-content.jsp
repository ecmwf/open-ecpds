<%@ page session="true"%>

<%@ taglib uri="jakarta.tags.core" prefix="c"%>
<%@ taglib prefix="fn" uri="jakarta.tags.functions"%>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<c:set var="base"><c:out value="${pageContext.request.contextPath}"/>/do/user/incoming</c:set>
<c:set var="incomingId"><monitor:pathSegment value="${incoming.id}"/></c:set>
<script>window._validIso=new Set(["AC","AD","AE","AF","AG","AI","AL","AM","AO","AQ","AR","AS","AT","AU","AW","AX","AZ","BA","BB","BD","BE","BF","BG","BH","BI","BJ","BL","BM","BN","BO","BQ","BR","BS","BT","BV","BW","BY","BZ","CA","CC","CD","CF","CG","CH","CI","CK","CL","CM","CN","CO","CP","CR","CU","CV","CW","CX","CY","CZ","DE","DG","DJ","DK","DM","DO","DZ","EA","EE","EG","EH","ER","ES","ET","EU","FI","FJ","FK","FM","FO","FR","GA","GB","GD","GE","GF","GG","GH","GI","GL","GM","GN","GP","GQ","GR","GS","GT","GU","GW","GY","HK","HM","HN","HR","HT","HU","IC","ID","IE","IL","IM","IN","IO","IQ","IR","IS","IT","JE","JM","JO","JP","KE","KG","KH","KI","KM","KN","KP","KR","KW","KY","KZ","LA","LB","LC","LI","LK","LR","LS","LT","LU","LV","LY","MA","MC","MD","ME","MF","MG","MH","MK","ML","MM","MN","MO","MP","MQ","MR","MS","MT","MU","MV","MW","MX","MY","MZ","NA","NC","NE","NF","NG","NI","NL","NO","NP","NR","NU","NZ","OM","PA","PE","PF","PG","PH","PK","PL","PM","PN","PR","PS","PT","PW","PY","QA","RE","RO","RS","RU","RW","SA","SB","SC","SD","SE","SG","SH","SI","SJ","SK","SL","SM","SN","SO","SR","SS","ST","SV","SX","SY","SZ","TA","TC","TD","TF","TG","TH","TJ","TK","TL","TM","TN","TO","TR","TT","TV","TW","TZ","UA","UG","UM","UN","US","UY","UZ","VA","VC","VE","VG","VI","VN","VU","WF","WS","XK","YE","YT","ZA","ZM","ZW"]);</script>
	
	<div class="row g-3">
		<div class="col-lg-6">
			<div class="card">
				<div class="card-header d-flex align-items-center gap-2 flex-wrap" style="background:var(--bs-secondary-bg)">
					<i class="bi bi-person-fill-gear text-primary flex-shrink-0"></i>
					<div class="d-flex align-items-center gap-2 flex-grow-1 flex-shrink-1" style="min-width:0">
						<span class="fw-semibold text-truncate" style="min-width:0">Data User: <c:out value="${incoming.id}" /></span>
						<button class="btn btn-link btn-sm text-muted p-0 flex-shrink-0" type="button"
								data-bs-toggle="collapse" data-bs-target="#dataUserViewInfo"
								aria-expanded="false" title="About Data Users">
							<i class="bi bi-info-circle"></i>
						</button>
						<a href="#" class="btn btn-sm btn-outline-info flex-shrink-0"
						   onclick="var el=document.getElementById('portalServiceGuideOffcanvas');if(el)bootstrap.Offcanvas.getOrCreateInstance(el).show();return false;"
						   title="Open Portal Service Guide" aria-label="Open Portal Service Guide"><i class="bi bi-book"></i><span class="d-none d-sm-inline ms-1">Portal Service Guide</span></a>
					</div>
					<c:if test="${canCreateIncomingUser}">
					<div class="d-flex gap-1 ms-auto flex-shrink-0 align-items-center">
						<a href='${base}'
						   class="btn btn-sm btn-outline-secondary" title="Back to Data Users list"><i class="bi bi-arrow-left"></i></a>
						<span class="border-start mx-1" style="height:1.4em;"></span>
						<a href='${base}/edit/insert_form'
						   class="btn btn-sm btn-outline-success" title="Create new data user"><i class="bi bi-plus-circle"></i></a>
						<c:if test="${not empty incoming.id}">
						<a href='${base}/edit/update_form/${incomingId}'
						   class="btn btn-sm btn-outline-primary" title="Edit this data user"><i class="bi bi-pencil"></i></a>
						<a href='${base}/edit/delete_form/${incomingId}'
						   class="btn btn-sm btn-outline-danger" title="Delete this data user"><i class="bi bi-trash"></i></a>
						<span class="border-start mx-1" style="height:1.4em;"></span>
						<a href="${base}/portaltraffic/${incomingId}"
						   class="btn btn-sm btn-outline-secondary" title="Portal Traffic"><i class="bi bi-graph-up-arrow"></i></a>
						<c:if test="${incoming.portalService == 'self-service'}">
						<a href="${base}/subscribers/${incomingId}"
						   class="btn btn-sm btn-outline-info" title="Portal Subscribers"><i class="bi bi-people-fill"></i></a>
						</c:if>
						</c:if>
					</div>
					</c:if>
				</div>
				<div class="collapse" id="dataUserViewInfo">
					<div class="ecpds-help-panel">
						<strong class="d-block mb-1">Data User &mdash; overview</strong>
						<p class="mb-1">A <em>Data User</em> is an account that can connect to the <strong>OpenECPDS Data Portal</strong> (HTTPS, SFTP, FTP, WebDAV…) to push or pull data files. Access is controlled by the <strong>Data Policies</strong> and <strong>Destinations</strong> assigned to the account.</p>
						<ul class="mb-1 ps-3">
							<li><strong>Data Login</strong> &mdash; unique username used to authenticate against the Data Portal.</li>
							<li><strong>Portal Service</strong> &mdash; <em>Standard Login</em> requires credentials (TOTP or password); <em>Open Access</em> allows anyone without credentials; <em>Self-Service</em> lets visitors register with their e-mail and receive generated credentials automatically.</li>
							<li><strong>External authentication</strong> &mdash; when enabled, this user authenticates through the configured Master provider instead of the local password.</li>
							<li><strong>Enabled</strong> &mdash; when disabled, the user cannot connect regardless of authentication mode.</li>
						</ul>
						<p class="mb-0">Use <strong>Portal Service Guide</strong> for a detailed walkthrough of each service mode and its configuration requirements.</p>
					</div>
				</div>
				<div class="card-body py-0">
					<div class="field-grid">
						<div class="field-row"><div class="field-label">Data Login</div><div class="field-value"><span class="val-code"><c:out value="${incoming.id}"/></span></div></div>
						<div class="field-row"><div class="field-label">Portal Service</div><div class="field-value"><c:choose>
							<c:when test="${incoming.portalService == 'open-access'}"><span class="badge rounded-pill bg-warning-subtle text-warning-emphasis border border-warning-subtle fw-normal"><i class="bi bi-unlock-fill me-1"></i>Open Access</span></c:when>
							<c:when test="${incoming.portalService == 'self-service'}"><span class="badge rounded-pill bg-info-subtle text-info-emphasis border border-info-subtle fw-normal"><i class="bi bi-person-plus-fill me-1"></i>Self-Service</span></c:when>
							<c:otherwise><span class="badge rounded-pill bg-secondary-subtle text-secondary-emphasis border border-secondary-subtle fw-normal"><i class="bi bi-lock-fill me-1"></i>Standard Login</span></c:otherwise>
						</c:choose></div></div>
						<div class="field-row"><div class="field-label">Comment</div><div class="field-value"><c:choose><c:when test="${not empty incoming.comment}"><c:out value="${incoming.comment}"/></c:when><c:otherwise><span class="badge rounded-pill border fw-normal bg-body-tertiary text-muted fst-italic">None</span></c:otherwise></c:choose></div></div>
						<div class="field-row"><div class="field-label">Country</div><div class="field-value"><c:choose><c:when test="${not empty incoming.country and not empty incoming.country.iso and not empty incoming.country.name}"><span class="d-inline-flex align-items-center gap-1"><c:choose><c:when test="${incoming.country.iso == 'ex'}"><i class="bi bi-globe" title="<c:out value="${incoming.country.name}"/>" style="font-size:1.1em;"></i></c:when><c:when test="${fn:length(incoming.country.iso) == 2}"><span class="fi fi-<c:out value="${fn:toLowerCase(incoming.country.iso)}"/>" title="<c:out value="${incoming.country.name}"/>" style="font-size:1.1em;border-radius:2px;"></span></c:when></c:choose><span><c:out value="${incoming.country.name}"/></span></span></c:when><c:otherwise><span class="badge rounded-pill border fw-normal bg-body-tertiary text-muted fst-italic">None</span></c:otherwise></c:choose></div></div>
						<c:if test="${incoming.portalService == 'standard-login' or empty incoming.portalService}">
						<div class="field-row"><div class="field-label">External authentication</div><div class="field-value"><c:choose><c:when test="${incoming.isSynchronized}"><span class="badge rounded-pill border fw-normal bg-success-subtle text-success-emphasis"><i class="bi bi-check-circle-fill me-1"></i>Yes</span></c:when><c:otherwise><span class="badge rounded-pill border fw-normal bg-secondary-subtle text-secondary-emphasis"><i class="bi bi-x-circle-fill me-1"></i>No</span></c:otherwise></c:choose></div></div>
						</c:if>
						<div class="field-row"><div class="field-label">Enabled</div><div class="field-value"><c:choose><c:when test="${incoming.active}"><span class="badge rounded-pill border fw-normal bg-success-subtle text-success-emphasis"><i class="bi bi-check-circle-fill me-1"></i>Yes</span></c:when><c:otherwise><span class="badge rounded-pill border fw-normal bg-secondary-subtle text-secondary-emphasis"><i class="bi bi-x-circle-fill me-1"></i>No</span></c:otherwise></c:choose></div></div>
					</div>
				</div>
			</div>
		</div>
		<div class="col-lg-6">
			<div class="row g-2">

			  <div class="col-sm-6">
			    <div class="card assoc-card h-100">
			      <div class="card-header">
			        <i class="bi bi-shield-check text-secondary"></i>
			        <strong>Data Policies</strong>
			      </div>
			      <div class="card-body p-2">
			        <c:choose>
			          <c:when test="${empty incoming.associatedIncomingPolicies}">
			            <p class="text-muted small mb-0"><em>No data policies assigned.</em></p>
			          </c:when>
			          <c:otherwise>
			            <div class="d-flex flex-wrap">
			              <c:forEach var="policy" items="${incoming.associatedIncomingPolicies}">
			                <span class="assoc-chip">
			                  <a href="<c:out value="${pageContext.request.contextPath}"/>/do/user/policy/<monitor:pathSegment value="${policy.id}"/>" title="<c:out value="${policy.comment}"/>" class="text-decoration-none text-body"><c:out value="${policy.id}"/></a>
			                </span>
			              </c:forEach>
			            </div>
			          </c:otherwise>
			        </c:choose>
			      </div>
			    </div>
			  </div>

			  <div class="col-sm-6">
			    <div class="card assoc-card h-100">
			      <div class="card-header">
			        <i class="bi bi-gear text-secondary"></i>
			        <strong>Permissions</strong>
			      </div>
			      <div class="card-body p-2">
			        <c:choose>
			          <c:when test="${empty incoming.associatedOperations}">
			            <div class="alert alert-warning d-flex align-items-start gap-2 py-2 px-3 mb-0 small" role="alert">
			              <i class="bi bi-exclamation-triangle-fill flex-shrink-0" style="margin-top:0.1em"></i>
			              <span><strong>No permissions assigned.</strong> All login attempts for this user will be denied until at least one permission is added.</span>
			            </div>
			          </c:when>
			          <c:otherwise>
			            <div class="d-flex flex-wrap">
			              <c:forEach var="operation" items="${incoming.associatedOperations}">
			                <span class="assoc-chip">
			                  <span title="<c:out value="${operation.comment}"/>"><c:out value="${operation.name}"/></span>
			                </span>
			              </c:forEach>
			            </div>
			          </c:otherwise>
			        </c:choose>
			      </div>
			    </div>
			  </div>

			  <div class="col-12">
			    <div class="card assoc-card">
			      <div class="card-header">
			        <i class="bi bi-geo-alt text-secondary"></i>
			        <strong>Destinations</strong>
			      </div>
			      <div class="card-body p-2">
			        <%-- Check whether any associated policy provides at least one destination --%>
			        <c:set var="policyHasDestinations" value="false"/>
			        <c:forEach var="p" items="${incoming.associatedIncomingPolicies}">
			          <c:if test="${not empty p.associatedDestinations}">
			            <c:set var="policyHasDestinations" value="true"/>
			          </c:if>
			        </c:forEach>
			        <c:choose>
			          <c:when test="${empty incoming.associatedDestinations and not policyHasDestinations}">
			            <div class="alert alert-warning d-flex align-items-start gap-2 py-2 px-3 mb-0 small" role="alert">
			              <i class="bi bi-exclamation-triangle-fill flex-shrink-0" style="margin-top:0.1em"></i>
			              <span><strong>No destinations assigned.</strong> All login attempts for this user will be denied until at least one destination is added here or via an associated Data Policy.</span>
			            </div>
			          </c:when>
			          <c:when test="${empty incoming.associatedDestinations and policyHasDestinations}">
			            <div class="alert alert-info d-flex align-items-start gap-2 py-2 px-3 mb-0 small" role="alert">
			              <i class="bi bi-info-circle-fill flex-shrink-0 mt-1"></i>
			              <span>No destinations assigned directly, but access is granted through the associated Data <c:choose><c:when test="${fn:length(incoming.associatedIncomingPolicies) gt 1}">Policies</c:when><c:otherwise>Policy</c:otherwise></c:choose>.</span>
			            </div>
			          </c:when>
			          <c:otherwise>
			            <div class="d-flex flex-wrap">
			              <c:forEach var="destination" items="${incoming.associatedDestinations}">
			                <span class="assoc-chip">
			                  <a href="<c:out value="${pageContext.request.contextPath}"/>/do/transfer/destination/<monitor:pathSegment value="${destination.name}"/>" title="<c:out value="${destination.comment}"/>" class="text-decoration-none text-body"><c:out value="${destination.name}"/></a>
			                </span>
			              </c:forEach>
			            </div>
			          </c:otherwise>
			        </c:choose>
			      </div>
			    </div>
			  </div>

			</div>
		</div>
	</div>

<jsp:include page="/WEB-INF/jsp/user/incoming-sessions.jsp"/>

<div class="mt-3">
	<div class="card">
		<div class="card-header d-flex align-items-center gap-2" style="background:var(--bs-secondary-bg)">
			<i class="bi bi-sliders text-primary"></i>
			<span class="fw-semibold">Options</span>
		</div>
		<div class="card-body p-2">
			<div class="accordion" id="incomingViewOptionsAccordion">
				<div class="accordion-item">
					<h2 class="accordion-header" id="incomingViewAccHeadProperties" style="position:relative;">
						<button class="accordion-button collapsed" id="incomingViewAccPropertiesBtn" type="button" data-bs-toggle="collapse" data-bs-target="#incomingViewAccProperties" aria-expanded="false" aria-controls="incomingViewAccProperties">
							Properties
						</button>
						<span role="button" tabindex="0" class="acc-help-btn" id="incomingViewPropsHelpBtn"
							onclick="openIncomingViewHelp();" onkeydown="if(event.key==='Enter'||event.key===' ')openIncomingViewHelp();" title="Open properties reference">
							<i class="bi bi-question-circle"></i>
						</span>
					</h2>
					<div id="incomingViewAccProperties" class="accordion-collapse collapse" aria-labelledby="incomingViewAccHeadProperties" data-bs-parent="#incomingViewOptionsAccordion">
						<div class="accordion-body p-2">
							<div class="ace-panel">
								<pre id="userData"><c:out value="${incoming.properties}" /></pre>
								<textarea id="userData" name="userData" style="display: none;"></textarea>
							</div>
						</div>
					</div>
				</div>
				<div class="accordion-item">
					<h2 class="accordion-header" id="incomingViewAccHeadSSHKeys">
						<button class="accordion-button collapsed" type="button" data-bs-toggle="collapse" data-bs-target="#incomingViewAccSSHKeys" aria-expanded="false" aria-controls="incomingViewAccSSHKeys">
							Authorized SSH Keys
						</button>
					</h2>
					<div id="incomingViewAccSSHKeys" class="accordion-collapse collapse" aria-labelledby="incomingViewAccHeadSSHKeys" data-bs-parent="#incomingViewOptionsAccordion">
						<div class="accordion-body p-2">
							<div class="ace-panel">
								<pre id="authorizedSSHKeys"><c:out value="${incoming.authorizedSSHKeys}" /></pre>
								<textarea id="authorizedSSHKeys" name="authorizedSSHKeys" style="display: none;"></textarea>
							</div>
						</div>
					</div>
				</div>
			</div>
		</div>
	</div>
</div>

<div class="mt-3 detail-list-return">
  <monitor:authorizedLink basePathKey="incoming.basepath" href="" styleClass="btn btn-outline-primary"><i class="bi bi-arrow-left me-1" aria-hidden="true"></i>All Data Users</monitor:authorizedLink>
</div>

<%-- Portal Service Guide offcanvas --%>
<jsp:include page="/WEB-INF/jsp/user/portal-service-guide.jsp"/>

<%-- Help offcanvas panel --%>
<div class="offcanvas offcanvas-end" tabindex="-1" id="incomingViewHelpOffcanvas"
     aria-labelledby="incomingViewHelpOffcanvasLabel" style="width:480px;max-width:95vw;">
	<div class="offcanvas-header border-bottom py-2 px-3">
		<h6 class="offcanvas-title mb-0 fw-semibold" id="incomingViewHelpOffcanvasLabel">
			<i class="bi bi-book me-2 text-primary"></i>Properties Reference
		</h6>
		<button type="button" class="btn-close" data-bs-dismiss="offcanvas" aria-label="Close"></button>
	</div>
	<div class="offcanvas-body p-0" style="display:flex; flex-direction:column; overflow:hidden;">
		<div id="incomingViewHelpNav" style="flex:0 0 auto; padding:0 1rem;"></div>
		<div id="incomingViewHelpContent" style="padding:0.75rem 1rem; overflow-y:auto; flex:1; min-height:0;"></div>
	</div>
</div>

	<script>
		var editorProperties = getEditorProperties(true, false, "userData", "crystal");
		editorProperties.setOptions({minLines: 10, maxLines: 20});

		// Get the completions from the bean!      		
    	var completions = [
    		${incoming.completions}
    	];

    	$(document).ready(function() {
    		$('#incomingViewHelpContent').html(getHelpHtmlContent(completions, 'Available Options for this Data User'));
    		var navEl = document.querySelector('#incomingViewHelpContent .help-nav');
    		if (navEl) document.getElementById('incomingViewHelpNav').appendChild(navEl);
    	});

    	// Call the function to process each line
    	checkEachLine(editorProperties, 'incomingViewAccPropertiesBtn');

		function _scrollIncomingViewHelpToCursor() {
			var row = editorProperties.selection.getCursor().row;
			var line = editorProperties.session.getLine(row) || '';
			line = line.trim();
			if (line && !line.startsWith('#') && !line.startsWith('//')) {
				var eqIdx = line.indexOf('=');
				var paramName = (eqIdx > 0 ? line.substring(0, eqIdx) : line).trim();
				if (paramName) scrollHelpToParam('incomingViewHelpContent', paramName);
			}
		}

    	editorProperties.addEventListener("changeSelection", function (event) {
    		checkEachLine(editorProperties, 'incomingViewAccPropertiesBtn');
			var _oc = document.getElementById('incomingViewHelpOffcanvas');
			if (_oc && _oc.classList.contains('show')) _scrollIncomingViewHelpToCursor();
    	});

    	var editorAuthorizedSSHKeys = getEditorProperties(true, false, "authorizedSSHKeys", "text");
		editorAuthorizedSSHKeys.setOptions({minLines: 10, maxLines: 20});

		document.getElementById('incomingViewAccProperties').addEventListener('shown.bs.collapse', function() {
			editorProperties.resize(true);
		});
		document.getElementById('incomingViewAccSSHKeys').addEventListener('shown.bs.collapse', function() {
			editorAuthorizedSSHKeys.resize(true);
		});
		window.openIncomingViewHelp = function() {
			var el = document.getElementById('incomingViewHelpOffcanvas');
			if (el) bootstrap.Offcanvas.getOrCreateInstance(el).show();
		};
		var _incomingViewOffcanvasEl = document.getElementById('incomingViewHelpOffcanvas');
		if (_incomingViewOffcanvasEl) {
			_incomingViewOffcanvasEl.addEventListener('show.bs.offcanvas', function() {
				var btn = document.getElementById('incomingViewPropsHelpBtn');
				if (btn) btn.classList.add('acc-help-active');
			});
			_incomingViewOffcanvasEl.addEventListener('shown.bs.offcanvas', function() {
				_scrollIncomingViewHelpToCursor();
			});
			_incomingViewOffcanvasEl.addEventListener('hide.bs.offcanvas', function() {
				var btn = document.getElementById('incomingViewPropsHelpBtn');
				if (btn) btn.classList.remove('acc-help-active');
			});
		}

		makeResizable(editorProperties);
		makeResizable(editorAuthorizedSSHKeys);

		window.addEventListener('resize', function() {
			editorProperties.resize(true);
			editorAuthorizedSSHKeys.resize(true);
		});
	</script>
