document.addEventListener('DOMContentLoaded', function () {
    const form = document.getElementById('tenantOnboardingForm');
    if (!form) {
        return;
    }

    form.addEventListener('submit', async function (event) {
        event.preventDefault();
        const alertBox = document.getElementById('tenantAlert');
        const submitBtn = document.getElementById('onboardTenantBtn');
        const csrfInput = form.querySelector('input[type="hidden"]');
        const csrfToken = csrfInput ? csrfInput.value : '';
        const csrfHeaderMeta = document.querySelector('meta[name="_csrf_header"]');
        const csrfHeader = csrfHeaderMeta ? csrfHeaderMeta.getAttribute('content') : 'X-CSRF-TOKEN';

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
            const response = await fetch('/api/admin/tenants', {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                    [csrfHeader]: csrfToken
                },
                body: JSON.stringify(payload)
            });
            const body = await response.json().catch(() => ({}));
            if (response.ok) {
                alertBox.className = 'alert alert-success';
                alertBox.textContent = `Tenant '${body.tenantId}' onboarded successfully (user: ${body.username}, customerId: ${body.customerId}).`;
                form.reset();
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
