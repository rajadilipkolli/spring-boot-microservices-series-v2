# Operations Guide: Order Service

- **Service**: `order-service` (`ORD`)
- **Document Status**: `Approved`

## 1. Runtime Coordinates
- **HTTP Port**: `18282` (`server.port`)
- **Context Path**: `/order-service` (`server.servlet.contextPath`)
- **API Base Path**: `/order-service/api/orders`
- **JobRunr Dashboard Port**: `28282` (`jobrunr.dashboard.enabled: true`)
- **Config Server Import**: `optional:configserver:http://${CONFIG_SERVER_USR:dev-usr}:${CONFIG_SERVER_PWD:dev-pass}@${CONFIG_SERVER_HOST:localhost}:${CONFIG_SERVER_PORT:8888}/`

## 2. Database & Role Setup
- Liquibase provisions schema migrations `01`–`10` using the migration user.
- `app_runtime_password` is passed via `spring.liquibase.parameters.app_runtime_password` (`${APP_RUNTIME_PASSWORD:${spring.datasource.password}}`).
- JobRunr schema auto-creation is disabled (`jobrunr.database.skip-create: true`); `10-create-jobrunr-tables.sql` manages JobRunr 9.1.1 tables and grants to `app_runtime`.
- Multitenancy RLS defaults: `app.multitenancy.default-tenant: default`, `app.multitenancy.rls-enabled: true`.

## 3. Background Jobs (JobRunr)
- **Scheduler**: `OrderRetryScheduler#retryNewOrders`
- **Job Name**: `reProcessNewOrders` (`retries = 2`)
- **Recurring ID**: `retry-new-orders` (`cron = "*/1 * * * *"`)
- **Poll Interval**: `10` seconds (`jobrunr.background-job-server.poll-interval-in-seconds: 10`)
- **Metrics**: `jobrunr.background-job-server.metrics.enabled: true`
- **Telemetry**: `jobrunr.miscellaneous.allow-anonymous-data-usage: false`

## 4. Key Metrics & Diagnostics
- `orders_completed` — incremented by `OrderManageService` on `CONFIRMED` updates.
- `orders_failed` — incremented by `OrderManageService` on `REJECTED` or `ROLLBACK` updates.
- Slow SQL queries logged when execution exceeds `250 ms`.
- Kafka Streams state transitions logged in `KafkaStreamsConfig`.
