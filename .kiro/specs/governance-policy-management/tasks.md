# Implementation Plan

## Overview

This implementation plan covers the full build-out of the Governance Policy Management System across two independent Spring Boot microservices — the **Governance Service** and the **Audit Service**. Work is organised into 15 phases: project scaffolding, database migrations, domain modelling, business logic, REST API, Kafka integration, unit tests, property-based tests (jqwik), service-level integration tests (Testcontainers), and cross-service end-to-end tests.

## Tasks

### Phase 1 — Project Scaffolding

- [x] 1.1 Scaffold Governance Service Spring Boot project
  - Create `governance-service/` Maven project with `pom.xml` declaring Spring Boot 3.x parent, Java 17, and dependencies: `spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `spring-kafka`, `flyway-core`, `postgresql`, `jakarta.validation-api`, `hibernate-validator`, `jackson-databind`, `jqwik`, `spring-boot-starter-test`, `mockito-core`, `testcontainers` (postgresql + kafka).
  - Add `src/main/resources/application.yml` with datasource, JPA, Flyway, and Kafka producer configuration placeholders.
  - Add `GovernanceServiceApplication.java` main class with `@SpringBootApplication`.

- [x] 1.2 Scaffold Audit Service Spring Boot project
  - Create `audit-service/` Maven project with `pom.xml` declaring Spring Boot 3.x parent, Java 17, and dependencies: `spring-boot-starter-data-jpa`, `spring-kafka`, `flyway-core`, `postgresql`, `jackson-databind`, `jqwik`, `spring-boot-starter-test`, `mockito-core`, `testcontainers` (postgresql + kafka).
  - Add `src/main/resources/application.yml` with datasource, JPA, Flyway, and Kafka consumer configuration placeholders.
  - Add `AuditServiceApplication.java` main class with `@SpringBootApplication`.

---

### Phase 2 — Database Schema & Flyway Migrations

- [x] 2.1 Create Governance Service Flyway migration
  - Create `governance-service/src/main/resources/db/migration/V1__create_policies_table.sql`.
  - SQL must create the `policies` table with columns: `id UUID PRIMARY KEY DEFAULT gen_random_uuid()`, `title VARCHAR(255) NOT NULL`, `description TEXT NOT NULL`, `status VARCHAR(50) NOT NULL DEFAULT 'DRAFT'`, `created_by VARCHAR(255) NOT NULL`, `created_at TIMESTAMPTZ NOT NULL DEFAULT now()`.
  - Validates: Requirement 1.4, 10.1

- [x] 2.2 Create Audit Service Flyway migration
  - Create `audit-service/src/main/resources/db/migration/V1__create_audit_logs_table.sql`.
  - SQL must create the `audit_logs` table with columns: `id UUID PRIMARY KEY DEFAULT gen_random_uuid()`, `event_type VARCHAR(100) NOT NULL`, `policy_id UUID NOT NULL`, `actor VARCHAR(255) NOT NULL`, `timestamp TIMESTAMPTZ NOT NULL`.
  - No foreign keys to any Governance Service table.
  - Validates: Requirement 7.2, 10.2


---

### Phase 3 — Governance Service: Domain Model

- [x] 3.1 Implement `PolicyStatus` enum
  - Create `governance-service/.../model/PolicyStatus.java` with values: `DRAFT`, `PENDING_APPROVAL`, `APPROVED`, `REJECTED`.

- [x] 3.2 Implement `Policy` JPA entity
  - Create `governance-service/.../model/Policy.java` annotated with `@Entity`, `@Table(name = "policies")`.
  - Fields: `UUID id` (`@Id`, `@GeneratedValue(UUID)`), `String title`, `String description`, `PolicyStatus status` (`@Enumerated(STRING)`), `String createdBy`, `Instant createdAt` (`updatable = false`).
  - Include no-arg constructor, all-arg constructor, and getters/setters.
  - Validates: Requirement 1.4

- [x] 3.3 Implement `PolicyEvent` Kafka payload DTO
  - Create `governance-service/.../model/event/PolicyEvent.java` with fields: `String eventType`, `UUID policyId`, `String actor`, `Instant timestamp`.
  - Include no-arg constructor, all-arg constructor, getters/setters.
  - Validates: Requirement 6.2

- [x] 3.4 Implement `CreatePolicyRequest` DTO
  - Create `governance-service/.../dto/CreatePolicyRequest.java` with fields: `String title`, `String description`, `String createdBy`.
  - Annotate each field with `@NotBlank`.
  - Validates: Requirement 1.2, 9.1

- [x] 3.5 Implement `ActorRequest` DTO
  - Create `governance-service/.../dto/ActorRequest.java` with field: `String actor`.
  - Annotate with `@NotBlank`.
  - Validates: Requirement 9.1

- [x] 3.6 Implement `PolicyResponse` DTO
  - Create `governance-service/.../dto/PolicyResponse.java` with fields: `UUID id`, `String title`, `String description`, `PolicyStatus status`, `String createdBy`, `Instant createdAt`.
  - Include a static factory method `PolicyResponse.from(Policy policy)`.
  - Validates: Requirement 1.1, 2.1, 2.3

---

### Phase 4 — Governance Service: Repository & Exceptions

- [x] 4.1 Implement `PolicyRepository`
  - Create `governance-service/.../repository/PolicyRepository.java` extending `JpaRepository<Policy, UUID>`.
  - No custom queries needed; all standard CRUD operations are inherited.
  - Validates: Requirement 1.4, 2.1, 2.3

- [x] 4.2 Implement custom exception classes
  - Create `PolicyNotFoundException.java` extending `RuntimeException`. Constructor accepts `UUID id` and formats message: `"Policy not found: <id>"`.
  - Create `InvalidStateTransitionException.java` extending `RuntimeException`. Constructor accepts `PolicyStatus current` and `PolicyStatus target`.
  - Create `KafkaPublishException.java` extending `RuntimeException`. Constructor accepts a message string and a `Throwable` cause.
  - Validates: Requirement 9.2, 9.3, 9.4


---

### Phase 5 — Governance Service: Kafka Producer

- [x] 5.1 Implement `PolicyEventProducer`
  - Create `governance-service/.../kafka/PolicyEventProducer.java` as a Spring `@Component`.
  - Inject `KafkaTemplate<String, PolicyEvent>`.
  - Implement `publish(PolicyEvent event)`: call `kafkaTemplate.send("governance-events", event.getPolicyId().toString(), event).get()` (synchronous blocking send).
  - Catch `ExecutionException` and `InterruptedException`; wrap in `KafkaPublishException` and rethrow.
  - Validates: Requirement 6.1, 6.2, 6.4

- [x] 5.2 Configure Kafka producer in `application.yml`
  - Set `spring.kafka.producer.key-serializer` to `StringSerializer`.
  - Set `spring.kafka.producer.value-serializer` to `JsonSerializer`.
  - Set `spring.kafka.producer.acks` to `all`.
  - Validates: Requirement 6.1, 6.2

---

### Phase 6 — Governance Service: Business Logic (State Machine + Service)

- [x] 6.1 Implement policy state machine transition table
  - In `PolicyService.java`, define a static `Map<PolicyStatus, Set<PolicyStatus>>` named `VALID_TRANSITIONS`: `DRAFT → {PENDING_APPROVAL}`, `PENDING_APPROVAL → {APPROVED, REJECTED}`, terminal states map to empty sets.
  - Implement `validateTransition(PolicyStatus current, PolicyStatus target)`: throw `InvalidStateTransitionException` when target is not in the allowed set.
  - Validates: Requirement 8.1, 8.2

- [x] 6.2 Implement `PolicyService.createPolicy`
  - Annotate with `@Transactional`. Build policy with `status = DRAFT` and `createdAt = Instant.now()`. Save, publish `policy-created` event, return saved policy.
  - If `KafkaPublishException` is thrown, the `@Transactional` context rolls back the persist.
  - Validates: Requirement 1.1, 1.3, 1.4, 6.4, 8.4

- [x] 6.3 Implement `PolicyService.getAllPolicies`
  - Return `policyRepository.findAll()`.
  - Validates: Requirement 2.1, 2.2

- [x] 6.4 Implement `PolicyService.getPolicyById`
  - Call `policyRepository.findById(id).orElseThrow(() -> new PolicyNotFoundException(id))`.
  - Validates: Requirement 2.3, 2.4

- [x] 6.5 Implement `PolicyService.submitPolicy`
  - Annotate with `@Transactional`. Load policy, validate transition to `PENDING_APPROVAL`, update status, publish `policy-submitted` event.
  - Validates: Requirement 3.1, 3.2, 3.3, 3.4, 8.3, 8.4

- [x] 6.6 Implement `PolicyService.approvePolicy`
  - Annotate with `@Transactional`. Load policy, validate transition to `APPROVED`, update status, publish `policy-approved` event.
  - Validates: Requirement 4.1, 4.2, 4.3, 4.4, 8.3, 8.4

- [x] 6.7 Implement `PolicyService.rejectPolicy`
  - Annotate with `@Transactional`. Load policy, validate transition to `REJECTED`, update status, publish `policy-rejected` event.
  - Validates: Requirement 5.1, 5.2, 5.3, 5.4, 8.3, 8.4


---

### Phase 7 — Governance Service: REST Controller & Global Exception Handler

- [x] 7.1 Implement `PolicyController`
  - Create `PolicyController.java` with `@RestController`, `@RequestMapping("/policies")`, inject `PolicyService`.
  - `POST /policies` — `@Valid @RequestBody CreatePolicyRequest`; return `ResponseEntity.status(201).body(PolicyResponse.from(policy))`.
  - `GET /policies` — return `List<PolicyResponse>` with `200 OK`.
  - `GET /policies/{id}` — return `PolicyResponse` with `200 OK`.
  - `POST /policies/{id}/submit`, `POST /policies/{id}/approve`, `POST /policies/{id}/reject` — each accepts `@Valid @RequestBody ActorRequest`, returns updated `PolicyResponse` with `200 OK`.
  - Validates: Requirement 1.1, 2.1, 2.3, 3.1, 4.1, 5.1

- [x] 7.2 Implement `GlobalExceptionHandler`
  - Create `GlobalExceptionHandler.java` with `@ControllerAdvice` and an `ErrorResponse` record containing `String message` and `String errorCode`.
  - `MethodArgumentNotValidException` → `400`, errorCode `VALIDATION_ERROR`. Collect all field errors into one combined message.
  - `PolicyNotFoundException` → `404`, errorCode `POLICY_NOT_FOUND`.
  - `InvalidStateTransitionException` → `409`, errorCode `INVALID_STATE_TRANSITION`.
  - `KafkaPublishException` → `500`, errorCode `KAFKA_PUBLISH_FAILURE`.
  - `Exception` (catch-all) → `500`, errorCode `INTERNAL_ERROR`.
  - Validates: Requirement 9.1, 9.2, 9.3, 9.4, 9.5

---

### Phase 8 — Audit Service: Domain Model & Repository

- [x] 8.1 Implement Audit Service `PolicyEvent` DTO
  - Create `audit-service/.../model/PolicyEvent.java` with fields `String eventType`, `UUID policyId`, `String actor`, `Instant timestamp`. No-arg constructor, getters/setters. Independent copy — no shared library.
  - Validates: Requirement 7.1

- [x] 8.2 Implement `AuditRecord` JPA entity
  - Create `AuditRecord.java` with `@Entity`, `@Table(name = "audit_logs")`.
  - Fields: `UUID id` (`@Id`, `@GeneratedValue(UUID)`), `String eventType` (`event_type`), `UUID policyId` (`policy_id`), `String actor`, `Instant timestamp`. No foreign key annotations.
  - Validates: Requirement 7.2, 10.2

- [x] 8.3 Implement `AuditRecordRepository`
  - Create `AuditRecordRepository.java` extending `JpaRepository<AuditRecord, UUID>`.
  - Validates: Requirement 7.1

---

### Phase 9 — Audit Service: Consumer & Persistence Logic

- [x] 9.1 Implement `AuditRecordService`
  - Create `AuditRecordService.java` as `@Service`. Implement `save(PolicyEvent event)`: map all fields to a new `AuditRecord` and call `auditRecordRepository.save(record)`.
  - Validates: Requirement 7.1, 7.2

- [ ] 9.2 Implement `AuditEventConsumer`
  - Create `AuditEventConsumer.java` as `@Component` with `@KafkaListener(topics = "governance-events", groupId = "audit-service-group")`.
  - If the deserialized value is null (error captured by `ErrorHandlingDeserializer`), log at `ERROR` level with the raw record and return without persisting.
  - On valid `PolicyEvent`, delegate to `AuditRecordService.save(event)`.
  - Validates: Requirement 7.1, 7.3, 7.4

- [ ] 9.3 Configure Kafka consumer in Audit Service `application.yml`
  - Set `spring.kafka.consumer.group-id` to `audit-service-group`.
  - Set `spring.kafka.consumer.value-deserializer` to `ErrorHandlingDeserializer`.
  - Set delegate class to `JsonDeserializer` with trusted packages.
  - Configure `DefaultErrorHandler` bean with log-and-skip recovery (no retries for deserialization failures).
  - Validates: Requirement 7.3


---

### Phase 10 — Governance Service: Unit Tests

- [ ] 10.1 Unit tests for `PolicyService` — state machine logic
  - Use JUnit 5 + Mockito; mock `PolicyRepository` and `PolicyEventProducer`.
  - Test all 6 valid transitions succeed; all invalid pairs throw `InvalidStateTransitionException`.
  - Test `createPolicy` happy path: verify `policyRepository.save` called, producer called with `eventType = "policy-created"`, returned policy has `status = DRAFT`.
  - Test Kafka failure on create: producer throws `KafkaPublishException`; verify exception propagates (rollback handled by Spring).
  - Test `submitPolicy`, `approvePolicy`, `rejectPolicy`: happy paths + 404 for unknown id + 409 for wrong source status.
  - Validates: Requirement 3.4, 4.4, 5.4, 8.1, 8.2

- [ ] 10.2 Unit tests for `GlobalExceptionHandler`
  - Use `@WebMvcTest(PolicyController.class)` with mocked `PolicyService`.
  - Verify each exception type maps to the correct HTTP status and `errorCode` field.
  - Verify `MethodArgumentNotValidException` message references all invalid fields simultaneously.
  - Validates: Requirement 9.1, 9.2, 9.3, 9.4, 9.5

- [ ] 10.3 Unit tests for `PolicyEventProducer`
  - Mock `KafkaTemplate`. Verify `send()` is called with topic `"governance-events"`, policy UUID as key, correct `PolicyEvent` payload.
  - Verify `ExecutionException` from `send().get()` is wrapped in `KafkaPublishException`.
  - Validates: Requirement 6.1, 6.2, 6.4

---

### Phase 11 — Audit Service: Unit Tests

- [ ] 11.1 Unit tests for `AuditEventConsumer`
  - Mock `AuditRecordService`. Verify `save()` called once with correctly mapped fields for a valid `PolicyEvent`.
  - Verify `save()` never called when value is null; verify error is logged.
  - Validates: Requirement 7.1, 7.3

- [ ] 11.2 Unit tests for `AuditRecordService`
  - Mock `AuditRecordRepository`. Verify `save()` is called with an `AuditRecord` whose fields exactly match the input `PolicyEvent`.
  - Validates: Requirement 7.1, 7.2


---

### Phase 12 — Property-Based Tests (jqwik)

> Each property test must include the comment `// Feature: governance-policy-management, Property N: <description>` and run a minimum of 100 tries (`@Property(tries = 100)`).

- [ ] 12.1 Property 2 — Invalid input rejection (PBT)
  - Location: `governance-service/.../pbt/InvalidInputRejectionPropertyTest.java`
  - Generate `CreatePolicyRequest` instances where at least one of `title`, `description`, or `createdBy` is blank or null.
  - Assert response status is `400` AND total policy count in the repository is unchanged.
  - Comment: `// Feature: governance-policy-management, Property 2: Invalid Input Rejection`
  - **Validates: Requirements 1.2, 9.1**

- [ ] 12.2 Property 3 — State machine: only valid transitions accepted (PBT)
  - Location: `governance-service/.../pbt/StateMachineInvalidTransitionPropertyTest.java`
  - Generate arbitrary `(PolicyStatus, transitionAction)` pairs that are NOT in `{(DRAFT, submit), (PENDING_APPROVAL, approve), (PENDING_APPROVAL, reject)}`.
  - Assert response status is `409` AND policy's persisted status equals the pre-transition status.
  - Comment: `// Feature: governance-policy-management, Property 3: State Machine — Only Valid Transitions Accepted`
  - **Validates: Requirements 3.2, 4.2, 5.2, 8.1, 8.2**

- [ ] 12.3 Property 4 — State machine: forward progress preserves target state (PBT)
  - Location: `governance-service/.../pbt/StateMachineForwardProgressPropertyTest.java`
  - Generate valid transition sequences (DRAFT→PENDING_APPROVAL→APPROVED or DRAFT→PENDING_APPROVAL→REJECTED).
  - After each transition returns `200 OK`, re-fetch via `GET /policies/{id}` and assert status equals the expected target.
  - Comment: `// Feature: governance-policy-management, Property 4: State Machine — Forward Progress Preserves Target State`
  - **Validates: Requirements 3.1, 4.1, 5.1, 8.3**

- [ ] 12.4 Property 6 — Kafka failure rolls back database state (PBT)
  - Location: `governance-service/.../pbt/KafkaFailureRollbackPropertyTest.java`
  - Force `PolicyEventProducer.publish()` to throw `KafkaPublishException` for any transition type.
  - Generate policies in the required source status and attempt the transition.
  - Assert response status is `500` AND persisted status remains equal to the pre-transition status.
  - Comment: `// Feature: governance-policy-management, Property 6: Kafka Failure Rolls Back Database State`
  - **Validates: Requirements 3.4, 4.4, 5.4, 6.4, 8.4**

- [ ] 12.5 Property 7 — Event payload serialization round trip (PBT)
  - Location: `governance-service/.../pbt/EventPayloadSerializationPropertyTest.java`
  - Generate arbitrary `PolicyEvent` instances with non-null `eventType`, `policyId`, `actor`, `timestamp`.
  - Serialize to JSON via `ObjectMapper`, deserialize back, assert all fields are equal.
  - Comment: `// Feature: governance-policy-management, Property 7: Event Payload Serialization Round Trip`
  - **Validates: Requirements 6.2, 7.1**

- [ ] 12.6 Property 8 — Audit record completeness (PBT)
  - Location: `audit-service/.../pbt/AuditRecordCompletenessPropertyTest.java`
  - Generate arbitrary valid `PolicyEvent` instances; pass each to `AuditRecordService.save()` with mocked repository; capture saved `AuditRecord`.
  - Assert all four fields (`eventType`, `policyId`, `actor`, `timestamp`) match the input event exactly.
  - Comment: `// Feature: governance-policy-management, Property 8: Audit Record Completeness`
  - **Validates: Requirements 7.1, 7.2**

- [ ] 12.7 Property 9 — Malformed messages skipped without consumer crash (PBT)
  - Location: `audit-service/.../pbt/MalformedMessageSkipPropertyTest.java`
  - Generate sequences of interleaved valid `PolicyEvent` payloads and malformed (random string) payloads.
  - Feed each through `AuditEventConsumer` with mocked `AuditRecordService`.
  - Assert `save()` call count equals the number of valid events, consumer does not throw, and no record is saved for malformed entries.
  - Comment: `// Feature: governance-policy-management, Property 9: Malformed Messages Are Skipped Without Consumer Crash`
  - **Validates: Requirement 7.3**


---

### Phase 13 — Governance Service: Integration Tests (Testcontainers)

- [ ] 13.1 Integration test: full policy lifecycle (create → submit → approve)
  - Use `@SpringBootTest` with Testcontainers for PostgreSQL and Kafka.
  - `POST /policies` → assert `201`, `status = DRAFT`, `id` returned.
  - `POST /policies/{id}/submit` → assert `200`, `status = PENDING_APPROVAL`.
  - `POST /policies/{id}/approve` → assert `200`, `status = APPROVED`.
  - Consume from `governance-events`; verify 3 events in order: `policy-created`, `policy-submitted`, `policy-approved`.
  - Validates: Requirement 1.1, 1.3, 3.1, 3.4, 4.1, 4.4, 6.1, 6.3

- [ ] 13.2 Integration test: full policy lifecycle (create → submit → reject)
  - Same setup as 13.1; call `POST /policies/{id}/reject` after submit.
  - Assert `200`, `status = REJECTED`; verify `policy-rejected` event on Kafka.
  - Validates: Requirement 5.1, 5.4

- [ ] 13.3 Integration test: 404 and 409 responses
  - `GET /policies/{id}` with unknown UUID → `404`, `errorCode: POLICY_NOT_FOUND`.
  - `POST /policies/{id}/approve` on a `DRAFT` policy → `409`, `errorCode: INVALID_STATE_TRANSITION`.
  - `POST /policies/{id}/submit` on an `APPROVED` policy → `409`.
  - Validates: Requirement 2.4, 3.2, 4.2, 5.2, 9.2, 9.3

- [ ] 13.4 Integration test: validation error on `POST /policies`
  - Blank `title` → `400`, `errorCode: VALIDATION_ERROR`, message references `title`.
  - All fields blank → `400`, message references all three fields simultaneously.
  - Validates: Requirement 1.2, 9.1

- [ ] 13.5 Integration test: Kafka failure triggers rollback
  - Override `PolicyEventProducer` with a spy throwing `KafkaPublishException` on `publish()`.
  - Call `POST /policies/{id}/submit` → assert `500`, `errorCode: KAFKA_PUBLISH_FAILURE`.
  - `GET /policies/{id}` → assert status is still `DRAFT`.
  - Validates: Requirement 3.4, 6.4, 8.4

---

### Phase 14 — Audit Service: Integration Tests (Testcontainers)

- [ ] 14.1 Integration test: valid event consumed and persisted
  - `@SpringBootTest` with Testcontainers PostgreSQL + Kafka.
  - Publish a well-formed `PolicyEvent` JSON to `governance-events`.
  - Wait with `Awaitility`; assert exactly one `audit_logs` row with matching fields.
  - Validates: Requirement 7.1, 7.2

- [ ] 14.2 Integration test: malformed JSON is skipped
  - Publish raw invalid JSON to `governance-events`.
  - Wait; assert no row inserted; consumer still alive.
  - Validates: Requirement 7.3

- [ ] 14.3 Integration test: malformed message followed by valid message
  - Publish malformed JSON, then a valid `PolicyEvent`.
  - Assert exactly one row in `audit_logs` (the valid event); consumer processed both without crash.
  - Validates: Requirement 7.3, 7.4

---

### Phase 15 — Cross-Service Integration Tests

- [ ] 15.1 Cross-service end-to-end test: create policy and verify audit record
  - Start both services via Testcontainers (shared Kafka, separate PostgreSQL instances).
  - Call `POST /policies` on the Governance Service.
  - Wait with `Awaitility` for Audit Service to consume and persist.
  - Assert one `audit_logs` row with `event_type = 'policy-created'` and matching `policy_id`.
  - Validates: Requirement 1.3, 6.1, 7.1

- [ ] 15.2 Cross-service end-to-end test: full lifecycle audit trail
  - Execute create → submit → approve via Governance Service REST API.
  - Wait for all 3 events to be processed by the Audit Service.
  - Assert `audit_logs` contains exactly 3 rows for the policy id with `event_type` values `policy-created`, `policy-submitted`, `policy-approved` in ascending `timestamp` order.
  - Validates: Requirement 6.5, 7.1, 7.4, 10.3, 10.4

- [ ] 15.3 Cross-service independence test: Audit Service unavailable
  - Execute a full policy lifecycle via the Governance Service without the Audit Service running.
  - Assert all REST responses succeed (`201`, `200`, `200`); Governance Service is unaffected.
  - Validates: Requirement 10.3


## Notes

- Both services are independently buildable Maven projects. No shared library module is introduced — the `PolicyEvent` DTO is intentionally duplicated to preserve service autonomy (Requirement 10).
- Property-based tests (Phase 12) require jqwik on the test classpath. Each test class must be annotated with `@ExtendWith(JqwikExtension.class)` and each property method with `@Property(tries = 100)`.
- Integration tests (Phases 13–15) use Testcontainers. A running Docker daemon is required. Tests should reuse containers via `@Container` with `static` fields where possible to reduce startup overhead.
- The cross-service tests in Phase 15 require both services to be wired into the same Testcontainers Docker network so that the Governance Service's published Kafka events reach the Audit Service consumer.
- The synchronous `KafkaTemplate.send().get()` pattern (Task 5.1) is intentional — it trades latency for the correctness guarantee that no database commit occurs without a confirmed broker ACK (design trade-off documented in the design document).
- Property 1 (Policy Creation Persistence Round Trip) and Property 5 (Kafka Event Published for Every Successful Transition) are covered by the integration tests in Phase 13 (13.1, 13.2) rather than as standalone jqwik property tests, as they require a running database and Kafka broker to be meaningful.

## Task Dependency Graph

```json
{
  "waves": [
    {
      "wave": 1,
      "tasks": ["1.1", "1.2"]
    },
    {
      "wave": 2,
      "tasks": ["2.1", "2.2", "3.1", "8.1"]
    },
    {
      "wave": 3,
      "tasks": ["3.2", "3.3", "3.4", "3.5", "3.6", "4.2", "5.2", "8.2", "9.3"]
    },
    {
      "wave": 4,
      "tasks": ["4.1", "5.1", "8.3"]
    },
    {
      "wave": 5,
      "tasks": ["6.1", "9.1"]
    },
    {
      "wave": 6,
      "tasks": ["6.2", "6.3", "6.4", "6.5", "6.6", "6.7", "9.2"]
    },
    {
      "wave": 7,
      "tasks": ["7.1", "7.2"]
    },
    {
      "wave": 8,
      "tasks": ["10.1", "10.2", "10.3", "11.1", "11.2"]
    },
    {
      "wave": 9,
      "tasks": ["12.1", "12.2", "12.3", "12.4", "12.5", "12.6", "12.7"]
    },
    {
      "wave": 10,
      "tasks": ["13.1", "13.2", "13.3", "13.4", "13.5", "14.1", "14.2", "14.3"]
    },
    {
      "wave": 11,
      "tasks": ["15.1", "15.2", "15.3"]
    }
  ]
}
```
