package com.audit.model;

import java.time.Instant;
import java.util.UUID;

/**
 * Deserialization DTO for Kafka events consumed from the {@code governance-events} topic.
 *
 * <p>This is an independent copy of the event schema — no shared library is used.
 * The field names and types must mirror the JSON produced by the Governance Service.</p>
 *
 * <p>Validates: Requirement 7.1</p>
 */
public class PolicyEvent {

    private String eventType;
    private UUID policyId;
    private String actor;
    private Instant timestamp;

    // No-arg constructor (required for Jackson deserialization)
    public PolicyEvent() {
    }

    // Getters and setters

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public UUID getPolicyId() {
        return policyId;
    }

    public void setPolicyId(UUID policyId) {
        this.policyId = policyId;
    }

    public String getActor() {
        return actor;
    }

    public void setActor(String actor) {
        this.actor = actor;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(Instant timestamp) {
        this.timestamp = timestamp;
    }
}
