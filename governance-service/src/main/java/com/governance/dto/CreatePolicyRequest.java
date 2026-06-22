package com.governance.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Request DTO for creating a new governance policy.
 *
 * Validates: Requirement 1.2, 9.1
 */
public class CreatePolicyRequest {

    @NotBlank
    private String title;

    @NotBlank
    private String description;

    @NotBlank
    private String createdBy;

    // No-arg constructor (required for Jackson deserialization)
    public CreatePolicyRequest() {
    }

    // All-arg constructor
    public CreatePolicyRequest(String title, String description, String createdBy) {
        this.title = title;
        this.description = description;
        this.createdBy = createdBy;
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

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }
}
