package com.governance.model.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Kafka event payload DTO published by the Governance Service to the
 * {@code governance-events} topic on every policy lifecycle transition.
 *
 * <p>Validates: Requirement 6.2</p>
 */
public class PolicyEvent {

    private String eventType;
    private UUID policyId;
    private String actor;
    private Instant timestamp;

    // No-arg constructor (required for Jackson deserialization)
    public PolicyEvent() {
    }

    // All-arg constructor
    public PolicyEvent(String eventType, UUID policyId, String actor, Instant timestamp) {
        this.eventType = eventType;
        this.policyId = policyId;
        this.actor = actor;
        this.timestamp = timestamp;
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
