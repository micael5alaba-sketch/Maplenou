package com.maplenou.backend.refund;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderRefundRepository extends JpaRepository<OrderRefund, UUID> {

    boolean existsBySubOrderIdAndReasonCode(UUID subOrderId, RefundReason reasonCode);

    List<OrderRefund> findByBuyerIdOrderByCreatedAtDesc(UUID buyerId);

    Page<OrderRefund> findByStatusOrderByDueAtAsc(OrderRefundStatus status, Pageable pageable);

    Page<OrderRefund> findAllByOrderByCreatedAtDesc(Pageable pageable);

    long countByStatus(OrderRefundStatus status);

    long countByStatusAndDueAtBefore(OrderRefundStatus status, Instant before);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM OrderRefund r WHERE r.id = :id")
    Optional<OrderRefund> lockById(@Param("id") UUID id);
}
