package com.maplenou.backend.order;

import com.maplenou.backend.notification.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Commandes payées que le vendeur n'a ni acceptées ni refusées dans les 6 heures : le vendeur est relancé une seule
 * fois et la commande apparaît dans la liste « délai dépassé » de l'admin, qui la traite (annulation et remboursement
 * possibles). Rien n'est annulé automatiquement : la décision revient à l'admin.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OverdueAcceptanceScheduler {

    private final SubOrderRepository subOrderRepository;
    private final NotificationService notificationService;

    @Scheduled(fixedDelayString = "${app.orders.overdue-check-millis:600000}",
            initialDelayString = "${app.orders.overdue-check-millis:600000}")
    @Transactional
    public void flagOverdue() {
        for (SubOrder so : subOrderRepository.findOverdueAcceptance(Instant.now())) {
            try {
                so.setOverdueNotifiedAt(Instant.now());
                subOrderRepository.save(so);
                notificationService.resellerEvent(so.getShop().getOwner().getId(),
                        "Commande à accepter",
                        "Le délai de 6 h pour accepter ou refuser la commande " + so.getOrder().getOrderNumber()
                                + " est dépassé. Maplenou va la traiter.",
                        "ORDER_ACCEPTANCE_OVERDUE", so.getId());
            } catch (Exception e) {
                log.warn("[Orders] Alerte de délai dépassé impossible pour {} : {}", so.getId(), e.getMessage());
            }
        }
    }
}
