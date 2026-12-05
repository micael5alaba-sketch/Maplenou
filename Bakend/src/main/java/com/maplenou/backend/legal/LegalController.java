package com.maplenou.backend.legal;

import com.maplenou.backend.common.ClientIpResolver;
import com.maplenou.backend.legal.dto.LegalDtos.*;
import com.maplenou.backend.user.User;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Documents légaux consultables sans compte (GET), acceptation et journal pour un compte connecté. */
@RestController
@RequestMapping("/api/legal")
@RequiredArgsConstructor
public class LegalController {

    private final LegalDocumentService service;
    private final ClientIpResolver clientIpResolver;

    @GetMapping("/documents")
    public List<LegalDocumentSummary> list() {
        return service.list();
    }

    @GetMapping("/documents/{type}")
    public LegalDocumentResponse get(@PathVariable LegalDocumentType type) {
        return service.get(type);
    }

    @PostMapping("/acceptances")
    public AcceptanceResponse accept(@AuthenticationPrincipal User user, @Valid @RequestBody AcceptDocumentRequest request,
                                     HttpServletRequest http) {
        return service.accept(user.getId(), request, clientIpResolver.resolve(http));
    }

    @GetMapping("/acceptances/me")
    public List<AcceptanceResponse> mine(@AuthenticationPrincipal User user) {
        return service.mine(user.getId());
    }
}
