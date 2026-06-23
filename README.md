# Internship API Project: Governance and Audit Services

This project is a microservices-based application consisting of a **Governance Service** and an **Audit Service**. It uses an event-driven architecture to manage policies and record lifecycle events asynchronously.

## Architecture Overview

The system consists of two primary Spring Boot microservices communicating via Apache Kafka:

- **Governance Service:** Handles REST API requests to create and manage policies. When a policy changes state (e.g., created, updated), it publishes a `PolicyEvent` to Kafka.
- **Audit Service:** Operates as an event consumer. It listens to Kafka topics for policy events and stores immutable audit records in its own database.

### Infrastructure (Docker Compose)
- **PostgreSQL (Governance DB):** Runs on port `5432` to store policy data.
- **PostgreSQL (Audit DB):** Runs on port `5433` to store audit logs.
- **Apache Kafka (Confluent):** Runs on port `9092` with Kraft mode for event brokering.

## Technology Stack

- **Java**
- **Spring Boot** (Web, Data JPA)
- **Apache Kafka** (Spring Kafka)
- **PostgreSQL**
- **Flyway** (Database migrations)
- **Maven**
- **Docker & Docker Compose**

## Prerequisites

Before running the application, ensure you have the following installed:
- [Java Development Kit (JDK) 17 or higher](https://adoptium.net/)
- [Maven](https://maven.apache.org/)
- [Docker](https://www.docker.com/) and Docker Compose

## Getting Started

### 1. Start the Infrastructure

Start the required databases and Kafka broker using Docker Compose from the root directory:

```bash
docker-compose up -d
```

Verify that the containers (`governance-db`, `audit-db`, and `kafka`) are running:

```bash
docker ps
```

### 2. Build the Services

Navigate to both service directories and build the applications using Maven to generate the required binaries:

```bash
# Build Governance Service
cd governance-service
mvn clean install

# Build Audit Service
cd ../audit-service
mvn clean install
```

### 3. Run the Applications

You can run the applications using your IDE or directly via Maven.

**Terminal 1 (Governance Service):**
```bash
cd governance-service
mvn spring-boot:run
```

**Terminal 2 (Audit Service):**
```bash
cd audit-service
mvn spring-boot:run
```

Flyway will automatically execute the necessary database migrations (e.g., `V1__create_policies_table.sql` and `V1__create_audit_logs_table.sql`) upon startup.

## Service Details

### Governance Service
- **Role:** Master data management for Policies.
- **Key Entities:** `Policy`
- **Key APIs:** Managed via `PolicyController` (e.g., Create, Update, Retrieve Policy).
- **Messaging:** Uses `PolicyEventProducer` to send state changes to Kafka.

### Audit Service
- **Role:** Immutable logging and auditing tracking.
- **Key Entities:** `AuditRecord`
- **Messaging:** Uses `AuditEventConsumer` to listen to Kafka messages and map `PolicyEvent` data into audit records.

## Stopping the Infrastructure

To shut down the Docker containers and remove the infrastructure, run:

```bash
docker-compose down
```
