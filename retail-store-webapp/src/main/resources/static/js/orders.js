document.addEventListener('alpine:init', () => {
    Alpine.data('initData', () => ({
        orders: [],
        /** Loads the initial orders when Alpine initializes this component. */
        init() {
            this.loadOrders();
        },
        async loadOrders() {
            try {
                const response = await window.retailUI.apiFetch('/api/orders');
                if (!response.ok) {
                    const msg = await window.retailUI.parseProblemMessage(response, 'Failed to load orders');
                    window.retailUI.showToast(msg, 'danger');
                    return;
                }
                this.orders = await response.json();
            } catch (err) {
                console.error('Error loading orders:', err);
                window.retailUI.showToast('Failed to load orders.', 'danger');
            }
        },
    }))
});
