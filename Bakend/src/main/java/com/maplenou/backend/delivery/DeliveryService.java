package com.maplenou.backend.delivery;

import com.maplenou.backend.common.exception.ApiException;
import com.maplenou.backend.courier.CourierDocumentService;
import com.maplenou.backend.delivery.dto.AssignAgentRequest;
import com.maplenou.backend.delivery.dto.DeliveryResponse;
import com.maplenou.backend.delivery.dto.NavigationResponse;
import com.maplenou.backend.delivery.dto.UpdateDeliveryRequest;
import com.maplenou.backend.notification.NotificationService;
import com.maplenou.backend.order.SubOrder;
import com.maplenou.backend.order.SubOrderRepository;
import com.maplenou.backend.order.SubOrderStatus;
import com.maplenou.backend.sellerfee.SellerFeeService;
import com.maplenou.backend.user.Role;
import com.maplenou.backend.user.User;
import com.maplenou.backend.user.UserRepository;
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
public class DeliveryService {

    private final DeliveryRepository deliveryRepository;
    private final SubOrderRepository subOrderRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final CourierEarningService courierEarningService;
    private final CourierDocumentService courierDocumentService;
    private final SellerFeeService sellerFeeService;
    private final com.maplenou.backend.reseller.ResellerAttributionService resellerAttributionService;
    private final DeliveryDispatchService dispatchService;
    private final DeliveryDeclineRepository declineRepository;

    @org.springframework.beans.factory.annotation.Value("${app.delivery.buyer-wait-minutes:15}")
    private long buyerWaitMinutes;
    @org.springframework.beans.factory.annotation.Value("${app.delivery.max-attempts:2}")
    private int maxAttempts;

    // ----- Admin -----

    /**
     * Crée une Delivery pour un SubOrder passé en READY_FOR_PICKUP.
     * Appelé par l'admin quand il voit qu'un colis est prêt à être récupéré.
     */
    @Transactional
    public DeliveryResponse createForSubOrder(UUID subOrderId) {
        SubOrder subOrder = subOrderRepository.findById(subOrderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Sous-commande introuvable"));

        if (subOrder.getStatus() != SubOrderStatus.READY_FOR_PICKUP) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "La livraison ne peut être créée que pour un sous-ordre au statut READY_FOR_PICKUP");
        }

        if (deliveryRepository.findBySubOrderId(subOrderId).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Une livraison existe déjà pour cette sous-commande");
        }

        Delivery delivery = Delivery.builder()
                .subOrder(subOrder)
                .status(DeliveryStatus.PENDING)
                .build();

        return DeliveryResponse.from(deliveryRepository.save(delivery));
    }

    /**
     * Appelé quand le vendeur marque la sous-commande prête (READY_FOR_PICKUP) : crée la livraison
     * sans attendre l'admin puis l'affecte tout de suite au livreur le plus proche de la boutique.
     * Sans effet si l'affectation automatique est désactivée, ou si la livraison existe déjà.
     */
    @Transactional
    public void autoCreateAndDispatch(SubOrder subOrder) {
        if (!dispatchService.isEnabled() || subOrder.getStatus() != SubOrderStatus.READY_FOR_PICKUP) return;
        if (deliveryRepository.findBySubOrderId(subOrder.getId()).isPresent()) return;

        Delivery delivery = deliveryRepository.save(Delivery.builder()
                .subOrder(subOrder)
                .status(DeliveryStatus.PENDING)
                .build());
        dispatchService.tryAssign(delivery.getId());
    }

    /**
     * Livreur : refuse une course qui vient de lui être affectée (pas encore démarrée). La course
     * redevient disponible, ne lui est plus reproposée, et est aussitôt affectée au livreur suivant.
     */
    @Transactional
    public DeliveryResponse decline(User agent, UUID deliveryId) {
        Delivery delivery = getDeliveryOrThrow(deliveryId);
        if (delivery.getAgent() == null || !delivery.getAgent().getId().equals(agent.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Cette livraison ne vous est pas assignée");
        }
        if (delivery.getStatus() != DeliveryStatus.ASSIGNED) {
            throw new ApiException(HttpStatus.CONFLICT, "Une course déjà démarrée ne peut plus être refusée");
        }
        declineRepository.save(DeliveryDecline.builder().delivery(delivery).agent(agent).build());
        delivery.setAgent(null);
        delivery.setStatus(DeliveryStatus.PENDING);
        delivery.setAssignedAt(null);
        deliveryRepository.save(delivery);
        dispatchService.tryAssign(deliveryId);
        return reload(deliveryId);
    }

    /** Admin : affecter un livreur à une livraison en attente. */
    @Transactional
    public DeliveryResponse assignAgent(UUID deliveryId, AssignAgentRequest request) {
        Delivery delivery = getDeliveryOrThrow(deliveryId);

        User agent = userRepository.findById(request.agentId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Utilisateur introuvable"));

        if (agent.getRole() != Role.DELIVERY_AGENT) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Cet utilisateur n'est pas un livreur (DELIVERY_AGENT)");
        }

        if (!courierDocumentService.isFullyVerified(agent.getId())) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Ce livreur n'a pas encore tous ses documents validés par l'admin — "
                            + "impossible de lui affecter une livraison.");
        }

        if (delivery.getStatus() == DeliveryStatus.FAILED && delivery.getAttemptCount() >= maxAttempts) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Les " + maxAttempts + " tentatives de livraison ont échoué : "
                            + "annulez la commande (et remboursez) ou contactez l'acheteur.");
        }

        // PENDING/FAILED : affectation ; ASSIGNED (pas encore démarrée) : réaffectation par l'admin,
        // y compris à la place du livreur choisi automatiquement.
        if (delivery.getStatus() != DeliveryStatus.PENDING && delivery.getStatus() != DeliveryStatus.FAILED
                && delivery.getStatus() != DeliveryStatus.ASSIGNED) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Impossible d'affecter un livreur à une livraison au statut " + delivery.getStatus());
        }

        delivery.setAgent(agent);
        delivery.setStatus(DeliveryStatus.ASSIGNED);
        delivery.setAssignedAt(Instant.now());

        deliveryRepository.save(delivery);
        notificationService.deliveryAssigned(
                agent.getId(), delivery.getId(), delivery.getSubOrder().getShop().getName());
        return reload(delivery.getId());
    }

    /** Admin : livraisons en attente d'affectation. */
    @Transactional(readOnly = true)
    public Page<DeliveryResponse> listPending(Pageable pageable) {
        return deliveryRepository.findByStatusOrderByCreatedAtAsc(DeliveryStatus.PENDING, pageable)
                .map(DeliveryResponse::from);
    }

    /** Suivi : toutes les livraisons, filtrables par statut, plus récentes d'abord. */
    @Transactional(readOnly = true)
    public Page<DeliveryResponse> listAll(DeliveryStatus status, Pageable pageable) {
        return deliveryRepository.findAllByOptionalStatus(status, pageable).map(DeliveryResponse::from);
    }

    /** Admin : détail d'une livraison. */
    @Transactional(readOnly = true)
    public DeliveryResponse getById(UUID id) {
        return DeliveryResponse.from(getDeliveryWithDetailsOrThrow(id));
    }

    // ----- Acheteur -----

    /**
     * Acheteur : statut de livraison de l'une de ses sous-commandes (suivi
     * de commande). 404 tant que l'admin n'a pas encore créé la Delivery
     * (sous-commande toujours PENDING/PREPARING/READY_FOR_PICKUP) — le
     * statut de préparation reste consultable via `GET /api/orders/{id}`
     * dans ce cas, indépendamment de cet endpoint.
     */
    @Transactional(readOnly = true)
    public DeliveryResponse getForBuyer(User buyer, UUID subOrderId) {
        Delivery delivery = deliveryRepository.findBySubOrderIdWithDetails(subOrderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "Aucune livraison n'a encore été créée pour cette sous-commande"));

        if (!delivery.getSubOrder().getOrder().getBuyer().getId().equals(buyer.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Cette commande ne vous appartient pas");
        }

        return DeliveryResponse.from(delivery);
    }

    // ----- Livreur -----

    /** Livreur : mes livraisons assignées. */
    @Transactional(readOnly = true)
    public Page<DeliveryResponse> listMyDeliveries(User agent, Pageable pageable) {
        return deliveryRepository.findByAgentIdOrderByCreatedAtDesc(agent.getId(), pageable)
                .map(DeliveryResponse::from);
    }

    /**
     * Livreur : file des courses disponibles (dispatch en libre-service, signalé manquant par
     * l'audit externe du 16/10/2026 — jusqu'ici l'affectation était entièrement manuelle côté
     * admin). Même liste que {@link #listPending} côté admin, exposée en lecture à tout livreur
     * pour qu'il puisse choisir une course à prendre.
     */
    @Transactional(readOnly = true)
    public Page<DeliveryResponse> listAvailable(Pageable pageable) {
        return deliveryRepository.findByStatusOrderByCreatedAtAsc(DeliveryStatus.PENDING, pageable)
                .map(DeliveryResponse::from);
    }

    /**
     * Livreur : prendre lui-même une course disponible, sans intervention admin. Même garde-fou
     * documents que {@link #assignAgent} (CLAUDE.md §3.bis : "impossible de contourner ce verrou
     * même en passant directement par l'API"). La mise à jour elle-même est atomique
     * ({@link DeliveryRepository#claim}) : si deux livreurs cliquent en même temps sur la même
     * course, un seul l'obtient, l'autre reçoit un 409 plutôt qu'une course à deux.
     */
    @Transactional
    public DeliveryResponse claim(User agent, UUID deliveryId) {
        if (!courierDocumentService.isFullyVerified(agent.getId())) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Tes documents ne sont pas encore tous validés par l'admin — impossible de prendre une course.");
        }

        int updated = deliveryRepository.claim(deliveryId, agent, Instant.now());
        if (updated == 0) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Cette course n'est plus disponible — un autre livreur l'a probablement déjà prise.");
        }

        DeliveryResponse response = reload(deliveryId);
        notificationService.deliveryAssigned(
                agent.getId(), deliveryId, response.shopName());
        return response;
    }

    /**
     * Livreur : données de navigation Google Maps pour une livraison.
     * Fournit le point de retrait (boutique) et le point de livraison (adresse client).
     */
    @Transactional(readOnly = true)
    public NavigationResponse getNavigation(User agent, UUID deliveryId) {
        Delivery delivery = getDeliveryWithDetailsOrThrow(deliveryId);

        if (delivery.getAgent() == null || !delivery.getAgent().getId().equals(agent.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Cette livraison ne vous est pas assignée");
        }

        SubOrder subOrder = delivery.getSubOrder();
        var shop = subOrder.getShop();
        var addrSnapshot = subOrder.getOrder().getDeliveryAddress();

        NavigationResponse.PickupPoint pickup = new NavigationResponse.PickupPoint(
                shop.getId(),
                shop.getName(),
                shop.getCity() + (shop.getDistrict() != null ? ", " + shop.getDistrict() : ""),
                shop.getLatitude(),
                shop.getLongitude()
        );

        NavigationResponse.DropoffPoint dropoff = new NavigationResponse.DropoffPoint(
                subOrder.getOrder().getBuyer().getFullName(),
                addrSnapshot.getCity()
                        + (addrSnapshot.getDistrict() != null ? ", " + addrSnapshot.getDistrict() : ""),
                addrSnapshot.getLatitude(),
                addrSnapshot.getLongitude()
        );

        return new NavigationResponse(deliveryId, pickup, dropoff, courierEarningService.estimateCourierAmount(delivery));
    }

    /** Livreur : arrivé chez l'acheteur — l'attente de 15 minutes commence. */
    @Transactional
    public DeliveryResponse markArrived(User agent, UUID deliveryId) {
        Delivery delivery = getDeliveryWithDetailsOrThrow(deliveryId);
        if (delivery.getAgent() == null || !delivery.getAgent().getId().equals(agent.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Cette livraison ne vous est pas assignée");
        }
        if (delivery.getStatus() != DeliveryStatus.IN_TRANSIT) {
            throw new ApiException(HttpStatus.CONFLICT, "La livraison doit être en cours pour signaler votre arrivée");
        }
        if (delivery.getArrivedAt() == null) {
            delivery.setArrivedAt(Instant.now());
            deliveryRepository.save(delivery);
        }
        return reload(deliveryId);
    }

    /**
     * Livreur : mettre à jour le statut.
     * ASSIGNED → IN_TRANSIT → DELIVERED (proofType + proofUrl obligatoires) | FAILED
     */
    @Transactional
    public DeliveryResponse updateStatus(User agent, UUID deliveryId, UpdateDeliveryRequest request) {
        Delivery delivery = getDeliveryWithDetailsOrThrow(deliveryId);

        if (delivery.getAgent() == null || !delivery.getAgent().getId().equals(agent.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Cette livraison ne vous est pas assignée");
        }

        validateAgentTransition(delivery.getStatus(), request.status());

        SubOrder subOrder = delivery.getSubOrder();

        if (request.status() == DeliveryStatus.IN_TRANSIT) {
            // Synchroniser le sous-ordre → IN_DELIVERY
            subOrder.setStatus(SubOrderStatus.IN_DELIVERY);
            subOrderRepository.save(subOrder);
            notificationService.subOrderStatusChanged(
                    subOrder.getOrder().getBuyer().getId(),
                    subOrder.getId(),
                    SubOrderStatus.IN_DELIVERY.name(),
                    subOrder.getShop().getName());
        }

        if (request.status() == DeliveryStatus.DELIVERED) {
            if (request.proofUrl() == null || request.proofUrl().isBlank()) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "La preuve de livraison (proofUrl) est obligatoire");
            }
            if (request.proofType() != ProofType.PHOTO) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "La preuve de livraison doit être une photo (proofType = PHOTO)");
            }
            if (!request.proofUrl().startsWith("https://")) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "L'adresse de la photo de preuve est invalide");
            }
            delivery.setProofUrl(request.proofUrl());
            delivery.setProofType(request.proofType());
            delivery.setDeliveredAt(Instant.now());

            // Synchroniser le sous-ordre → DELIVERED
            subOrder.setStatus(SubOrderStatus.DELIVERED);
            subOrderRepository.save(subOrder);
            notificationService.subOrderStatusChanged(
                    subOrder.getOrder().getBuyer().getId(),
                    subOrder.getId(),
                    SubOrderStatus.DELIVERED.name(),
                    subOrder.getShop().getName());
        }

        if (request.status() == DeliveryStatus.FAILED) {
            DeliveryFailureReason reason = request.failureReason();
            if (reason == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "La cause de l'échec (failureReason) est obligatoire");
            }
            if (reason.requiresWait()) {
                Instant arrived = delivery.getArrivedAt();
                if (arrived == null || Instant.now().isBefore(arrived.plus(java.time.Duration.ofMinutes(buyerWaitMinutes)))) {
                    throw new ApiException(HttpStatus.CONFLICT,
                            "Vous devez signaler votre arrivée et attendre " + buyerWaitMinutes
                                    + " minutes chez l'acheteur avant de déclarer l'échec.");
                }
            }
            delivery.setFailureReason(reason);
            delivery.setFailedAt(Instant.now());
            delivery.setAttemptCount(delivery.getAttemptCount() + 1);
            delivery.setArrivedAt(null);
            notificationService.subOrderStatusChanged(
                    subOrder.getOrder().getBuyer().getId(),
                    subOrder.getId(),
                    "DELIVERY_FAILED",
                    subOrder.getShop().getName());
        }

        delivery.setStatus(request.status());
        if (request.notes() != null) delivery.setNotes(request.notes());

        deliveryRepository.save(delivery);

        if (request.status() == DeliveryStatus.DELIVERED) {
            courierEarningService.createForDelivery(delivery);
            sellerFeeService.onSubOrderDelivered(subOrder);
            resellerAttributionService.onSubOrderDelivered(subOrder);
        }

        return reload(delivery.getId());
    }

    // ----- Privé -----

    private void validateAgentTransition(DeliveryStatus current, DeliveryStatus next) {
        boolean valid = switch (current) {
            case ASSIGNED   -> next == DeliveryStatus.IN_TRANSIT;
            case IN_TRANSIT -> next == DeliveryStatus.DELIVERED || next == DeliveryStatus.FAILED;
            default         -> false;
        };
        if (!valid) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Transition " + current + " → " + next + " non autorisée");
        }
    }

    private Delivery getDeliveryOrThrow(UUID id) {
        return deliveryRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Livraison introuvable"));
    }

    private Delivery getDeliveryWithDetailsOrThrow(UUID id) {
        return deliveryRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Livraison introuvable"));
    }

    private DeliveryResponse reload(UUID id) {
        return DeliveryResponse.from(deliveryRepository.findByIdWithDetails(id).orElseThrow());
    }
}
