# MDC (Mapped Diagnostic Context)

Request tracing with MDC. Part of the `logging-patterns` skill.

## MDC (Mapped Diagnostic Context)

MDC attaches context (request ID, user ID) to every log line in the current thread automatically.

### Request Filter for Correlation IDs

```java
@Component
// Spring Boot 4.0 registers the server observation filter at HIGHEST_PRECEDENCE + 1.
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class MdcFilter implements Filter {

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        try {
            HttpServletRequest httpRequest = (HttpServletRequest) request;
            String requestId = httpRequest.getHeader("X-Request-Id");
            if (requestId == null || requestId.isBlank()) {
                // Reuse the propagated traceId when present; avoid minting a new ID per service.
                requestId = MDC.get("traceId");
            }
            if (requestId == null || requestId.isBlank()) {
                requestId = UUID.randomUUID().toString();
            }
            MDC.put("requestId", requestId);
            MDC.put("clientIp", httpRequest.getRemoteAddr());

            chain.doFilter(request, response);
        } finally {
            MDC.remove("requestId");
            MDC.remove("clientIp");
        }
    }
}
```

### MDC in Service Layer

```java
@Service
public class OrderService {
    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    public Order createOrder(OrderCreateRequest request) {
        String prevUserId = MDC.get("userId");
        String prevOrderId = MDC.get("orderId");
        MDC.put("userId", request.userId());
        MDC.put("orderId", String.valueOf(request.orderId()));
        try {
            log.info("Creating order");
            // All subsequent log lines in this thread automatically include userId and orderId

            return processOrder(request);
        } finally {
            if (prevUserId == null) {
                MDC.remove("userId");
            } else {
                MDC.put("userId", prevUserId);
            }
            if (prevOrderId == null) {
                MDC.remove("orderId");
            } else {
                MDC.put("orderId", prevOrderId);
            }
        }
    }
}
```

### MDC with Virtual Threads

Virtual threads don't inherit MDC from parent threads. Use `TaskDecorator` to propagate:

```java
@Configuration
public class AsyncConfig {

    @Bean
    public TaskDecorator mdcTaskDecorator() {
        return runnable -> {
            Map<String, String> context = MDC.getCopyOfContextMap();
            return () -> {
                Map<String, String> previous = MDC.getCopyOfContextMap();
                if (context != null) {
                    MDC.setContextMap(context);
                } else {
                    MDC.clear();
                }
                try {
                    runnable.run();
                } finally {
                    if (previous != null) {
                        MDC.setContextMap(previous);
                    } else {
                        MDC.clear();
                    }
                }
            };
        };
    }
}
```

A `TaskDecorator` bean is **not** automatically wired into every Spring-managed executor. Spring Boot auto-configures it only for the default `applicationTaskExecutor` (used by `@Async` when no custom executor overrides it). For any custom `ThreadPoolTaskExecutor`, apply it explicitly with `executor.setTaskDecorator(mdcTaskDecorator())`. `CompletableFuture.supplyAsync(...)` without an executor runs on the common pool and loses MDC - always pass a decorated executor.

---
