<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<section id="assistant-widget" data-origin="<c:out value='${assistantOrigin}'/>"
         data-destination="<c:out value='${assistantDestination}'/>"
         data-challenge-url="<c:out value='${pageContext.request.contextPath}'/>/do/assistant/challenge">
  <div class="card mb-3">
    <div class="card-header d-flex flex-wrap align-items-center gap-2">
      <i class="bi bi-chat-dots text-primary" aria-hidden="true"></i>
      <span class="fw-semibold">OpenECPDS Assistant</span>
      <span class="badge rounded-pill bg-secondary">Read only</span>
      <a class="btn btn-sm btn-outline-primary ms-auto" href="<c:out value='${assistantOrigin}'/>/login"
         target="_blank" rel="noopener noreferrer"><i class="bi bi-box-arrow-up-right me-1" aria-hidden="true"></i>Sign in to the assistant</a>
      <a class="btn btn-sm btn-outline-secondary" href="">Reload assistant</a>
    </div>
    <div class="card-body">
      <p class="small text-muted mb-2">Sign in in the separate tab, complete both Monitor consent steps, then reload this page.
        Evidence is limited by your delegated permissions. Check model-generated answers against the evidence.</p>
      <div class="row g-2 align-items-end">
        <div class="col-12 col-lg-4">
          <label for="assistant-destination" class="form-label form-label-sm">Destination</label>
          <input id="assistant-destination" class="form-control form-control-sm" maxlength="128" autocomplete="off"
                 value="<c:out value='${assistantDestination}'/>" placeholder="Exact destination identifier"
                 aria-describedby="assistant-compose-help">
        </div>
        <div class="col-12 col-lg-8 d-flex flex-wrap gap-2" role="group" aria-label="Prepare an assistant question">
          <button type="button" class="btn btn-sm btn-outline-primary" data-assistant-compose="status" disabled>Status</button>
          <button type="button" class="btn btn-sm btn-outline-primary" data-assistant-compose="failures" disabled>Recent problems</button>
          <button type="button" class="btn btn-sm btn-outline-primary" data-assistant-compose="diagnosis" disabled>Diagnose</button>
        </div>
      </div>
      <p id="assistant-compose-help" class="small text-muted mt-2 mb-1">These buttons prepare a draft only; review it in the assistant and select Send.
        Recent problems and diagnosis use the last hour, with at most 10 results. Diagnosis summarizes recorded evidence; it does not establish a cause.</p>
      <p id="assistant-widget-status" class="small mb-0" role="status" aria-live="polite">Waiting for the assistant.
        If it does not appear, it may be unavailable or browser cookies may be blocked. Sign in, then reload to retry.</p>
    </div>
  </div>
  <iframe id="assistant-widget-frame" title="OpenECPDS Assistant" src="<c:out value='${assistantOrigin}'/>/embed"
          referrerpolicy="no-referrer" sandbox="allow-scripts allow-same-origin allow-forms allow-popups allow-popups-to-escape-sandbox"
          class="w-100 rounded bg-body" style="height:75vh;min-height:24rem;border:1px solid var(--bs-border-color, #6b7280)"></iframe>
</section>
<script>
(() => {
    const widget = document.getElementById("assistant-widget");
    const frame = document.getElementById("assistant-widget-frame");
    const destination = document.getElementById("assistant-destination");
    const status = document.getElementById("assistant-widget-status");
    const buttons = [...widget.querySelectorAll("[data-assistant-compose]")];
    const origin = widget.dataset.origin;
    const destinationPattern = /^[A-Za-z0-9_][A-Za-z0-9._-]{0,127}$/;
    let ready = false;
    let composeId = null;
    let composeTimer = null;
    let pending = 0;
    function updateButtons() {
        buttons.forEach(button => { button.disabled = !ready || composeId !== null || !destinationPattern.test(destination.value.trim()); });
    }
    function clearCompose() {
        clearTimeout(composeTimer);
        composeId = null;
    }
    destination.addEventListener("input", updateButtons);
    buttons.forEach(button => button.addEventListener("click", () => {
        if (!ready || composeId !== null || !destinationPattern.test(destination.value.trim())) return;
        const id = JSON.stringify(destination.value.trim());
        const until = new Date();
        const from = new Date(until.getTime() - 60 * 60 * 1000);
        const timeWindow = "from " + from.toISOString() + " until " + until.toISOString() + ", limit 10.";
        const text = button.dataset.assistantCompose === "status" ? "What is the status of destination " + id + "?"
            : button.dataset.assistantCompose === "failures" ? "Show recent failures for destination " + id + " " + timeWindow
            : "Diagnose destination " + id + " " + timeWindow;
        composeId = crypto.randomUUID();
        updateButtons();
        status.textContent = "Preparing a draft in the assistant...";
        frame.contentWindow.postMessage({type: "ecpds-assistant-compose", id: composeId, text}, origin);
        composeTimer = setTimeout(() => {
            clearCompose();
            ready = false;
            updateButtons();
            status.textContent = "The assistant did not acknowledge the draft. Check its availability and reload to retry.";
        }, 5000);
    }));
    window.addEventListener("message", async event => {
        if (event.origin !== origin || event.source !== frame.contentWindow || !event.data) return;
        if (event.data.type === "ecpds-assistant-ready") {
            ready = true;
            updateButtons();
            if (composeId === null) status.textContent = "Assistant connected. Choose a destination to prepare a question, or type directly in the assistant.";
            return;
        }
        if (event.data.type === "ecpds-assistant-unavailable") {
            clearCompose();
            ready = false;
            updateButtons();
            status.textContent = "The assistant session is unavailable or has changed. Sign in again, then reload this page.";
            return;
        }
        if (event.data.type === "ecpds-assistant-compose-result") {
            if (composeId === null || event.data.id !== composeId) return;
            clearCompose();
            updateButtons();
            status.textContent = event.data.accepted === true ? "Draft ready in the assistant. Review it and select Send."
                : event.data.reason === "draft_not_empty" ? "The assistant already contains a draft. Send or clear it before preparing another question."
                : event.data.reason === "busy" ? "The assistant is answering. Wait for completion or cancel, then try again."
                : "The assistant could not prepare the draft. Check its session and reload if necessary.";
            return;
        }
        if (event.data.type !== "ecpds-assistant-challenge-request"
                || typeof event.data.id !== "string" || !/^[0-9a-f-]{36}$/.test(event.data.id)) return;
        const id = event.data.id;
        let challenge = null;
        if (pending < 4) {
            pending++;
            try {
                const response = await fetch(widget.dataset.challengeUrl, {
                    method: "POST", cache: "no-store", headers: {"X-Requested-With": "XMLHttpRequest"}
                });
                if (response.ok) challenge = (await response.json()).challenge;
            } catch (_) {
                // A failed challenge leaves the assistant disabled.
            } finally { pending--; }
        }
        frame.contentWindow.postMessage({type: "ecpds-assistant-challenge", id, challenge}, origin);
    });
})();
</script>
