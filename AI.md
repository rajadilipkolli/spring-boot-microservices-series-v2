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
To ensure consistency and follow project-specific standards, skills are stored in `.agents/skills/` (auto-discovered by both Gemini Antigravity and VS Code). **Always refer to the relevant skill before performing a task:**

### Core Skills (from `claude-ai-spring-boot`)
- **Spring Boot**: [spring-boot](./.agents/skills/spring-boot/SKILL.md)
- **Conventions**: [conventions](./.agents/skills/conventions/SKILL.md)
- **Modern Java**: [java-modern](./.agents/skills/java-modern/SKILL.md)
- **JPA Patterns**: [jpa-patterns](./.agents/skills/jpa-patterns/SKILL.md)
- **Event-Driven / Kafka**: [event-driven](./.agents/skills/event-driven/SKILL.md)
- **Testing Patterns**: [testing-patterns](./.agents/skills/testing-patterns/SKILL.md)
- **Logging Patterns**: [logging-patterns](./.agents/skills/logging-patterns/SKILL.md)
- **Code Quality**: [code-quality](./.agents/skills/code-quality/SKILL.md)
- **Review Triage**: [review-triage](./.agents/skills/review-triage/SKILL.md)

### Project-Specific Skills
- **Nullability (JSpecify)**: [jspecify](./.agents/skills/jspecify/SKILL.md)

### Agent Personas
Reusable role definitions live in `.agents/agents/`: `architect`, `code-reviewer`, `devops-engineer`, `kubernetes-specialist`, `security-engineer`, and `spring-boot-engineer`.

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
