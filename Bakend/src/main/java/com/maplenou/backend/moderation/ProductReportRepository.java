package com.maplenou.backend.moderation;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ProductReportRepository extends JpaRepository<ProductReport, UUID> {

    boolean existsByProductIdAndReporterId(UUID productId, UUID reporterId);

    Page<ProductReport> findByStatusOrderByCreatedAtAsc(ReportStatus status, Pageable pageable);

    Page<ProductReport> findAllByOrderByCreatedAtDesc(Pageable pageable);

    List<ProductReport> findByProductIdAndStatus(UUID productId, ReportStatus status);
}
