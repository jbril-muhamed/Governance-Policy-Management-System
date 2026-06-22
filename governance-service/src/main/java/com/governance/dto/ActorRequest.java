package com.governance.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Request DTO for policy lifecycle actions (submit, approve, reject).
 *
 * Validates: Requirement 9.1
 */
public class ActorRequest {

    @NotBlank
    private String actor;

    // No-arg constructor (required for Jackson deserialization)
    public ActorRequest() {
    }

    // All-arg constructor
    public ActorRequest(String actor) {
        this.actor = actor;
    }

    public String getActor() {
        return actor;
    }

    public void setActor(String actor) {
        this.actor = actor;
    }
}
