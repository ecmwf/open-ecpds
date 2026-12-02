<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<c:set var="base"><c:out value="${pageContext.request.contextPath}"/>/do/user/incoming</c:set>
<c:set var="incomingId"><monitor:pathSegment value="${incoming.id}"/></c:set>
<div class="mt-3">
	<div class="card assoc-card">
		<c:set var="sessionCount" value="${fn:length(incoming.incomingConnections)}"/>
		<div class="card-header d-flex align-items-center gap-2">
			<i class="bi bi-plug text-secondary"></i>
			<strong>Current Sessions</strong>
			<span class="badge rounded-pill ${sessionCount > 0 ? 'bg-success' : 'bg-secondary'}" title="${sessionCount} active session${sessionCount != 1 ? 's' : ''}">${sessionCount}</span>
			<button class="btn btn-link btn-sm text-muted p-0 flex-shrink-0" type="button"
			        data-bs-toggle="collapse" data-bs-target="#sessionsHelp"
			        aria-expanded="false" title="Column descriptions">
			  <i class="bi bi-info-circle"></i>
			</button>
			<c:if test="${not empty incoming.incomingConnections}">
			<button id="btn-show-stuck" class="btn btn-sm btn-outline-secondary ms-auto" type="button"
			        title="Show only suspected-stuck sessions (open > 30 s with zero bytes transferred)">
			  <i class="bi bi-exclamation-triangle"></i> Show Stuck
			</button>
			</c:if>
			<c:if test="${canUpdateIncomingUser}">
			<c:if test="${not empty incoming.incomingConnections}">
			<form method="post" action="${base}/edit/update/${incomingId}/closeAllSessions/all" style="display:contents">
			  <input type="hidden" name="csrf" value="<c:out value="${incomingCsrf}"/>">
			  <button type="submit" class="btn btn-sm btn-outline-warning" data-confirm="Close all sessions?"><i class="bi bi-plug-fill"></i> Close All</button>
			</form>
			</c:if>
			</c:if>
		</div>
		<div class="collapse" id="sessionsHelp">
			<div class="ecpds-help-panel">
				<strong class="d-block mb-1">Current Sessions &mdash; column guide</strong>
				<dl class="row mb-0" style="font-size:inherit">
					<dt class="col-sm-3">Session ID</dt>
					<dd class="col-sm-9">Internal session identifier assigned when the connection is opened.</dd>
					<dt class="col-sm-3">Protocol</dt>
					<dd class="col-sm-9">Connection protocol: <code>https</code>, <code>sftp</code>, <code>ftp</code>, <code>webdav</code>, <code>s3</code>, <code>mqtt</code>, etc.</dd>
					<dt class="col-sm-3">Remote IP</dt>
					<dd class="col-sm-9">Client IP address.</dd>
					<dt class="col-sm-3">Data Mover</dt>
					<dd class="col-sm-9">Data Mover node serving this session.</dd>
					<dt class="col-sm-3">Start Time (UTC)</dt>
					<dd class="col-sm-9">When the session was opened (UTC).</dd>
					<dt class="col-sm-3">Duration</dt>
					<dd class="col-sm-9">Time elapsed since the session started.</dd>
					<dt class="col-sm-3">Downloads</dt>
					<dd class="col-sm-9">Download stream counts in <em>active/total</em> format. The active count is highlighted in blue when non-zero. Tracked for HTTPS, SFTP, FTP, WebDAV and S3.</dd>
					<dt class="col-sm-3">Uploads</dt>
					<dd class="col-sm-9">Upload stream counts in <em>active/total</em> format. Same protocols as Downloads.</dd>
					<dt class="col-sm-3">Bytes In</dt>
					<dd class="col-sm-9">Cumulative bytes received from the client (uploads). Updated in real time as data arrives.</dd>
					<dt class="col-sm-3">Bytes Out</dt>
					<dd class="col-sm-9">Cumulative bytes sent to the client (downloads). Updated in real time as data is served.</dd>
					<dt class="col-sm-3">Client</dt>
					<dd class="col-sm-9">Client software reported by the connection: <code>User-Agent</code> for HTTPS/WebDAV/S3, SSH client version string for SFTP (e.g. <code>SSH-2.0-OpenSSH_9.6</code>), and the optional <code>CLNT</code> command value for FTP. Click the <i class="bi bi-laptop"></i> icon to see the full string. Shown as &mdash; when not reported.</dd>
					<dt class="col-sm-3"><i class="bi bi-exclamation-triangle text-warning"></i> Show Stuck</dt>
					<dd class="col-sm-9">Filters to HTTPS/HTTP sessions open for more than 30 seconds that have never started any transfer stream — the clearest signal of a genuinely stuck connection. Non-HTTP protocols are excluded since idle long-lived connections are normal for SFTP/FTP/MQTT.</dd>
				</dl>
			</div>
		</div>
		<c:choose>
			<c:when test="${empty incoming.incomingConnections}">
				<div class="card-body p-2">
					<p class="text-muted small mb-0"><em>No active sessions.</em></p>
				</div>
			</c:when>
			<c:otherwise>
				<div class="table-responsive">
					<table id="sessionsTable" class="table table-sm table-hover table-striped align-middle mb-0" style="width:100%">
						<thead class="table-warning">
							<tr>
								<th>Session ID</th>
								<th>Protocol</th>
								<th>Remote IP</th>
								<th>Data Mover</th>
								<c:if test="${incoming.portalService eq 'self-service'}"><th>Subscriber</th></c:if>
								<th title="Start Time (UTC)">Start Time (UTC)</th>
								<th>Duration</th>
								<th title="Downloads: active/total streams">Downloads</th>
								<th title="Uploads: active/total streams">Uploads</th>
								<th>Bytes In</th>
								<th>Bytes Out</th>
								<th title="Client software reported by the remote connection" class="text-center no-sort">Client</th>
								<c:if test="${canUpdateIncomingUser}"><th class="text-center no-sort">Action</th></c:if>
							</tr>
						</thead>
						<tbody>
							<c:forEach var="s" items="${incoming.incomingConnections}">
								<tr data-bytes-in="${s.bytesIn}" data-bytes-out="${s.bytesOut}" data-protocol="<c:out value="${s.protocol}"/>" data-total-streams-out="${s.totalStreamsOut}" data-total-streams-in="${s.totalStreamsIn}">
									<td><code><c:out value="${s.id}"/></code></td>
									<td><span class="badge bg-secondary-subtle text-secondary-emphasis border"><c:out value="${s.protocol}"/></span></td>
									<td><c:out value="${s.remoteIpAddress}"/></td>
									<td><c:out value="${s.dataMoverName}"/></td>
									<c:if test="${incoming.portalService eq 'self-service'}">
									<td>
										<c:choose>
											<c:when test="${not empty s.subscriberEmail}">
												<a href="mailto:<monitor:queryValue value="${s.subscriberEmail}"/>" class="text-decoration-none small"><c:out value="${s.subscriberEmail}"/></a>
											</c:when>
											<c:otherwise><span class="text-muted small">—</span></c:otherwise>
										</c:choose>
									</td>
									</c:if>
									<td data-order="${s.startTime}"><span class="ic-ts" data-ts="${s.startTime}">${s.startTime}</span></td>
									<td><c:out value="${s.formatedDuration}"/></td>
									<td data-order="${s.totalStreamsOut}">
										<c:choose>
											<c:when test="${s.activeStreamsOut gt 0}"><span class="text-primary fw-semibold">${s.activeStreamsOut}</span>/<span class="text-muted">${s.totalStreamsOut}</span></c:when>
											<c:otherwise><span class="text-muted">0/${s.totalStreamsOut}</span></c:otherwise>
										</c:choose>
									</td>
									<td data-order="${s.totalStreamsIn}">
										<c:choose>
											<c:when test="${s.activeStreamsIn gt 0}"><span class="text-primary fw-semibold">${s.activeStreamsIn}</span>/<span class="text-muted">${s.totalStreamsIn}</span></c:when>
											<c:otherwise><span class="text-muted">0/${s.totalStreamsIn}</span></c:otherwise>
										</c:choose>
									</td>
									<td data-order="${s.bytesIn}"><c:out value="${s.formatedBytesIn}"/></td>
									<td data-order="${s.bytesOut}"><c:out value="${s.formatedBytesOut}"/></td>
									<td class="text-center">
										<c:choose>
											<c:when test="${not empty s.clientAgent}">
												<button type="button" class="btn btn-link btn-sm p-0 text-secondary ic-agent-btn"
												        data-bs-toggle="popover" data-bs-trigger="hover focus" data-bs-placement="left"
												        data-bs-content="${fn:escapeXml(s.clientAgent)}"
												        title="Client agent">
													<i class="bi bi-laptop"></i>
												</button>
											</c:when>
											<c:otherwise><span class="text-muted">—</span></c:otherwise>
										</c:choose>
									</td>
									<c:if test="${canUpdateIncomingUser}">
									<td class="text-center">
										<form method="post" action="${base}/edit/update/${incomingId}/closeSession/_">
											<input type="hidden" name="csrf" value="<c:out value="${incomingCsrf}"/>">
											<input type="hidden" name="session" value="<c:out value="${s.id}"/>">
											<button type="submit" class="btn btn-sm btn-outline-warning" title="Disconnect session" data-confirm="Disconnect this session?"><i class="bi bi-plug"></i></button>
										</form>
									</td>
									</c:if>
								</tr>
							</c:forEach>
						</tbody>
					</table>
				</div>
				<script>
				$(function() {
					document.querySelectorAll('.ic-ts').forEach(function(el) {
						var ts = parseInt(el.getAttribute('data-ts'), 10);
						if (ts) el.textContent = new Date(ts).toISOString().replace('T', ' ').substring(0, 19);
					});
					var btnShowStuck = document.getElementById('btn-show-stuck');
					if (btnShowStuck) {
						btnShowStuck.addEventListener('click', function() {
							const active = this.classList.toggle('active');
							const now = Date.now();
							document.querySelectorAll('#sessionsTable tbody tr').forEach(function(row) {
								const tsEl = row.querySelector('.ic-ts');
								const ts = tsEl ? parseInt(tsEl.getAttribute('data-ts'), 10) : 0;
								const duration = ts ? now - ts : 0;
								const bytesIn = parseInt(row.getAttribute('data-bytes-in') || '0', 10);
								const bytesOut = parseInt(row.getAttribute('data-bytes-out') || '0', 10);
								const totalStreamsOut = parseInt(row.getAttribute('data-total-streams-out') || '0', 10);
								const totalStreamsIn = parseInt(row.getAttribute('data-total-streams-in') || '0', 10);
								const protocol = (row.getAttribute('data-protocol') || '').toLowerCase();
								const isHttp = protocol === 'http' || protocol === 'https';
								// Flag HTTP/HTTPS sessions open >30 s that never started any stream.
								// totalStreams===0 means no transfer (upload or download) was ever initiated.
								const stuck = isHttp && duration > 30000 && totalStreamsOut === 0 && totalStreamsIn === 0;
								if (active) {
									row.style.display = stuck ? '' : 'none';
								} else {
									row.style.display = '';
								}
							});
							this.textContent = '';
							this.appendChild(document.createElement('i')).className = 'bi bi-exclamation-triangle';
							this.appendChild(document.createTextNode(active ? ' Hide Stuck' : ' Show Stuck'));
						});
					}
					if ($.fn.DataTable) {
						var table = $('#sessionsTable');
						var startTimeIndex = table.find('thead th[title="Start Time (UTC)"]').index();
						table.DataTable({
							paging: false, searching: false, ordering: true,
							order: [[startTimeIndex, 'desc']],
							scrollY: '220px', scrollCollapse: true,
							dom: 't',
							columnDefs: [
								{ orderable: false, targets: 0 },
								{ orderable: false, targets: 'no-sort' }
							]
						});
					}
					document.querySelectorAll('#sessionsTable .ic-agent-btn').forEach(function(el) {
						new bootstrap.Popover(el, { container: 'body', html: false });
					});
				});
				</script>
			</c:otherwise>
		</c:choose>
	</div>
</div>

