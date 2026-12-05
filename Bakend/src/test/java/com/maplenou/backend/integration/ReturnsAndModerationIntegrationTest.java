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

/** Réclamations/retours (3 jours, photos, remboursement, frais de retour, contestation 48 h) et produits interdits. */
@TestPropertySource(properties = "app.dispatch.enabled=true")
class ReturnsAndModerationIntegrationTest extends AbstractIntegrationTest {

    @Value("${app.webhook.secret}")
    private String webhookSecret;

    @Autowired private CourierLocationRepository courierLocationRepository;

    @AfterAll
    void cleanLocations() {
        courierLocationRepository.deleteAll();
    }

    private static final String PHOTO = "https://res.cloudinary.com/demo/image/upload/v1/claims/p.jpg";

    @Test
    void claimsReturnsContestAndReports() throws Exception {
        String adminToken = login("+22890000000", "Micael2005@");
        courierLocationRepository.deleteAll();
        long rand = System.nanoTime() % 100_000_000L;

        String sellerPhone = "+22865" + String.format("%07d", rand % 10_000_000L);
        JsonNode sellerAuth = post("/api/auth/register", Map.of("birthDate", "1990-01-01", "termsAccepted", true, "fullName", "Vendeur Retours", "phoneNumber", sellerPhone, "password", "Passw0rd!"), null, 201);
        JsonNode apply = post("/api/sellers/apply", Map.of("contractAccepted", true, "shopName", "Boutique Retours " + rand), sellerAuth.get("accessToken").asText(), 201);
        patch("/api/sellers/admin/" + apply.get("id").asText() + "/status", Map.of("status", "APPROVED", "reason", "ok"), adminToken, 200);
        String sellerToken = login(sellerPhone, "Passw0rd!");
        JsonNode shop = post("/api/shops", Map.of("name", "Boutique Retours " + rand, "description", "d", "city", "Lomé",
                "district", "Centre", "latitude", 6.1725, "longitude", 1.2314), sellerToken, 201);
        patch("/api/admin/shops/" + shop.get("id").asText() + "/status", Map.of("status", "APPROVED"), adminToken, 200);
        JsonNode category = post("/api/categories", Map.of("name", "Cat Retours " + rand), adminToken, 201);

        // Produit interdit : bloqué à la publication
        post("/api/shops/mine/products", Map.of("name", "Pistolet jouet " + rand, "description", "d",
                "basePrice", 5000, "categoryId", category.get("id").asText(),
                "variants", List.of(Map.of("label", "Standard", "stockQuantity", 5, "sku", "SKU-BAD-" + rand))), sellerToken, 400);

        JsonNode product = post("/api/shops/mine/products", Map.of("name", "Produit Retours " + rand, "description", "d",
                "basePrice", 5000, "categoryId", category.get("id").asText(),
                "variants", List.of(Map.of("label", "Standard", "stockQuantity", 5, "sku", "SKU-RT-" + rand))), sellerToken, 201);
        String productId = product.get("id").asText();
        patch("/api/shops/mine/products/" + productId, Map.of("status", "ACTIVE"), sellerToken, 200);
        String variantId = product.get("variants").get(0).get("id").asText();

        // Livreur vérifié
        String courierPhone = "+22864" + String.format("%07d", rand % 10_000_000L);
        JsonNode courierAuth = post("/api/auth/register", Map.of("birthDate", "1990-01-01", "termsAccepted", true, "fullName", "Livreur Retours", "phoneNumber", courierPhone,
                "password", "Passw0rd!", "accountType", "DELIVERY_AGENT"), null, 201);
        String courierToken = courierAuth.get("accessToken").asText();
        for (String type : List.of("DRIVING_LICENSE", "ID_CARD", "VEHICLE_INSURANCE", "VEHICLE_REGISTRATION")) {
            JsonNode doc = post("/api/delivery-agents/me/documents", Map.of("type", type,
                    "fileUrl", "https://res.cloudinary.com/demo/image/upload/v1/docs/d.jpg"), courierToken, 201);
            patch("/api/admin/courier-documents/" + doc.get("id").asText() + "/review", Map.of("decision", "VALID"), adminToken, 200);
        }
        exchange("PUT", "/api/delivery-agents/me/location", Map.of("latitude", 6.1730, "longitude", 1.2314), courierToken, 204);

        // Commande livrée
        String buyerPhone = "+22867" + String.format("%07d", rand % 10_000_000L);
        String buyerToken = post("/api/auth/register", Map.of("birthDate", "1990-01-01", "termsAccepted", true, "fullName", "Acheteur Retours", "phoneNumber", buyerPhone, "password", "Passw0rd!"), null, 201)
                .get("accessToken").asText();
        JsonNode address = post("/api/users/me/addresses", Map.of("label", "Maison", "city", "Lomé", "district", "Bè",
                "details", "d", "latitude", 6.13, "longitude", 1.22, "isDefault", true), buyerToken, 201);
        post("/api/cart/items", Map.of("productVariantId", variantId, "quantity", 1), buyerToken, 200);
        JsonNode order = post("/api/orders", Map.of("addressId", address.get("id").asText()), buyerToken, 201);
        postWithHeader("/api/webhooks/payment/confirmed", Map.of("orderId", order.get("id").asText(), "paymentReference", "PAY-RT-" + rand),
                "X-Webhook-Secret", webhookSecret, 200);
        JsonNode so = order.get("subOrders").get(0);
        String subOrderId = so.get("id").asText();
        patch("/api/sub-orders/" + subOrderId + "/status", Map.of("status", "PREPARING"), sellerToken, 200);
        patch("/api/sub-orders/" + subOrderId + "/status", Map.of("status", "READY_FOR_PICKUP"), sellerToken, 200);
        String deliveryId = get("/api/deliveries/sub-orders/" + subOrderId, buyerToken, 200).get("id").asText();
        patch("/api/deliveries/" + deliveryId + "/status", Map.of("status", "IN_TRANSIT"), courierToken, 200);
        patch("/api/deliveries/" + deliveryId + "/status", Map.of("status", "DELIVERED", "proofType", "PHOTO", "proofUrl", PHOTO), courierToken, 200);

        // Retour standard refusé hors Électronique ; réclamation sans photo refusée
        post("/api/return-requests", Map.of("subOrderId", subOrderId, "reason", "Produit défectueux à la réception", "productCondition", "DAMAGED",
                "kind", "RETURN", "claimType", "DEFECTIVE", "photoUrls", List.of(PHOTO)), buyerToken, 400);
        post("/api/return-requests", Map.of("subOrderId", subOrderId, "reason", "Produit abîmé à la réception", "productCondition", "DAMAGED",
                "kind", "CLAIM", "claimType", "DAMAGED"), buyerToken, 400);

        // Réclamation valide : produit abîmé
        JsonNode claim = post("/api/return-requests", Map.of("subOrderId", subOrderId, "reason", "Produit abîmé à la réception", "productCondition", "DAMAGED",
                "kind", "CLAIM", "claimType", "DAMAGED", "photoUrls", List.of(PHOTO)), buyerToken, 201);
        assertEquals("CLAIM", claim.get("kind").asText());
        assertEquals(1, claim.get("photoUrls").size());
        String claimId = claim.get("id").asText();

        // Maplenou accepte : remboursement du prix des produits (sans livraison), frais de retour à Maplenou (dommage livraison)
        JsonNode decided = patch("/api/return-requests/" + claimId + "/decision", Map.of("decision", "APPROVED", "adminNotes", "Photos concluantes"), adminToken, 200);
        assertEquals("MAPLENOU", decided.get("returnFeePayer").asText());
        assertTrue(decided.hasNonNull("contestDeadline"));
        JsonNode refunds = get("/api/admin/refunds?status=PENDING&size=100", adminToken, 200);
        boolean found = false;
        for (JsonNode r : refunds.get("content")) {
            if (r.get("subOrderId").asText().equals(subOrderId)) {
                found = true;
                assertEquals("RETURN_APPROVED", r.get("reason").asText());
                assertEquals(so.get("subtotal").asLong(), r.get("amount").asLong(), "le remboursement ne comprend pas la livraison");
            }
        }
        assertTrue(found, "le remboursement doit être créé");

        // Le vendeur conteste dans les 48 h (une seule fois), l'admin clôture
        patch("/api/return-requests/" + claimId + "/contest", Map.of("note", "Le produit était intact à l'envoi"), sellerToken, 200);
        patch("/api/return-requests/" + claimId + "/contest", Map.of("note", "encore"), sellerToken, 409);
        JsonNode closed = patch("/api/return-requests/" + claimId + "/contest/close", Map.of("note", "Décision maintenue"), adminToken, 200);
        assertTrue(closed.hasNonNull("contestClosedAt"));

        // Signaler l'annonce : une fois par utilisateur, jamais par le vendeur lui-même
        post("/api/products/" + productId + "/reports", Map.of("reason", "PROHIBITED_PRODUCT", "details", "Produit interdit"), buyerToken, 201);
        post("/api/products/" + productId + "/reports", Map.of("reason", "OTHER"), buyerToken, 409);
        post("/api/products/" + productId + "/reports", Map.of("reason", "OTHER"), sellerToken, 400);
        JsonNode reports = get("/api/admin/product-reports?status=OPEN&size=100", adminToken, 200);
        String reportId = null;
        for (JsonNode r : reports.get("content")) {
            if (r.get("productId").asText().equals(productId)) reportId = r.get("id").asText();
        }
        assertTrue(reportId != null);
        patch("/api/admin/product-reports/" + reportId, Map.of("action", "REMOVE", "note", "Produit interdit"), adminToken, 200);
        // Le vendeur ne peut plus remettre l'annonce en ligne
        patch("/api/shops/mine/products/" + productId, Map.of("status", "ACTIVE"), sellerToken, 403);
    }
}
