package com.maplenou.backend.delivery;

import com.maplenou.backend.catalog.Shop;
import com.maplenou.backend.common.exception.ApiException;
import com.maplenou.backend.delivery.dto.DeliveryFeeQuote;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;

/**
 * Tarification de la livraison (document de mise à jour du 01/12/2026) : frais de base de 300 FCFA
 * + 100 FCFA par km de distance routière. Sans API de cartographie, la distance routière est estimée
 * par la distance à vol d'oiseau multipliée par un facteur configurable (1,3 par défaut). Les adresses
 * hors de la zone desservie (Grand Lomé jusqu'à Dagué) sont refusées. Le calcul est fait une seule fois
 * à la commande et figé sur le SubOrder ; les paliers admin d'avant ne sont plus utilisés.
 */
@Service
public class DeliveryPricingService {

    private final BigDecimal baseFee;
    private final BigDecimal perKmFee;
    private final double roadFactor;
    private final BigDecimal fallbackFee;
    private final double zoneLat;
    private final double zoneLng;
    private final double zoneRadiusKm;
    private final long quoteValidityMinutes;

    public DeliveryPricingService(
            @Value("${app.delivery.base-fee:300}") BigDecimal baseFee,
            @Value("${app.delivery.per-km-fee:100}") BigDecimal perKmFee,
            @Value("${app.delivery.road-factor:1.3}") double roadFactor,
            @Value("${app.delivery.fallback-fee:1000}") BigDecimal fallbackFee,
            @Value("${app.delivery.zone-center-lat:6.1375}") double zoneLat,
            @Value("${app.delivery.zone-center-lng:1.2123}") double zoneLng,
            @Value("${app.delivery.zone-radius-km:35}") double zoneRadiusKm,
            @Value("${app.delivery.quote-validity-minutes:15}") long quoteValidityMinutes) {
        this.baseFee = baseFee;
        this.perKmFee = perKmFee;
        this.roadFactor = roadFactor;
        this.fallbackFee = fallbackFee;
        this.zoneLat = zoneLat;
        this.zoneLng = zoneLng;
        this.zoneRadiusKm = zoneRadiusKm;
        this.quoteValidityMinutes = quoteValidityMinutes;
    }

    public DeliveryFeeQuote quote(Shop shop, BigDecimal destLatitude, BigDecimal destLongitude) {
        Instant validUntil = Instant.now().plus(Duration.ofMinutes(quoteValidityMinutes));

        if (destLatitude != null && destLongitude != null
                && GeoUtils.haversineKm(zoneLat, zoneLng, destLatitude.doubleValue(), destLongitude.doubleValue()) > zoneRadiusKm) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Cette adresse est hors de la zone de livraison (Grand Lomé jusqu'à Dagué).");
        }

        if (shop.getLatitude() == null || shop.getLongitude() == null
                || destLatitude == null || destLongitude == null) {
            return new DeliveryFeeQuote(fallbackFee, null, validUntil);
        }

        double straightKm = GeoUtils.haversineKm(
                shop.getLatitude().doubleValue(), shop.getLongitude().doubleValue(),
                destLatitude.doubleValue(), destLongitude.doubleValue());
        BigDecimal roadKm = BigDecimal.valueOf(straightKm * roadFactor).setScale(2, RoundingMode.HALF_UP);
        BigDecimal fee = baseFee.add(perKmFee.multiply(roadKm)).setScale(0, RoundingMode.HALF_UP);
        return new DeliveryFeeQuote(fee, roadKm, validUntil);
    }
}
