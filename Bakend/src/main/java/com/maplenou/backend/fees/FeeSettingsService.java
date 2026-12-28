package com.maplenou.backend.fees;

import com.maplenou.backend.audit.AuditAction;
import com.maplenou.backend.audit.AuditService;
import com.maplenou.backend.common.exception.ApiException;
import com.maplenou.backend.fees.dto.FeeSettingsDtos.FeeSettingsResponse;
import com.maplenou.backend.fees.dto.FeeSettingsDtos.UpdateFeeSettingsRequest;
import com.maplenou.backend.order.CommissionService;
import com.maplenou.backend.user.User;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Taux de commission et frais de service (mise à jour des frais V2). Seul le Super Admin modifie, avec un motif
 * obligatoire, tracé dans le journal d'audit. Le taux courant est aussi poussé dans {@link CommissionService}
 * (méthodes statiques utilisées par les DTO de prix affiché).
 */
@Service
@RequiredArgsConstructor
public class FeeSettingsService {

    private final FeeSettingsRepository repository;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public FeeSettings current() {
        return repository.findFirstByOrderByVersionDesc()
                .orElseThrow(() -> new ApiException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "Paramètres de frais introuvables"));
    }

    /** Frais de service à appliquer à une nouvelle commande (FCFA entier). */
    @Transactional(readOnly = true)
    public BigDecimal currentServiceFee() {
        return current().getServiceFee().setScale(0, RoundingMode.HALF_UP).setScale(2, RoundingMode.UNNECESSARY);
    }

    /** Recharge le taux courant depuis la base vers {@link CommissionService} (au démarrage et à chaque changement). */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional(readOnly = true)
    public void refreshCommissionRate() {
        CommissionService.configureRate(current().getCommissionRate());
    }

    @Transactional(readOnly = true)
    public FeeSettingsResponse getCurrent() {
        return toResponse(current());
    }

    @Transactional(readOnly = true)
    public Page<FeeSettingsResponse> history(Pageable pageable) {
        return repository.findAllByOrderByVersionDesc(pageable).map(FeeSettingsService::toResponse);
    }

    @Transactional
    public FeeSettingsResponse update(UpdateFeeSettingsRequest r, User actor, String ip) {
        FeeSettings old = current();
        FeeSettings next = repository.save(FeeSettings.builder()
                .version(old.getVersion() + 1)
                .commissionRate(r.commissionRate().setScale(4, RoundingMode.HALF_UP))
                .serviceFee(r.serviceFee().setScale(0, RoundingMode.HALF_UP).setScale(2, RoundingMode.UNNECESSARY))
                .changeReason(r.reason().trim())
                .createdBy(actor.getId())
                .build());
        CommissionService.configureRate(next.getCommissionRate());
        auditService.log(actor.getId(), AuditAction.FEE_SETTINGS_CHANGED, "FEE_SETTINGS", next.getId(),
                "v" + old.getVersion() + " (taux " + old.getCommissionRate() + ", frais " + old.getServiceFee()
                        + ") → v" + next.getVersion() + " (taux " + next.getCommissionRate() + ", frais "
                        + next.getServiceFee() + ") | " + r.reason().trim(), ip);
        return toResponse(next);
    }

    private static FeeSettingsResponse toResponse(FeeSettings s) {
        return new FeeSettingsResponse(s.getVersion(), s.getCommissionRate(), s.getServiceFee(),
                s.getChangeReason(), s.getCreatedAt());
    }
}
