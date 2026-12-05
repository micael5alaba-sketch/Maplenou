package com.maplenou.backend.moderation;

import com.maplenou.backend.audit.AuditAction;
import com.maplenou.backend.audit.AuditService;
import com.maplenou.backend.catalog.Product;
import com.maplenou.backend.catalog.ProductRepository;
import com.maplenou.backend.catalog.ProductStatus;
import com.maplenou.backend.common.exception.ApiException;
import com.maplenou.backend.moderation.ModerationDtos.CreateReportRequest;
import com.maplenou.backend.moderation.ModerationDtos.HandleReportRequest;
import com.maplenou.backend.moderation.ModerationDtos.ReportResponse;
import com.maplenou.backend.user.User;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ProductReportService {

    private final ProductReportRepository reportRepository;
    private final ProductRepository productRepository;
    private final AuditService auditService;

    @Transactional
    public void report(User reporter, UUID productId, CreateReportRequest request) {
        Product product = productRepository.findByIdAndDeletedFalse(productId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Annonce introuvable"));
        if (product.getShop().getOwner().getId().equals(reporter.getId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Vous ne pouvez pas signaler votre propre annonce");
        }
        if (reportRepository.existsByProductIdAndReporterId(productId, reporter.getId())) {
            throw new ApiException(HttpStatus.CONFLICT, "Vous avez déjà signalé cette annonce");
        }
        reportRepository.save(ProductReport.builder()
                .productId(productId).reporterId(reporter.getId())
                .reason(request.reason()).details(request.details()).build());
    }

    @Transactional(readOnly = true)
    public Page<ReportResponse> list(ReportStatus status, Pageable pageable) {
        Page<ProductReport> page = status == null
                ? reportRepository.findAllByOrderByCreatedAtDesc(pageable)
                : reportRepository.findByStatusOrderByCreatedAtAsc(status, pageable);
        return page.map(this::toResponse);
    }

    @Transactional
    public ReportResponse handle(User admin, UUID reportId, HandleReportRequest request, String ip) {
        ProductReport report = reportRepository.findById(reportId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Signalement introuvable"));
        if (report.getStatus() != ReportStatus.OPEN) {
            throw new ApiException(HttpStatus.CONFLICT, "Ce signalement est déjà traité");
        }
        Instant now = Instant.now();
        if (request.action() == HandleReportRequest.Action.REMOVE) {
            Product product = productRepository.findById(report.getProductId())
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Annonce introuvable"));
            product.setStatus(ProductStatus.ARCHIVED);
            product.setBlockedByModeration(true);
            productRepository.save(product);
            // Tous les signalements ouverts sur cette annonce sont clos avec elle
            for (ProductReport r : reportRepository.findByProductIdAndStatus(product.getId(), ReportStatus.OPEN)) {
                close(r, ReportStatus.PRODUCT_REMOVED, admin, request.note(), now);
            }
        } else {
            close(report, ReportStatus.DISMISSED, admin, request.note(), now);
        }
        auditService.log(admin.getId(), AuditAction.PRODUCT_REPORT_HANDLED, "PRODUCT_REPORT", reportId,
                request.action() + (request.note() == null ? "" : " : " + request.note()), ip);
        return toResponse(reportRepository.findById(reportId).orElseThrow());
    }

    private void close(ProductReport r, ReportStatus status, User admin, String note, Instant now) {
        r.setStatus(status);
        r.setHandledBy(admin.getId());
        r.setHandledAt(now);
        r.setHandlerNote(note);
        reportRepository.save(r);
    }

    private ReportResponse toResponse(ProductReport r) {
        Product p = productRepository.findById(r.getProductId()).orElse(null);
        return new ReportResponse(r.getId(), r.getProductId(), p == null ? null : p.getName(),
                p == null ? null : p.getShop().getName(), r.getReason(), r.getDetails(), r.getStatus(),
                r.getHandlerNote(), r.getCreatedAt(), r.getHandledAt());
    }
}
