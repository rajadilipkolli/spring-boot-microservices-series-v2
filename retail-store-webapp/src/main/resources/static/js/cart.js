const customerDetails = document.getElementById('customer-details').dataset;

document.addEventListener('alpine:init', () => {
    Alpine.data('initData', () => ({
        cart: { items: [], totalAmount: 0 },
        submitting: false,
        idempotencyKey: window.retailUI.generateIdempotencyKey(),
        orderForm: {
            customer: {
                name: customerDetails.name || "Siva",
                email: customerDetails.email || "siva@gmail.com",
                phone: customerDetails.phone || "999999999999"
            },
            deliveryAddress: {
                addressLine1: customerDetails.addressLine1 || "KPHB",
                addressLine2: customerDetails.addressLine2,
                city: customerDetails.city || "Hyderabad",
                state: customerDetails.state || "TS",
                zipCode: customerDetails.zipCode || "500072",
                country: customerDetails.country || "India"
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
        removeCart() {
            deleteCart();
        },
        removeItemFromCart(code) {
            this.updateItemQuantity(code, 0);
        },
        async createOrder() {
            if (this.submitting) {
                return;
            }
            this.submitting = true;
            const order = Object.assign({}, this.orderForm, { items: this.cart.items });
            try {
                const response = await window.retailUI.apiFetch('/api/orders', {
                    method: 'POST',
                    headers: {
                        'Content-Type': 'application/json',
                        'Idempotency-Key': this.idempotencyKey
                    },
                    body: JSON.stringify(order)
                });
                if (!response.ok) {
                    const message = await window.retailUI.parseProblemMessage(
                        response,
                        'Order creation failed'
                    );
                    throw new Error(message);
                }
                const resp = await response.json();
                this.idempotencyKey = window.retailUI.generateIdempotencyKey();
                this.removeCart();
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
