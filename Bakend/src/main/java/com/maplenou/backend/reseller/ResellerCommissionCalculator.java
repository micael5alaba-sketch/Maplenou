package com.maplenou.backend.reseller;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Calcul pur (sans base de données) de la commission d'une unité vendue via un partenaire.
 * Mise à jour du 01/12/2026 : la commission est calculée sur le PRIX DE BASE du produit (pas sur le prix
 * payé, donc insensible aux promotions) au taux de la catégorie du vendeur, puis le partenaire reçoit sa
 * part (25 %) de CETTE commission. Arrondi au FCFA entier (demi vers le haut) à chaque étape, par unité, de
 * sorte que la part partenaire ne dépasse jamais la commission réelle de Maplenou.
 */
public final class ResellerCommissionCalculator {

    private ResellerCommissionCalculator() {
    }

    /** Résultat figé d'une unité : taux appliqué, commission Maplenou, part partenaire, reste Maplenou. */
    public record Result(BigDecimal rate, long maplenouCommission, long partnerShare, long maplenouShare) {
    }

    public static boolean isEligible(long unitPrice, ResellerSettings s) {
        return unitPrice >= s.getMinUnitPrice();
    }

    /**
     * @param basePrice prix de base unitaire (celui du vendeur)
     * @param rate taux de commission de la catégorie du vendeur
     * @throws IllegalArgumentException si le prix de base est inférieur au minimum éligible
     */
    public static Result compute(long basePrice, BigDecimal rate, ResellerSettings s) {
        if (!isEligible(basePrice, s)) {
            throw new IllegalArgumentException("Prix inférieur au minimum éligible : " + basePrice);
        }
        long commission = BigDecimal.valueOf(basePrice).multiply(rate).setScale(0, RoundingMode.HALF_UP).longValueExact();
        long partner = BigDecimal.valueOf(commission).multiply(s.getShareRate()).setScale(0, RoundingMode.HALF_UP).longValueExact();
        return new Result(rate, commission, partner, commission - partner);
    }
}
