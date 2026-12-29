document.addEventListener('alpine:init', () => {
    Alpine.data('initData', () => ({
        limit: 10,
        cursor: null,
        cursorHistory: [],
        loading: false,
        products: {
            data: [],
            hasNext: false,
            nextCursor: null
        },
        /** Loads the initial product page when Alpine initializes this component. */
        init() {
            this.loadProducts();
        },
        async loadProducts(cursor = this.cursor, cursorHistory = this.cursorHistory) {
            if (this.loading) {
                return;
            }
            this.loading = true;
            try {
                const params = new URLSearchParams({ limit: String(this.limit) });
                if (cursor) {
                    params.set('cursor', cursor);
                }
                const response = await window.retailUI.apiFetch(`/api/products?${params.toString()}`);
                if (!response.ok) {
                    const msg = await window.retailUI.parseProblemMessage(response, 'Error loading products');
                    window.retailUI.showToast(msg, 'danger');
                    return;
                }
                const products = await response.json();
                this.cursor = cursor;
                this.cursorHistory = cursorHistory;
                this.products = products;
            } catch (error) {
                console.error('Error loading products:', error);
                window.retailUI.showToast('Error loading products.', 'danger');
            } finally {
                this.loading = false;
            }
        },
        addToCart(product) {
            addProductToCart(product)
        },
        nextPage() {
            if (this.products.hasNext && this.products.nextCursor) {
                return this.loadProducts(this.products.nextCursor, [...this.cursorHistory, this.cursor]);
            }
        },
        previousPage() {
            if (this.cursorHistory.length > 0) {
                return this.loadProducts(this.cursorHistory.at(-1), this.cursorHistory.slice(0, -1));
            }
        },
        firstPage() {
            if (this.cursorHistory.length > 0 || this.cursor !== null) {
                return this.loadProducts(null, []);
            }
        }
    }))
});
