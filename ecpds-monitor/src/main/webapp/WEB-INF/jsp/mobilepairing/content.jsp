<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<section class="mx-auto" style="max-width:45rem">
  <div class="d-flex align-items-center gap-2 mb-3 px-3 py-2 rounded"
       style="background:rgba(108,117,125,0.07); color:var(--bs-body-color); border-left:4px solid #6c757d;">
    <i class="bi bi-phone-fill text-secondary flex-shrink-0" aria-hidden="true"></i>
    <span><strong>Pair a mobile application</strong> &mdash; let the OpenECPDS app on your phone read ECPDS as you</span>
  </div>
  <c:if test="${not empty pairNotice}"><div class="alert alert-info" role="status"><c:out value="${pairNotice}"/></div></c:if>
  <c:choose>
  <c:when test="${not empty pairDevice}">
    <div class="card shadow-sm mb-3">
      <div class="card-header fw-semibold">Is this your device?</div>
      <div class="card-body">
        <dl class="row mb-3">
          <dt class="col-sm-4">Device</dt><dd class="col-sm-8"><c:out value="${pairDevice.deviceName()}"/></dd>
          <dt class="col-sm-4">Platform</dt><dd class="col-sm-8"><c:out value="${pairDevice.platform() == 'ios' ? 'iOS' : 'Android'}"/>, application <c:out value="${pairDevice.appVersion()}"/></dd>
          <dt class="col-sm-4">Asked at</dt><dd class="col-sm-8"><c:out value="${pairWhen}"/> from <code><c:out value="${pairDevice.address()}"/></code></dd>
          <dt class="col-sm-4">Access</dt><dd class="col-sm-8">Valid for <c:out value="${pairDevice.days()}"/> days, unless you revoke it earlier.</dd>
        </dl>
        <c:if test="${not pairSameAddress}">
          <div class="alert alert-warning" role="alert">The request did not come from the network you are using now. This can happen with a phone on mobile data, but it is also what an attack looks like. Approve only if you started this pairing yourself, on your own phone, a moment ago.</div>
        </c:if>
        <p>The device will be able to read everything you can see in the Monitor, as you, and nothing else. Anyone can choose the device name shown above. Approve only if you started this pairing yourself, on your own phone, a moment ago. If someone sent you this code or asked you to type it, deny it: they would get access to ECPDS as you.</p>
        <p class="small text-muted">The request expires in about <c:out value="${pairDevice.secondsLeft()}"/> seconds.</p>
        <div class="d-flex gap-2">
          <form method="post" action="<c:out value='${pageContext.request.contextPath}'/>/do/mobilepairing">
            <input type="hidden" name="operation" value="approve"><input type="hidden" name="code" value="<c:out value='${pairCode}'/>">
            <input type="hidden" name="csrf" value="<c:out value='${pairCsrf}'/>"><input type="hidden" name="nonce" value="<c:out value='${pairNonce}'/>">
            <button class="btn btn-primary" type="submit">Approve</button>
          </form>
          <form method="post" action="<c:out value='${pageContext.request.contextPath}'/>/do/mobilepairing">
            <input type="hidden" name="operation" value="deny"><input type="hidden" name="code" value="<c:out value='${pairCode}'/>">
            <input type="hidden" name="csrf" value="<c:out value='${pairCsrf}'/>"><input type="hidden" name="nonce" value="<c:out value='${pairNonce}'/>">
            <button class="btn btn-outline-danger" type="submit">Deny</button>
          </form>
        </div>
      </div>
    </div>
  </c:when>
  <c:otherwise>
    <c:if test="${not empty pairLink}">
    <div class="card shadow-sm mb-3">
      <div class="card-header fw-semibold">1. Add this server in the application</div>
      <div class="card-body">
        <div class="row g-3 align-items-center">
          <div class="col-12 col-sm-auto text-center">
            <div id="pair-qr" data-link="<c:out value='${pairLink}'/>" style="width:11rem;height:11rem;background:#fff;padding:.25rem;border-radius:.25rem" role="img" aria-label="QR code with the address of this server"></div>
          </div>
          <div class="col">
            <p class="mb-2">Open the OpenECPDS application on your phone, choose <em>Add a server</em> and scan this code. The code only contains the address of this server.</p>
            <p class="mb-0 small text-muted">No camera? Type this address in the application instead: <code><c:out value="${pairServer}"/></code></p>
          </div>
        </div>
      </div>
    </div>
    <script src="<c:out value='${pageContext.request.contextPath}'/>/qrcode-generator/qrcode.js"></script>
    <script>
      (function () {
        var box = document.getElementById('pair-qr');
        if (!box || typeof qrcode !== 'function') { return; }
        var qr = qrcode(0, 'M');
        qr.addData(box.getAttribute('data-link'));
        qr.make();
        box.innerHTML = qr.createSvgTag({ scalable: true, margin: 0 });
        var svg = box.querySelector('svg');
        if (svg) { svg.setAttribute('width', '100%'); svg.setAttribute('height', '100%'); }
      })();
    </script>
    </c:if>
    <div class="card shadow-sm mb-3">
      <div class="card-header fw-semibold"><c:if test="${not empty pairLink}">2. </c:if>Enter the code shown in the application</div>
      <div class="card-body">
        <p>The application then shows a code. Type it here. Never type a code that someone sent you.</p>
        <form method="post" action="<c:out value='${pageContext.request.contextPath}'/>/do/mobilepairing">
          <input type="hidden" name="operation" value="lookup">
          <input type="hidden" name="csrf" value="<c:out value='${pairCsrf}'/>"><input type="hidden" name="nonce" value="<c:out value='${pairNonce}'/>">
          <div class="row g-2 align-items-end">
            <div class="col-12 col-md-6"><label class="form-label" for="pair-code">Code</label>
              <input id="pair-code" name="code" class="form-control font-monospace text-uppercase" maxlength="12" required autocomplete="off" autocapitalize="characters" spellcheck="false" placeholder="ABCD-EFGH"></div>
            <div class="col-12 col-md-3"><button class="btn btn-primary" type="submit">Continue</button></div>
          </div>
        </form>
      </div>
    </div>
  </c:otherwise>
  </c:choose>
  <p class="small text-muted">Devices you paired appear on the <a href="<c:out value='${pageContext.request.contextPath}'/>/do/mcptokens">access tokens page</a>, named <em>Mobile: &lt;device&gt;</em>, where you can revoke them.</p>
</section>
