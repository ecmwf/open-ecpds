<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<div class="modal fade" id="pendingHostPasswordModal" tabindex="-1" aria-labelledby="pendingHostPasswordTitle"
  data-destination="<c:out value="${destination.name}"/>" data-context="<c:out value="${pageContext.request.contextPath}"/>">
  <div class="modal-dialog"><div class="modal-content">
    <div class="modal-header"><h5 class="modal-title" id="pendingHostPasswordTitle">Rotate transfer credential</h5><button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button></div>
    <div class="modal-body">
      <p>Staging and testing a replacement does not change the credential used by transfers.</p>
      <p data-approval-summary role="status" aria-live="polite"></p>
      <p data-approval-host hidden>Current Host: <strong data-approval-address></strong>, port <strong data-approval-port></strong>,
        account <strong data-approval-login></strong>.</p>
      <section data-approval-section hidden aria-labelledby="endpointApprovalTitle">
        <h6 id="endpointApprovalTitle">Approve Host endpoint for testing</h6>
        <p>Currently approved fingerprint: <span class="text-break" data-approval-current></span></p>
        <label class="form-label" for="approvalFingerprint">SSH host-key fingerprint (SHA-256)</label>
        <input id="approvalFingerprint" class="form-control" data-approval-fingerprint maxlength="128" autocomplete="off" placeholder="SHA256:&hellip;" spellcheck="false">
        <div class="form-text">Manually verify this fingerprint using an independent trusted source.
          A fingerprint presented by a network connection is not automatically trusted.<br>
          Enter it in OpenSSH format, <code>SHA256:</code> followed by 43 characters, without trailing <code>=</code>.
          <code>ssh-keyscan &lt;host&gt; | ssh-keygen -lf -</code> lists the fingerprint of each key of the server
          (<code>256 SHA256:&hellip; &lt;host&gt; (ED25519)</code>): copy only the <code>SHA256:&hellip;</code> part of the key the
          SFTP client uses, which is ED25519 if the server has one, else ECDSA, else RSA (or the first type of the Host option <code>sftp.serverHostKey</code>, when set). Compare it with the value given by the
          administrator of the remote server.</div>
        <label class="form-label mt-2" for="approvalDirectory">Existing probe directory</label>
        <input id="approvalDirectory" class="form-control" data-approval-directory maxlength="1024" autocomplete="off">
        <div class="form-text">Use an absolute, non-root path with letters, numbers, underscores, hyphens or dots, without dot or dot-dot segments. The directory must already exist and be writable by the account: testing creates a temporary sub-directory with one file in it and removes both.</div>
        <div class="form-check mt-2">
          <input type="checkbox" class="form-check-input" id="approvalVerified" data-approval-verified>
          <label class="form-check-label" for="approvalVerified">I independently verified this SSH fingerprint using a trusted source.</label>
        </div>
        <button type="button" class="btn btn-outline-primary mt-2" data-approval-submit>Approve endpoint</button>
        <p data-approval-status role="status" aria-live="polite"></p>
        <hr>
      </section>
      <p data-rotation-status role="status" aria-live="polite"></p>
      <div data-rotation-input hidden>
        <label class="form-label" for="pendingTransferPassword" data-rotation-label>Replacement transfer credential</label>
        <input type="password" class="form-control" id="pendingTransferPassword" autocomplete="new-password" maxlength="4096" disabled>
        <div class="form-text" data-rotation-credential-help>Use the module's password, token or compact JSON credential bundle (maximum 4096 characters).</div>
        <div data-rotation-grace-row class="mt-3">
          <label class="form-label" for="passwordRetirementHours">Previous credential retirement grace (hours)</label>
          <input type="number" class="form-control" id="passwordRetirementHours" data-rotation-grace min="1" max="720" step="1" value="24">
          <div class="form-text">1 hour to 30 days. Starts only after confirmed successful delivery with this replacement. The previous vault version is then permanently destroyed.</div>
        </div>
      </div>
    </div>
    <div class="modal-footer">
      <button type="button" class="btn btn-outline-secondary" data-operation="REFRESH" hidden>Refresh</button>
      <button type="button" class="btn btn-primary" data-operation="STAGE" hidden>Stage</button>
      <button type="button" class="btn btn-primary" data-operation="PROBE" hidden>Test</button>
      <button type="button" class="btn btn-outline-danger" data-operation="DISCARD" hidden>Discard</button>
      <button type="button" class="btn btn-outline-secondary" data-operation="RECONCILE" hidden>Reconcile</button>
      <button type="button" class="btn btn-primary" data-operation="BEGIN_ACTIVATION" hidden>Activate</button>
      <button type="button" class="btn btn-danger" data-operation="ACTIVATE" hidden>Confirm activation</button>
    </div>
  </div></div>
</div>
<script src="<c:out value="${pageContext.request.contextPath}"/>/assets/js/host-password-approval.js"></script>
<script src="<c:out value="${pageContext.request.contextPath}"/>/assets/js/pending-host-password.js"></script>
