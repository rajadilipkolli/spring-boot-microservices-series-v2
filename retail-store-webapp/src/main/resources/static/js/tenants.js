document.addEventListener('DOMContentLoaded', function () {
    const form = document.getElementById('tenantOnboardingForm');
    if (!form) {
        return;
    }

    const alertBox = document.getElementById('tenantAlert');
    const submitBtn = document.getElementById('onboardTenantBtn');
    const tenantIdInput = document.getElementById('tenantId');
    const tenantIdFeedback = document.getElementById('tenantIdFeedback');
    let availabilityGeneration = 0;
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
        const generation = ++availabilityGeneration;
        const tenantId = tenantIdInput.value.trim();
        if (!tenantId || !tenantIdInput.checkValidity()) {
            tenantIdInput.classList.remove('is-valid');
            setFeedback('', '');
            return;
        }
        setFeedback('Checking availability...', 'text-muted');
        try {
            const response = await window.retailUI.apiFetch(
                `/api/admin/tenants/availability?tenantId=${encodeURIComponent(tenantId)}`
            );
            const body = await response.json().catch(() => ({}));
            if (generation !== availabilityGeneration || tenantIdInput.value.trim() !== tenantId) {
                return;
            }
            if (response.ok && body.available === true) {
                tenantIdInput.classList.add('is-valid');
                setFeedback(body.message || 'Tenant ID is available.', 'text-success');
            } else if (response.ok && body.available === false) {
                tenantIdInput.classList.remove('is-valid');
                setFeedback(`${body.message || 'Tenant ID is already registered.'} To resume onboarding, use the original username.`, 'text-warning');
            } else {
                tenantIdInput.classList.remove('is-valid');
                setFeedback('', '');
            }
        } catch (err) {
            if (generation !== availabilityGeneration || tenantIdInput.value.trim() !== tenantId) {
                return;
            }
            tenantIdInput.classList.remove('is-valid');
            setFeedback('', '');
        }
    }

    tenantIdInput.addEventListener('input', function () {
        availabilityGeneration++;
        setFeedback('', '');
        tenantIdInput.classList.remove('is-valid');
        clearTimeout(checkTimer);
        checkTimer = setTimeout(checkTenantAvailability, 400);
    });
    tenantIdInput.addEventListener('blur', checkTenantAvailability);

    form.addEventListener('submit', async function (event) {
        event.preventDefault();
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
                body: JSON.stringify(payload),
                timeoutMs: 60000
            });
            const body = await response.json().catch(() => ({}));
            if (response.ok) {
                alertBox.className = 'alert alert-success';
                alertBox.textContent = `Tenant '${body.tenantId}' onboarded successfully (user: ${body.username}, customerId: ${body.customerId}).`;
                form.reset();
                availabilityGeneration++;
                clearTimeout(checkTimer);
                tenantIdInput.classList.remove('is-valid');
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
