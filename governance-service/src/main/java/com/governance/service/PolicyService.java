package com.governance.service;

import com.governance.dto.CreatePolicyRequest;
import com.governance.exception.InvalidStateTransitionException;
import com.governance.exception.PolicyNotFoundException;
import com.governance.kafka.PolicyEventProducer;
import com.governance.model.Policy;
import com.governance.model.PolicyStatus;
import com.governance.model.event.PolicyEvent;
import com.governance.repository.PolicyRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Core business logic for the Governance Policy Management System.
 *
 * <p>This service owns the policy state machine and is the single authoritative
 * location where illegal state transitions are rejected before any database write
 * or Kafka publish is attempted.</p>
 *
 * <p>Validates: Requirements 8.1, 8.2 (state machine transition table)</p>
 */
@Service
public class PolicyService {

    /**
     * Centralised state machine transition table.
     *
     * <p>Allowed transitions:</p>
     * <ul>
     *   <li>{@code DRAFT} → {@code PENDING_APPROVAL}</li>
     *   <li>{@code PENDING_APPROVAL} → {@code APPROVED}</li>
     *   <li>{@code PENDING_APPROVAL} → {@code REJECTED}</li>
     *   <li>{@code APPROVED} → (terminal, no valid targets)</li>
     *   <li>{@code REJECTED} → (terminal, no valid targets)</li>
     * </ul>
     */
    static final Map<PolicyStatus, Set<PolicyStatus>> VALID_TRANSITIONS;

    static {
        Map<PolicyStatus, Set<PolicyStatus>> transitions = new EnumMap<>(PolicyStatus.class);

        transitions.put(PolicyStatus.DRAFT,
                EnumSet.of(PolicyStatus.PENDING_APPROVAL));

        transitions.put(PolicyStatus.PENDING_APPROVAL,
                EnumSet.of(PolicyStatus.APPROVED, PolicyStatus.REJECTED));

        // Terminal states — no outgoing transitions allowed
        transitions.put(PolicyStatus.APPROVED,
                Collections.emptySet());

        transitions.put(PolicyStatus.REJECTED,
                Collections.emptySet());

        VALID_TRANSITIONS = Collections.unmodifiableMap(transitions);
    }

    private final PolicyRepository policyRepository;
    private final PolicyEventProducer policyEventProducer;

    public PolicyService(PolicyRepository policyRepository,
                         PolicyEventProducer policyEventProducer) {
        this.policyRepository = policyRepository;
        this.policyEventProducer = policyEventProducer;
    }

    /**
     * Validates that a transition from {@code current} to {@code target} is permitted
     * by the state machine.
     *
     * <p>This method is called before any database write or Kafka publish so that
     * illegal transitions are detected early and no partial state changes are made.</p>
     *
     * @param current the policy's current {@link PolicyStatus}
     * @param target  the desired next {@link PolicyStatus}
     * @throws InvalidStateTransitionException if the transition is not in
     *                                         {@link #VALID_TRANSITIONS}
     * @see PolicyStatus
     * <p>Validates: Requirements 8.1, 8.2</p>
     */
    public void validateTransition(PolicyStatus current, PolicyStatus target) {
        Set<PolicyStatus> allowed = VALID_TRANSITIONS.getOrDefault(current, Collections.emptySet());
        if (!allowed.contains(target)) {
            throw new InvalidStateTransitionException(current, target);
        }
    }

    /**
     * Creates a new governance policy from the supplied request and persists it with
     * {@code status = DRAFT}.
     *
     * <p>The method is transactional: if the Kafka event publish fails (throwing a
     * {@link com.governance.exception.KafkaPublishException}), Spring rolls back the
     * database persist so no partial state is committed.</p>
     *
     * @param request non-null request carrying title, description and createdBy
     * @return the persisted {@link Policy} entity (including the generated {@code id})
     * @throws com.governance.exception.KafkaPublishException if publishing the
     *         {@code policy-created} event to Kafka fails — triggers a transaction rollback
     * <p>Validates: Requirements 1.1, 1.3, 1.4, 6.4, 8.4</p>
     */
    @Transactional
    public Policy createPolicy(CreatePolicyRequest request) {
        Policy policy = new Policy();
        policy.setTitle(request.getTitle());
        policy.setDescription(request.getDescription());
        policy.setCreatedBy(request.getCreatedBy());
        policy.setStatus(PolicyStatus.DRAFT);
        policy.setCreatedAt(Instant.now());

        Policy savedPolicy = policyRepository.save(policy);

        PolicyEvent event = new PolicyEvent(
                "policy-created",
                savedPolicy.getId(),
                savedPolicy.getCreatedBy(),
                savedPolicy.getCreatedAt()
        );
        policyEventProducer.publish(event);

        return savedPolicy;
    }

    /**
     * Returns all persisted governance policies.
     *
     * @return unordered list of all {@link Policy} entities; empty list if none exist
     * <p>Validates: Requirements 2.1, 2.2</p>
     */
    public List<Policy> getAllPolicies() {
        return policyRepository.findAll();
    }

    /**
     * Returns the policy with the given {@code id}.
     *
     * @param id the UUID of the policy to retrieve
     * @return the matching {@link Policy} entity
     * @throws PolicyNotFoundException if no policy with the given {@code id} exists
     * <p>Validates: Requirements 2.3, 2.4</p>
     */
    public Policy getPolicyById(UUID id) {
        return policyRepository.findById(id)
                .orElseThrow(() -> new PolicyNotFoundException(id));
    }

    /**
     * Transitions the given policy from {@code DRAFT} to {@code PENDING_APPROVAL} and
     * publishes a {@code policy-submitted} event.
     *
     * <p>The method is transactional: if the Kafka publish fails the database update is
     * rolled back and the caller receives a {@link com.governance.exception.KafkaPublishException}.</p>
     *
     * @param id    the UUID of the policy to submit
     * @param actor the identity of the actor performing the submission
     * @return the updated {@link Policy} entity with {@code status = PENDING_APPROVAL}
     * @throws PolicyNotFoundException         if no policy with {@code id} exists
     * @throws InvalidStateTransitionException if the policy is not in {@code DRAFT} status
     * @throws com.governance.exception.KafkaPublishException if the Kafka publish fails
     * <p>Validates: Requirements 3.1, 3.2, 3.3, 3.4, 8.3, 8.4</p>
     */
    @Transactional
    public Policy submitPolicy(UUID id, String actor) {
        Policy policy = getPolicyById(id);
        validateTransition(policy.getStatus(), PolicyStatus.PENDING_APPROVAL);

        policy.setStatus(PolicyStatus.PENDING_APPROVAL);
        Policy savedPolicy = policyRepository.save(policy);

        PolicyEvent event = new PolicyEvent(
                "policy-submitted",
                savedPolicy.getId(),
                actor,
                Instant.now()
        );
        policyEventProducer.publish(event);

        return savedPolicy;
    }

    /**
     * Transitions the given policy from {@code PENDING_APPROVAL} to {@code APPROVED} and
     * publishes a {@code policy-approved} event.
     *
     * <p>The method is transactional: if the Kafka publish fails the database update is
     * rolled back and the caller receives a {@link com.governance.exception.KafkaPublishException}.</p>
     *
     * @param id    the UUID of the policy to approve
     * @param actor the identity of the actor performing the approval
     * @return the updated {@link Policy} entity with {@code status = APPROVED}
     * @throws PolicyNotFoundException         if no policy with {@code id} exists
     * @throws InvalidStateTransitionException if the policy is not in {@code PENDING_APPROVAL} status
     * @throws com.governance.exception.KafkaPublishException if the Kafka publish fails
     * <p>Validates: Requirements 4.1, 4.2, 4.3, 4.4, 8.3, 8.4</p>
     */
    @Transactional
    public Policy approvePolicy(UUID id, String actor) {
        Policy policy = getPolicyById(id);
        validateTransition(policy.getStatus(), PolicyStatus.APPROVED);

        policy.setStatus(PolicyStatus.APPROVED);
        Policy savedPolicy = policyRepository.save(policy);

        PolicyEvent event = new PolicyEvent(
                "policy-approved",
                savedPolicy.getId(),
                actor,
                Instant.now()
        );
        policyEventProducer.publish(event);

        return savedPolicy;
    }

    /**
     * Transitions the given policy from {@code PENDING_APPROVAL} to {@code REJECTED} and
     * publishes a {@code policy-rejected} event.
     *
     * <p>The method is transactional: if the Kafka publish fails the database update is
     * rolled back and the caller receives a {@link com.governance.exception.KafkaPublishException}.</p>
     *
     * @param id    the UUID of the policy to reject
     * @param actor the identity of the actor performing the rejection
     * @return the updated {@link Policy} entity with {@code status = REJECTED}
     * @throws PolicyNotFoundException         if no policy with {@code id} exists
     * @throws InvalidStateTransitionException if the policy is not in {@code PENDING_APPROVAL} status
     * @throws com.governance.exception.KafkaPublishException if the Kafka publish fails
     * <p>Validates: Requirements 5.1, 5.2, 5.3, 5.4, 8.3, 8.4</p>
     */
    @Transactional
    public Policy rejectPolicy(UUID id, String actor) {
        Policy policy = getPolicyById(id);
        validateTransition(policy.getStatus(), PolicyStatus.REJECTED);

        policy.setStatus(PolicyStatus.REJECTED);
        Policy savedPolicy = policyRepository.save(policy);

        PolicyEvent event = new PolicyEvent(
                "policy-rejected",
                savedPolicy.getId(),
                actor,
                Instant.now()
        );
        policyEventProducer.publish(event);

        return savedPolicy;
    }
}
