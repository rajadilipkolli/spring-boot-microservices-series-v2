document.addEventListener('alpine:init', () => {
    Alpine.data('initData', (pageNo) => ({
        pageNo: pageNo,
        catalogs: {
            data: []
        },
        init() {
            this.loadInventories(this.pageNo);
        },
        async loadInventories(pageNo) {
            try {
                const response = await window.retailUI.apiFetch('/api/inventory?page=' + encodeURIComponent(pageNo));
                if (!response.ok) {
                    const msg = await window.retailUI.parseProblemMessage(response, 'Failed to load inventory');
                    window.retailUI.showToast(msg, 'danger');
                    return;
                }
                this.catalogs = await response.json();
            } catch (err) {
                console.error('Error loading inventory:', err);
                window.retailUI.showToast('Failed to load inventory.', 'danger');
            }
        },
        async updateInventory(inventory) {
            const inventoryForm = Object.assign({}, this.inventory);
            try {
                const response = await window.retailUI.apiFetch('/inventory', {
                    method: 'PUT',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify(inventoryForm)
                });
                if (response.ok) {
                    window.retailUI.showToast('Inventory updated successfully', 'success');
                } else if (response.status === 404) {
                    window.retailUI.showToast('Inventory item not found.', 'danger');
                } else if (response.status === 500) {
                    window.retailUI.showToast('Server error, please try again later.', 'danger');
                } else {
                    const msg = await window.retailUI.parseProblemMessage(
                        response,
                        'Failed to update inventory. Please check your input and try again.'
                    );
                    window.retailUI.showToast(msg, 'danger');
                }
            } catch (err) {
                console.error('Inventory Update Error:', err);
                window.retailUI.showToast(
                    'Failed to update inventory. Please check your input and try again.',
                    'danger'
                );
            }
        }
    }))
});
