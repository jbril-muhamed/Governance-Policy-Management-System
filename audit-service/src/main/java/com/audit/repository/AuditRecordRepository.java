package com.audit.repository;

import com.audit.model.AuditRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * Spring Data JPA repository for {@link AuditRecord} entities.
 *
 * <p>Inherits standard CRUD operations from {@link JpaRepository}. No custom queries
 * are needed — all persistence needs are satisfied by the inherited methods.</p>
 *
 * <p>Validates: Requirement 7.1</p>
 */
@Repository
public interface AuditRecordRepository extends JpaRepository<AuditRecord, UUID> {
}
