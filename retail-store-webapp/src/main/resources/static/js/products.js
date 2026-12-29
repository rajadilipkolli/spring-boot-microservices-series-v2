document.addEventListener('alpine:init', () => {
    Alpine.data('initData', () => ({
        limit: 10,
        cursor: null,
        cursorHistory: [],
        products: {
            data: [],
            hasNext: false,
            nextCursor: null
        },
        /** Loads the initial product page when Alpine initializes this component. */
        init() {
            this.loadProducts();
        },
        async loadProducts() {
            try {
                const params = new URLSearchParams({ limit: String(this.limit) });
                if (this.cursor) {
                    params.set('cursor', this.cursor);
                }
                const response = await window.retailUI.apiFetch(`/api/products?${params.toString()}`);
                if (!response.ok) {
                    const msg = await window.retailUI.parseProblemMessage(response, 'Error loading products');
                    window.retailUI.showToast(msg, 'danger');
                    return;
                }
                this.products = await response.json();
            } catch (error) {
                console.error('Error loading products:', error);
                window.retailUI.showToast('Error loading products.', 'danger');
            }
        },
        addToCart(product) {
            addProductToCart(product)
        },
        nextPage() {
            if (this.products.hasNext && this.products.nextCursor) {
                this.cursorHistory.push(this.cursor);
                this.cursor = this.products.nextCursor;
                this.loadProducts();
            }
        },
        previousPage() {
            if (this.cursorHistory.length > 0) {
                this.cursor = this.cursorHistory.pop();
                this.loadProducts();
            }
        },
        firstPage() {
            if (this.cursorHistory.length > 0 || this.cursor !== null) {
                this.cursorHistory = [];
                this.cursor = null;
                this.loadProducts();
            }
        }
    }))
});
