document.addEventListener('DOMContentLoaded', function () {
    const form = document.getElementById('createProductForm');
    if (!form) {
        return;
    }

    form.addEventListener('submit', async function (event) {
        event.preventDefault();
        const alertBox = document.getElementById('createProductAlert');
        const submitBtn = document.getElementById('createProductBtn');
        const csrfInput = form.querySelector('input[type="hidden"]');
        const csrfToken = csrfInput ? csrfInput.value : '';
        const csrfHeaderMeta = document.querySelector('meta[name="_csrf_header"]');
        const csrfHeader = csrfHeaderMeta ? csrfHeaderMeta.getAttribute('content') : 'X-CSRF-TOKEN';

        const rawPrice = form.price.value.trim();
        if (!/^\d+(\.\d+)?$/.test(rawPrice)) {
            alertBox.className = 'alert alert-danger';
            alertBox.textContent = 'Please enter a valid non-negative decimal price.';
            return;
        }

        const payload = {
            productCode: form.productCode.value.trim(),
            productName: form.productName.value.trim(),
            description: form.description.value.trim(),
            imageUrl: form.imageUrl.value.trim() || null,
            price: rawPrice
        };

        submitBtn.disabled = true;
        alertBox.className = 'alert d-none';
        try {
            const response = await fetch('/api/products', {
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
                alertBox.textContent = `Product '${body.productCode || payload.productCode}' created successfully.`;
                form.reset();
            } else {
                alertBox.className = 'alert alert-danger';
                alertBox.textContent = body.detail || body.message || `Failed to create product (HTTP ${response.status}).`;
            }
        } catch (err) {
            alertBox.className = 'alert alert-danger';
            alertBox.textContent = 'Network error while creating product.';
        } finally {
            submitBtn.disabled = false;
        }
    });
});
