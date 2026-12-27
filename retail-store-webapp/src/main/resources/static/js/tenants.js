document.addEventListener('DOMContentLoaded', function () {
    const form = document.getElementById('tenantOnboardingForm');
    if (!form) {
        return;
    }

    const alertBox = document.getElementById('tenantAlert');
    const submitBtn = document.getElementById('onboardTenantBtn');
    const tenantIdInput = document.getElementById('tenantId');
    const tenantIdFeedback = document.getElementById('tenantIdFeedback');
    let tenantAvailable = null;
    let checkTimer = null;

    function setFeedback(message, cssClass) {
        if (!tenantIdFeedback) {
            return;
        }
        if (!message) {
            tenantIdFeedback.className = 'small mt-1 d-none';
            tenantIdFeedback.textContent = '';
            return;
        }
        tenantIdFeedback.className = `small mt-1 ${cssClass}`;
        tenantIdFeedback.textContent = message;
    }

    async function checkTenantAvailability() {
        const tenantId = tenantIdInput.value.trim();
        if (!tenantId || !tenantIdInput.checkValidity()) {
            tenantAvailable = null;
            tenantIdInput.classList.remove('is-valid', 'is-invalid');
            setFeedback('', '');
            return;
        }
        setFeedback('Checking availability...', 'text-muted');
        try {
            const response = await window.retailUI.apiFetch(
                `/api/admin/tenants/availability?tenantId=${encodeURIComponent(tenantId)}`
            );
            const body = await response.json().catch(() => ({}));
            if (tenantIdInput.value.trim() !== tenantId) {
                return;
            }
            if (response.ok && body.available === true) {
                tenantAvailable = true;
                tenantIdInput.classList.add('is-valid');
                tenantIdInput.classList.remove('is-invalid');
                setFeedback(body.message || 'Tenant ID is available.', 'text-success');
            } else if (response.ok && body.available === false) {
                tenantAvailable = false;
                tenantIdInput.classList.add('is-invalid');
                tenantIdInput.classList.remove('is-valid');
                setFeedback(body.message || 'Tenant ID is already registered.', 'text-danger');
            } else {
                tenantAvailable = null;
                tenantIdInput.classList.remove('is-valid', 'is-invalid');
                setFeedback('', '');
            }
        } catch (err) {
            tenantAvailable = null;
            tenantIdInput.classList.remove('is-valid', 'is-invalid');
            setFeedback('', '');
        }
    }

    tenantIdInput.addEventListener('input', function () {
        tenantAvailable = null;
        tenantIdInput.classList.remove('is-valid', 'is-invalid');
        clearTimeout(checkTimer);
        checkTimer = setTimeout(checkTenantAvailability, 400);
    });
    tenantIdInput.addEventListener('blur', checkTenantAvailability);

    form.addEventListener('submit', async function (event) {
        event.preventDefault();
        if (tenantAvailable === false) {
            alertBox.className = 'alert alert-danger';
            alertBox.textContent = 'Please choose a different Tenant ID; this one is already registered.';
            tenantIdInput.focus();
            return;
        }

        const payload = {
            tenantId: form.tenantId.value.trim(),
            username: form.username.value.trim(),
            email: form.email.value.trim(),
            firstName: form.firstName.value.trim(),
            lastName: form.lastName.value.trim(),
            password: form.password.value,
            phone: form.phone.value ? Number(form.phone.value) : null,
            addressLine1: form.addressLine1.value.trim(),
            addressLine2: form.addressLine2.value.trim(),
            city: form.city.value.trim(),
            state: form.state.value.trim(),
            zipCode: form.zipCode.value.trim(),
            country: form.country.value.trim(),
            initialBalance: form.initialBalance.value ? Number(form.initialBalance.value) : null
        };

        submitBtn.disabled = true;
        alertBox.className = 'alert d-none';
        try {
            const response = await window.retailUI.apiFetch('/api/admin/tenants', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify(payload)
            });
            const body = await response.json().catch(() => ({}));
            if (response.ok) {
                alertBox.className = 'alert alert-success';
                alertBox.textContent = `Tenant '${body.tenantId}' onboarded successfully (user: ${body.username}, customerId: ${body.customerId}).`;
                form.reset();
                tenantAvailable = null;
                tenantIdInput.classList.remove('is-valid', 'is-invalid');
                setFeedback('', '');
            } else {
                alertBox.className = 'alert alert-danger';
                const errorMessage = Array.isArray(body.errors) && body.errors.length > 0
                    ? body.errors.join('; ')
                    : (body.detail || body.message || `Failed to onboard tenant (HTTP ${response.status}).`);
                alertBox.textContent = errorMessage;
            }
        } catch (err) {
            alertBox.className = 'alert alert-danger';
            alertBox.textContent = 'Network error while onboarding tenant.';
        } finally {
            submitBtn.disabled = false;
        }
    });
});
