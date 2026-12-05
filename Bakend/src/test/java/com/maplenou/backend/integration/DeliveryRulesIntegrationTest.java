package com.maplenou.backend.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.maplenou.backend.courier.CourierLocationRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regles de livraison de la mise a jour du 01/12/2026 : tarif 300 + 100 FCFA/km, zone desservie,
 * preuve photo obligatoire, echecs de livraison (cause, attente chez l'acheteur, 2 tentatives).
 */
@TestPropertySource(properties = {"app.dispatch.enabled=true", "app.delivery.buyer-wait-minutes=0"})
class DeliveryRulesIntegrationTest extends AbstractIntegrationTest {

    @Value("${app.webhook.secret}")
    private String webhookSecret;

    @Autowired private CourierLocationRepository courierLocationRepository;

    @AfterAll
    void cleanLocations() {
        courierLocationRepository.deleteAll();
    }

    @Test
    void feeZoneProofAndFailedAttempts() throws Exception {
        String adminToken = login("+22890000000", "Micael2005@");
        courierLocationRepository.deleteAll();
        long rand = System.nanoTime() % 100_000_000L;

        // Boutique a Lome centre
        String sellerPhone = "+22865" + String.format("%07d", rand % 10_000_000L);
        JsonNode sellerAuth = post("/api/auth/register", Map.of("birthDate", "1990-01-01", "termsAccepted", true, "fullName", "Vendeur Regles", "phoneNumber", sellerPhone, "password", "Passw0rd!"), null, 201);
        JsonNode apply = post("/api/sellers/apply", Map.of("contractAccepted", true, "shopName", "Boutique Regles " + rand), sellerAuth.get("accessToken").asText(), 201);
        patch("/api/sellers/admin/" + apply.get("id").asText() + "/status", Map.of("status", "APPROVED", "reason", "ok"), adminToken, 200);
        String sellerToken = login(sellerPhone, "Passw0rd!");
        JsonNode shop = post("/api/shops", Map.of("name", "Boutique Regles " + rand, "description", "d", "city", "Lomé",
                "district", "Centre", "latitude", 6.1725, "longitude", 1.2314), sellerToken, 201);
        patch("/api/admin/shops/" + shop.get("id").asText() + "/status", Map.of("status", "APPROVED"), adminToken, 200);
        JsonNode category = post("/api/categories", Map.of("name", "Cat Regles " + rand), adminToken, 201);
        JsonNode product = post("/api/shops/mine/products", Map.of("name", "Produit Regles " + rand, "description", "d",
                "basePrice", 5000, "categoryId", category.get("id").asText(),
                "variants", List.of(Map.of("label", "Standard", "stockQuantity", 9, "sku", "SKU-RG-" + rand))), sellerToken, 201);
        patch("/api/shops/mine/products/" + product.get("id").asText(), Map.of("status", "ACTIVE"), sellerToken, 200);
        String variantId = product.get("variants").get(0).get("id").asText();

        // Livreur verifie, tout pres de la boutique
        String courierPhone = "+22864" + String.format("%07d", rand % 10_000_000L);
        JsonNode courierAuth = post("/api/auth/register", Map.of("birthDate", "1990-01-01", "termsAccepted", true, "fullName", "Livreur Regles", "phoneNumber", courierPhone,
                "password", "Passw0rd!", "accountType", "DELIVERY_AGENT"), null, 201);
        String courierToken = courierAuth.get("accessToken").asText();
        String courierId = courierAuth.get("user").get("id").asText();
        for (String type : List.of("DRIVING_LICENSE", "ID_CARD", "VEHICLE_INSURANCE", "VEHICLE_REGISTRATION")) {
            JsonNode doc = post("/api/delivery-agents/me/documents", Map.of("type", type,
                    "fileUrl", "https://res.cloudinary.com/demo/image/upload/v1/docs/d.jpg"), courierToken, 201);
            patch("/api/admin/courier-documents/" + doc.get("id").asText() + "/review", Map.of("decision", "VALID"), adminToken, 200);
        }
        exchange("PUT", "/api/delivery-agents/me/location", Map.of("latitude", 6.1730, "longitude", 1.2314), courierToken, 204);

        // Acheteur : une adresse dans la zone, une hors zone (Kpalime, ~110 km)
        String buyerPhone = "+22867" + String.format("%07d", rand % 10_000_000L);
        String buyerToken = post("/api/auth/register", Map.of("birthDate", "1990-01-01", "termsAccepted", true, "fullName", "Acheteur Regles", "phoneNumber", buyerPhone, "password", "Passw0rd!"), null, 201)
                .get("accessToken").asText();
        JsonNode inZone = post("/api/users/me/addresses", Map.of("label", "Maison", "city", "Lomé", "district", "Bè",
                "details", "d", "latitude", 6.13, "longitude", 1.22, "isDefault", true), buyerToken, 201);
        JsonNode outZone = post("/api/users/me/addresses", Map.of("label", "Village", "city", "Kpalimé", "district", "X",
                "details", "d", "latitude", 6.90, "longitude", 0.63, "isDefault", false), buyerToken, 201);

        // Devis hors zone refuse
        get("/api/delivery-pricing-tiers/quote?shopId=" + shop.get("id").asText() + "&latitude=6.90&longitude=0.63", buyerToken, 400);
        post("/api/cart/items", Map.of("productVariantId", variantId, "quantity", 1), buyerToken, 200);
        post("/api/orders", Map.of("addressId", outZone.get("id").asText()), buyerToken, 400);

        // Tarif : 300 + 100 x distance routiere (vol d'oiseau x 1,3), valable 15 minutes
        JsonNode quote = get("/api/delivery-pricing-tiers/quote?shopId=" + shop.get("id").asText() + "&latitude=6.13&longitude=1.22", buyerToken, 200);
        double km = quote.get("distanceKm").asDouble();
        assertTrue(km > 4 && km < 10, "distance routiere plausible : " + km);
        assertEquals(Math.round(300 + 100 * km), quote.get("fee").asLong(), 1);
        assertTrue(quote.hasNonNull("validUntil"));

        JsonNode order = post("/api/orders", Map.of("addressId", inZone.get("id").asText()), buyerToken, 201);
        assertEquals(quote.get("fee").asLong(), order.get("subOrders").get(0).get("deliveryFee").asLong());
        postWithHeader("/api/webhooks/payment/confirmed", Map.of("orderId", order.get("id").asText(), "paymentReference", "PAY-RG-" + rand),
                "X-Webhook-Secret", webhookSecret, 200);
        String subOrderId = order.get("subOrders").get(0).get("id").asText();
        patch("/api/sub-orders/" + subOrderId + "/status", Map.of("status", "PREPARING"), sellerToken, 200);
        patch("/api/sub-orders/" + subOrderId + "/status", Map.of("status", "READY_FOR_PICKUP"), sellerToken, 200);

        JsonNode delivery = get("/api/deliveries/sub-orders/" + subOrderId, buyerToken, 200);
        String deliveryId = delivery.get("id").asText();
        assertEquals(courierId, delivery.get("agentId").asText());
        patch("/api/deliveries/" + deliveryId + "/status", Map.of("status", "IN_TRANSIT"), courierToken, 200);

        // Preuve : photo obligatoire (la signature ne suffit plus)
        patch("/api/deliveries/" + deliveryId + "/status", Map.of("status", "DELIVERED", "proofType", "SIGNATURE",
                "proofUrl", "https://res.cloudinary.com/demo/image/upload/v1/proofs/s.jpg"), courierToken, 400);

        // Echec : cause obligatoire ; acheteur absent = arrivee signalee d'abord
        patch("/api/deliveries/" + deliveryId + "/status", Map.of("status", "FAILED"), courierToken, 400);
        patch("/api/deliveries/" + deliveryId + "/status", Map.of("status", "FAILED", "failureReason", "BUYER_ABSENT"), courierToken, 409);
        patch("/api/deliveries/" + deliveryId + "/arrived", null, courierToken, 200);
        JsonNode failed1 = patch("/api/deliveries/" + deliveryId + "/status", Map.of("status", "FAILED", "failureReason", "BUYER_ABSENT"), courierToken, 200);
        assertEquals("FAILED", failed1.get("status").asText());
        assertEquals(1, failed1.get("attemptCount").asInt());
        assertEquals("BUYER_ABSENT", failed1.get("failureReason").asText());

        // Deuxieme tentative : l'admin reaffecte, nouvel echec (adresse introuvable, sans attente)
        patch("/api/deliveries/" + deliveryId + "/assign", Map.of("agentId", courierId), adminToken, 200);
        patch("/api/deliveries/" + deliveryId + "/status", Map.of("status", "IN_TRANSIT"), courierToken, 200);
        JsonNode failed2 = patch("/api/deliveries/" + deliveryId + "/status", Map.of("status", "FAILED", "failureReason", "WRONG_ADDRESS"), courierToken, 200);
        assertEquals(2, failed2.get("attemptCount").asInt());

        // Plus de troisieme tentative
        patch("/api/deliveries/" + deliveryId + "/assign", Map.of("agentId", courierId), adminToken, 409);
    }
}
