package com.maplenou.backend.refund;

/** Motif d'un remboursement acheteur. */
public enum RefundReason {
    /** Le vendeur a refusé la commande ou ne peut pas la fournir. */
    SELLER_REJECTED,
    /** L'acheteur a annulé avant l'acceptation du vendeur (annulation libre). */
    BUYER_CANCELLED,
    /** Demande d'annulation acceptée par l'admin après l'acceptation du vendeur. */
    CANCELLATION_APPROVED,
    /** Annulation décidée par l'admin (délai d'acceptation dépassé, produit interdit, erreur de prix...). */
    ADMIN_CANCELLED,
    /** Retour ou réclamation accepté (prix des produits, sans la livraison). */
    RETURN_APPROVED
}
