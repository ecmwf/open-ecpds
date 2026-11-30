<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="nav" %>
<div class="d-flex align-items-center gap-2 mb-3 px-3 py-2 rounded" style="background:rgba(108,117,125,0.06); color:var(--bs-body-color); border-left:4px solid #6c757d;">
  <i class="bi bi-shield-lock text-secondary flex-shrink-0"></i>
  <span>TLS certificate management for all Monitor Servers and Data Movers in the system. Certificates shown as <em>self-signed</em> or <em>expired</em> should be replaced. Certificates expiring within 30 days are highlighted as a warning.</span>
</div>
<c:set var="certificateSuccessLocal" value="${(successMessageTarget != 'monitors' and successMessageTarget != 'movers') or (successMessageTarget == 'monitors' and empty monitorCerts) or (successMessageTarget == 'movers' and empty moverCerts)}"/>

<section class="card border-0 shadow-sm mt-3">
  <div class="card-header d-flex flex-wrap align-items-center gap-2" style="background:var(--bs-secondary-bg)">
    <i class="bi bi-shield-lock text-primary"></i><span class="fw-semibold">Monitor Certificate</span>
    <button class="btn btn-link btn-sm text-muted p-0" type="button" data-bs-toggle="collapse" data-bs-target="#certMonitorInfo" aria-expanded="false" title="About this section"><i class="bi bi-info-circle"></i></button>
    <div class="ms-auto d-flex flex-wrap align-items-center gap-2">
      <button type="button" class="btn btn-sm btn-outline-secondary" data-bs-toggle="modal" data-bs-target="#generateModal"><i class="bi bi-magic me-1"></i>Generate Self-Signed</button>
      <button type="button" class="btn btn-sm btn-outline-secondary" data-bs-toggle="modal" data-bs-target="#csrModal" <c:if test="${empty monitorCert}">disabled</c:if>><i class="bi bi-file-earmark-text me-1"></i>Generate CSR</button>
      <c:if test="${not empty monitorCert and not pendingTlsKey}"><button type="button" class="btn btn-sm btn-outline-primary" data-bs-toggle="modal" data-bs-target="#newKeyCsrModal"><i class="bi bi-key me-1"></i>New Key + CSR</button></c:if>
      <button type="button" class="btn btn-sm btn-outline-secondary" data-bs-toggle="modal" data-bs-target="#importModal"><i class="bi bi-upload me-1"></i>Import</button>
      <c:if test="${not empty monitorCert}">
        <nav:certificateAction action="download" label="Download" icon="bi-download" csrf="${certificateCsrf}"/>
        <nav:certificateAction action="reload" label="Reload from Disk" icon="bi-arrow-clockwise" csrf="${certificateCsrf}" confirm="true" confirmation="Reload this Monitor certificate from its own keystore? Other nodes are not affected."/>
      </c:if>
      <c:if test="${empty monitorCert}">
        <button class="btn btn-sm btn-outline-secondary" disabled title="No certificate loaded"><i class="bi bi-download me-1"></i>Download</button>
        <button class="btn btn-sm btn-outline-secondary" disabled title="No certificate loaded"><i class="bi bi-arrow-clockwise me-1"></i>Reload from Disk</button>
      </c:if>
    </div>
  </div>
  <div class="collapse" id="certMonitorInfo"><div class="ecpds-help-panel">
    <strong class="d-block mb-1">Monitor Certificate &mdash; overview</strong>
    <p class="mb-1">Displays the TLS certificate currently used by the Monitor HTTPS server. Actions available in the header allow you to:</p>
    <ul class="mb-1 ps-3">
      <li><strong>Generate Self-Signed</strong> &mdash; creates a new self-signed certificate suitable for evaluation and testing. Not recommended for production.</li>
      <li><strong>Generate CSR</strong> &mdash; creates a Certificate Signing Request to submit to a Certificate Authority (CA).</li>
      <li><strong>New Key + CSR</strong> &mdash; creates a separate pending private key and CSR; the active certificate remains unchanged until the signed certificate is imported.</li>
      <li><strong>Import</strong> &mdash; replaces the current certificate with a PEM, PKCS#12, or JKS file.</li>
      <li><strong>Download</strong> &mdash; exports the public certificate (PEM) for installation in browsers or MQTT clients.</li>
      <li><strong>Reload from Disk</strong> &mdash; hot-reloads the certificate on <strong>this Monitor only</strong> from its keystore file. To reload other Monitors or Data Movers, use their actions below.</li>
    </ul>
    <p class="mb-0">All changes are applied without restarting the server (hot reload).</p>
    <hr class="my-2"/>
    <strong class="d-block mb-1"><i class="bi bi-exclamation-triangle-fill text-warning me-1"></i>Certificate DNS coverage</strong>
    <p class="mb-0">This certificate secures the Monitor UI and, when deployed to Data Movers, their Data Portal and MQTT services. Its Subject Alternative Names (SAN) should include every hostname or IP address used to access these services, including load balancers and other Monitors. A mismatch causes TLS handshake failures.</p>
  </div></div>
  <c:if test="${pendingTlsKey}">
    <div class="alert alert-info d-flex flex-wrap align-items-center gap-2 mb-0 rounded-0 border-start-0 border-end-0 border-top-0" role="status">
      <i class="bi bi-key-fill flex-shrink-0 ms-3"></i>
      <span class="flex-grow-1">A new private key and CSR are pending on this Monitor. Upload the CA-signed PEM certificate chain to complete the rotation, or discard this pending request.</span>
      <button type="button" class="btn btn-sm btn-primary" data-bs-toggle="modal" data-bs-target="#activatePendingModal">Import signed certificate</button>
      <div class="me-3"><nav:certificateAction action="discardPending" label="Discard" csrf="${certificateCsrf}" confirm="true" confirmation="Discard the pending private key and CSR? The current certificate will not change."/></div>
    </div>
  </c:if>
  <c:if test="${not empty successMessage and certificateSuccessLocal}">
    <div class="alert alert-success alert-dismissible fade show d-flex align-items-center gap-2 mb-0 rounded-0 border-start-0 border-end-0 border-top-0" role="alert">
      <i class="bi bi-check-circle-fill flex-shrink-0 ms-3"></i>
      <span><c:out value="${successMessage}"/></span>
      <button type="button" class="btn-close ms-auto me-2" data-bs-dismiss="alert" aria-label="Close"></button>
    </div>
  </c:if>
  <c:if test="${not empty errorMessage}">
    <div class="card-body py-2 px-3"><div class="alert alert-danger alert-dismissible fade show d-flex align-items-center gap-2 mb-0" role="alert">
      <i class="bi bi-exclamation-triangle-fill flex-shrink-0"></i>
      <span><c:out value="${errorMessage}"/></span>
      <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
    </div></div>
  </c:if>
  <c:if test="${not empty monitorCert and monitorCertSelfSigned}">
    <div class="alert alert-warning d-flex align-items-center gap-2 mb-0 rounded-0 border-start-0 border-end-0 border-top-0" role="alert">
      <i class="bi bi-shield-exclamation flex-shrink-0 ms-3"></i>
      <span><strong>Self-Signed Certificate:</strong> This certificate is intended for evaluation and testing only. Replace it with a CA-issued certificate before using this system in production.</span>
    </div>
  </c:if>
  <div class="card-body py-2">
    <c:choose>
      <c:when test="${empty monitorCert}"><div class="text-muted fst-italic py-2"><i class="bi bi-exclamation-circle me-1"></i>No certificate information available. The Monitor HTTPS plugin may not be running.</div></c:when>
      <c:otherwise>
        <div class="field-grid">
          <div class="field-row"><div class="field-label">Subject</div><div class="field-value"><span class="val-code"><c:out value="${monitorCert.subject}"/></span></div></div>
          <div class="field-row"><div class="field-label">Issuer</div><div class="field-value"><span class="val-code"><c:out value="${monitorCert.issuer}"/></span></div></div>
          <div class="field-row"><div class="field-label">Valid From (UTC)</div><div class="field-value"><span class="val-code"><c:out value="${monitorCert.notBefore}"/></span><br><small class="text-muted"><c:out value="${monitorCert.notBeforeTime}"/></small></div></div>
          <div class="field-row"><div class="field-label">Valid Until (UTC)</div><div class="field-value"><span class="val-code"><c:out value="${monitorCert.notAfter}"/></span><br><small class="text-muted"><c:out value="${monitorCert.notAfterTime}"/></small>
            <c:choose><c:when test="${monitorCert.expired == 'true'}"><span class="badge bg-danger ms-1">EXPIRED</span></c:when><c:when test="${monitorCert.expiringSoon == 'true'}"><span class="badge bg-warning text-dark ms-1">EXPIRING SOON</span></c:when><c:otherwise><span class="badge bg-success ms-1">VALID</span></c:otherwise></c:choose>
          </div></div>
          <div class="field-row"><div class="field-label">Type</div><div class="field-value"><c:choose><c:when test="${monitorCertSelfSigned}"><span class="badge bg-info text-dark">Self-Signed</span></c:when><c:otherwise><span class="badge bg-success">CA-Signed</span></c:otherwise></c:choose></div></div>
          <div class="field-row"><div class="field-label">Key Algorithm</div><div class="field-value"><span class="val-code"><c:out value="${monitorCert.keyAlgorithm}"/></span></div></div>
          <div class="field-row"><div class="field-label">Serial Number</div><div class="field-value"><span class="val-code"><c:out value="${monitorCert.serialNumber}"/></span></div></div>
          <div class="field-row"><div class="field-label">SHA-256 Fingerprint</div><div class="field-value"><span class="val-code text-break"><c:out value="${monitorCert.fingerprintSha256}"/></span></div></div>
          <c:if test="${not empty monitorKeystorePath}"><div class="field-row"><div class="field-label">Keystore Path</div><div class="field-value"><span class="val-code"><c:out value="${monitorKeystorePath}"/></span></div></div></c:if>
          <c:if test="${not empty monitorCertSans}"><div class="field-row"><div class="field-label">Subject&nbsp;Alt&nbsp;Names</div><div class="field-value"><div style="max-height:8em; overflow-y:auto; padding:2px 0;"><c:forEach items="${monitorCertSans}" var="san"><span class="val-code d-inline-block me-1 mb-1" style="font-size:.78rem;"><c:out value="${san}"/></span></c:forEach></div><small class="text-muted">${monitorCertSans.size()} name${monitorCertSans.size() == 1 ? '' : 's'}</small></div></div></c:if>
        </div>
      </c:otherwise>
    </c:choose>
  </div>
</section>

<div class="modal fade" id="generateModal" tabindex="-1" aria-labelledby="generateModalTitle" aria-hidden="true"><div class="modal-dialog"><div class="modal-content">
    <form method="post" action="<c:out value='${pageContext.request.contextPath}'/>/do/admin/certificates" data-confirm="Generate and activate a self-signed certificate?">
      <div class="modal-header"><h5 class="modal-title" id="generateModalTitle"><i class="bi bi-magic me-2"></i>Generate Self-Signed Certificate</h5><button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button></div><div class="modal-body">
      <input type="hidden" name="csrf" value="<c:out value='${certificateCsrf}'/>"/><input type="hidden" name="action" value="generate"/>
      <div class="alert alert-warning d-flex gap-2 align-items-start"><i class="bi bi-exclamation-triangle-fill flex-shrink-0 mt-1"></i><span>Self-signed certificates are suitable for evaluation and testing only. Replace with a CA-issued certificate before using in production.</span></div>
      <div class="mb-3"><label class="form-label" for="cert-hostname">Hostname / CN</label>
      <input class="form-control" id="cert-hostname" name="hostname" placeholder="e.g. ecpds.example.com"/>
      <div class="form-text">Leave blank to use the current server hostname.</div></div>
      </div><div class="modal-footer"><button type="button" class="btn btn-secondary" data-bs-dismiss="modal">Cancel</button><button class="btn btn-warning" type="submit"><i class="bi bi-magic me-2"></i>Generate</button></div>
    </form></div></div></div>
<div class="modal fade" id="csrModal" tabindex="-1" aria-labelledby="csrModalTitle" aria-hidden="true"><div class="modal-dialog"><div class="modal-content">
    <form method="post" action="<c:out value='${pageContext.request.contextPath}'/>/do/admin/certificates">
      <div class="modal-header"><h5 class="modal-title" id="csrModalTitle"><i class="bi bi-file-earmark-text me-2"></i>Generate Certificate Signing Request</h5><button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button></div><div class="modal-body">
      <input type="hidden" name="csrf" value="<c:out value='${certificateCsrf}'/>"/><input type="hidden" name="action" value="csr"/>
      <p class="text-muted small">A CSR is submitted to a Certificate Authority (CA) to obtain a signed certificate. The CA will embed the hostname you specify as the Common Name (CN) in the issued certificate.</p>
      <div class="mb-3"><label class="form-label" for="cert-csr-hostname">Hostname / CN</label>
      <input class="form-control" id="cert-csr-hostname" name="csrHostname" placeholder="e.g. ecpds.example.com"/>
      <div class="form-text">Leave blank to reuse the CN from the current certificate.</div></div>
      </div><div class="modal-footer"><button type="button" class="btn btn-secondary" data-bs-dismiss="modal">Cancel</button><button class="btn btn-primary" type="submit" <c:if test="${empty monitorCert}">disabled</c:if>><i class="bi bi-file-earmark-text me-2"></i>Download CSR</button></div>
    </form></div></div></div>
<div class="modal fade" id="newKeyCsrModal" tabindex="-1" aria-labelledby="newKeyCsrModalTitle" aria-hidden="true"><div class="modal-dialog modal-lg"><div class="modal-content">
    <form method="post" action="<c:out value='${pageContext.request.contextPath}'/>/do/admin/certificates">
      <div class="modal-header"><h5 class="modal-title" id="newKeyCsrModalTitle"><i class="bi bi-key me-2"></i>Generate CSR with a New Key</h5><button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button></div><div class="modal-body">
      <input type="hidden" name="csrf" value="<c:out value='${certificateCsrf}'/>"/><input type="hidden" name="action" value="newKeyCsr"/>
      <div class="alert alert-warning">A new RSA-2048 private key will be stored securely on this Monitor in a separate pending keystore. The active certificate will not change. Only one pending request is allowed at a time.</div>
      <div class="mb-3"><label class="form-label" for="cert-new-hostname">Common Name</label><input class="form-control" id="cert-new-hostname" name="newKeyHostname" placeholder="e.g. ecpds.example.com" required/></div>
      <div class="mb-3"><label class="form-label" for="cert-dns">DNS Subject Alternative Names</label><textarea class="form-control" id="cert-dns" name="dnsSans" rows="3" placeholder="monitor.example.com&#10;mover.example.com"></textarea><div class="form-text">The Common Name is included automatically. Add other DNS names one per line or comma-separated. Wildcards such as *.example.com are supported.</div></div>
      <div class="mb-3"><label class="form-label" for="cert-ip">IP Subject Alternative Names (optional)</label><textarea class="form-control" id="cert-ip" name="ipSans" rows="2" placeholder="192.0.2.10&#10;2001:db8::10"></textarea><div class="form-text">The Common Name is included automatically if it is an IP address. Add other IPv4 or IPv6 addresses one per line or comma-separated.</div></div>
      </div><div class="modal-footer"><button type="button" class="btn btn-secondary" data-bs-dismiss="modal">Cancel</button><button class="btn btn-primary" type="submit" <c:if test="${pendingTlsKey or empty monitorCert}">disabled</c:if>><i class="bi bi-download me-2"></i>Generate and Download CSR</button></div>
    </form></div></div></div>
<div class="modal fade" id="importModal" tabindex="-1" aria-labelledby="importModalTitle" aria-hidden="true"><div class="modal-dialog"><div class="modal-content">
    <form method="post" enctype="multipart/form-data" action="<c:out value='${pageContext.request.contextPath}'/>/do/admin/certificates" data-confirm="Import and activate this certificate?">
      <div class="modal-header"><h5 class="modal-title" id="importModalTitle"><i class="bi bi-upload me-2"></i>Import Certificate</h5><button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button></div><div class="modal-body">
      <input type="hidden" name="csrf" value="<c:out value='${certificateCsrf}'/>"/><input type="hidden" name="action" value="import"/>
      <p class="text-muted">Supported formats: <strong>PEM</strong> (certificate + private key), <strong>PKCS#12 / PFX</strong>, <strong>Java KeyStore (JKS)</strong>.</p>
      <label class="form-label" for="cert-import">Certificate File</label>
      <input class="form-control mb-2" type="file" id="cert-import" name="certFile" required/>
      <p class="form-text">A PEM import must include the certificate and private key.</p>
      <label class="form-label" for="cert-password">Password for PKCS#12, JKS or encrypted PEM (if required)</label>
      <input class="form-control mb-2" type="password" id="cert-password" name="importPassword" autocomplete="new-password"/>
      <p class="form-text">Leave the password blank to use the current keystore password.</p>
      </div><div class="modal-footer"><button type="button" class="btn btn-secondary" data-bs-dismiss="modal">Cancel</button><button class="btn btn-primary" type="submit"><i class="bi bi-upload me-2"></i>Import &amp; Activate</button></div>
    </form></div></div></div>
<c:if test="${pendingTlsKey}"><div class="modal fade" id="activatePendingModal" tabindex="-1" aria-labelledby="activatePendingModalTitle" aria-hidden="true"><div class="modal-dialog"><div class="modal-content">
    <form method="post" enctype="multipart/form-data" action="<c:out value='${pageContext.request.contextPath}'/>/do/admin/certificates" data-confirm="Activate the signed certificate for the pending key?">
      <div class="modal-header"><h5 class="modal-title" id="activatePendingModalTitle"><i class="bi bi-upload me-2"></i>Activate CA-Signed Certificate</h5><button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button></div><div class="modal-body">
      <input type="hidden" name="csrf" value="<c:out value='${certificateCsrf}'/>"/><input type="hidden" name="action" value="activatePending"/>
      <p class="small">Upload the signed PEM leaf certificate followed by any intermediate certificates in the same file. The leaf must match the pending private key. Expired certificates and certificates missing a requested subject alternative name are rejected. Activation reloads this Monitor only; deploy to other components separately if required.</p>
      <label class="form-label" for="cert-signed">CA-Signed PEM Certificate Chain</label>
      <input class="form-control mb-2" type="file" id="cert-signed" name="certFile" accept=".pem,.crt,.cer" required/>
      </div><div class="modal-footer"><button type="button" class="btn btn-secondary" data-bs-dismiss="modal">Cancel</button><button class="btn btn-primary" type="submit"><i class="bi bi-shield-check me-2"></i>Import &amp; Activate</button></div>
    </form></div></div></div></c:if>

<c:forEach items="${['monitor', 'mover']}" var="kind">
  <c:set var="certRows" value="${kind == 'monitor' ? monitorCerts : moverCerts}"/>
  <c:if test="${not empty certRows}">
  <section class="card border-0 shadow-sm mt-3"><div class="card-header d-flex flex-wrap align-items-center gap-2" style="background:var(--bs-secondary-bg)">
    <i class="bi ${kind == 'monitor' ? 'bi-display' : 'bi-server'} text-primary"></i>
    <span class="fw-semibold"><c:choose><c:when test="${kind == 'monitor'}">Monitor Certificates</c:when><c:otherwise>Data Mover Certificates</c:otherwise></c:choose></span>
    <button class="btn btn-link btn-sm text-muted p-0" type="button" data-bs-toggle="collapse" data-bs-target="#cert${kind}ListInfo" aria-expanded="false" title="About this section"><i class="bi bi-info-circle"></i></button>
    <div class="ms-auto d-flex flex-wrap gap-2">
      <c:choose><c:when test="${kind == 'monitor'}">
        <c:if test="${not empty monitorCert}"><nav:certificateAction action="deployMonitors" label="Deploy to All Monitors" icon="bi-cloud-upload" primary="true" csrf="${certificateCsrf}" confirm="true" confirmation="Deploy this Monitor certificate to all connected Monitors? HTTPS may be briefly interrupted."/></c:if>
        <c:if test="${not empty monitorCert}"><nav:certificateAction action="reloadMonitors" label="Reload from Disk" icon="bi-arrow-clockwise" csrf="${certificateCsrf}" confirm="true" confirmation="Reload the certificate from disk on all connected Monitors? No certificate will be deployed."/></c:if>
      </c:when><c:otherwise>
        <c:if test="${not empty monitorCert}"><nav:certificateAction action="deploy" label="Deploy to All Movers" icon="bi-cloud-upload" primary="true" csrf="${certificateCsrf}" confirm="true" confirmation="Deploy this Monitor certificate to all connected Data Movers? HTTPS may be briefly interrupted."/></c:if>
        <c:if test="${not empty monitorCert}"><nav:certificateAction action="reloadMovers" label="Reload from Disk" icon="bi-arrow-clockwise" csrf="${certificateCsrf}" confirm="true" confirmation="Reload the certificate from disk on all connected Data Movers? No certificate will be deployed."/></c:if>
      </c:otherwise></c:choose>
      <c:if test="${empty monitorCert}">
        <button class="btn btn-sm btn-outline-primary" disabled title="No certificate to deploy"><i class="bi bi-cloud-upload me-1"></i>Deploy to All ${kind == 'monitor' ? 'Monitors' : 'Movers'}</button>
        <button class="btn btn-sm btn-outline-secondary" disabled title="No certificate loaded"><i class="bi bi-arrow-clockwise me-1"></i>Reload from Disk</button>
      </c:if>
    </div>
  </div>
  <div class="collapse" id="cert${kind}ListInfo"><div class="ecpds-help-panel">
    <strong class="d-block mb-1">${kind == 'monitor' ? 'Monitor' : 'Data Mover'} Certificates &mdash; overview</strong>
    <p class="mb-0">Shows the TLS certificate currently active on each connected ${kind == 'monitor' ? 'Monitor' : 'Data Mover'}. Use <strong>Deploy to All ${kind == 'monitor' ? 'Monitors' : 'Movers'}</strong> to push the current Monitor certificate to every node. Use <strong>Reload from Disk</strong> to instruct each node to hot-reload its own keystore file without deploying a certificate.</p>
  </div></div>
  <c:if test="${not empty successMessage and not certificateSuccessLocal and successMessageTarget == (kind == 'monitor' ? 'monitors' : 'movers')}">
    <div class="alert alert-success alert-dismissible fade show d-flex align-items-center gap-2 mb-0 rounded-0 border-start-0 border-end-0 border-top-0" role="alert">
      <i class="bi bi-check-circle-fill flex-shrink-0 ms-3"></i>
      <span><c:out value="${successMessage}"/></span>
      <button type="button" class="btn-close ms-auto me-2" data-bs-dismiss="alert" aria-label="Close"></button>
    </div>
  </c:if>
  <div class="card-body p-0"><div class="table-responsive"><table class="table table-sm table-hover table-striped align-middle mb-0" style="font-size:0.82rem;">
    <thead class="table-warning"><tr><th>${kind == 'monitor' ? 'Monitor' : 'Mover'}</th><th>Subject</th><th>Subject Alt Names</th><th title="Valid Until (UTC)">Valid Until</th><th>Type</th><th>SHA-256 Fingerprint</th><th></th></tr></thead>
    <tbody><c:forEach items="${certRows}" var="row"><tr>
      <td><strong><c:choose><c:when test="${kind == 'mover'}"><a href="<c:out value='${pageContext.request.contextPath}'/>/do/datafile/transferserver/<nav:pathSegment value='${row.name}'/>"><c:out value="${row.name}"/></a></c:when><c:otherwise><c:out value="${row.name}"/></c:otherwise></c:choose></strong></td>
      <c:choose><c:when test="${row.available}">
        <td style="font-family:monospace; font-size:.78rem; max-width:220px; overflow:hidden; text-overflow:ellipsis; white-space:nowrap;" title="<c:out value='${row.subject}'/>"><c:out value="${row.subject}" default="–"/></td>
        <td style="font-size:.78rem; max-width:200px;"><div style="max-height:8em; overflow-y:auto"><c:choose><c:when test="${empty row.sans}">–</c:when><c:otherwise><c:forEach items="${row.sans}" var="san"><span class="d-block" style="font-family:monospace; white-space:nowrap; overflow:hidden; text-overflow:ellipsis;" title="<c:out value='${san}'/>"><c:out value="${san}"/></span></c:forEach></c:otherwise></c:choose></div></td>
        <td><c:out value="${row.notAfter}" default="–"/><c:if test="${not empty row.notAfterTime}"><br><small class="text-muted"><c:out value="${row.notAfterTime}"/></small></c:if>
          <c:if test="${row.expired}"><span class="badge bg-danger ms-1">EXPIRED</span></c:if>
          <c:if test="${not row.expired and row.expiringSoon}"><span class="badge bg-warning text-dark ms-1">EXPIRING SOON</span></c:if>
        </td>
        <td><c:choose><c:when test="${row.selfSigned}"><span class="badge bg-info text-dark">Self-Signed</span></c:when><c:otherwise><span class="badge bg-success">CA-Signed</span></c:otherwise></c:choose></td>
        <td style="font-family:monospace; font-size:.75rem; word-break:break-all; max-width:260px;"><c:out value="${row.fingerprintSha256}" default="–"/></td>
      </c:when><c:otherwise><td colspan="5" class="text-muted fst-italic">Offline or no certificate data available</td></c:otherwise></c:choose>
      <td class="text-end" style="white-space:nowrap">
        <c:if test="${row.available and not empty monitorCert}">
          <div class="d-inline-flex gap-1">
            <nav:certificateAction action="deploySingle" label="Deploy" title="Deploy certificate to this node" icon="bi-cloud-upload" iconOnly="true" primary="true" csrf="${certificateCsrf}" targetName="${row.name}" targetType="${kind}" confirm="true" confirmation="Deploy this Monitor certificate to the selected node? HTTPS may be briefly interrupted."/>
            <nav:certificateAction action="reloadSingle" label="Reload" title="Reload certificate from disk on this node" icon="bi-arrow-clockwise" iconOnly="true" csrf="${certificateCsrf}" targetName="${row.name}" targetType="${kind}" confirm="true" confirmation="Reload the certificate from disk on the selected node? No certificate will be deployed."/>
          </div>
        </c:if>
      </td>
    </tr></c:forEach></tbody>
  </table></div></div></section>
  </c:if>
</c:forEach>
