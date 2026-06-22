package com.audit.service;

import com.audit.model.AuditRecord;
import com.audit.model.PolicyEvent;
import com.audit.repository.AuditRecordRepository;
import org.springframework.stereotype.Service;

/**
 * Service responsible for persisting consumed policy events as immutable audit records.
 *
 * <p>Maps every field of the incoming {@link PolicyEvent} to a new {@link AuditRecord}
 * and delegates persistence to {@link AuditRecordRepository}.</p>
 *
 * <p>Validates: Requirement 7.1, 7.2</p>
 */
@Service
public class AuditRecordService {

    private final AuditRecordRepository auditRecordRepository;

    public AuditRecordService(AuditRecordRepository auditRecordRepository) {
        this.auditRecordRepository = auditRecordRepository;
    }

    /**
     * Maps all fields of the given {@link PolicyEvent} to a new {@link AuditRecord}
     * and persists it.
     *
     * @param event the policy event received from Kafka; must not be {@code null}
     * @return the saved {@link AuditRecord} with its generated {@code id}
     */
    public AuditRecord save(PolicyEvent event) {
        AuditRecord record = new AuditRecord();
        record.setEventType(event.getEventType());
        record.setPolicyId(event.getPolicyId());
        record.setActor(event.getActor());
        record.setTimestamp(event.getTimestamp());
        return auditRecordRepository.save(record);
    }
}
