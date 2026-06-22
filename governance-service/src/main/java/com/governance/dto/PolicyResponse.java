package com.governance.dto;

import com.governance.model.Policy;
import com.governance.model.PolicyStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * DTO representing a policy in API responses.
 * Validates: Requirement 1.1, 2.1, 2.3
 */
public class PolicyResponse {

    private UUID id;
    private String title;
    private String description;
    private PolicyStatus status;
    private String createdBy;
    private Instant createdAt;

    // No-arg constructor
    public PolicyResponse() {
    }

    // All-arg constructor
    public PolicyResponse(UUID id, String title, String description, PolicyStatus status,
                          String createdBy, Instant createdAt) {
        this.id = id;
        this.title = title;
        this.description = description;
        this.status = status;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    /**
     * Static factory method that maps a {@link Policy} entity to a {@link PolicyResponse}.
     *
     * @param policy the source policy entity; must not be null
     * @return a new {@code PolicyResponse} populated from the given policy
     */
    public static PolicyResponse from(Policy policy) {
        return new PolicyResponse(
                policy.getId(),
                policy.getTitle(),
                policy.getDescription(),
                policy.getStatus(),
                policy.getCreatedBy(),
                policy.getCreatedAt()
        );
    }

    // Getters and setters

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public PolicyStatus getStatus() {
        return status;
    }

    public void setStatus(PolicyStatus status) {
        this.status = status;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
