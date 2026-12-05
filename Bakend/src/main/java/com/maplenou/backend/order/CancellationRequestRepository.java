package com.maplenou.backend.order;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CancellationRequestRepository extends JpaRepository<CancellationRequest, UUID> {

    boolean existsBySubOrderIdAndStatus(UUID subOrderId, CancellationRequest.Status status);

    List<CancellationRequest> findByBuyerIdOrderByCreatedAtDesc(UUID buyerId);

    Page<CancellationRequest> findByStatusOrderByCreatedAtAsc(CancellationRequest.Status status, Pageable pageable);

    Page<CancellationRequest> findAllByOrderByCreatedAtDesc(Pageable pageable);

    long countByStatus(CancellationRequest.Status status);
}
