# Open Questions & Known Risks: Playwright E2E Suite

- **Module**: `playwright-tests` (`PW`)
- **Document Status**: `Draft`

---

- **PW-Q-001 (Test Data Cleanup)**: Each run creates timestamped users (`pwuser*`, `pwadmin*`), tenants (`pw-tenant-*`), and products (`PW-*`) in Keycloak and PostgreSQL without automated post-test teardown. Add cleanup hooks if long-lived environments are targeted.
- **PW-Q-002 (Reassigning Nonexistent User `404` & Partial Bulk `207`)**: Add direct UI/API specs covering `PUT /api/admin/tenants/users/missing-user` (`404`) and mixed valid/invalid bulk reassignment (`207`).
- **PW-Q-003 (Assert Untransferred Data Notice & Alert Preservation)**: Assert that the success banner containing `"Users must re-login"` and the untransferred-data warning remain visible after the post-PUT table refresh.
- **PW-Q-004 (Lockfile)**: Commit `playwright-tests/package-lock.json` after the first `npm install` so `npm ci` works reliably in GitHub Actions and CircleCI.
