package com.maplenou.backend.order;

import com.maplenou.backend.audit.AuditAction;
import com.maplenou.backend.audit.AuditService;
import com.maplenou.backend.catalog.Shop;
import com.maplenou.backend.catalog.ShopRepository;
import com.maplenou.backend.common.exception.ApiException;
import com.maplenou.backend.notification.NotificationService;
import com.maplenou.backend.order.dto.SubOrderResponse;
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
public class SubOrderService {

    private final SubOrderRepository subOrderRepository;
    private final com.maplenou.backend.delivery.DeliveryService deliveryService;
    private final ShopRepository shopRepository;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final com.maplenou.backend.reseller.ResellerAttributionService resellerAttributionService;
    private final OrderCancellationService cancellationService;

    /** Délai laissé au vendeur pour accepter ou refuser une commande payée. */
    public static final java.time.Duration ACCEPTANCE_WINDOW = java.time.Duration.ofHours(6);
    /** Délai de préparation des produits standards, après l'acceptation. */
    public static final java.time.Duration PREPARATION_WINDOW = java.time.Duration.ofHours(24);

    // ----- Lecture vendeur -----

    @Transactional(readOnly = true)
    public Page<SubOrderResponse> listMySubOrders(User seller, SubOrderStatus status, Pageable pageable) {
        Shop shop = getShopOrThrow(seller);
        Page<SubOrder> page = status == null
                ? subOrderRepository.findByShopIdOrderByCreatedAtDesc(shop.getId(), pageable)
                : subOrderRepository.findByShopIdAndStatusOrderByCreatedAtDesc(shop.getId(), status, pageable);
        return page.map(SubOrderResponse::from);
    }

    @Transactional(readOnly = true)
    public SubOrderResponse getMySubOrder(User seller, UUID subOrderId) {
        Shop shop = getShopOrThrow(seller);
        SubOrder so = subOrderRepository.findByIdWithDetails(subOrderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Sous-commande introuvable"));
        if (!so.getShop().getId().equals(shop.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Accès refusé");
        }
        return SubOrderResponse.from(so);
    }

    // ----- Lecture admin -----

    /** Admin : toutes les sous-commandes, toutes boutiques confondues (rien d'équivalent
     * n'existait — l'admin n'avait aucun moyen de voir les commandes passées sur la plateforme). */
    @Transactional(readOnly = true)
    public Page<SubOrderResponse> listAllForAdmin(SubOrderStatus status, Pageable pageable) {
        Page<SubOrder> page = status == null
                ? subOrderRepository.findAllByOrderByCreatedAtDesc(pageable)
                : subOrderRepository.findByStatusOrderByCreatedAtDesc(status, pageable);
        return page.map(SubOrderResponse::from);
    }

    // ----- Mise à jour du statut (vendeur) -----
    // Transitions autorisées au vendeur :
    //   PENDING → PREPARING
    //   PREPARING → READY_FOR_PICKUP

    @Transactional
    public SubOrderResponse updateStatus(User seller, UUID subOrderId, SubOrderStatus newStatus) {
        Shop shop = getShopOrThrow(seller);
        SubOrder so = subOrderRepository.findByIdAndShopId(subOrderId, shop.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Sous-commande introuvable"));

        // Une commande dont le paiement n'est pas confirmé n'est jamais traitée par le vendeur
        if (so.getOrder().getStatus() != OrderStatus.PAID) {
            throw new ApiException(HttpStatus.CONFLICT, "Cette commande n'est pas payée : elle ne peut pas être traitée");
        }
        validateSellerTransition(so.getStatus(), newStatus);
        so.setStatus(newStatus);
        if (newStatus == SubOrderStatus.PREPARING) {
            // Acceptation : la commande est confirmée, 24 h pour préparer (produits standards)
            Instant now = Instant.now();
            so.setAcceptedAt(now);
            so.setPreparationDeadline(now.plus(PREPARATION_WINDOW));
        }
        subOrderRepository.save(so);
        SubOrder updated = subOrderRepository.findByIdWithDetails(so.getId()).orElseThrow();
        if (newStatus == SubOrderStatus.READY_FOR_PICKUP) {
            // Colis prêt : la livraison est créée et affectée au livreur le plus proche, sans attendre l'admin.
            deliveryService.autoCreateAndDispatch(updated);
        }
        notificationService.subOrderStatusChanged(
                updated.getOrder().getBuyer().getId(),
                updated.getId(),
                updated.getStatus().name(),
                updated.getShop().getName());
        return SubOrderResponse.from(updated);
    }

    /** Refus d'une commande par le vendeur (indisponibilité...) : acheteur prévenu et remboursé, stock remis en vente. */
    @Transactional
    public SubOrderResponse reject(User seller, UUID subOrderId, String reason) {
        Shop shop = getShopOrThrow(seller);
        SubOrder so = subOrderRepository.findByIdAndShopId(subOrderId, shop.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Sous-commande introuvable"));
        if (so.getStatus() != SubOrderStatus.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Seule une commande en attente d'acceptation peut être refusée (statut : " + so.getStatus() + ")");
        }
        cancellationService.cancelPaidSubOrder(so, com.maplenou.backend.refund.RefundReason.SELLER_REJECTED,
                reason, seller.getId(), null);
        return SubOrderResponse.from(subOrderRepository.findByIdWithDetails(so.getId()).orElseThrow());
    }

    // ----- Mise à jour du statut (admin) -----

    @Transactional
    public SubOrderResponse adminUpdateStatus(UUID subOrderId, SubOrderStatus newStatus) {
        return adminUpdateStatus(subOrderId, newStatus, null, null);
    }

    @Transactional
    public SubOrderResponse adminUpdateStatus(UUID subOrderId, SubOrderStatus newStatus,
                                               UUID actorId, String ip) {
        SubOrder so = subOrderRepository.findByIdWithDetails(subOrderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Sous-commande introuvable"));

        if (isTerminalStatus(so.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Cette sous-commande est dans un état final (" + so.getStatus() + ")");
        }

        if (newStatus == SubOrderStatus.CANCELLED && so.getOrder().getStatus() == OrderStatus.PAID
                && OrderCancellationService.isCancellable(so.getStatus())) {
            // Commande payée annulée par l'admin : remboursement, stock remis en vente, acheteur prévenu
            cancellationService.cancelPaidSubOrder(so, com.maplenou.backend.refund.RefundReason.ADMIN_CANCELLED,
                    "Annulée par Maplenou", actorId, ip);
            return SubOrderResponse.from(subOrderRepository.findByIdWithDetails(so.getId()).orElseThrow());
        }

        so.setStatus(newStatus);
        subOrderRepository.save(so);
        if (newStatus == SubOrderStatus.CANCELLED) {
            resellerAttributionService.onSubOrderCancelled(so);
        } else if (newStatus == SubOrderStatus.DELIVERED) {
            resellerAttributionService.onSubOrderDelivered(so);
        }
        SubOrder updatedByAdmin = subOrderRepository.findByIdWithDetails(so.getId()).orElseThrow();
        notificationService.subOrderStatusChanged(
                updatedByAdmin.getOrder().getBuyer().getId(),
                updatedByAdmin.getId(),
                updatedByAdmin.getStatus().name(),
                updatedByAdmin.getShop().getName());

        auditService.log(actorId, AuditAction.SUBORDER_STATUS_CHANGED_ADMIN, "SUB_ORDER", subOrderId,
                "Status changed to " + newStatus, ip);

        return SubOrderResponse.from(updatedByAdmin);
    }

    // ----- Privé -----

    private void validateSellerTransition(SubOrderStatus current, SubOrderStatus next) {
        boolean valid = switch (current) {
            case PENDING    -> next == SubOrderStatus.PREPARING;
            case PREPARING  -> next == SubOrderStatus.READY_FOR_PICKUP;
            default         -> false;
        };
        if (!valid) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Transition " + current + " → " + next + " non autorisée. "
                    + "Vous pouvez : PENDING→PREPARING, PREPARING→READY_FOR_PICKUP");
        }
    }

    private boolean isTerminalStatus(SubOrderStatus status) {
        return status == SubOrderStatus.DELIVERED
                || status == SubOrderStatus.RETURNED
                || status == SubOrderStatus.CANCELLED;
    }

    private Shop getShopOrThrow(User seller) {
        return shopRepository.findByOwnerId(seller.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN,
                        "Vous n'avez pas de boutique active"));
    }
}
