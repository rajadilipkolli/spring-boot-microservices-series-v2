document.addEventListener('DOMContentLoaded', function () {
    const searchForm = document.getElementById('userSearchForm');
    const bulkForm = document.getElementById('bulkReassignForm');
    const resultsSection = document.getElementById('searchResultsSection');
    const tableBody = document.getElementById('usersTableBody');
    const selectAllCheckbox = document.getElementById('selectAllUsers');
    const alertBox = document.getElementById('reassignAlert');
    const pagination = document.getElementById('usersPagination');
    const prevPageBtn = document.getElementById('prevUsersPageBtn');
    const nextPageBtn = document.getElementById('nextUsersPageBtn');
    const pageIndicator = document.getElementById('usersPageIndicator');
    const pageSize = 50;
    let currentPage = 0;

    if (!searchForm || !bulkForm) {
        return;
    }

    let searchGeneration = 0;

    function showAlert(type, message) {
        alertBox.className = `alert alert-${type}`;
        alertBox.textContent = message;
    }

    function renderUsers(users, preserveAlert) {
        tableBody.innerHTML = '';
        selectAllCheckbox.checked = false;
        if (!users || users.length === 0) {
            resultsSection.classList.add('d-none');
            if (!preserveAlert) {
                showAlert('warning', 'No users found matching your search.');
            }
            return;
        }
        if (!preserveAlert) {
            alertBox.className = 'alert d-none';
        }
        users.forEach(user => {
            const tr = document.createElement('tr');

            const tdCheck = document.createElement('td');
            const checkbox = document.createElement('input');
            checkbox.type = 'checkbox';
            checkbox.className = 'form-check-input user-select-checkbox';
            checkbox.value = user.username;
            checkbox.setAttribute('aria-label', `Select ${user.username}`);
            tdCheck.appendChild(checkbox);

            const tdUsername = document.createElement('td');
            tdUsername.textContent = user.username || '';

            const tdEmail = document.createElement('td');
            tdEmail.textContent = user.email || '';

            const tdName = document.createElement('td');
            tdName.textContent = [user.firstName, user.lastName].filter(Boolean).join(' ');

            const tdTenant = document.createElement('td');
            tdTenant.textContent = user.tenantId || '(none)';

            tr.append(tdCheck, tdUsername, tdEmail, tdName, tdTenant);
            tableBody.appendChild(tr);
        });
        resultsSection.classList.remove('d-none');
    }

    async function runSearch(preserveAlert, page = currentPage) {
        const currentGeneration = ++searchGeneration;
        const searchBtn = document.getElementById('searchUsersBtn');
        const query = document.getElementById('userSearchQuery').value.trim();

        const requestedPage = Math.max(0, page);
        searchBtn.disabled = true;
        try {
            const response = await fetch(`/api/admin/tenants/users?query=${encodeURIComponent(query)}&page=${requestedPage}&size=${pageSize}`);
            const body = await response.json().catch(() => null);
            if (currentGeneration !== searchGeneration) {
                return;
            }
            if (response.ok && Array.isArray(body)) {
                renderUsers(body, preserveAlert);
                currentPage = requestedPage;
                pagination.classList.toggle('d-none', currentPage === 0 && body.length === 0);
                if (pageIndicator) {
                    pageIndicator.textContent = `Page ${currentPage + 1}`;
                }
                if (prevPageBtn) {
                    prevPageBtn.disabled = currentPage === 0;
                }
                if (nextPageBtn) {
                    nextPageBtn.disabled = body.length < pageSize;
                }
            } else {
                showAlert('danger', body?.detail || body?.message || `Failed to search users (HTTP ${response.status}).`);
            }
        } catch (err) {
            if (currentGeneration !== searchGeneration) {
                return;
            }
            showAlert('danger', 'Network error while searching users.');
        } finally {
            if (currentGeneration === searchGeneration) {
                searchBtn.disabled = false;
            }
        }
    }

    searchForm.addEventListener('submit', function (event) {
        event.preventDefault();
        runSearch(false, 0);
    });

    if (prevPageBtn) {
        prevPageBtn.addEventListener('click', function () {
            if (currentPage > 0) {
                runSearch(false, currentPage - 1);
            }
        });
    }

    if (nextPageBtn) {
        nextPageBtn.addEventListener('click', function () {
            runSearch(false, currentPage + 1);
        });
    }

    selectAllCheckbox.addEventListener('change', function () {
        const checkboxes = tableBody.querySelectorAll('.user-select-checkbox');
        checkboxes.forEach(cb => {
            cb.checked = selectAllCheckbox.checked;
        });
    });

    bulkForm.addEventListener('submit', async function (event) {
        event.preventDefault();
        const selectedUsernames = Array.from(tableBody.querySelectorAll('.user-select-checkbox:checked'))
            .map(cb => cb.value);
        if (selectedUsernames.length === 0) {
            showAlert('warning', 'Please select at least one user.');
            return;
        }

        const submitBtn = document.getElementById('reassignUsersBtn');
        const csrfInput = bulkForm.querySelector('input[type="hidden"]');
        const csrfToken = csrfInput ? csrfInput.value : '';
        const csrfHeaderMeta = document.querySelector('meta[name="_csrf_header"]');
        const csrfHeader = csrfHeaderMeta ? csrfHeaderMeta.getAttribute('content') : 'X-CSRF-TOKEN';
        const tenantId = document.getElementById('newTenantId').value.trim();

        submitBtn.disabled = true;
        try {
            const response = await fetch('/api/admin/tenants/users', {
                method: 'PUT',
                headers: {
                    'Content-Type': 'application/json',
                    [csrfHeader]: csrfToken
                },
                body: JSON.stringify({ usernames: selectedUsernames, tenantId })
            });
            const body = await response.json().catch(() => ({}));
            if (response.ok) {
                showAlert('success', body.message || `Updated ${selectedUsernames.length} user(s) to tenant '${tenantId}'.`);
                runSearch(true);
            } else {
                showAlert('danger', body.detail || body.message || `Failed to reassign users (HTTP ${response.status}).`);
            }
        } catch (err) {
            showAlert('danger', 'Network error while reassigning users.');
        } finally {
            submitBtn.disabled = false;
        }
    });
});
