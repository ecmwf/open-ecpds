(() => {
    'use strict';
    const modal = document.getElementById('pendingHostPasswordModal');
    const section = modal?.querySelector('[data-approval-section]');
    if (!section) return;
    const field = name => modal.querySelector(`[data-approval-${name}]`);
    const summary = field('summary');
    const host = field('host');
    const fingerprint = field('fingerprint');
    const directory = field('directory');
    const verified = field('verified');
    const submit = field('submit');
    const status = field('status');
    let active;

    function clear() {
        section.hidden = true;
        host.hidden = true;
        summary.textContent = '';
        fingerprint.value = directory.value = '';
        verified.checked = false;
        submit.disabled = true;
        status.textContent = '';
    }

    function render(context, result) {
        context.snapshot = null;
        if (typeof result.address !== 'string' || typeof result.login !== 'string'
            || !Number.isInteger(result.port) || !/^[0-9a-f]{64}$/.test(result.snapshot || '')) throw new Error();
        field('address').textContent = result.address;
        field('port').textContent = String(result.port);
        field('login').textContent = result.login;
        host.hidden = false;
        if (result.available !== true) {
            section.hidden = true;
            summary.textContent = 'Self-service endpoint approval is not available yet. An operator must configure the approved endpoint and existing probe directory. For SFTP, independently verify the SSH fingerprint using a trusted source; do not automatically trust a network-presented fingerprint.';
            return;
        }
        summary.textContent = result.fingerprint == null ? 'No endpoint is approved for the current Host.' : '';
        context.snapshot = result.snapshot;
        field('current').textContent = typeof result.fingerprint === 'string' ? result.fingerprint : 'None';
        directory.value = typeof result.directory === 'string' ? result.directory : '';
        fingerprint.value = '';
        verified.checked = false;
        submit.disabled = false;
        section.hidden = false;
    }

    async function load(context) {
        try {
            const response = await fetch(context.url, { credentials: 'same-origin', cache: 'no-store', redirect: 'error' });
            if (!response.ok) throw new Error();
            const token = response.headers.get('X-ECPDS-Rotation-CSRF');
            const result = await response.json();
            if (active !== context) return;
            if (!token) throw new Error();
            context.csrf = token;
            render(context, result);
        } catch {
            if (active === context) {
                clear();
                summary.textContent = 'Endpoint approval status is unavailable. Self-service approval supports only eligible active SFTP Hosts. Check access and Host configuration, or contact an operator.';
            }
        }
    }

    submit.addEventListener('click', async () => {
        const context = active;
        if (!context || context.busy || !context.snapshot || !context.csrf) return;
        const key = fingerprint.value.trim();
        const dir = directory.value;
        if (!/^SHA256:[A-Za-z0-9+/]{42}[AEIMQUYcgkosw048]$/.test(key)) {
            status.textContent = key === '' ? 'Enter the SSH host-key fingerprint, for example SHA256:AbC…'
                : /^MD5:|^([0-9a-f]{2}:){15}[0-9a-f]{2}$/i.test(key) ? 'MD5 fingerprints are not accepted: enter the SHA-256 fingerprint (SHA256:…).'
                : /\s/.test(key) ? 'Enter only the SHA256:… value, without the key size, host name or key type.'
                : !key.startsWith('SHA256:') ? 'The fingerprint must start with SHA256: followed by 43 characters.'
                : key.endsWith('=') ? 'Remove the trailing = : OpenSSH prints SHA-256 fingerprints without padding.'
                : 'The fingerprint must be SHA256: followed by exactly 43 base64 characters.';
            fingerprint.focus();
            return;
        }
        if (!/^(?:\/[A-Za-z0-9_.-]+)+$/.test(dir)
            || dir.split('/').some(part => part === '.' || part === '..')) {
            status.textContent = 'Enter an absolute, non-root directory using letters, numbers, underscores, hyphens or dots, without dot or dot-dot segments.';
            directory.focus();
            return;
        }
        if (!verified.checked) {
            status.textContent = 'Independently verify the fingerprint and confirm it before approval.';
            verified.focus();
            return;
        }
        context.busy = true;
        submit.disabled = true;
        status.textContent = 'Submitting approval…';
        try {
            const response = await fetch(context.url, {
                method: 'POST', credentials: 'same-origin', cache: 'no-store', redirect: 'error',
                headers: { 'Content-Type': 'application/json', 'X-ECPDS-Rotation-CSRF': context.csrf },
                body: JSON.stringify({ snapshot: context.snapshot, fingerprint: key, directory: dir, verified: true }),
            });
            if (!response.ok) throw new Error();
            const result = await response.json();
            if (active !== context) return;
            render(context, result);
            if (!section.hidden) status.textContent = 'Endpoint approved.';
        } catch {
            if (active === context) {
                clear();
                section.hidden = false;
                status.textContent = 'Approval could not be confirmed. Close and reopen to reload the current Host.';
            }
        } finally {
            context.busy = false;
        }
    });

    modal.addEventListener('show.bs.modal', event => {
        if (modal.dataset.ecpdsConfirmSuspended === 'true') return;
        active = null;
        clear();
        summary.textContent = 'Loading endpoint approval status…';
        const host = event.relatedTarget?.dataset.rotationHost;
        if (!/^[1-9]\d*$/.test(host || '')) return;
        const destination = encodeURIComponent(modal.dataset.destination);
        active = { url: `${modal.dataset.context || ''}/do/transfer/destination/passwordRotationApproval/${destination}/${host}` };
        load(active);
    });
    modal.addEventListener('hide.bs.modal', () => {
        if (modal.dataset.ecpdsConfirmSuspended === 'true') return;
        active = null;
        clear();
    });
})();
