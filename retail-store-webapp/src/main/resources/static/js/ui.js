/**
 * Shared UI helpers for RetailStore Thymeleaf + HTMX + Alpine.js pages.
 * Provides CSRF header injection (for both fetch and HTMX), timeout-bounded fetch,
 * RFC 7807 ProblemDetails parsing, and non-blocking Bootstrap toast notifications.
 */
(function () {
    function getCsrfMeta() {
        const token = document.querySelector('meta[name="_csrf"]')?.getAttribute('content');
        const header = document.querySelector('meta[name="_csrf_header"]')?.getAttribute('content');
        return { token, header };
    }

    function getCsrfHeaders(extraHeaders = {}) {
        const { token, header } = getCsrfMeta();
        const headers = Object.assign({}, extraHeaders);
        if (header && token) {
            headers[header] = token;
        }
        return headers;
    }

    async function parseProblemMessage(response, fallbackMessage = 'Request failed') {
        try {
            const contentType = response.headers.get('content-type') || '';
            if (contentType.includes('json')) {
                const body = await response.json();
                let msg = body.detail || body.message || body.title || fallbackMessage;
                if (typeof msg === 'string' && msg.includes('"detail"')) {
                    const match = msg.match(/"detail"\s*:\s*"([^"]+)"/);
                    if (match && match[1]) {
                        msg = match[1];
                    }
                }
                return msg;
            }
            const text = await response.text();
            if (text && text.length < 300) {
                return text;
            }
        } catch (_) {
            // Fall through to default message
        }
        return `${fallbackMessage} (HTTP ${response.status})`;
    }

    async function apiFetch(url, options = {}) {
        const { timeoutMs = 15000, headers = {}, ...rest } = options;
        const controller = new AbortController();
        const timer = setTimeout(() => controller.abort(), timeoutMs);
        try {
            const response = await fetch(url, {
                ...rest,
                headers: getCsrfHeaders(headers),
                signal: controller.signal
            });
            return response;
        } finally {
            clearTimeout(timer);
        }
    }

    function showToast(message, variant = 'danger', title = '') {
        let container = document.getElementById('retail-toast-container');
        if (!container) {
            container = document.createElement('div');
            container.id = 'retail-toast-container';
            container.className = 'toast-container position-fixed top-0 end-0 p-3';
            container.style.zIndex = '1080';
            document.body.appendChild(container);
        }
        const bgClass = {
            success: 'text-bg-success',
            danger: 'text-bg-danger',
            warning: 'text-bg-warning',
            info: 'text-bg-info'
        }[variant] || 'text-bg-secondary';

        const toastEl = document.createElement('div');
        toastEl.className = `toast align-items-center ${bgClass} border-0`;
        toastEl.style.maxWidth = 'min(420px, 90vw)';
        toastEl.setAttribute('role', 'alert');
        toastEl.setAttribute('aria-live', 'assertive');
        toastEl.setAttribute('aria-atomic', 'true');

        const inner = document.createElement('div');
        inner.className = 'd-flex';
        const body = document.createElement('div');
        body.className = 'toast-body text-break';
        body.textContent = title ? `${title}: ${message}` : message;
        const closeBtn = document.createElement('button');
        closeBtn.type = 'button';
        closeBtn.className = 'btn-close btn-close-white me-2 m-auto';
        closeBtn.setAttribute('data-bs-dismiss', 'toast');
        closeBtn.setAttribute('aria-label', 'Close');

        inner.appendChild(body);
        inner.appendChild(closeBtn);
        toastEl.appendChild(inner);
        container.appendChild(toastEl);

        if (window.bootstrap && window.bootstrap.Toast) {
            const toast = new window.bootstrap.Toast(toastEl, { delay: 5000 });
            toastEl.addEventListener('hidden.bs.toast', () => toastEl.remove());
            toast.show();
        } else {
            setTimeout(() => toastEl.remove(), 5000);
        }
    }

    function generateIdempotencyKey() {
        if (window.crypto && typeof window.crypto.randomUUID === 'function') {
            return window.crypto.randomUUID();
        }
        return 'idem-' + Date.now() + '-' + Math.random().toString(36).slice(2, 10);
    }

    // Automatically attach Spring Security CSRF token to all HTMX requests
    document.addEventListener('htmx:configRequest', (event) => {
        const { token, header } = getCsrfMeta();
        if (header && token) {
            event.detail.headers[header] = token;
        }
    });

    // Surface HTMX request errors via non-blocking toast
    document.addEventListener('htmx:responseError', (event) => {
        const status = event.detail?.xhr?.status;
        showToast(
            status ? `Request failed (HTTP ${status})` : 'Request failed. Please try again.',
            'danger'
        );
    });

    window.retailUI = {
        getCsrfHeaders,
        parseProblemMessage,
        apiFetch,
        showToast,
        generateIdempotencyKey
    };
})();
