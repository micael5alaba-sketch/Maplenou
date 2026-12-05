package com.maplenou.backend.refund;

import com.maplenou.backend.common.ClientIpResolver;
import com.maplenou.backend.refund.dto.RefundResponse;
import com.maplenou.backend.user.User;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

/** Back-office : remboursements dus aux acheteurs. Lecture pour le support et l'auditeur, paiement : Super Admin. */
@RestController
@RequestMapping("/api/admin/refunds")
@RequiredArgsConstructor
public class RefundController {

    private final RefundService refundService;
    private final ClientIpResolver clientIpResolver;

    @GetMapping
    @PreAuthorize("hasAuthority('REFUNDS_READ')")
    public Page<RefundResponse> list(@RequestParam(required = false) OrderRefundStatus status,
                                     @PageableDefault(size = 20) Pageable pageable) {
        return refundService.list(status, pageable);
    }

    @PatchMapping("/{id}/paid")
    @PreAuthorize("hasAuthority('REFUNDS_WRITE')")
    public RefundResponse markPaid(@PathVariable UUID id, @RequestBody(required = false) Map<String, String> body,
                                   @AuthenticationPrincipal User actor, HttpServletRequest http) {
        String note = body == null ? null : body.get("note");
        return refundService.markPaid(id, note, actor.getId(), clientIpResolver.resolve(http));
    }
}
