"use strict";
(() => {
    const byId = id => document.getElementById(id);
    const embedded = true;
    let csrf = "", conversationId = "", controller, authenticated = false, historyTurns = 6, monitorOrigin = "", mode = "operational";
    let bound = false, bindingState = null;
    if (embedded) {
        window.addEventListener("message", event => {
            if (!monitorOrigin || event.source !== window.parent || event.origin !== monitorOrigin
                    || !event.data || event.data.type !== "ecpds-assistant-compose"
                    || typeof event.data.id !== "string" || event.data.id.length !== 36
                    || !/^[0-9a-f-]{36}$/.test(event.data.id)) return;
            const {id, text} = event.data;
            let reason;
            if (typeof text !== "string" || !text.trim() || text.length > 2048) reason = "invalid";
            else if (!authenticated || !bound) reason = "unavailable";
            else if (controller) reason = "busy";
            else if (byId("message").value.trim()) reason = "draft_not_empty";
            else {
                byId("message").value = text;
                byId("message").focus();
                reason = "ready";
            }
            window.parent.postMessage({type: "ecpds-assistant-compose-result", id,
                accepted: reason === "ready", reason}, monitorOrigin);
        });
    }
    function setBinding(ready) {
        bound = ready;
        if (embedded && monitorOrigin && bindingState !== ready) {
            bindingState = ready;
            window.parent.postMessage({type: ready ? "ecpds-assistant-ready" : "ecpds-assistant-unavailable"}, monitorOrigin);
        }
    }
    function bindingError(message) {
        const error = new Error(message);
        error.name = "EmbedSessionError";
        return error;
    }
    function challenge() {
        return new Promise((resolve, reject) => {
            const id = crypto.randomUUID();
            const timeout = setTimeout(() => { window.removeEventListener("message", receive); reject(bindingError("Monitor session unavailable. Sign in and reload the Monitor page.")); }, 5000);
            function receive(event) {
                if (event.source !== window.parent || event.origin !== monitorOrigin
                        || !event.data || event.data.type !== "ecpds-assistant-challenge" || event.data.id !== id) return;
                clearTimeout(timeout); window.removeEventListener("message", receive);
                if (typeof event.data.challenge !== "string") reject(bindingError("Monitor session changed. Sign in again and reload."));
                else resolve(event.data.challenge);
            }
            window.addEventListener("message", receive);
            window.parent.postMessage({type: "ecpds-assistant-challenge-request", id}, monitorOrigin);
        });
    }
    function status(text) { byId("status").textContent = text; }
    function invalidateEmbedding(message) {
        authenticated = false;
        setBinding(false);
        if (controller) controller.abort();
        conversationId = "";
        byId("messages").replaceChildren();
        byId("new").hidden = true;
        byId("identity").hidden = true;
        controls(false);
        status(message);
    }
    function controls(busy) {
        byId("send").disabled = busy || !authenticated;
        byId("message").disabled = busy || !authenticated;
        byId("cancel").hidden = !busy;
        byId("new").disabled = busy;
    }
    function entry(label) {
        const article = document.createElement("article");
        const heading = document.createElement("strong");
        heading.textContent = label;
        const content = document.createElement("p");
        article.append(heading, content);
        byId("messages").append(article);
        while (byId("messages").children.length > historyTurns * 2)
            byId("messages").firstElementChild.remove();
        return {article, content};
    }
    async function identity() {
        if (window.parent === window) {
            status("Open the assistant from the Monitor.");
            return;
        }
        let info;
        try {
            const config = await fetch("/api/embed/config", {cache: "no-store"});
            if (!config.ok) throw bindingError("Assistant unavailable. Reload to try again.");
            monitorOrigin = (await config.json()).monitorUrl;
            const response = await fetch("/api/embed/session", {
                cache: "no-store", headers: {"X-ECPDS-Embed-Challenge": await challenge()}
            });
            if (!response.ok) throw bindingError(response.status === 401 || response.status === 403
                ? "Monitor session changed. Sign in again and reload."
                : "Assistant unavailable. Reload to try again.");
            info = await response.json();
        } catch (error) {
            invalidateEmbedding(error.message); return;
        }
        authenticated = true;
        byId("new").hidden = false;
        byId("identity").hidden = false;
        monitorOrigin = info.monitorUrl;
        {
            csrf = info.csrf;
            historyTurns = info.historyTurns;
            mode = info.mode === "knowledge" ? "knowledge" : "operational";
            if (mode === "knowledge") {
                byId("description").textContent = "Read-only documentation search.";
                byId("notice").textContent = "Documentation and source are untrusted reference text. Check the file and section of each result. No model is used.";
                byId("message").placeholder = "Search documentation for: <query>";
            } else {
                byId("description").textContent = "Read-only OpenECPDS observations, with model-generated interpretation.";
                byId("notice").textContent = "Questions and permitted tool results are sent to the approved model endpoint. Verify the evidence. This assistant cannot change transfers or destinations. Conversations remain in memory until authorization expires.";
                byId("message").placeholder = "What is the status of destination example-destination?";
            }
            byId("identity").textContent = "Signed in as " + info.subject;
            status(mode === "knowledge" ? "Ready. Search documentation for: <query> or Search source for: <query>" : "Ready. Use an exact destination identifier.");
        }
        controls(false);
        setBinding(authenticated);
    }
    byId("new").addEventListener("click", () => {
        conversationId = ""; byId("messages").replaceChildren(); byId("message").focus();
    });
    byId("cancel").addEventListener("click", () => { if (controller) controller.abort(); });
    byId("chat").addEventListener("submit", async event => {
        event.preventDefault();
        const message = byId("message").value.trim();
        if (!message || controller || !authenticated) return;
        entry("You").content.textContent = message;
        const answer = entry("Assistant");
        controller = new AbortController();
        controls(true); status(mode === "knowledge" ? "Searching authorized reference material..." : "Reading authorized operational evidence...");
        let completed = false;
        try {
            const headers = {"Content-Type": "application/json", "X-ECPDS-CSRF": csrf};
            const response = await fetch("/api/embed/chat", {
                method: "POST", signal: controller.signal,
                headers,
                body: JSON.stringify({message, conversationId})
            });
            if (!response.ok) {
                if (response.status === 401 || embedded && response.status === 403) {
                    throw bindingError("Authorization or Monitor session changed. Sign in again and reload.");
                }
                throw new Error(response.status === 401 || embedded && response.status === 403 ? "Authorization or Monitor session changed. Sign in again and reload."
                    : response.status === 429 ? "Request quota reached. Please wait."
                    : "Reply unavailable (HTTP " + response.status + ").");
            }
            const reader = response.body.getReader(), decoder = new TextDecoder();
            let buffer = "", total = 0;
            function receive(frame) {
                const lines = frame.split("\n");
                const kind = lines.find(line => line.startsWith("event: "));
                const data = lines.find(line => line.startsWith("data: "));
                if (!kind || !data) return;
                const value = JSON.parse(data.slice(6));
                switch (kind.slice(7)) {
                case "start": break;
                case "delta": answer.content.textContent += value.text || ""; break;
                case "tool": status("Reading an authorized observation..."); break;
                case "done":
                    completed = true;
                    conversationId = value.conversationId;
                    answer.content.textContent = value.answer;
                    for (const evidence of value.evidence || []) {
                        const details = document.createElement("details");
                        const summary = document.createElement("summary");
                        summary.textContent = "Evidence: " + evidence.tool;
                        const content = document.createElement("pre");
                        content.textContent = JSON.stringify(evidence.observation, null, 2);
                        details.append(summary, content);
                        if (evidence.link) {
                            const url = new URL(evidence.link);
                            if (url.origin === monitorOrigin && url.pathname.startsWith("/do/transfer/destination/")) {
                                const link = document.createElement("a");
                                link.href = url.href; link.textContent = "Open destination in Monitor";
                                link.target = "_blank"; link.rel = "noopener noreferrer";
                                details.append(link);
                            }
                        }
                        answer.article.append(details);
                    }
                    status((value.evidence || []).length
                        ? "Reply complete. Check the evidence and observation time."
                        : "Reply complete. No authorized observation was returned.");
                    byId("message").value = "";
                    break;
                case "error": throw new Error("Reply unavailable. Reference: " + value.correlationId);
                }
            }
            while (true) {
                const {value, done} = await reader.read();
                if (done) break;
                total += value.byteLength;
                if (total > 524288) throw new Error("Reply exceeded its display limit.");
                buffer += decoder.decode(value, {stream: true}).replace(/\r\n/g, "\n");
                let index;
                while ((index = buffer.indexOf("\n\n")) >= 0) {
                    receive(buffer.slice(0, index)); buffer = buffer.slice(index + 2);
                }
            }
            if (!completed) throw new Error("Reply ended without a complete result.");
        } catch (error) {
            controller.abort();
            if (embedded && error.name === "EmbedSessionError")
                invalidateEmbedding(error.message);
            else if (!embedded || authenticated)
                status(error.name === "AbortError" ? "Reply cancelled." : error.message);
            if (!completed && !answer.content.textContent)
                answer.content.textContent = "No complete operational answer was produced.";
        } finally {
            controller = null; controls(false);
        }
    });
    let checking = false;
    if (embedded) setInterval(async () => {
        if (!embedded || !authenticated || !bound || checking) return;
        checking = true;
        try {
            const response = await fetch("/api/embed/session", {
                cache: "no-store", headers: {"X-ECPDS-Embed-Challenge": await challenge()}
            });
            if (!response.ok) throw bindingError(response.status === 401 || response.status === 403
                ? "Monitor session changed. Sign in again and reload."
                : "Assistant unavailable. Reload to try again.");
        } catch (error) {
            invalidateEmbedding(error.name === "EmbedSessionError" ? error.message
                : "Monitor session unavailable. Sign in and reload the Monitor page.");
        } finally { checking = false; }
    }, 5000);
    identity().catch(() => status("Assistant unavailable. Reload to try again."));
})();
