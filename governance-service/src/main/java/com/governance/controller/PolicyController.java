package com.governance.controller;

import com.governance.dto.ActorRequest;
import com.governance.dto.CreatePolicyRequest;
import com.governance.dto.PolicyResponse;
import com.governance.service.PolicyService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * REST controller for governance policy lifecycle management.
 *
 * <p>Exposes endpoints for creating, retrieving, and transitioning governance policies
 * through their lifecycle states (DRAFT → PENDING_APPROVAL → APPROVED/REJECTED).</p>
 *
 * <p>Validates: Requirements 1.1, 2.1, 2.3, 3.1, 4.1, 5.1</p>
 */
@RestController
@RequestMapping("/policies")
public class PolicyController {

    private final PolicyService policyService;

    public PolicyController(PolicyService policyService) {
        this.policyService = policyService;
    }

    /**
     * Creates a new governance policy with status {@code DRAFT}.
     *
     * @param request the creation request containing title, description, and createdBy
     * @return {@code 201 Created} with the created {@link PolicyResponse}
     */
    @PostMapping
    public ResponseEntity<PolicyResponse> createPolicy(
            @Valid @RequestBody CreatePolicyRequest request) {
        PolicyResponse response = PolicyResponse.from(policyService.createPolicy(request));
        return ResponseEntity.status(201).body(response);
    }

    /**
     * Returns all governance policies.
     *
     * @return {@code 200 OK} with the list of all {@link PolicyResponse} objects
     */
    @GetMapping
    public ResponseEntity<List<PolicyResponse>> getAllPolicies() {
        List<PolicyResponse> policies = policyService.getAllPolicies()
                .stream()
                .map(PolicyResponse::from)
                .collect(Collectors.toList());
        return ResponseEntity.ok(policies);
    }

    /**
     * Returns the policy with the given id.
     *
     * @param id the UUID of the policy to retrieve
     * @return {@code 200 OK} with the {@link PolicyResponse}
     */
    @GetMapping("/{id}")
    public ResponseEntity<PolicyResponse> getPolicyById(@PathVariable UUID id) {
        PolicyResponse response = PolicyResponse.from(policyService.getPolicyById(id));
        return ResponseEntity.ok(response);
    }

    /**
     * Submits a policy for approval, transitioning it from {@code DRAFT} to
     * {@code PENDING_APPROVAL}.
     *
     * @param id      the UUID of the policy to submit
     * @param request the actor request identifying who is performing the action
     * @return {@code 200 OK} with the updated {@link PolicyResponse}
     */
    @PostMapping("/{id}/submit")
    public ResponseEntity<PolicyResponse> submitPolicy(
            @PathVariable UUID id,
            @Valid @RequestBody ActorRequest request) {
        PolicyResponse response = PolicyResponse.from(
                policyService.submitPolicy(id, request.getActor()));
        return ResponseEntity.ok(response);
    }

    /**
     * Approves a policy, transitioning it from {@code PENDING_APPROVAL} to
     * {@code APPROVED}.
     *
     * @param id      the UUID of the policy to approve
     * @param request the actor request identifying who is performing the action
     * @return {@code 200 OK} with the updated {@link PolicyResponse}
     */
    @PostMapping("/{id}/approve")
    public ResponseEntity<PolicyResponse> approvePolicy(
            @PathVariable UUID id,
            @Valid @RequestBody ActorRequest request) {
        PolicyResponse response = PolicyResponse.from(
                policyService.approvePolicy(id, request.getActor()));
        return ResponseEntity.ok(response);
    }

    /**
     * Rejects a policy, transitioning it from {@code PENDING_APPROVAL} to
     * {@code REJECTED}.
     *
     * @param id      the UUID of the policy to reject
     * @param request the actor request identifying who is performing the action
     * @return {@code 200 OK} with the updated {@link PolicyResponse}
     */
    @PostMapping("/{id}/reject")
    public ResponseEntity<PolicyResponse> rejectPolicy(
            @PathVariable UUID id,
            @Valid @RequestBody ActorRequest request) {
        PolicyResponse response = PolicyResponse.from(
                policyService.rejectPolicy(id, request.getActor()));
        return ResponseEntity.ok(response);
    }
}
