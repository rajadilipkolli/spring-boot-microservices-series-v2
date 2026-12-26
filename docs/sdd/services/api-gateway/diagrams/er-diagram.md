# ER Diagram: API Gateway

**N/A** — `api-gateway` is a stateless reactive gateway and owns no relational database schema or entities.

Redis is used solely for transient token-bucket rate-limiting state on the `/order-service/**` route.
