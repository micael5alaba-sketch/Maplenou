package com.maplenou.backend.fees;

import com.maplenou.backend.fees.dto.FeeSettingsDtos.FeeSettingsResponse;
import com.maplenou.backend.fees.dto.FeeSettingsDtos.PublicFeesResponse;
import com.maplenou.backend.fees.dto.FeeSettingsDtos.UpdateFeeSettingsRequest;
import com.maplenou.backend.user.User;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Frais", description = "Commission unique et frais de service (mise à jour des frais V2)")
@RestController
@RequiredArgsConstructor
public class FeeSettingsController {

    private final FeeSettingsService service;

    /** Frais de service affichés dans le panier et au paiement (avant la confirmation, jamais après). */
    @GetMapping("/api/fees")
    public PublicFeesResponse publicFees() {
        return new PublicFeesResponse(service.currentServiceFee());
    }

    @GetMapping("/api/admin/fee-settings")
    @PreAuthorize("hasAuthority('FEE_SETTINGS_READ')")
    public FeeSettingsResponse current() {
        return service.getCurrent();
    }

    @GetMapping("/api/admin/fee-settings/history")
    @PreAuthorize("hasAuthority('FEE_SETTINGS_READ')")
    public Page<FeeSettingsResponse> history(@PageableDefault(size = 20) Pageable pageable) {
        return service.history(pageable);
    }

    @PutMapping("/api/admin/fee-settings")
    @PreAuthorize("hasAuthority('FEE_SETTINGS_WRITE')")
    public FeeSettingsResponse update(@Valid @RequestBody UpdateFeeSettingsRequest body,
                                      @AuthenticationPrincipal User actor, HttpServletRequest request) {
        return service.update(body, actor, request.getRemoteAddr());
    }
}
