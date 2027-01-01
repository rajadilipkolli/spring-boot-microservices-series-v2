# 🚀 Spring Boot Microservices Series V2

<div align="center">

**A comprehensive microservices architecture showcase using modern cloud-native technologies**

*Building resilient, scalable, and observable distributed systems with Spring Boot ecosystem*

![Microservices Architecture](images/microservicesArchitecture.png)

## FlowChart

```mermaid
flowchart TD

subgraph group_edge["Gateway perimeter"]
  node_envoy["Envoy Gateway"]
end

subgraph group_customer["Customer experience"]
  node_storefront["Retail web app"]
  node_jobrunr["JobRunr dashboard"]
  node_keycloak["Keycloak"]
end

subgraph group_platform["Platform access"]
  node_gateway["API gateway (Spring Cloud)"]
  node_registry["Service registry"]
  node_config["Configuration server"]
end

subgraph group_commerce["Commerce services"]
  node_catalog["Catalog service"]
  node_inventory["Inventory service"]
  node_orders["Order service"]
  node_payments["Payment service"]
  node_database[("PostgreSQL")]
end

subgraph group_operations["Platform operations"]
  node_kafka["Kafka"]
  node_observability["Metrics and tracing"]
end

node_shopper(("Shopper / Client"))
node_prometheus["Prometheus"]
node_grafana["Grafana"]

node_shopper -->|"HTTP (retailstore.local, api.retailstore.local, keycloak.local, jobrunr.local)"| node_envoy
node_envoy -->|"host: retailstore.local"| node_storefront
node_envoy -->|"host: keycloak.local"| node_keycloak
node_envoy -->|"host: jobrunr.local"| node_jobrunr
node_envoy -->|"host: api.retailstore.local"| node_gateway
node_storefront -->|"requests APIs via"| node_gateway
node_gateway -->|"routes requests"| node_catalog
node_gateway -->|"routes requests"| node_inventory
node_gateway -->|"routes requests"| node_orders
node_gateway -->|"routes requests"| node_payments
node_orders -.->|"exposes dashboard"| node_jobrunr
node_registry -->|"provides discovery"| node_gateway
node_registry -->|"provides discovery"| node_catalog
node_registry -->|"provides discovery"| node_inventory
node_registry -->|"provides discovery"| node_orders
node_registry -->|"provides discovery"| node_payments
node_config -->|"provides config"| node_gateway
node_config -->|"provides config"| node_catalog
node_config -->|"provides config"| node_inventory
node_config -->|"provides config"| node_orders
node_config -->|"provides config"| node_payments
node_orders -->|"publishes events"| node_kafka
node_payments -->|"publishes events"| node_kafka
node_inventory -->|"publishes events"| node_kafka
node_catalog -->|"stores catalog"| node_database
node_observability -.->|"configures metrics"| node_prometheus
node_prometheus -->|"feeds dashboards"| node_grafana

click node_storefront "https://github.com/rajadilipkolli/spring-boot-microservices-series-v2/tree/main/retail-store-webapp/src/main"
click node_gateway "https://github.com/rajadilipkolli/spring-boot-microservices-series-v2/tree/main/api-gateway/src/main/java/com/example/api/gateway"
click node_catalog "https://github.com/rajadilipkolli/spring-boot-microservices-series-v2/tree/main/catalog-service/src/main/java/com/example/catalogservice"
click node_inventory "https://github.com/rajadilipkolli/spring-boot-microservices-series-v2/tree/main/inventory-service/src/main/java"
click node_orders "https://github.com/rajadilipkolli/spring-boot-microservices-series-v2/tree/main/order-service/src/main/java"
click node_payments "https://github.com/rajadilipkolli/spring-boot-microservices-series-v2/tree/main/payment-service/src/main/java"
click node_registry "https://github.com/rajadilipkolli/spring-boot-microservices-series-v2/tree/main/service-registry/src/main/java/org/service/registry"
click node_config "https://github.com/rajadilipkolli/spring-boot-microservices-series-v2/tree/main/config-server/src/main/java/com/example/configserver"
click node_observability "https://github.com/rajadilipkolli/spring-boot-microservices-series-v2/tree/main/deployment/config"

classDef toneNeutral fill:#f8fafc,stroke:#334155,stroke-width:1.5px,color:#0f172a
classDef toneBlue fill:#dbeafe,stroke:#2563eb,stroke-width:1.5px,color:#172554
classDef toneAmber fill:#fef3c7,stroke:#d97706,stroke-width:1.5px,color:#78350f
classDef toneMint fill:#dcfce7,stroke:#16a34a,stroke-width:1.5px,color:#14532d
classDef toneRose fill:#ffe4e6,stroke:#e11d48,stroke-width:1.5px,color:#881337
classDef toneIndigo fill:#e0e7ff,stroke:#4f46e5,stroke-width:1.5px,color:#312e81
classDef toneTeal fill:#ccfbf1,stroke:#0f766e,stroke-width:1.5px,color:#134e4a
class node_storefront toneBlue
class node_gateway,node_registry,node_config toneAmber
class node_catalog,node_inventory,node_orders,node_payments,node_database toneMint
class node_kafka,node_observability toneRose
class node_shopper,node_prometheus,node_grafana toneIndigo
```
</div>

---

## 📖 Table of Contents

- [🎯 Overview](#-overview)
- [✨ Key Features](#-key-features)
- [🏗️ Architecture](#-architecture)
- [📦 Services Overview](#-services-overview)
- [🔧 Tech Stack](#-tech-stack)
- [🚀 Quick Start](#-quick-start)
- [🎛️ Service Discovery & API Access](#service-discovery-api-access)
- [🔐 Keycloak Security Configuration](#-keycloak-security-configuration)
- [📊 Observability](#-observability)
- [🗃️ Database Management](#-database-management)
- [💡 Development Tips](#-development-tips)
- [📋 Kubernetes Commands Cheat-Sheet](#-kubernetes-commands-cheat-sheet)
- [🚀 Publishing Common to Maven Central](#-publishing-common-to-maven-central)
- [🤝 Contributing](#-contributing)
- [📄 License](#-license)
- [🙏 Acknowledgements & References](#acknowledgements-references)

## 🎯 Overview

This project demonstrates a complete **microservices architecture** built with Spring Boot, Spring Cloud, and modern cloud-native technologies. It serves as a practical guide for developers looking to understand and implement production-ready distributed systems.

## ✨ Key Features

<table>
<tr>
<td>

🏢 **Microservice Architecture**
- Decoupled services for different business domains
- Independent deployment and scaling
- Domain-driven design principles

🌱 **Spring Boot & Spring Cloud**
- Service Registry (Eureka)
- API Gateway (Spring Cloud Gateway)
- Configuration Server
- Circuit Breakers & Load Balancing

</td>
<td>

🐳 **Containerization**
- Dockerized services
- Docker Compose orchestration
- Consistent development environments

📡 **Event-Driven Communication**
- Apache Kafka message streaming
- Asynchronous service communication
- Event sourcing patterns

</td>
</tr>
<tr>
<td>

📊 **Comprehensive Observability**
- Prometheus metrics collection
- Grafana dashboards
- Distributed tracing with Micrometer
- Centralized logging

🗄️ **Database Diversity**
- PostgreSQL
- Liquibase schema management
- Multiple changelog formats (XML, YAML, JSON)

</td>
<td>

🔍 **Service Discovery**
- Eureka service registry
- Dynamic service registration
- Health check monitoring

🛡️ **Production Ready**
- Security with OAuth2/OIDC
- Performance testing with Gatling
- CI/CD with GitHub Actions

</td>
</tr>
</table>

## 🏗️ Architecture

This project implements a **microservices pattern** where different functionalities are broken down into independent services. These services communicate asynchronously via **Apache Kafka** and are managed through **Spring Cloud Gateway** and **Eureka Service Discovery**.

### Architecture Highlights:
- 🌐 **API Gateway** as the single entry point for application APIs (behind Envoy Gateway on Kubernetes)
- 📋 **Service Registry** for dynamic service discovery
- ⚙️ **Configuration Server** for centralized config management
- 📨 **Event-driven communication** via Kafka
- 📊 **Distributed monitoring** and tracing

## 📦 Services Overview

<div align="center">

| Service                  | Port  | Description                                  | Tech Stack                    |
|--------------------------|-------|----------------------------------------------|-------------------------------|
| 🌐 **API Gateway**       | 8765  | Single application API entry point, routing & load balancing | Spring Cloud Gateway          |
| 📁 **Config Server**     | 8888  | Centralized configuration management         | Spring Cloud Config           |
| 🏢 **Service Registry**  | 8761  | Service discovery with Eureka                | Spring Cloud Netflix          |
| 📚 **Catalog Service**   | 18080 | Product catalog management                   | PostgreSQL + Liquibase (YAML) |
| 📦 **Inventory Service** | 18181 | Stock level management                       | PostgreSQL + Liquibase (JSON) |
| 🛍️ **Order Service**     | 18282 | Order processing & orchestration             | PostgreSQL + Liquibase (XML)  |
| 💳 **Payment Service**   | 18085 | Payment processing                           | PostgreSQL + Liquibase (XML)  |
| 🛒 **Retail Store Web**  | 8080  | Customer-facing web application              | Thymeleaf + Alpine.js         |
| 🤖 **Documentation Tooling** | CLI | [Self-Healing Docs](self-healing-docs/README.md) ([Accuracy](docs/ACCURACY.md), [Demo](docs/DEMO.md)) | Spring AI (Ollama + pgvector) |

</div>

### 🔗 Service Interactions

```mermaid
graph TB
    UI[🛒 Retail Store WebApp] --> GW[🌐 API Gateway]
    GW --> CS[📚 Catalog Service]
    GW --> IS[📦 Inventory Service]
    GW --> OS[🛍️ Order Service]
    GW --> PS[💳 Payment Service]
    
    OS -.->|Events| Kafka[📡 Kafka]
    PS -.->|Events| Kafka
    IS -.->|Events| Kafka
    
    SR[🏢 Service Registry] -.->|Discovery| GW
    SR -.->|Discovery| CS
    SR -.->|Discovery| IS
    SR -.->|Discovery| OS
    SR -.->|Discovery| PS
    
    CC[📁 Config Server] -.->|Configuration| GW
    CC -.->|Configuration| CS
    CC -.->|Configuration| IS
    CC -.->|Configuration| OS
    CC -.->|Configuration| PS
    
    style UI fill:#e1f5fe
    style GW fill:#f3e5f5
    style Kafka fill:#fff3e0
    style SR fill:#e8f5e8
    style CC fill:#fce4ec
```

## 🔧 Tech Stack

<details>
<summary><strong>🖥️ Core Technologies</strong></summary>

### Languages & Frameworks
* ![Java](https://img.shields.io/badge/Java-25+-orange?style=flat-square&logo=java) [Java 25+](https://www.java.com)
* ![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.2.1-green?style=flat-square&logo=spring) [Spring Framework](https://spring.io/projects/spring-framework)
* ![Spring Cloud](https://img.shields.io/badge/Spring_Cloud-2026.0.1-green?style=flat-square&logo=spring) [Spring Cloud](https://spring.io/projects/spring-cloud)
* ![Project Reactor](https://img.shields.io/badge/Project_Reactor-3.x-purple?style=flat-square) [Project Reactor](https://projectreactor.io/)

</details>

<details>
<summary><strong>📡 Communication & Messaging</strong></summary>

### Message Brokers & Streaming
* ![Kafka](https://img.shields.io/badge/Apache_Kafka-Latest-black?style=flat-square&logo=apache-kafka) [Apache Kafka](http://kafka.apache.org/)
* ![Kafka Streams](https://img.shields.io/badge/Kafka_Streams-Latest-black?style=flat-square) [Kafka Streams](https://kafka.apache.org/documentation/streams/)

</details>

<details>
<summary><strong>🗄️ Data Storage & Management</strong></summary>

### Databases
* ![PostgreSQL](https://img.shields.io/badge/PostgreSQL-15+-blue?style=flat-square&logo=postgresql) [PostgreSQL](http://www.postgresql.org/)
* ![Redis](https://img.shields.io/badge/Redis-7.x-red?style=flat-square&logo=redis) [Redis](http://redis.io/) (Caching)

### Database Tools
* ![Liquibase](https://img.shields.io/badge/Liquibase-4.x-orange?style=flat-square) [Liquibase](https://www.liquibase.com)
* ![Spring Data](https://img.shields.io/badge/Spring_Data-4.x-green?style=flat-square&logo=spring) [Spring Data](https://spring.io/projects/spring-data)
* ![jOOQ](https://img.shields.io/badge/jOOQ-3.x-blue?style=flat-square) [jOOQ](http://www.jooq.org)

</details>

<details>
<summary><strong>🐳 DevOps & Deployment</strong></summary>

### Containerization & CI/CD
* ![Docker](https://img.shields.io/badge/Docker-Latest-blue?style=flat-square&logo=docker) [Docker](https://www.docker.com/)
* ![Docker Compose](https://img.shields.io/badge/Docker_Compose-Latest-blue?style=flat-square&logo=docker) [Docker Compose](https://github.com/docker/compose)
* [Kubernetes deployment guide](deployment/KUBERNETES_DEPLOYMENT_GUIDE.md)
* [Kubernetes E2E workflow](.github/workflows/k8s-e2e.yml)
* ![GitHub Actions](https://img.shields.io/badge/GitHub_Actions-Latest-black?style=flat-square&logo=github) [GitHub Actions](https://github.com/features/actions)

</details>

<details>
<summary><strong>📊 Monitoring & Observability</strong></summary>

### Metrics & Tracing
* ![Prometheus](https://img.shields.io/badge/Prometheus-Latest-orange?style=flat-square&logo=prometheus) [Prometheus](http://prometheus.io/)
* ![Grafana](https://img.shields.io/badge/Grafana-Latest-orange?style=flat-square&logo=grafana) [Grafana](http://grafana.org/)
* ![Micrometer](https://img.shields.io/badge/Micrometer-Latest-blue?style=flat-square) Micrometer

### Logging
* ![Logback](https://img.shields.io/badge/Logback-Latest-green?style=flat-square) [Logback](https://logback.qos.ch/)

</details>

<details>
<summary><strong>🧪 Testing</strong></summary>

### Testing Tools
* ![JUnit](https://img.shields.io/badge/JUnit-5.x-green?style=flat-square) [JUnit 5](http://junit.org/)
* ![Gatling](https://img.shields.io/badge/Gatling-Latest-yellow?style=flat-square) Gatling (Performance Testing)
* ![Testcontainers](https://img.shields.io/badge/Testcontainers-Latest-blue?style=flat-square) Testcontainers

</details>

## 🚀 Quick Start

### 📋 Prerequisites

Before you begin, ensure you have the following installed:

| Tool                  | Version | Purpose             |
|-----------------------|---------|---------------------|
| ☕ **Java**           | 25+     | Runtime environment |
| 📦 **Maven**          | 3.9.x+  | Build tool          |
| 🐳 **Docker**         | Latest  | Containerization    |
| 🔧 **Docker Compose** | Latest  | Orchestration       |
| **Kind**              | Latest  | Local Kubernetes cluster |
| **kubectl**           | Latest  | Kubernetes CLI       |
| 📚 **Git**            | Latest  | Version control     |

> 💡 **Tip:** Ensure `JAVA_HOME` environment variable is properly set

### 🔨 Build the Project

1. **Clone the repository:**
   ```bash
   git clone https://github.com/rajadilipkolli/spring-boot-microservices-series-v2.git
   cd spring-boot-microservices-series-v2
   ```

2. **Build all modules:**

   **🐧 Linux/macOS:**
   ```bash
   ./mvnw clean install
   ```

   **🪟 Windows:**
   ```cmd
   .\mvnw.cmd clean install
   ```

### 🚀 Running the Application

Choose one of the following deployment options:

#### Option 1: Core Services Only
Perfect for development and basic functionality testing:

```bash
docker-compose -f deployment/docker-compose.yml up -d --remove-orphans
```

#### Option 2: Full Stack with Monitoring
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:095c5ed9c8b22ad0bb5af1cd37d8e606b4227fe7f10b1eb0c4c437d2dadaf243 -->

Includes Prometheus, Grafana, and other observability tools.

Before starting the full stack, [download the Pyroscope Java agent](deployment/config/pyroscope/README.md#download-the-agent) from the repository root.

<!-- /coderabbit-ai-generated:v1 -->

```bash
docker-compose -f deployment/docker-compose-tools.yml up -d --remove-orphans
```

#### Option 3: Using Helper Script (`run.sh`)

**🐧 Linux/macOS (or Git Bash on Windows):**
```bash
bash run.sh
```

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:fc310b79d25c795d149995d2e0eace382f7a15adeb707b9357841934ba6ee37f -->

**Windows PowerShell:** After `clean install`, build the local application images from the repository root. Start the core stack once the image build succeeds.

```powershell
.\mvnw.cmd -pl "config-server,service-registry,api-gateway,catalog-service,inventory-service,order-service,payment-service,retail-store-webapp" spring-boot:build-image -DskipTests
docker compose -f deployment/docker-compose.yml up -d --remove-orphans
```

<!-- /coderabbit-ai-generated:v1 -->

#### Option 4: Local Kubernetes with Kind

For a local Kubernetes deployment, use Kind with the manifests under
[`deployment/k8s/`](deployment/k8s/). See the
[Kubernetes Deployment Guide](deployment/KUBERNETES_DEPLOYMENT_GUIDE.md) for
the complete setup and validation flow. For production, see the
[TLS and DNS prerequisites](deployment/KUBERNETES_DEPLOYMENT_GUIDE.md#deploying-the-production-overlay).


```bash
./deployment/k8s/run-k8s-e2e-local.sh
```

The same Kubernetes end-to-end gate runs in
[`k8s-e2e.yml`](.github/workflows/k8s-e2e.yml).

### 🛑 Stopping Services

```bash
# Stop core services
docker-compose -f deployment/docker-compose.yml down

# Stop services with monitoring tools
docker-compose -f deployment/docker-compose-tools.yml down
```

### ✅ Verify Installation (Docker Compose)

Once all services are running under Docker Compose, verify the setup:

- 🌐 **Service Registry:** [http://localhost:8761](http://localhost:8761)
- 📚 **API Documentation:** [http://localhost:8765/swagger-ui.html](http://localhost:8765/swagger-ui.html)
- 🛒 **Retail Store App:** [http://localhost:8080](http://localhost:8080)
- 📊 **Grafana Dashboard:** [http://localhost:3000](http://localhost:3000) (user/password)
- 🔍 **Loki Tracing:** [http://localhost:3000](http://localhost:3000)

*(Note: On Kubernetes, access services via the Gateway hostnames `retailstore.local`, `api.retailstore.local`, `keycloak.local`, and `jobrunr.local`)*

## 🎛️ Service Discovery & API Access

### 🔍 Service Registry (Eureka)
Monitor all registered microservices and their health status:
- **Dashboard:** [http://localhost:8761/](http://localhost:8761/)
- **Features:** Real-time service health, load balancing, failover

### 📚 API Gateway & Documentation
Access all microservice APIs through a unified interface:
- **Swagger UI:** [http://localhost:8765/swagger-ui.html](http://localhost:8765/swagger-ui.html)
- **Features:** API aggregation, rate limiting, authentication

![Swagger Documentation](images/swagger.jpg)

> 💡 **Pro Tip:** Use the dropdown menu in Swagger UI to switch between different service APIs

## 🔐 Keycloak Security Configuration

> **Production note**: In the prod Kubernetes overlay the `retailstore` realm,
> `retailstore-webapp` client, roles, and seed-user identities are managed by
> the **`keycloak-terraform-runner` Job** via Terraform. Seed passwords are
> applied afterward through the Keycloak Admin API and never enter Terraform
> state. The manual steps below only apply to fresh local Docker Compose
> environments that have not
> previously imported the realm via `--import-realm` (the default local path).
> See [KUBERNETES_DEPLOYMENT_GUIDE.md](deployment/KUBERNETES_DEPLOYMENT_GUIDE.md#terraform-managed-keycloak-realm-prod)
> for details.

To fully access all features of the application (such as the Inventory UI or Prometheus/metrics actuator endpoints), users require the appropriate client roles (`ADMIN` or `OPERATOR`). When using the Terraform runner (`deployment/terraform/`), both roles are created and mapped automatically. If configuring manually:

### 1. Create the ADMIN and OPERATOR Client Roles
1. Open the Keycloak Admin Console (`http://localhost:9191`).
2. Select the `retailstore` realm.
3. Go to **Clients** -> click on **`retailstore-webapp`**.
4. Go to the **Roles** tab and click **Create Role**.
5. Name the role **`ADMIN`** (for application administration) or **`OPERATOR`** (for `/actuator/metrics` & `/actuator/prometheus` access) and click **Save**.

### 2. Map the Client Role to the ID Token
By default, Keycloak only puts client roles inside the Access Token. To ensure the `retailstore-webapp` can see the role during login, we need to map it to the ID Token.
1. On the left menu, go to **Client Scopes**.
2. Click on the **`roles`** scope in the list.
3. Go to the **Mappers** tab.
4. Click on the **`client roles`** mapper.
5. Toggle **ON** both **Add to ID token** and **Add to userinfo**.
6. Click **Save**.

### 3. Assign the Role to Your User
1. On the left menu, go to **Users**.
2. Search for your user (e.g., `raja`) and click on the username.
3. Go to the **Role mapping** tab.
4. Click **Assign role**.
5. From the dropdown at the top, select **Filter by clients**.
6. Find `retailstore-webapp ADMIN`, check the box, and click **Assign**.

## 📊 Observability

### 📈 Metrics & Monitoring with Prometheus & Grafana

<table>
<tr>
<td width="50%">

**🔍 Prometheus**
- **URL:** [http://localhost:9090](http://localhost:9090)
- **Purpose:** Metrics collection and alerting
- **Features:** Custom queries, alert rules, service discovery

**📊 Grafana**
- **URL:** [http://localhost:3000](http://localhost:3000)
- **Credentials:** `user/password`
- **Features:** Beautiful dashboards, alerting, data visualization

</td>
<td width="50%">

**🚨 Alertmanager**
- **URL:** [http://localhost:9093](http://localhost:9093)
- **Purpose:** Alert routing and management
- **Features:** Email, Slack, webhook notifications

**📋 Key Metrics Monitored:**
- ⚡ Response times & throughput
- 💾 Memory & CPU usage
- 🔄 Service health & availability
- 📊 Business metrics & KPIs

</td>
</tr>
</table>

### 🔍 Distributed Tracing

**LGTM Integration**
- **URL:** [http://localhost:3000/](http://localhost:3000/)
- **Features:** Request flow visualization, latency analysis, dependency mapping
- **Integration:** Micrometer Tracing with Spring Boot

![Zipkin Tracing](images/zipkin.jpg)

### 📊 Alerting Architecture

```mermaid
---
title: 🚨 Monitoring & Alerting Flow
---
flowchart TD
    subgraph "📊 Microservices"
        MS1[📚 Catalog Service]
        MS2[📦 Inventory Service]
        MS3[🛍️ Order Service]
        MS4[💳 Payment Service]
    end

    PROM[🔍 Prometheus Server]
    AM[🚨 AlertManager]
    GRAF[📊 Grafana]
    RULES[📋 Alert Rules]
    
    MS1 --> PROM
    MS2 --> PROM
    MS3 --> PROM
    MS4 --> PROM
    
    PROM --> RULES
    RULES --> AM
    AM --> |📧 Email| EMAIL[📧 Notifications]
    AM --> |💬 Slack| SLACK[💬 Chat Alerts]
    
    PROM --> GRAF
    
    style PROM fill:#ff6b6b
    style AM fill:#4ecdc4
    style GRAF fill:#45b7d1
    style RULES fill:#f9ca24
```

## 🗃️ Database Management

### 📊 Liquibase Schema Management

This project demonstrates **flexible database schema management** using Liquibase with various changelog formats:

<div align="center">

| 🏷️ Format | 📁 Service Examples                | 📝 Use Case                                |
|-----------|------------------------------------|--------------------------------------------|
| **XML**   | `order-service`, `payment-service` | Complex migrations, detailed documentation |
| **YAML**  | `catalog-service`                  | Human-readable, simple structure           |
| **JSON**  | `inventory-service`                | API-friendly, structured data              |
| **SQL**   | Custom implementations             | Direct SQL control, legacy migrations      |

</div>

### 📂 Changelog Location
```
src/main/resources/db/changelog/
├── db.changelog-master.xml     # Master changelog file
├── migrations/
│   ├── 001-initial-schema.xml
│   ├── 002-add-indexes.yaml
│   └── 003-seed-data.json
```

### 🗄️ Database Technologies

<table>
<tr>
<td width="100%">

**🐘 PostgreSQL Services**
- 📚 Catalog Service
- 📦 Inventory Service
- 🛍️ Order Service
- 💳 Payment Service

*Features: ACID compliance, complex queries, relational integrity*

</td>
</tr>
</table>

> 💡 **Best Practice:** Each service manages its own database schema independently, following the **database-per-service** pattern

## 💡 Development Tips

### 🐳 Essential Docker Commands

<details>
<summary><strong>🧹 Cleanup Commands</strong></summary>

```bash
# 🗑️ Clean up entire Docker system (nuclear option)
docker system prune -a -f --volumes

# 📦 Remove unused volumes only
docker volume prune -f

# 🔍 List all running containers
docker ps

# 📋 List all containers (including stopped)
docker ps -a
```

</details>

<details>
<summary><strong>📋 Logging Commands</strong></summary>

```bash
# 📊 View logs for all services (with monitoring tools)
docker-compose -f deployment/docker-compose-tools.yml logs -f

# 🎯 View logs for specific service
docker-compose -f deployment/docker-compose.yml logs -f order-service

# 📜 Follow logs from last 100 lines
docker-compose -f deployment/docker-compose-tools.yml logs --tail=100 -f

# 🔍 Search logs for specific patterns
docker-compose logs | grep ERROR
```

</details>

## 📋 Kubernetes Commands Cheat-Sheet

This guide provides a concise reference of useful `kubectl` commands for everyday debugging, maintenance, and inspection of the **retailstore** namespace used by this project. Each command includes a short description of when to use it.

---
## 1. Viewing Logs
| Command                                                                                           | Purpose                                                                                        |
|---------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------|
| `kubectl logs deployment/order-service -n retailstore --previous \| Select-Object -Last 30` | Show the last 30 lines of the **previous** container instance (useful after a crash/restart).  |
| `kubectl logs deployment/order-service -n retailstore --previous`                           | Get the full logs of the previous container run (full crash dump).                             |
| `kubectl logs deployment/inventory-service -n retailstore --tail=40 2>&1`                         | Show the most recent 40 lines of the **inventory‑service** deployment logs (including errors). |
| `kubectl logs deployment/keycloak -n retailstore \| Select-Object -Last 50`                       | Retrieve the last 50 lines of the **keycloak** deployment logs.                                |

---
## 2. Cleaning Up & Restarting Pods
| Command                                                           | Purpose                                                                                               |
|-------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------|
| `kubectl delete pods -l app=keycloak -n retailstore`              | Delete all pods with label `app=keycloak` normally; they will be recreated by the Deployment controller. |
| `kubectl rollout restart deployment config-server -n retailstore` | Trigger a rolling restart of the **config‑server** deployment (e.g., after config changes).           |

---
## 3. Inspecting Resources
| Command                                                                                                | Purpose                                                                                          |
|--------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------|
| `kubectl get deployment keycloak -n retailstore -o yaml`                                               | Dump the full YAML definition of the **keycloak** Deployment for inspection or debugging.        |
| `kubectl get pods -n retailstore -l app=keycloak; kubectl describe pod -l app=keycloak -n retailstore` | List all Keycloak pods and then show a detailed description (events, conditions, env vars).      |
| `kubectl get pods -l app=keycloak -n retailstore -w`                                                   | Watch the Keycloak pods in real‑time; useful while waiting for them to become **Ready**.         |
| `kubectl wait --for=condition=ready pod -l app=keycloak -n retailstore --timeout=60s`                  | Block until all Keycloak pods reach the **Ready** condition (or timeout).                        |
| `kubectl get all -n retailstore`                                                                       | Overview of every resource (pods, services, deployments, etc.) in the **retailstore** namespace. |

---
## 4. Port‑Forwarding (local testing)
| Command                                                                 | Purpose                                                                                                |
|-------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------|
| `kubectl port-forward service/order-service 28282:28282 -n retailstore` | Expose the `order-service` port locally on `28282` to interact with the service from your workstation. |

---
## 5. General Tips
- **Namespace**: All commands target the `retailstore` namespace (`-n retailstore`). Adjust if you work in a different namespace.
- **Label selectors** (`-l`) are handy for batch operations on a set of pods.
- Use `--previous` to see logs from a terminated container (useful after a CrashLoopBackOff).
- Combine commands with PowerShell pipelines (`| Select-Object -Last N`) to trim output.
- For scripted CI pipelines, prefer `kubectl wait` to ensure resources are ready before proceeding.


### 🚫 Kill Processes by Port

<details>
<summary><strong>🪟 Windows (PowerShell/CMD)</strong></summary>

```powershell
# 🔍 Find process using port 18080
netstat -ano | findstr :18080

# ⚡ Kill process by PID
taskkill /PID <PID_FROM_ABOVE> /F

# 🎯 One-liner to kill process on port
$process = Get-NetTCPConnection -LocalPort 18080 -ErrorAction SilentlyContinue
if ($process) { Stop-Process -Id $process.OwningProcess -Force }
```

</details>

<details>
<summary><strong>🐧 Linux/macOS (Terminal)</strong></summary>

```bash
# 🔍 Find process using port 18080
sudo lsof -i :18080

# ⚡ Kill process by PID
kill -9 <PID_FROM_ABOVE>

# 🎯 One-liner to kill process on port
sudo kill -9 $(sudo lsof -t -i:18080)

# 🔥 Alternative using fuser
sudo fuser -k 18080/tcp
```

</details>

### ⚠️ Important Notes & Best Practices

<details>
<summary><strong>🔄 Spring Boot 4.x Notes</strong></summary>

- **📦 Jakarta EE Namespace:** Standardized on `jakarta.*` packages
- **📊 Observability:** Uses Micrometer Tracing integrated with OpenTelemetry
- **🔧 Configuration:** Updated property names and modern Spring Boot 4.x patterns
- **🛡️ Security:** Modern OAuth2/OIDC integration with Keycloak

</details>

<details>
<summary><strong>🧪 Testing Best Practices</strong></summary>

```java
// 💰 BigDecimal testing with precision handling
import static org.hamcrest.Matchers.closeTo;

// ❌ Don't do this:
// .andExpected(jsonPath("$.totalPrice").value(100.00))

// ✅ Do this instead:
.andExpect(jsonPath("$.totalPrice").value(closeTo(100.00, 0.01)))
```

</details>

<details>
<summary><strong>🏗️ Architecture Considerations</strong></summary>

- **💾 Transaction Management:** Use `@Transactional` directly on jOOQ repository methods
- **📊 Event Sourcing:** Kafka integration for reliable message delivery
- **🚀 Native Images:** Some services may need additional GraalVM configuration. **Note:** For native builds, we cannot use `@RefreshScope`, OpenTelemetry Java agents, or Spring Boot DevTools.
- **🔍 Service Discovery:** Health checks are crucial for proper load balancing
- **🔑 TSID Generation:** If a deployment does not set a unique `tsid.node` or `TSID_NODE` for each generator, replicas can share a node and produce colliding IDs during an overlapping timestamp and counter window. Configure unique node IDs, or inject an explicitly configured `TSID.Factory`, for this service and the other TSID generators. The Hypersistence documentation states that exclusive node IDs avoid collisions and that the node is random when no setting is provided. This project's TSID implementation will fallback to this random node library default when `withNode` is omitted.

</details>

### 🎯 Performance Testing

```bash
# 🚀 Run Gatling performance tests
cd gatling-tests

# 📊 Basic performance test
./mvnw gatling:test

# 🔥 Stress test with custom parameters
./mvnw gatling:test -P stress -DmaxUsers=100 -DrampDurationMinutes=5
```

## 🚀 Publishing Common to Maven Central

The shared `common` module can be published directly to Maven Central via Sonatype Central Portal.

### Central Coordinates
Artifacts are published under:
- **Group ID:** `io.github.rajadilipkolli`
- **Artifact ID:** `microservices-common`
- **Dependency Coordinates:** `io.github.rajadilipkolli:microservices-common:<version>`

### Release Triggers
Maven Central publication is release-only and is triggered via GitHub Actions (`publish-common.yml`) when:
- A Git release tag matching `common-v*` is pushed (e.g., `common-v0.0.1`), extracting the version from the tag.
- The workflow is manually dispatched (`workflow_dispatch`) with a non-empty `release_version` input (e.g., `0.0.1`).

### Prerequisites
Before publishing to Maven Central:
1. **Namespace Verification:** Ensure the `io.github.rajadilipkolli` namespace is registered and verified on the [Sonatype Central Portal](https://central.sonatype.com/).
2. **GPG Key Distribution:** Ensure a GPG key pair has been generated and the public key has been published to a recognized public keyserver (e.g., `keyserver.ubuntu.com`, `keys.openpgp.org`).

### Required GitHub Secrets & Setup Guide

The following repository secrets must be configured in GitHub under **Settings → Secrets and variables → Actions → Repository secrets**:

| Secret Name        | Description                            | Source                                                               |
|--------------------|----------------------------------------|----------------------------------------------------------------------|
| `CENTRAL_USERNAME` | Sonatype Central Portal token username | Generated in Central Portal user account                             |
| `CENTRAL_PASSWORD` | Sonatype Central Portal token password | Generated in Central Portal user account                             |
| `GPG_PRIVATE_KEY`  | ASCII-armored private GPG key          | Exported from local GPG keyring (`gpg --armor --export-secret-keys`) |
| `GPG_PASSPHRASE`   | Passphrase for the GPG private key     | Chosen during GPG key generation                                     |

#### 1. How to get `CENTRAL_USERNAME` and `CENTRAL_PASSWORD`
Sonatype requires a **User Token** instead of your portal password:
1. Log in to [Sonatype Central Portal](https://central.sonatype.com/) (sign in via GitHub).
2. Ensure your namespace (e.g., `io.github.rajadilipkolli`) is verified under **Publishing → Namespaces** (verification is done by creating a temporary public GitHub repo with a generated name or via GitHub OAuth).
3. Open the [User Tokens page](https://central.sonatype.com/usertoken).
4. Click **Generate User Token**.
5. Enter a display name and choose an expiration for the token.
6. Copy the displayed credentials directly as plain text (**do not Base64 encode them**; Maven and `central-publishing-maven-plugin` handle authentication internally via `.github/settings.xml`):
   - **Username** $\rightarrow$ save as `CENTRAL_USERNAME` secret in GitHub.
   - **Password** $\rightarrow$ save the raw, plain token password as `CENTRAL_PASSWORD` secret in GitHub.
   > ⚠️ **Save these credentials now:** They are displayed only once and cannot be retrieved after the dialog closes. Generate a replacement token if you lose them.

   > ℹ️ **Note:** Base64 encoding (`username:password`) is only required when making direct HTTP REST API calls via `curl`. For Maven deployment via `settings.xml`, always use the raw/unencoded token strings.

#### 2. How to get `GPG_PRIVATE_KEY` and `GPG_PASSPHRASE`
Maven Central requires every release artifact and POM to be cryptographically signed with GPG, and the public key must be available on a public keyserver:

1. **Generate a GPG key pair:**
   ```bash
   gpg --full-generate-key
   ```
   - Choose `(1) RSA and RSA` (default).
   - Enter keysize: `4096`.
   - Set validity (e.g., `0` for does not expire, or `2y`).
   - Enter your name and email address.
   - Enter a secure passphrase. **Remember this passphrase** $\rightarrow$ this is your `GPG_PASSPHRASE`.

2. **Find your Key ID:**
   ```bash
   gpg --list-secret-keys --keyid-format LONG
   ```
   Sample output:
   ```text
   sec   rsa4096/3AA5C34371567BD2 2026-10-23 [SC]
         E5D2A5A2B52B0301A8A3B22E3AA5C34371567BD2
   uid                 [ultimate] Raja Kolli <rajakolli@gmail.com>
   ```
   In this example, the Key ID is `3AA5C34371567BD2` (the 16 characters after `rsa4096/`).

3. **Publish your public key to public keyservers:**
   Sonatype validates signatures against public keyservers. Send your public key to the major keyservers:
   ```bash
   gpg --keyserver keyserver.ubuntu.com --send-keys <YOUR_KEY_ID>
   gpg --keyserver keys.openpgp.org --send-keys <YOUR_KEY_ID>
   ```

4. **Export your ASCII-armored private key:**
   ```bash
   gpg --armor --export-secret-keys <YOUR_KEY_ID>
   ```
   Copy the **entire** output including the header and footer:
   ```text
   -----BEGIN PGP PRIVATE KEY BLOCK-----

   ... (key data) ...
   -----END PGP PRIVATE KEY BLOCK-----
   ```
   Save this full text as the `GPG_PRIVATE_KEY` secret in GitHub.

#### 3. Add Secrets to GitHub Repository
1. Navigate to your repository on GitHub.
2. Go to **Settings** $\rightarrow$ **Secrets and variables** $\rightarrow$ **Actions**.
3. Under **Repository secrets**, click **New repository secret** and add each secret:
   - `CENTRAL_USERNAME`
   - `CENTRAL_PASSWORD`
   - `GPG_PRIVATE_KEY`
   - `GPG_PASSPHRASE`

### Immutability Rule
Artifacts published to Maven Central are immutable. Once a version is published, it cannot be modified or replaced. Any updates, fixes, or corrections must be published under a new version number.

## 🤝 Contributing

We welcome contributions from the community! Here's how you can help:

### 🚀 How to Contribute

1. **🍴 Fork the repository**
2. **🌟 Create a feature branch:** `git checkout -b feature/amazing-feature`
3. **💻 Make your changes** with clear, tested code
4. **📝 Commit your changes:** `git commit -m 'Add amazing feature'`
5. **📤 Push to the branch:** `git push origin feature/amazing-feature`
6. **🔄 Open a Pull Request**

### 📋 Contribution Guidelines

- 📖 **Documentation:** Update documentation for any new features. Please refer to the [Specification-Driven Development (SDD) Guide](docs/sdd/README.md) for service specifications and architectural standards.
- 🧪 **Testing:** Add tests for new functionality
- 🎨 **Code Style:** Follow existing code conventions
- 💬 **Discussion:** Open an issue first for significant changes
- 🏗️ **Kafka Event Contract:** Kafka event DTOs are resolved by explicit consumer-side typing (`JacksonJsonSerde<T>` / manual `readValue(..., Dto.class)`), not by the `type`/`__TypeId__` header. Producers must not add type headers.

### 🤗 Community Standards

Please read our [**Code of Conduct**](./CODE_OF_CONDUCT.md) to understand our community standards and expectations.

---

## 📄 License

This project is licensed under the **MIT License** - see the [LICENSE](./LICENSE) file for details.

```
MIT License - Feel free to use, modify, and distribute! 🎉
```

---

## 🙏 Acknowledgements & References

### 📚 Inspiration & Resources

- 🌟 **Spring Ecosystem:** Built on the robust Spring Boot and Spring Cloud frameworks
- 📖 **Microservices Patterns:** Implementing industry best practices for distributed systems
- 📝 **Community Insights:** [Distributed Transactions in Microservices with Kafka Streams and Spring Boot](https://piotrminkowski.com/2022/01/24/distributed-transactions-in-microservices-with-kafka-streams-and-spring-boot/)

### 🎯 Special Thanks

- 🏗️ **Architecture Patterns:** Following domain-driven design principles
- 🔧 **DevOps Practices:** Docker, monitoring, and observability best practices
- 👥 **Community:** All contributors and users who make this project better

---

<div align="center">

### ⭐ If this project helped you, please give it a star! ⭐

**Made with ❤️ by the Spring Boot Microservices Community**

[🐛 Report Bug](https://github.com/rajadilipkolli/spring-boot-microservices-series-v2/issues) • [✨ Request Feature](https://github.com/rajadilipkolli/spring-boot-microservices-series-v2/issues) • [💬 Discussions](https://github.com/rajadilipkolli/spring-boot-microservices-series-v2/discussions)

</div>
