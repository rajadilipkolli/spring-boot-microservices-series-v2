# Non-Functional Requirements: Retail Store Webapp

- **Service**: `retail-store-webapp` (`WEB`)
- **Document Status**: `Draft`

---

- **WEB-NFR-001 (Security & CSRF)**: Cookie-based CSRF (`CookieCsrfTokenRepository.withHttpOnlyFalse()`) enforced across all mutating endpoints; admin endpoints guarded by `@PreAuthorize("hasRole('ADMIN')")`.
- **WEB-NFR-002 (Content Security Policy)**: `default-src 'self'; script-src 'self' 'unsafe-eval'; style-src 'self' 'unsafe-inline'; img-src 'self' data: https://example.com; connect-src 'self'`.
- **WEB-NFR-003 (Concurrency)**: Java 25 virtual threads enabled (`spring.threads.virtual.enabled=true`).
- **WEB-NFR-004 (Observability)**: OpenTelemetry trace propagation (`traceparent`) via `RestClient` and sanitized logging (`LogSanitizer`).
- **WEB-NFR-005 (Code Quality)**: Spotless Google Java Format (AOSP) and Checkstyle enforced in Maven builds.
