# Design Document

## Governance Policy Management System

---

## Overview

The Governance Policy Management System is composed of two independent Spring Boot microservices that communicate exclusively through Apache Kafka:

- **Governance Service** — Exposes a REST API for the full lifecycle management of governance policies. It persists policy state in its own PostgreSQL database and publishes domain events to the `governance-events` Kafka topic on every lifecycle transition.
- **Audit Service** — A Kafka consumer that subscribes to the `governance-events` topic and persists every received event as an immutable audit record in its own PostgreSQL database.

The two services share no database, no code library, and no synchronous interface. The only coupling is the agreed-upon event schema written to the `governance-events` topic.

### Design Goals

- **Loose coupling**: Services communicate through events, not direct calls.
- **Data ownership**: Each service owns and exclusively manages its own database schema.
- **Auditability**: Every policy state transition generates a permanent, immutable audit record.
- **Atomicity**: A policy state change and its accompanying Kafka event succeed or fail together — no partial updates are committed to the database without a corresponding event being published.
- **Resilience**: Each service continues to operate independently when the other is unavailable.

---

## Architecture

```mermaid
graph TD
    Client["API Client (HTTP)"]
    GS["Governance Service\n(Spring Boot)"]
    GSDB[("Governance DB\n(PostgreSQL)")]
    Kafka["Apache Kafka\nTopic: governance-events"]
    AS["Audit Service\n(Spring Boot)"]
    ASDB[("Audit DB\n(PostgreSQL)")]

    Client -->|"REST API calls"| GS
    GS -->|"Reads/Writes policies"| GSDB
    GS -->|"Publishes domain events"| Kafka
    Kafka -->|"Delivers events"| AS
    AS -->|"Writes audit_logs"| ASDB
```

### Technology Stack

| Concern | Choice | Rationale |
|---|---|---|
| Runtime | Java 17 + Spring Boot 3.x | LTS, strong Kafka/JPA ecosystem |
| REST | Spring Web MVC | Standard, well-tested HTTP layer |
| Persistence | Spring Data JPA + Hibernate | Reduces boilerplate, integrates with transactions |
| Database | PostgreSQL 15 | Robust, ACID-compliant relational store |
| Messaging | Apache Kafka + Spring Kafka | Durable, ordered, replay-capable event log |
| Serialization | Jackson (JSON) | Standard Java JSON library, native Spring Boot support |
| Validation | Jakarta Bean Validation (Hibernate Validator) | Declarative field-level validation |
| Migration | Flyway | Versioned, repeatable schema migrations |

---

## Components and Interfaces

### Governance Service

```
governance-service/
├── controller/
│   └── PolicyController.java          # REST endpoints
├── service/
│   └── PolicyService.java             # Business logic + state machine
├── repository/
│   └── PolicyRepository.java          # Spring Data JPA repository
├── kafka/
│   └── PolicyEventProducer.java       # KafkaTemplate wrapper
├── model/
│   ├── Policy.java                    # JPA entity
│   ├── PolicyStatus.java              # Enum: DRAFT, PENDING_APPROVAL, APPROVED, REJECTED
│   └── event/
│       └── PolicyEvent.java           # Kafka event payload DTO
├── dto/
│   ├── CreatePolicyRequest.java       # POST /policies request body
│   └── PolicyResponse.java            # API response representation
└── exception/
    ├── PolicyNotFoundException.java
    ├── InvalidStateTransitionException.java
    └── GlobalExceptionHandler.java    # @ControllerAdvice
```

#### REST API Endpoints

| Method | Path | Request Body | Success | Error |
|---|---|---|---|---|
| `POST` | `/policies` | `CreatePolicyRequest` | `201 Created` + `PolicyResponse` | `400` validation error |
| `GET` | `/policies` | — | `200 OK` + `List<PolicyResponse>` | — |
| `GET` | `/policies/{id}` | — | `200 OK` + `PolicyResponse` | `404` not found |
| `POST` | `/policies/{id}/submit` | `ActorRequest` | `200 OK` + `PolicyResponse` | `404`, `409`, `500` |
| `POST` | `/policies/{id}/approve` | `ActorRequest` | `200 OK` + `PolicyResponse` | `404`, `409`, `500` |
| `POST` | `/policies/{id}/reject` | `ActorRequest` | `200 OK` + `PolicyResponse` | `404`, `409`, `500` |

**CreatePolicyRequest schema:**
```json
{
  "title": "string (required, non-blank)",
  "description": "string (required, non-blank)",
  "createdBy": "string (required, non-blank)"
}
```

**ActorRequest schema** (for submit/approve/reject):
```json
{
  "actor": "string (required, non-blank)"
}
```

**PolicyResponse schema:**
```json
{
  "id": "UUID",
  "title": "string",
  "description": "string",
  "status": "DRAFT | PENDING_APPROVAL | APPROVED | REJECTED",
  "createdBy": "string",
  "createdAt": "ISO-8601 UTC timestamp"
}
```

**Error response schema:**
```json
{
  "message": "Human-readable description of the error",
  "errorCode": "VALIDATION_ERROR | POLICY_NOT_FOUND | INVALID_STATE_TRANSITION | KAFKA_PUBLISH_FAILURE | INTERNAL_ERROR"
}
```

#### Policy State Machine

The `PolicyService` enforces the following transition table. Any request for a transition not listed here results in a `409 Conflict` response.

```mermaid
stateDiagram-v2
    [*] --> DRAFT : POST /policies
    DRAFT --> PENDING_APPROVAL : POST /policies/{id}/submit
    PENDING_APPROVAL --> APPROVED : POST /policies/{id}/approve
    PENDING_APPROVAL --> REJECTED : POST /policies/{id}/reject
```

Transition validation is centralised in `PolicyService.validateTransition(currentStatus, targetStatus)`. This method is the single authoritative location where illegal transitions are rejected before any database write or Kafka publish is attempted.

#### Transactional Outbox Coordination

To ensure the database update and the Kafka publish either both succeed or both fail, the `PolicyService` uses a `@Transactional` method that:

1. Reads and validates the current policy state.
2. Updates the policy status in the database (JPA flush within the transaction).
3. Publishes the event via `KafkaTemplate.send().get()` (synchronous send, blocks until broker ACK).
4. If `KafkaTemplate.send()` throws, the exception propagates out of the `@Transactional` method, Spring rolls back the database transaction, and the caller receives a `500 Internal Server Error`.

> **Trade-off note**: The synchronous `send().get()` call adds latency proportional to Kafka broker round-trip time (~1–5 ms local, up to ~50 ms in cloud environments). This is acceptable given the correctness requirement that no database state change is committed without the event being published. A full transactional outbox pattern (write event to a DB table, separate relay process) would improve availability at the cost of significantly higher implementation complexity and is deferred to a future iteration.

### Audit Service

```
audit-service/
├── consumer/
│   └── AuditEventConsumer.java        # @KafkaListener
├── service/
│   └── AuditRecordService.java        # Persistence logic
├── repository/
│   └── AuditRecordRepository.java     # Spring Data JPA repository
├── model/
│   ├── AuditRecord.java               # JPA entity
│   └── PolicyEvent.java               # Deserialization DTO (mirrors Governance event schema)
└── exception/
    └── MalformedEventException.java
```

#### Kafka Consumer Design

- **Topic**: `governance-events`
- **Group ID**: `audit-service-group`
- **Deserialization**: `ErrorHandlingDeserializer` wrapping `JsonDeserializer<PolicyEvent>`.
- **Error handling**: A `DefaultErrorHandler` with a `DeadLetterPublishingRecoverer` (or a simple log-and-skip recoverer for the MVP) handles malformed messages without crashing the consumer.
- **Concurrency**: Single partition consumer thread is sufficient for the MVP. Scale by adding partitions and increasing `concurrency` in `@KafkaListener`.

On receiving a message, `AuditEventConsumer`:

1. Attempts to deserialize the payload into `PolicyEvent`.
2. If deserialization fails (caught by `ErrorHandlingDeserializer`), logs the raw bytes and skips the record.
3. If deserialization succeeds, delegates to `AuditRecordService.save(event)` to persist the `AuditRecord`.
4. Kafka offset is committed only after successful processing.

---

## Data Models

### Governance Service — `policies` table

```sql
CREATE TABLE policies (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    title       VARCHAR(255) NOT NULL,
    description TEXT         NOT NULL,
    status      VARCHAR(50)  NOT NULL DEFAULT 'DRAFT',
    created_by  VARCHAR(255) NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
```

**JPA Entity — `Policy.java`:**
```java
@Entity
@Table(name = "policies")
public class Policy {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PolicyStatus status;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
```

**`PolicyStatus` enum:**
```java
public enum PolicyStatus {
    DRAFT,
    PENDING_APPROVAL,
    APPROVED,
    REJECTED
}
```

### Audit Service — `audit_logs` table

```sql
CREATE TABLE audit_logs (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_type  VARCHAR(100) NOT NULL,
    policy_id   UUID         NOT NULL,
    actor       VARCHAR(255) NOT NULL,
    timestamp   TIMESTAMPTZ  NOT NULL
);
```

> No foreign keys to the `policies` table — the Audit Service has no knowledge of the Governance Service's schema. The `policy_id` is stored as plain data.

**JPA Entity — `AuditRecord.java`:**
```java
@Entity
@Table(name = "audit_logs")
public class AuditRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "event_type", nullable = false)
    private String eventType;

    @Column(name = "policy_id", nullable = false)
    private UUID policyId;

    @Column(nullable = false)
    private String actor;

    @Column(nullable = false)
    private Instant timestamp;
}
```

### Kafka Event Payload Schema

Published by the Governance Service; consumed and deserialized by the Audit Service.

```json
{
  "eventType":  "policy-created | policy-submitted | policy-approved | policy-rejected",
  "policyId":   "UUID string",
  "actor":      "string",
  "timestamp":  "ISO-8601 UTC instant (e.g. 2024-01-15T10:30:00Z)"
}
```

**`PolicyEvent.java` DTO (shared schema, independent copy in each service):**
```java
public class PolicyEvent {
    private String eventType;
    private UUID   policyId;
    private String actor;
    private Instant timestamp;
    // getters, setters, no-arg constructor
}
```

---

## Correctness Properties

*A property is a characteristic or behavior that should hold true across all valid executions of a system — essentially, a formal statement about what the system should do. Properties serve as the bridge between human-readable specifications and machine-verifiable correctness guarantees.*

### Property 1: Policy Creation Persistence Round Trip

*For any* valid create-policy request (non-blank title, description, createdBy), after the Governance Service persists the policy and returns `201 Created`, a subsequent `GET /policies/{id}` using the returned `id` SHALL return a policy whose `title`, `description`, `createdBy`, and `status` equal the values from the original request, and whose `status` is `DRAFT`.

**Validates: Requirements 1.1, 1.4**

---

### Property 2: Invalid Input Rejection

*For any* `POST /policies` request where at least one of `title`, `description`, or `createdBy` is blank or null, the Governance Service SHALL return a `400 Bad Request` response and the number of policies in the system SHALL remain unchanged.

**Validates: Requirements 1.2, 9.1**

---

### Property 3: State Machine — Only Valid Transitions Accepted

*For any* policy in status S and any transition request T, if the pair (S, T) is not in the set of valid transitions `{(DRAFT, submit), (PENDING_APPROVAL, approve), (PENDING_APPROVAL, reject)}`, then the Governance Service SHALL return `409 Conflict` and the policy's persisted status SHALL remain S unchanged.

**Validates: Requirements 3.2, 4.2, 5.2, 8.1, 8.2**

---

### Property 4: State Machine — Forward Progress Preserves Target State

*For any* policy in status S and a valid transition request T producing target status S', after the Governance Service returns `200 OK`, a subsequent `GET /policies/{id}` SHALL return status S' — never an intermediate status or the original status S.

**Validates: Requirements 3.1, 4.1, 5.1, 8.3**

---

### Property 5: Kafka Event Published for Every Successful Transition

*For any* successful policy lifecycle operation (create, submit, approve, reject), the Kafka topic `governance-events` SHALL contain exactly one new event whose `policyId` matches the affected policy's `id`, whose `eventType` matches the operation, and whose `actor` and `timestamp` are non-null.

**Validates: Requirements 1.3, 3.4, 4.4, 5.4, 6.1, 6.2, 6.3**

---

### Property 6: Kafka Failure Rolls Back Database State

*For any* policy lifecycle transition where the Kafka publish fails, the Governance Service SHALL NOT commit the status change — the policy's persisted status SHALL remain at its pre-transition value, and the caller SHALL receive a `500 Internal Server Error`.

**Validates: Requirements 3.4, 4.4, 5.4, 6.4, 8.4**

---

### Property 7: Event Payload Serialization Round Trip

*For any* `PolicyEvent` object with valid `eventType`, `policyId`, `actor`, and `timestamp` fields, serializing it to JSON and then deserializing the resulting JSON SHALL produce an object equal to the original (all fields preserved with identical values).

**Validates: Requirements 6.2, 7.1**

---

### Property 8: Audit Record Completeness

*For any* valid `PolicyEvent` message consumed from `governance-events`, the Audit Service SHALL persist exactly one `AuditRecord` whose `event_type`, `policy_id`, `actor`, and `timestamp` equal the corresponding fields of the consumed event.

**Validates: Requirements 7.1, 7.2**

---

### Property 9: Malformed Messages Are Skipped Without Consumer Crash

*For any* sequence of messages on `governance-events` containing one or more malformed (unparseable) messages interleaved with valid ones, the Audit Service SHALL persist audit records for all valid messages and SHALL NOT persist any record for malformed messages, and the consumer SHALL continue processing subsequent messages without restarting.

**Validates: Requirements 7.3**

---

## Error Handling

### Governance Service

| Scenario | HTTP Status | `errorCode` |
|---|---|---|
| Blank/null required field | `400 Bad Request` | `VALIDATION_ERROR` |
| `policyId` not found | `404 Not Found` | `POLICY_NOT_FOUND` |
| Invalid state transition | `409 Conflict` | `INVALID_STATE_TRANSITION` |
| Kafka publish failure | `500 Internal Server Error` | `KAFKA_PUBLISH_FAILURE` |
| Any other unhandled error | `500 Internal Server Error` | `INTERNAL_ERROR` |

All error responses include both a human-readable `message` and a machine-readable `errorCode` field.

A `@ControllerAdvice` `GlobalExceptionHandler` maps exceptions to HTTP responses:
- `ConstraintViolationException` / `MethodArgumentNotValidException` → `400`
- `PolicyNotFoundException` → `404`
- `InvalidStateTransitionException` → `409`
- `KafkaProducerException` / `ExecutionException` from `send().get()` → `500` (triggers `@Transactional` rollback)
- `Exception` (catch-all) → `500`

### Audit Service

| Scenario | Behaviour |
|---|---|
| Deserialization failure | Log raw bytes at `ERROR` level; skip record; commit offset |
| Persistence failure (transient) | Allow Spring Kafka retry (configurable backoff); alert after N retries |
| Persistence failure (permanent) | Send to dead-letter topic or log permanently; commit offset to unblock consumer |

The Audit Service consumer is designed to be fault-tolerant: a bad message must never prevent subsequent valid messages from being processed.

---

## Testing Strategy

### Governance Service

**Unit Tests (JUnit 5 + Mockito):**
- `PolicyService`: state machine transition logic with mocked repository and producer.
- `GlobalExceptionHandler`: verify correct HTTP status and error body for each exception type.
- `PolicyEventProducer`: verify `KafkaTemplate.send()` is called with the correct topic, key, and payload.

**Property-Based Tests (jqwik):**
- Minimum **100 iterations** per property.
- Each test references its design property via a comment: `// Feature: governance-policy-management, Property N: <text>`.
- Properties to implement:
  - **Property 2**: Generate arbitrary strings; any with blank title/description/createdBy must yield 400 and unchanged policy count.
  - **Property 3**: Generate arbitrary (status, transitionRequest) pairs; invalid pairs must yield 409 with unchanged status.
  - **Property 4**: Generate valid transition sequences; after each transition the persisted status equals the target.
  - **Property 6**: Simulate Kafka failure for any transition; verify rollback and 500 response.
  - **Property 7**: Generate arbitrary `PolicyEvent` instances; JSON round-trip must produce equal objects.

**Integration Tests (Spring Boot Test + Testcontainers):**
- Spin up PostgreSQL and Kafka via Testcontainers.
- End-to-end lifecycle: create → submit → approve / reject.
- Verify Kafka message content after each transition.
- Verify 404 and 409 responses against a live database.

### Audit Service

**Unit Tests:**
- `AuditEventConsumer`: mock `AuditRecordService`; verify save is called for valid payloads and not called for malformed ones.
- `AuditRecordService`: mock repository; verify correct mapping from `PolicyEvent` to `AuditRecord`.

**Property-Based Tests (jqwik):**
- **Property 8**: Generate arbitrary valid `PolicyEvent` values; after consumer processes each, the persisted `AuditRecord` fields match.
- **Property 9**: Generate sequences of valid and malformed payloads; verify correct records are persisted and consumer does not crash.

**Integration Tests (Spring Boot Test + Testcontainers):**
- Spin up Kafka and PostgreSQL via Testcontainers.
- Publish test events to `governance-events`; verify rows appear in `audit_logs`.
- Publish malformed JSON; verify consumer continues and no row is written.

### Cross-Service Tests

- A separate integration test module that starts both services (Testcontainers), runs a full lifecycle via the REST API, and asserts that the corresponding `audit_logs` rows exist in the Audit Service's database.

---
