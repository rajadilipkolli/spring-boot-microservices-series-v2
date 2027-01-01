# Agent Configuration & Skills

Welcome, Agent. This file serves as your primary entry point for understanding the architecture and development standards of the **Spring Boot Microservices Series V2** project.

## 🏗️ Project Architecture
This is a microservices-based system built with:
- **Core**: Java 25, Spring Boot 4.2.1, Spring Cloud 2026.0.1.
- **Service Mesh**: Eureka (Discovery), Config Server (Centralized Config), Spring Cloud Gateway (API Gateway).
- **Persistence**: PostgreSQL managed by Liquibase.
- **Messaging**: Apache Kafka for event-driven communication.
- **Observability**: Prometheus, Grafana, OpenTelemetry, and Micrometer.

## 📜 Development Skills & Playbooks
To ensure consistency and follow project-specific standards, specialized playbooks are stored in the `.ai/skills/` directory. **Always refer to these files before performing the following tasks:**

1.  **Native Hints**: [implement_native_hints.skill.md](./.ai/skills/implement_native_hints.skill.md) – How to register reflection/proxy hints for GraalVM.
2.  **New Microservice**: [add_new_microservice.skill.md](./.ai/skills/add_new_microservice.skill.md) – Step-by-step scaffolding of a new service.
3.  **Architecture**: [solve_modulith_violations.skill.md](./.ai/skills/solve_modulith_violations.skill.md) – Resolving Spring Modulith violations.
4.  **Database**: [manage_database_migration.skill.md](./.ai/skills/manage_database_migration.skill.md) – Using Liquibase across XML/YAML/JSON formats.
5.  **Kubernetes Deployment**: [add_kubernetes_deployment.skill.md](./.ai/skills/add_kubernetes_deployment.skill.md) – Deploying and validating the stack on Kind with the CI overlay.

## 🛠️ Global Constraints
- **Formatting**: Use Google Java Format (AOSP style) enforced by Spotless.
- **Linting**: Checkstyle must pass on every build.
- **Testing**: Use Testcontainers for integration tests; verify with `./mvnw verify` (Mac/Linux) or `mvnw.cmd verify` (Windows).
- **Modularity**: Respect package-private visibility where required by Spring Modulith.
- **Imports**: Prefer imports over fully qualified class names (FQCNs) in Java code.

## 📋 Specification-Driven Development (SDD)
- **Specification First**: Before modifying or implementing features in any microservice, always read the service's authoritative specification under `docs/sdd/services/<service>/` (e.g., `docs/sdd/services/inventory-service/README.md`).
- **Implementation Workflow**: Follow the 7-step engineering process defined in [Implementation Workflow Guidelines](docs/sdd/guidelines/implementation-workflow.md).
- **Same-PR Reconciliation**: Specifications, code changes, and automated tests must be updated and reconciled atomically in the same Pull Request.
- **Defects vs Proposals**: Suspected code defects must be documented as current behavior with an open question (`<SVC>-Q-<NNN>`); proposed fixes must remain in unapproved proposals (`<SVC>-PROP-<NNN>`) until authorized.

Please use these resources to provide accurate and idiomatic assistance.
