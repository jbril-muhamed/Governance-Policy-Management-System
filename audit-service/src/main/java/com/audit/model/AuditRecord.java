package com.audit.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/**
 * JPA entity representing an immutable audit record stored in the {@code audit_logs} table.
 *
 * <p>Each row captures a single policy domain event consumed from the {@code governance-events}
 * Kafka topic. No foreign key relationship to the Governance Service's {@code policies} table
 * exists — {@code policyId} is stored as plain data to preserve service autonomy.</p>
 *
 * <p>Validates: Requirement 7.2, 10.2</p>
 */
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

    // No-arg constructor (required by JPA)
    public AuditRecord() {
    }

    // All-arg constructor
    public AuditRecord(UUID id, String eventType, UUID policyId, String actor, Instant timestamp) {
        this.id = id;
        this.eventType = eventType;
        this.policyId = policyId;
        this.actor = actor;
        this.timestamp = timestamp;
    }

    // Getters and setters

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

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
