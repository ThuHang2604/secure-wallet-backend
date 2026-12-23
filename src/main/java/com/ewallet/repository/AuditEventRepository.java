package com.ewallet.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import com.ewallet.entity.AuditAction;
import com.ewallet.entity.AuditEvent;

// Not a JpaRepository: the log can only be added to and read
public interface AuditEventRepository extends Repository<AuditEvent, Long> {

    // The event holds plain ids, not associations, hence the explicit joins. Left joins, because a failed
    // login with an unknown email has no actor and most events have no target. Both join on a primary key,
    // so there is one row per event and the count needs no distinct
    String ADMIN_LOOKUP = "from AuditEvent e "
            + "left join User actor on actor.id = e.actorUserId "
            + "left join User target on target.id = e.targetUserId "
            + "where (:userId is null or e.actorUserId = :userId or e.targetUserId = :userId) "
            + "and (:action is null or e.action = :action) ";

    AuditEvent save(AuditEvent event);

    @Query(value = "select new com.ewallet.repository.AdminAuditRow(e.id, e.action, e.outcome, e.actorUserId, "
            + "actor.username, e.targetUserId, target.username, e.reason, e.transactionReference, e.requestId, "
            + "e.createdAt) " + ADMIN_LOOKUP + "order by e.id desc",
            countQuery = "select count(e) " + ADMIN_LOOKUP)
    Page<AdminAuditRow> findForAdmin(@Param("userId") Long userId, @Param("action") AuditAction action,
            Pageable pageable);
}
