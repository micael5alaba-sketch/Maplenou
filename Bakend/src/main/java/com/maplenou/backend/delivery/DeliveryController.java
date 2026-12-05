package com.maplenou.backend.delivery;

import com.maplenou.backend.delivery.dto.AssignAgentRequest;
import com.maplenou.backend.delivery.dto.DeliveryResponse;
import com.maplenou.backend.delivery.dto.NavigationResponse;
import com.maplenou.backend.delivery.dto.UpdateDeliveryRequest;
import com.maplenou.backend.user.User;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/deliveries")
@RequiredArgsConstructor
@Tag(name = "Livraisons")
@SecurityRequirement(name = "bearerAuth")
public class DeliveryController {

    private final DeliveryService deliveryService;

    // ----- Admin -----

    /** Admin : créer la livraison pour un SubOrder passé en READY_FOR_PICKUP. */
    @PostMapping("/sub-orders/{subOrderId}")
    @PreAuthorize("hasAuthority('DELIVERIES_WRITE')")
    public ResponseEntity<DeliveryResponse> createForSubOrder(@PathVariable UUID subOrderId) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(deliveryService.createForSubOrder(subOrderId));
    }

    /** Admin : affecter un livreur. */
    @PatchMapping("/{id}/assign")
    @PreAuthorize("hasAuthority('DELIVERIES_WRITE')")
    public DeliveryResponse assignAgent(@PathVariable UUID id,
                                        @Valid @RequestBody AssignAgentRequest request) {
        return deliveryService.assignAgent(id, request);
    }

    /** Admin : livraisons en attente d'affectation. */
    /** Suivi des livraisons, tous statuts ou filtrées (partie logistique : adresse, statut, livreur affecté). */
    @GetMapping
    @PreAuthorize("hasAuthority('DELIVERIES_READ')")
    public Page<DeliveryResponse> listAll(@RequestParam(required = false) DeliveryStatus status,
                                          @PageableDefault(size = 20) Pageable pageable) {
        return deliveryService.listAll(status, pageable);
    }

    @GetMapping("/pending")
    @PreAuthorize("hasAuthority('DELIVERIES_READ')")
    public Page<DeliveryResponse> listPending(@PageableDefault(size = 20) Pageable pageable) {
        return deliveryService.listPending(pageable);
    }

    /** Admin : détail d'une livraison. */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('DELIVERIES_READ')")
    public DeliveryResponse getById(@PathVariable UUID id) {
        return deliveryService.getById(id);
    }

    // ----- Livreur : dispatch en libre-service -----

    /** Livreur : file des courses disponibles, pour en choisir une. */
    @GetMapping("/available")
    @PreAuthorize("hasRole('DELIVERY_AGENT')")
    public Page<DeliveryResponse> listAvailable(@PageableDefault(size = 20) Pageable pageable) {
        return deliveryService.listAvailable(pageable);
    }

    /** Livreur : prendre soi-même une course disponible (sans passer par l'admin). */
    /** Livreur : refuser une course qui vient de lui être affectée (avant de la démarrer). */
    @PatchMapping("/{id}/decline")
    @PreAuthorize("hasRole('DELIVERY_AGENT')")
    public DeliveryResponse decline(@AuthenticationPrincipal User currentUser, @PathVariable UUID id) {
        return deliveryService.decline(currentUser, id);
    }

    @PatchMapping("/{id}/claim")
    @PreAuthorize("hasRole('DELIVERY_AGENT')")
    public DeliveryResponse claim(@AuthenticationPrincipal User currentUser, @PathVariable UUID id) {
        return deliveryService.claim(currentUser, id);
    }

    // ----- Acheteur -----

    /**
     * Acheteur : statut de livraison d'une de mes sous-commandes (suivi de
     * commande). Vérification de propriété faite en service, pas de
     * restriction de rôle ici — tout compte authentifié peut consulter ses
     * propres sous-commandes.
     */
    @GetMapping("/sub-orders/{subOrderId}")
    public DeliveryResponse getForMySubOrder(
            @AuthenticationPrincipal User currentUser,
            @PathVariable UUID subOrderId) {
        return deliveryService.getForBuyer(currentUser, subOrderId);
    }

    // ----- Livreur -----

    /** Livreur : mes livraisons assignées. */
    @GetMapping("/my")
    @PreAuthorize("hasRole('DELIVERY_AGENT')")
    public Page<DeliveryResponse> listMyDeliveries(
            @AuthenticationPrincipal User currentUser,
            @PageableDefault(size = 20) Pageable pageable) {
        return deliveryService.listMyDeliveries(currentUser, pageable);
    }

    /**
     * Livreur : navigation Google Maps.
     * Retourne les coordonnées du point de retrait (boutique) et du point de livraison (client).
     * Flutter utilise ces données pour ouvrir l'itinéraire dans Google Maps.
     */
    @GetMapping("/{id}/navigation")
    @PreAuthorize("hasRole('DELIVERY_AGENT')")
    public NavigationResponse getNavigation(
            @AuthenticationPrincipal User currentUser,
            @PathVariable UUID id) {
        return deliveryService.getNavigation(currentUser, id);
    }

    /** Livreur : signale son arrivée chez l'acheteur (démarre l'attente de 15 min si l'acheteur est absent). */
    @PatchMapping("/{id}/arrived")
    @PreAuthorize("hasRole('DELIVERY_AGENT')")
    public DeliveryResponse arrived(@AuthenticationPrincipal User currentUser, @PathVariable UUID id) {
        return deliveryService.markArrived(currentUser, id);
    }

    /**
     * Livreur : mettre à jour le statut de sa livraison.
     * ASSIGNED → IN_TRANSIT → DELIVERED (proofType + proofUrl) | FAILED
     */
    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('DELIVERY_AGENT')")
    public DeliveryResponse updateStatus(
            @AuthenticationPrincipal User currentUser,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateDeliveryRequest request) {
        return deliveryService.updateStatus(currentUser, id, request);
    }
}
