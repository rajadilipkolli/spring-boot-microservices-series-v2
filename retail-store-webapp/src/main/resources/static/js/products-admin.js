// Normalize to cents as text so the full ProductRequest precision survives JSON serialization.
function serializeProductPrice(value) {
    const match = /^(\d*)(?:\.(\d+))?(?:e([+-]?\d+))?$/i.exec(value);
    if (!match) {
        return null;
    }

    const [, whole, fraction = '', exponent = '0'] = match;
    const digits = (whole + fraction).replace(/^0+/, '');
    const significantDigits = digits.replace(/0+$/, '');
    const zerosToAppend = Number(exponent) - fraction.length + 2 + digits.length - significantDigits.length;
    if (!significantDigits || !Number.isSafeInteger(zerosToAppend) || zerosToAppend < 0 ||
            significantDigits.length + zerosToAppend > 19) {
        return null;
    }

    const cents = significantDigits.padEnd(significantDigits.length + zerosToAppend, '0').padStart(3, '0');
    return `${cents.slice(0, -2)}.${cents.slice(-2)}`;
}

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

        const price = serializeProductPrice(form.price.value);
        if (price === null) {
            alertBox.className = 'alert alert-danger';
            alertBox.textContent = 'Enter a positive price with up to 17 digits before the decimal and 2 after it.';
            return;
        }

        const payload = {
            productCode: form.productCode.value.trim(),
            productName: form.productName.value.trim(),
            description: form.description.value.trim(),
            imageUrl: form.imageUrl.value.trim() || null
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
                // Append the validated price as a JSON number without converting it to Number.
                body: `${JSON.stringify(payload).slice(0, -1)},"price":${price}}`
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
