document.addEventListener('alpine:init', () => {
    const TERMINAL_STATUSES = new Set(['CONFIRMED', 'REJECTED', 'ROLLBACK', 'CANCELLED']);

    Alpine.data('initData', (orderNumber) => ({
        orderNumber: orderNumber,
        streaming: false,
        streamFailed: false,
        receivedStreamUpdate: false,
        eventSource: null,
        orderDetails: {
            items: [],
            customer: {},
            deliveryAddress: {}
        },
        init() {
            this.getOrderDetails(this.orderNumber);
            this.startStatusStream(this.orderNumber);
            window.addEventListener('beforeunload', () => this.stopStatusStream());
        },
        async getOrderDetails(orderNumber) {
            try {
                const response = await window.retailUI.apiFetch('/api/orders/' + encodeURIComponent(orderNumber));
                if (response.ok) {
                    const data = await response.json();
                    if (!this.receivedStreamUpdate) {
                        this.orderDetails = data;
                    }
                }
            } catch (err) {
                console.error('Failed to load order details:', err);
            }
        },
        startStatusStream(orderNumber) {
            if (this.eventSource || typeof window.EventSource !== 'function') {
                return;
            }
            this.streamFailed = false;
            this.streaming = true;
            const source = new EventSource('/api/orders/' + encodeURIComponent(orderNumber) + '/status-stream');
            this.eventSource = source;
            source.addEventListener('order-status', (event) => {
                try {
                    const data = JSON.parse(event.data);
                    this.receivedStreamUpdate = true;
                    this.orderDetails = data;
                    const status = (data.status || '').toUpperCase();
                    if (TERMINAL_STATUSES.has(status)) {
                        this.stopStatusStream();
                    }
                } catch (err) {
                    console.error('Failed to parse order status SSE payload:', err);
                }
            });
            source.onerror = () => {
                if (this.eventSource === source && source.readyState === EventSource.CLOSED) {
                    this.stopStatusStream();
                    this.streamFailed = true;
                }
            };
        },
        stopStatusStream() {
            this.streaming = false;
            if (this.eventSource) {
                this.eventSource.close();
                this.eventSource = null;
            }
        },
        statusBadgeClass() {
            const status = (this.orderDetails.status || '').toUpperCase();
            if (status === 'CONFIRMED') return 'text-bg-success';
            if (status === 'REJECTED' || status === 'ROLLBACK' || status === 'CANCELLED') return 'text-bg-danger';
            if (status === 'ACCEPT' || status === 'NEW') return 'text-bg-info';
            return 'text-bg-secondary';
        },
        progressPercent() {
            const status = (this.orderDetails.status || '').toUpperCase();
            if (status === 'CONFIRMED') return 100;
            if (status === 'REJECTED' || status === 'ROLLBACK' || status === 'CANCELLED') return 100;
            if (status === 'ACCEPT') return 66;
            if (status === 'NEW') return 33;
            return 10;
        },
        progressBarClass() {
            const status = (this.orderDetails.status || '').toUpperCase();
            if (status === 'CONFIRMED') return 'bg-success';
            if (status === 'REJECTED' || status === 'ROLLBACK' || status === 'CANCELLED') return 'bg-danger';
            return 'bg-info progress-bar-striped progress-bar-animated';
        },
        progressLabel() {
            const status = (this.orderDetails.status || '').toUpperCase();
            if (status === 'CONFIRMED') return 'Confirmed';
            if (status === 'REJECTED' || status === 'ROLLBACK' || status === 'CANCELLED') return status;
            if (status === 'ACCEPT') return 'Processing Payment & Inventory';
            if (status === 'NEW') return 'Order Created';
            return 'Loading...';
        }
    }));
});
