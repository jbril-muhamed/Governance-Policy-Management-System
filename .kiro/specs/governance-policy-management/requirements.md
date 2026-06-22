# Requirements Document

## Introduction

This document defines the requirements for a **Governance Policy Management System** with **Audit Logging**, implemented as two independent Spring Boot microservices. The Governance Service manages the full lifecycle of governance policies via a REST API and publishes domain events to Apache Kafka. The Audit Service consumes those events asynchronously and persists them as immutable audit records in its own PostgreSQL database. Communication between services is entirely event-driven, ensuring loose coupling and traceability of all policy actions.

---

## Glossary

- **Governance_Service**: The Spring Boot microservice responsible for creating and managing governance policies and publishing lifecycle events to Kafka.
- **Audit_Service**: The Spring Boot microservice that consumes Kafka events and stores them as immutable audit log records.
- **Policy**: A governance artifact with a title, description, owner, status, and timestamps, persisted in the Governance_Service database.
- **Audit_Record**: An immutable record stored by the Audit_Service representing a single governance event (creation, submission, approval, or rejection).
- **Kafka_Producer**: The component within the Governance_Service that publishes events to the `governance-events` Kafka topic.
- **Kafka_Consumer**: The component within the Audit_Service that subscribes to the `governance-events` Kafka topic.
- **Policy_Status**: The current lifecycle state of a Policy. Valid values are: `DRAFT`, `PENDING_APPROVAL`, `APPROVED`, `REJECTED`.
- **Actor**: The identifier of the user or system that initiated a policy action.
- **Event_Payload**: A JSON object with fields `eventType`, `policyId`, `actor`, and `timestamp` published to Kafka on each policy lifecycle transition.
- **governance-events**: The Kafka topic to which the Governance_Service publishes all policy lifecycle events.

---

## Requirements

---

### Requirement 1: Create a Governance Policy

**User Story:** As a policy author, I want to create a new governance policy with a title, description, and creator identifier, so that the policy is persisted and available for further lifecycle actions.

#### Acceptance Criteria

1. WHEN a `POST /policies` request is received with a valid `title`, `description`, and `createdBy` field, THE Governance_Service SHALL persist a new Policy record with `status` set to `DRAFT` and return a `201 Created` response containing the full Policy representation including the generated `id` and `createdAt` timestamp.
2. IF a `POST /policies` request is received with one or more missing or blank `title`, `description`, or `createdBy` fields, THEN THE Governance_Service SHALL return a `400 Bad Request` response containing a single validation error message that identifies all missing or blank fields simultaneously.
3. WHEN a Policy is successfully created, THE Kafka_Producer SHALL publish an event to the `governance-events` topic with `eventType` set to `policy-created`, the generated `policyId`, the `createdBy` value as `actor`, and the creation timestamp.
4. THE Governance_Service SHALL persist the Policy with the fields `id`, `title`, `description`, `status`, `created_by`, and `created_at` in the `policies` table.

---

### Requirement 2: Retrieve Governance Policies

**User Story:** As a policy reviewer, I want to retrieve one or all governance policies, so that I can inspect their current state and details.

#### Acceptance Criteria

1. WHEN a `GET /policies` request is received, THE Governance_Service SHALL return a `200 OK` response containing a list of all persisted Policy records, each including `id`, `title`, `description`, `status`, `created_by`, and `created_at`.
2. WHEN a `GET /policies` request is received and no policies exist, THE Governance_Service SHALL return a `200 OK` response containing an empty list.
3. WHEN a `GET /policies/{id}` request is received with a valid `id` that corresponds to an existing Policy, THE Governance_Service SHALL return a `200 OK` response containing the full Policy representation for that `id`.
4. IF a `GET /policies/{id}` request is received with an `id` that does not correspond to any existing Policy, THEN THE Governance_Service SHALL return a `404 Not Found` response containing a descriptive error message.

---

### Requirement 3: Submit a Policy for Approval

**User Story:** As a policy author, I want to submit a draft policy for approval, so that it enters the review process.

#### Acceptance Criteria

1. WHEN a `POST /policies/{id}/submit` request is received and the identified Policy has `status` equal to `DRAFT`, THE Governance_Service SHALL update the Policy `status` to `PENDING_APPROVAL` and return a `200 OK` response containing the updated Policy representation.
2. IF a `POST /policies/{id}/submit` request is received and the identified Policy has a `status` other than `DRAFT`, THEN THE Governance_Service SHALL return a `409 Conflict` response containing a descriptive error message indicating the invalid status transition.
3. IF a `POST /policies/{id}/submit` request is received with an `id` that does not correspond to any existing Policy, THEN THE Governance_Service SHALL return a `404 Not Found` response containing a descriptive error message.
4. WHEN a Policy `status` is successfully updated to `PENDING_APPROVAL`, THE Kafka_Producer SHALL publish an event to the `governance-events` topic with `eventType` set to `policy-submitted`, the `policyId`, the requesting `actor`, and the submission timestamp. IF the Kafka_Producer fails to publish the event, THEN THE Governance_Service SHALL roll back the `status` update so that the Policy `status` remains `DRAFT` and the caller receives a `500 Internal Server Error` response.

---

### Requirement 4: Approve a Policy

**User Story:** As a policy approver, I want to approve a policy that is pending review, so that it becomes an active governance policy.

#### Acceptance Criteria

1. WHEN a `POST /policies/{id}/approve` request is received and the identified Policy has `status` equal to `PENDING_APPROVAL`, THE Governance_Service SHALL update the Policy `status` to `APPROVED` and return a `200 OK` response containing the updated Policy representation.
2. IF a `POST /policies/{id}/approve` request is received and the identified Policy has a `status` other than `PENDING_APPROVAL`, THEN THE Governance_Service SHALL return a `409 Conflict` response containing a descriptive error message indicating the invalid status transition.
3. IF a `POST /policies/{id}/approve` request is received with an `id` that does not correspond to any existing Policy, THEN THE Governance_Service SHALL return a `404 Not Found` response containing a descriptive error message.
4. WHEN a Policy `status` is successfully updated to `APPROVED`, THE Kafka_Producer SHALL publish an event to the `governance-events` topic with `eventType` set to `policy-approved`, the `policyId`, the requesting `actor`, and the approval timestamp. IF the Kafka_Producer fails to publish the event, THEN THE Governance_Service SHALL roll back the `status` update so that the Policy `status` remains `PENDING_APPROVAL` and the caller receives a `500 Internal Server Error` response.

---

### Requirement 5: Reject a Policy

**User Story:** As a policy approver, I want to reject a policy that is pending review, so that the author is informed the policy did not pass review.

#### Acceptance Criteria

1. WHEN a `POST /policies/{id}/reject` request is received and the identified Policy has `status` equal to `PENDING_APPROVAL`, THE Governance_Service SHALL update the Policy `status` to `REJECTED` and return a `200 OK` response containing the updated Policy representation.
2. IF a `POST /policies/{id}/reject` request is received and the identified Policy has a `status` other than `PENDING_APPROVAL`, THEN THE Governance_Service SHALL return a `409 Conflict` response containing a descriptive error message indicating the invalid status transition.
3. IF a `POST /policies/{id}/reject` request is received with an `id` that does not correspond to any existing Policy, THEN THE Governance_Service SHALL return a `404 Not Found` response containing a descriptive error message.
4. WHEN a Policy `status` is successfully updated to `REJECTED`, THE Kafka_Producer SHALL publish an event to the `governance-events` topic with `eventType` set to `policy-rejected`, the `policyId`, the requesting `actor`, and the rejection timestamp. IF the Kafka_Producer fails to publish the event, THEN THE Governance_Service SHALL roll back the `status` update so that the Policy `status` remains `PENDING_APPROVAL` and the caller receives a `500 Internal Server Error` response.

---

### Requirement 6: Publish Policy Lifecycle Events to Kafka

**User Story:** As a system integrator, I want the Governance Service to publish structured events to Kafka for every policy lifecycle transition, so that downstream services can react to policy changes without coupling to the Governance Service.

#### Acceptance Criteria

1. THE Kafka_Producer SHALL publish all policy lifecycle events to the Kafka topic named `governance-events`.
2. THE Kafka_Producer SHALL serialize each Event_Payload as a JSON object containing the fields `eventType`, `policyId`, `actor`, and `timestamp`.
3. THE Kafka_Producer SHALL use one of the following values for `eventType`: `policy-created`, `policy-submitted`, `policy-approved`, or `policy-rejected`.
4. WHEN Kafka is unavailable at the time of publishing, THE Governance_Service SHALL log the error first, then return a `500 Internal Server Error` response to the caller, ensuring no database state change is committed without the accompanying event being successfully published.
5. THE Kafka_Producer SHALL assign each published event a monotonically increasing `timestamp` value representing the UTC instant at which the lifecycle transition was applied.

---

### Requirement 7: Consume Kafka Events and Persist Audit Records

**User Story:** As a compliance officer, I want every governance event to be captured as an immutable audit record, so that I have a complete and traceable history of all policy actions.

#### Acceptance Criteria

1. WHEN the Kafka_Consumer receives a message from the `governance-events` topic, THE Audit_Service SHALL parse the Event_Payload and persist a new Audit_Record containing `event_type`, `policy_id`, `actor`, and `timestamp` in the `audit_logs` table.
2. THE Audit_Service SHALL persist Audit_Records with the fields `id`, `event_type`, `policy_id`, `actor`, and `timestamp` in the `audit_logs` table.
3. IF the Kafka_Consumer receives a message with a malformed or unparseable Event_Payload, THEN THE Audit_Service SHALL log the error including the raw message content and SHALL NOT attempt to persist any record derived from that message, skipping to the next message without crashing the consumer.
4. WHILE the Kafka_Consumer is running, THE Audit_Service SHALL process incoming events from the `governance-events` topic in the order they are received within each partition.
5. THE Audit_Service SHALL maintain its own PostgreSQL database schema independent of the Governance_Service database schema.

---

### Requirement 8: Policy Lifecycle State Machine Enforcement

**User Story:** As a system designer, I want the policy lifecycle transitions to be strictly enforced, so that a policy can only move through its defined states and invalid transitions are rejected.

#### Acceptance Criteria

1. THE Governance_Service SHALL enforce that a Policy transitions only through the valid paths: `DRAFT` → `PENDING_APPROVAL` → `APPROVED`, or `DRAFT` → `PENDING_APPROVAL` → `REJECTED`.
2. IF a state transition is requested that is not defined in the valid lifecycle paths, THEN THE Governance_Service SHALL reject the request and return a `409 Conflict` response without modifying the Policy.
3. THE Governance_Service SHALL persist each valid state transition atomically so that the resulting persisted `status` matches exactly the requested target state and a Policy is never observable in an intermediate or undefined state.
4. WHERE a policy lifecycle transition produces a Kafka event, THE Governance_Service SHALL publish the event in the same logical operation as the database update, ensuring the persisted status and the published event are consistent.

---

### Requirement 9: API Data Validation and Error Handling

**User Story:** As an API consumer, I want the REST API to return clear, structured error responses for all invalid requests, so that I can diagnose and correct integration issues quickly.

#### Acceptance Criteria

1. THE Governance_Service SHALL return `400 Bad Request` for all requests that fail input validation, including a response body that identifies each invalid or missing field.
2. THE Governance_Service SHALL return `404 Not Found` for all requests that reference a `policyId` that does not exist in the `policies` table.
3. THE Governance_Service SHALL return `409 Conflict` for all requests that attempt an invalid policy lifecycle transition.
4. THE Governance_Service SHALL return `500 Internal Server Error` for all unhandled internal errors, including infrastructure failures such as database or Kafka unavailability.
5. WHEN an error response is returned, THE Governance_Service SHALL include a response body with a human-readable `message` field and a machine-readable `errorCode` field.

---

### Requirement 10: Service Independence and Persistence

**User Story:** As an operations engineer, I want each service to own its own database schema and operate independently, so that a failure or schema change in one service does not affect the other.

#### Acceptance Criteria

1. THE Governance_Service SHALL maintain exclusive ownership of the `policies` table and SHALL NOT share its database schema with the Audit_Service.
2. THE Audit_Service SHALL maintain exclusive ownership of the `audit_logs` table and SHALL NOT share its database schema with the Governance_Service.
3. WHEN the Audit_Service is unavailable, THE Governance_Service SHALL continue to accept and process policy requests and publish events to Kafka without degradation.
4. WHEN the Governance_Service is unavailable, THE Audit_Service SHALL continue to consume and persist previously published Kafka events without degradation.
