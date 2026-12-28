const customerDetails = document.getElementById('customer-details').dataset;

document.addEventListener('alpine:init', () => {
    Alpine.data('initData', () => ({
        cart: { items: [], totalAmount: 0 },
        submitting: false,
        pendingCheckout: null,
        orderForm: {
            customer: {
                name: customerDetails.name || '',
                email: customerDetails.email || '',
                phone: customerDetails.phone || ''
            },
            deliveryAddress: {
                addressLine1: customerDetails.addressLine1 || '',
                addressLine2: customerDetails.addressLine2 || '',
                city: customerDetails.city || '',
                state: customerDetails.state || '',
                zipCode: customerDetails.zipCode || '',
                country: customerDetails.country || ''
            }
        },

        init() {
            fetchCart().then(cart => {
                this.cart = cart;
                localCachedCart = cart;
            });
            document.addEventListener('cart-updated', (event) => {
                this.cart = event.detail;
            });
        },
        loadCart() {
            this.cart = getCart();
            this.cart.totalAmount = getCartTotal();
        },
        updateItemQuantity(code, quantity) {
            updateProductQuantity(code, quantity);
            this.loadCart();
        },
        removeCart(revision) {
            return deleteCart(revision);
        },
        removeItemFromCart(code) {
            this.updateItemQuantity(code, 0);
        },
        checkoutBody() {
            return JSON.stringify({ ...this.orderForm, items: this.cart.items });
        },
        createOrder() {
            const body = this.checkoutBody();
            if (this.pendingCheckout && this.pendingCheckout.body !== body) {
                window.retailUI.showToast('Retry the last submission before placing an edited order.', 'warning');
                return;
            }
            this.pendingCheckout ??= Object.freeze({
                key: window.retailUI.generateIdempotencyKey(),
                body,
                revision: this.cart.revision
            });
            return this.retryCheckout();
        },
        async retryCheckout() {
            if (this.submitting || !this.pendingCheckout) {
                return;
            }
            this.submitting = true;
            const { key, body, revision } = this.pendingCheckout;
            try {
                const response = await window.retailUI.apiFetch('/api/orders', {
                    method: 'POST',
                    headers: {
                        'Content-Type': 'application/json',
                        'Idempotency-Key': key
                    },
                    body
                });
                if (!response.ok) {
                    if (response.status === 400) {
                        const problem = await response.clone().json().catch(() => ({}));
                        if (problem?.type === 'https://api.retailstore.com/errors/validation') {
                            this.pendingCheckout = null;
                        }
                    }
                    const message = await window.retailUI.parseProblemMessage(
                        response,
                        'Order creation failed'
                    );
                    throw new Error(message);
                }
                const resp = await response.json();
                if (!resp.orderId) {
                    throw new Error('Order confirmation was incomplete. Retry the last submission.');
                }
                this.pendingCheckout = null;
                if (revision && this.cart.revision === revision && this.checkoutBody() === body) {
                    await this.removeCart(revision);
                }
                window.location = '/orders/' + resp.orderId;
            } catch (err) {
                console.error('Order Creation Error:', err);
                window.retailUI.showToast(
                    err?.message || 'Order creation failed. Please try again.',
                    'danger',
                    'Order Error'
                );
            } finally {
                this.submitting = false;
            }
        },
    }))
});
