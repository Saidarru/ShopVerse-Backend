# ShopVerse (CommerceAI) — Production-Style E-Commerce Microservices Platform

[![Java 25](https://img.shields.io/badge/Java-25%20LTS-orange.svg)](https://www.oracle.com/java/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.1-brightgreen.svg)](https://spring.io/projects/spring-boot)
[![SQL Server](https://img.shields.io/badge/Database-SQL%20Server%202019-blue.svg)](https://www.microsoft.com/sql-server)
[![Kafka](https://img.shields.io/badge/Messaging-Apache%20Kafka-black.svg)](https://kafka.apache.org/)
[![Status](https://img.shields.io/badge/Status-Package%207.3%20Completed-success.svg)](docs/CURRENT_STATUS.md)

ShopVerse is an enterprise-grade e-commerce platform built from the ground up to model production distributed systems architecture. It comprises **9 backend services/modules** (**7 domain services** and **2 infrastructure services**) demonstrating high-throughput transactional commerce, atomic inventory reservations, orchestrated distributed sagas, transactional outboxes, defense-in-depth asymmetric RS256 security, AI/RAG assistant capabilities, full-stack observability, and shipment lifecycle management within a strict local **8 GB RAM** development environment.

---

## 1. Project Documentation & Navigation Portal

To find documentation, roadmap specifications, architecture decisions, or test verification evidence, refer to these canonical documents:

- **[Master Roadmap & Architecture Plan (PROJECT_PLAN.md)](PROJECT_PLAN.md)**: The single canonical source of truth for the project vision, completed phases, upcoming package specifications (8 dimensions), and senior interview preparation.
- **[Package Register (docs/IMPLEMENTATION_PACKAGES.md)](docs/IMPLEMENTATION_PACKAGES.md)**: Easy-to-read table indexing all packages (0.1–7.3 completed, 7.4+ planned) with status, deliverables, and test evidence.
- **[Documentation Portal (docs/README.md)](docs/README.md)**: Comprehensive entry point linking all architecture guides, API specifications, and interview dossiers.
- **[Current Implementation Status (docs/CURRENT_STATUS.md)](docs/CURRENT_STATUS.md)**: Real-time verification status, active checkpoint, and module test counts.
- **[Engineering & Operating Rules (AGENTS.md)](AGENTS.md)**: Mandatory engineering conventions, 8 GB RAM constraints, financial invariants, and package development lifecycle.
- **[Architectural Decision Records (docs/DECISIONS.md)](docs/DECISIONS.md)**: Approved ADRs (DB-per-service, RS256, Outbox, Sagas, Shipment domain co-location, etc.).
- **[Testing & Verification Guide (docs/TESTING_GUIDE.md)](docs/TESTING_GUIDE.md)**: Instructions for offline H2 unit tests, live SQL Server integration scripts, and memory-safe commands.
- **[Real-World Case Studies (docs/interview/16_REAL_WORLD_CASE_STUDIES.md)](docs/interview/16_REAL_WORLD_CASE_STUDIES.md)**: The five mandatory production failure mode case studies with complete code evidence.

---

## 2. System Architecture

```
                                  +------------------------------------+
                                  |   Discovery Server (Eureka: 8761)  |
                                  +-----------------+------------------+
                                                    |
                                                    v
                                  +------------------------------------+
                                  |     API Gateway (Port: 8080)       |
                                  | - Spring Cloud Gateway (Netty)     |
                                  | - Edge Routing & Central CORS      |
                                  | - Injects X-Correlation-ID & W3C   |
                                  | - Layer 1 RS256 Signature Verify   |
                                  +-----------------+------------------+
                                                    |
          +--------------------------+--------------+---------------+-----------------------+
          | [X-Correlation-ID,       | [traceparent]|               |                       |
          |  Bearer JWT]             |              |               |                       |
          v                          v              v               v                       v
+-------------------+      +-------------------+    |     +-------------------+   +-------------------+
|   USER-SERVICE    |      |  PRODUCT-SERVICE  |    |     |   CART-SERVICE    |   |  PAYMENT-SERVICE  |
|    (Port 8081)    |      |    (Port 8082)    |    |     |    (Port 8085)    |   |    (Port 8086)    |
| - Issues RS256 JWT|      | - Atomic Stock    |    |     | - Active Cart     |   | - Mock / Razorpay |
| - User Management |      | - Inventory Reserv|    |     | - Outbound Rest-  |   | - Payment Outbox  |
| - Refresh Sessions|      | - Sweeper Worker  |    |     |   Template Interc.|   | - Expiry Worker   |
| - 14-Day Purge    |      | - Batch Lookup    |    |     | - Stock Pre-Check |   +---------^---------+
+---------+---------+      +---------^---------+    |     +---------+---------+             | |
          |                          |              |               |                       | |
          | Kafka Event:             | Outbound     |               | HTTP Checkout         | | Outbox Notification
          | shopverse.user.registered| RestTemplate |               | (Headers Forward)     | | (Callback POST)
          | (Headers: corrId, trace) | Interceptor  |               |                       | |
          v                          |              |               v                       | v
+-------------------+                +--------------+-----+   +-------------------+         | |
|NOTIFICATION-SERV. |                               |     |   |   ORDER-SERVICE   +<--------+ |
|    (Port 8083)    |                               |     |   |    (Port 8084)    |           |
| - Consumers:      |<------------------------------+     |   | - Saga Orchestrator           |
|   * UserRegistered|        Kafka Outbox Event:          |   | - Order Outbox (Confirmed)    |
|   * OrderCreated  |      shopverse.order.created        |   | - Auto-Refund Handler         |
| - In-Memory Dedupl|      (Strictly post-payment confirm)|   | - Restock Outbox              |
| - HTML Email Tmpl |                                     |   | - Shipment Domain (V7 DDL)    |
+-------------------+                                     |   |   * Monotonic State Machine   |
                                                          |   |   * Webhook Deduplication     |
                                                          |   |   * Carrier Tracking Adapter  |
                                                          +---+-------------------------------+
```

---

## 3. Backend Services/Modules & Port Assignments

ShopVerse consists of **2 infrastructure services** (`discovery-server`, `api-gateway`) and **7 domain services** (`user-service`, `product-service`, `cart-service`, `order-service`, `payment-service`, `notification-service`, `ai-service`):

| Module | Category | Port | Database | Primary Responsibility |
|---|---|:---:|---|---|
| **`discovery-server`** | Infrastructure | `8761` | Stateless | Eureka service discovery & registration |
| **`api-gateway`** | Infrastructure | `8080` | Stateless | Edge routing, Layer 1 RS256 JWT verification, CORS |
| **`user-service`** | Domain | `8081` | `Users` | Authentication, RS256 issuance, refresh token sessions |
| **`product-service`** | Domain | `8082` | `Products` | Catalog, atomic inventory reservation, batch lookup |
| **`notification-service`** | Domain | `8083` | `Notifications` | Kafka consumers, durable event deduplication, HTML emails |
| **`order-service`** | Domain | `8084` | `Orders` | Saga orchestrator, outbox workers, Shipment domain |
| **`cart-service`** | Domain | `8085` | `Cart` | Cart management, unavailable item resilience, stock check |
| **`payment-service`** | Domain | `8086` | `Payments` | Polymorphic payment gateway (Mock + Razorpay), webhooks |
| **`ai-service`** | Domain | `8087` | `AI` + Qdrant | Spring AI chat, Gemini RAG embeddings, conversation memory, MCP tools |
| **Prometheus** | Observability | `9090` | Time-Series | Native Windows Prometheus metrics scraper |
| **Grafana** | Observability | `3000` | SQLite | Native Windows Grafana dashboards |
| **SQL Server** | Data Store | `52079` | Relational | Microsoft SQL Server hosting service databases |

---

## 4. Quick Start & Developer Instructions

### 4.1 System Prerequisites
- **JDK 25 LTS** installed, with `JAVA_HOME` pointing to your JDK root directory.
- **PowerShell** (Windows) or compatible shell.
- **Microsoft SQL Server** (default local dev port `52079`, configurable via environment variables).

### 4.2 Building the Project
Always run builds from the project root using the Maven Wrapper:
```powershell
$env:JAVA_HOME = "<path-to-jdk-25>"
.\mvnw.cmd clean compile
```

### 4.3 Running Automated Tests (100% Offline)
All automated unit and slice tests execute offline using in-memory H2 databases (`@ActiveProfiles("test")`) without requiring external network access:
```powershell
# Run full offline test suite across all modules
$env:JAVA_HOME = "<path-to-jdk-25>"
.\mvnw.cmd test

# Run tests for a single service (e.g. Order Service with Shipment)
$env:JAVA_HOME = "<path-to-jdk-25>"
.\mvnw.cmd test -pl services/order-service
```

### 4.4 RAM-Safe Service Execution (Strict 8 GB Constraint)
**Never run all 9 backend services simultaneously on an 8 GB RAM machine.** Launch services individually or in minimal pairs with JVM memory caps:
```powershell
$env:JAVA_HOME = "<path-to-jdk-25>"
.\mvnw.cmd spring-boot:run -pl services/user-service -Dspring-boot.run.jvmArguments="-Xms64m -Xmx256m"
```

To cleanly stop background Java processes:
```powershell
Stop-Process -Name java -Force -ErrorAction SilentlyContinue
```
