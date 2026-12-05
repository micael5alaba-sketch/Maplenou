package com.maplenou.backend.moderation;

import com.maplenou.backend.common.ClientIpResolver;
import com.maplenou.backend.moderation.ModerationDtos.CreateReportRequest;
import com.maplenou.backend.moderation.ModerationDtos.HandleReportRequest;
import com.maplenou.backend.moderation.ModerationDtos.ReportResponse;
import com.maplenou.backend.user.User;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@Tag(name = "Signalement d'annonces")
@SecurityRequirement(name = "bearerAuth")
public class ProductReportController {

    private final ProductReportService service;
    private final ClientIpResolver clientIpResolver;

    /** « Signaler cette annonce » : tout utilisateur connecté, une fois par annonce. */
    @PostMapping("/api/products/{productId}/reports")
    @ResponseStatus(HttpStatus.CREATED)
    public void report(@AuthenticationPrincipal User user, @PathVariable UUID productId,
                       @Valid @RequestBody CreateReportRequest request) {
        service.report(user, productId, request);
    }

    @GetMapping("/api/admin/product-reports")
    @PreAuthorize("hasAuthority('MODERATION_READ')")
    public Page<ReportResponse> list(@RequestParam(required = false) ReportStatus status,
                                     @PageableDefault(size = 20) Pageable pageable) {
        return service.list(status, pageable);
    }

    @PatchMapping("/api/admin/product-reports/{id}")
    @PreAuthorize("hasAuthority('MODERATION_WRITE')")
    public ReportResponse handle(@AuthenticationPrincipal User admin, @PathVariable UUID id,
                                 @Valid @RequestBody HandleReportRequest request, HttpServletRequest http) {
        return service.handle(admin, id, request, clientIpResolver.resolve(http));
    }
}
