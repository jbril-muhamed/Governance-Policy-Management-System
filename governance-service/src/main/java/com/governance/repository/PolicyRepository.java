package com.governance.repository;

import com.governance.model.Policy;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface PolicyRepository extends JpaRepository<Policy, UUID> {
    // All standard CRUD operations are inherited from JpaRepository:
    // save, findById, findAll, deleteById, count, existsById, etc.
}
