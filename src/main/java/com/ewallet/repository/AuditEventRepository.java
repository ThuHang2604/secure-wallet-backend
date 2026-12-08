package com.ewallet.repository;

import org.springframework.data.repository.Repository;

import com.ewallet.entity.AuditEvent;

// Not a JpaRepository: the log can only be added to
public interface AuditEventRepository extends Repository<AuditEvent, Long> {

    AuditEvent save(AuditEvent event);
}
