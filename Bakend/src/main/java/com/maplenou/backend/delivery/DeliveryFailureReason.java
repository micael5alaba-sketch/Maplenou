package com.maplenou.backend.delivery;

/** Cause d'un échec de livraison, déclarée par le livreur puis vérifiée par l'admin. */
public enum DeliveryFailureReason {
    BUYER_ABSENT,       // acheteur absent (attente de 15 min obligatoire)
    BUYER_UNREACHABLE,  // acheteur injoignable (attente de 15 min obligatoire)
    BUYER_REFUSED,      // acheteur refuse le colis
    WRONG_ADDRESS,      // adresse introuvable ou fausse
    OTHER;

    /** Cas où le livreur doit avoir attendu avant de pouvoir déclarer l'échec. */
    public boolean requiresWait() {
        return this == BUYER_ABSENT || this == BUYER_UNREACHABLE;
    }
}
