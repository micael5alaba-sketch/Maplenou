package com.maplenou.backend.order;

import com.maplenou.backend.common.ClientIpResolver;
import com.maplenou.backend.order.dto.CancellationDtos.*;
import com.maplenou.backend.user.User;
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

import java.util.List;
import java.util.UUID;

/** Demandes d'annulation après acceptation : formulaire acheteur et décision de l'admin. */
@RestController
@RequiredArgsConstructor
public class CancellationRequestController {

    private final CancellationRequestService service;
    private final ClientIpResolver clientIpResolver;

    @PostMapping("/api/cancellation-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public CancellationRequestResponse create(@AuthenticationPrincipal User buyer,
                                              @Valid @RequestBody CreateCancellationRequest request) {
        return service.create(buyer, request);
    }

    @GetMapping("/api/cancellation-requests/mine")
    public List<CancellationRequestResponse> mine(@AuthenticationPrincipal User buyer) {
        return service.mine(buyer);
    }

    @GetMapping("/api/admin/cancellation-requests")
    @PreAuthorize("hasAuthority('ORDERS_READ')")
    public Page<CancellationRequestResponse> list(@RequestParam(required = false) CancellationRequest.Status status,
                                                  @PageableDefault(size = 20) Pageable pageable) {
        return service.list(status, pageable);
    }

    @PostMapping("/api/admin/cancellation-requests/{id}/decision")
    @PreAuthorize("hasAuthority('ORDERS_WRITE')")
    public CancellationRequestResponse decide(@PathVariable UUID id, @Valid @RequestBody DecideCancellationRequest decision,
                                              @AuthenticationPrincipal User actor, HttpServletRequest http) {
        return service.decide(id, decision, actor.getId(), clientIpResolver.resolve(http));
    }
}
