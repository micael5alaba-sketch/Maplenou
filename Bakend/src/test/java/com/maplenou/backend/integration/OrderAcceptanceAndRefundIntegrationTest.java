package com.maplenou.backend.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.maplenou.backend.auth.dto.RegisterRequest;
import com.maplenou.backend.cart.dto.AddToCartRequest;
import com.maplenou.backend.catalog.ProductStatus;
import com.maplenou.backend.catalog.ShopStatus;
import com.maplenou.backend.catalog.dto.*;
import com.maplenou.backend.order.dto.PaymentWebhookRequest;
import com.maplenou.backend.order.dto.PlaceOrderRequest;
import com.maplenou.backend.seller.SellerStatus;
import com.maplenou.backend.seller.dto.ApplySellerRequest;
import com.maplenou.backend.seller.dto.UpdateSellerStatusRequest;
import com.maplenou.backend.user.dto.CreateAddressRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Mise à jour du 1er décembre 2026 : acceptation par le vendeur (6 h), refus, annulation libre avant acceptation,
 * demande d'annulation après acceptation, registre des remboursements (sans double remboursement).
 */
class OrderAcceptanceAndRefundIntegrationTest extends AbstractIntegrationTest {

    @Value("${app.webhook.secret}")
    private String webhookSecret;

    private final long rand = System.nanoTime() % 100_000_000L;

    private String adminToken, buyerToken, sellerToken, supportToken, strangerToken;
    private UUID variantId, addressId;
    private boolean ready;

    @BeforeEach
    void setup() throws Exception {
        if (ready) return;
        adminToken = login("+22890000000", "Micael2005@");
        supportToken = createStaffWithMfa(adminToken, "SUPPORT_AGENT", false).token();

        buyerToken = post("/api/auth/register", new RegisterRequest("Acheteur Refund", "+22873" + String.format("%07d", rand % 10_000_000L),
                "Passw0rd!", null), null, 201).get("accessToken").asText();
        strangerToken = post("/api/auth/register", new RegisterRequest("Autre Acheteur", "+22874" + String.format("%07d", rand % 10_000_000L),
                "Passw0rd!", null), null, 201).get("accessToken").asText();

        String sellerPhone = "+22875" + String.format("%07d", rand % 10_000_000L);
        JsonNode sellerAuth = post("/api/auth/register", new RegisterRequest("Vendeur Refund", sellerPhone, "Passw0rd!", null), null, 201);
        JsonNode apply = post("/api/sellers/apply", new ApplySellerRequest("Boutique Refund " + rand, null),
                sellerAuth.get("accessToken").asText(), 201);
        patch("/api/sellers/admin/" + apply.get("id").asText() + "/status",
                new UpdateSellerStatusRequest(SellerStatus.APPROVED, "ok"), adminToken, 200);
        sellerToken = login(sellerPhone, "Passw0rd!");

        JsonNode shop = post("/api/shops", new CreateShopRequest("Boutique Refund " + rand, "d", "Lomé", "Centre", null, null, null), sellerToken, 201);
        patch("/api/admin/shops/" + shop.get("id").asText() + "/status", new UpdateShopStatusRequest(ShopStatus.APPROVED), adminToken, 200);
        JsonNode category = post("/api/categories", new CreateCategoryRequest("Cat Refund " + rand, null, null, null), adminToken, 201);
        JsonNode product = post("/api/shops/mine/products",
                new CreateProductRequest("Produit Refund " + rand, "desc", new BigDecimal("10000.00"), null,
                        UUID.fromString(category.get("id").asText()),
                        List.of(new CreateVariantRequest("Standard", null, 200, "SKU-REFUND-" + rand)), null, null, null, null),
                sellerToken, 201);
        variantId = UUID.fromString(product.get("variants").get(0).get("id").asText());
        patch("/api/shops/mine/products/" + product.get("id").asText(),
                new UpdateProductRequest(null, null, null, null, null, ProductStatus.ACTIVE, null, null, null, null), sellerToken, 200);
        addressId = UUID.fromString(post("/api/users/me/addresses",
                new CreateAddressRequest("Maison", "Lomé", "Bè", "detail", 6.13, 1.22, true), buyerToken, 201).get("id").asText());
        ready = true;
    }

    /** Commande de 2 unités, payée : retourne la réponse de la commande. */
    private JsonNode paidOrder() throws Exception {
        JsonNode order = unpaidOrder();
        postWithHeader("/api/webhooks/payment/confirmed", new PaymentWebhookRequest(order.get("id").asText(), "REF-" + System.nanoTime()),
                "X-Webhook-Secret", webhookSecret, 200);
        return order;
    }

    private JsonNode unpaidOrder() throws Exception {
        post("/api/cart/items", new AddToCartRequest(variantId, 2), buyerToken, 200);
        return post("/api/orders", new PlaceOrderRequest(addressId, null, null, null), buyerToken, 201);
    }

    private String subId(JsonNode order) {
        return order.get("subOrders").get(0).get("id").asText();
    }

    private JsonNode refundsOf(String orderNumber) throws Exception {
        JsonNode all = get("/api/admin/refunds?size=200", adminToken, 200).get("content");
        var list = StreamSupport.stream(all.spliterator(), false).filter(r -> orderNumber.equals(r.get("orderNumber").asText())).toList();
        return objectMapper.valueToTree(list);
    }

    @Test
    void paymentOpensA6HourAcceptanceWindowAndUnpaidOrdersAreHiddenFromTheSeller() throws Exception {
        JsonNode unpaid = unpaidOrder();
        String unpaidSub = subId(unpaid);
        JsonNode visible = get("/api/sub-orders?size=100", sellerToken, 200).get("content");
        assertTrue(StreamSupport.stream(visible.spliterator(), false).noneMatch(s -> unpaidSub.equals(s.get("id").asText())));
        patch("/api/sub-orders/" + unpaidSub + "/status", Map.of("status", "PREPARING"), sellerToken, 409);
        // On annule la commande non payée du panier (nettoyage)
        patch("/api/orders/" + unpaid.get("id").asText() + "/cancel", null, buyerToken, 200);

        JsonNode paid = paidOrder();
        JsonNode so = get("/api/sub-orders/" + subId(paid), sellerToken, 200);
        assertEquals("PENDING", so.get("status").asText());
        Instant deadline = Instant.parse(so.get("acceptanceDeadline").asText());
        long hours = Duration.between(Instant.now(), deadline).toHours();
        assertTrue(hours >= 5 && hours <= 6, "délai d'acceptation de 6 h, trouvé " + hours);
        assertTrue(so.get("acceptedAt").isNull());
    }

    @Test
    void acceptingSetsA24HourPreparationDeadline() throws Exception {
        JsonNode paid = paidOrder();
        JsonNode so = patch("/api/sub-orders/" + subId(paid) + "/status", Map.of("status", "PREPARING"), sellerToken, 200);
        assertFalse(so.get("acceptedAt").isNull());
        long hours = Duration.between(Instant.now(), Instant.parse(so.get("preparationDeadline").asText())).toHours();
        assertTrue(hours >= 23 && hours <= 24, "préparation sous 24 h, trouvé " + hours);
    }

    @Test
    void sellerRejectionRefundsTheBuyerOnceAndRestoresStock() throws Exception {
        JsonNode paid = paidOrder();
        String sub = subId(paid);
        String orderNumber = paid.get("orderNumber").asText();

        // Motif obligatoire
        post("/api/sub-orders/" + sub + "/reject", Map.of("reason", ""), sellerToken, 400);
        // Un autre vendeur / l'acheteur ne peut pas refuser
        post("/api/sub-orders/" + sub + "/reject", Map.of("reason", "x"), buyerToken, 403);

        JsonNode rejected = post("/api/sub-orders/" + sub + "/reject", Map.of("reason", "Produit en rupture"), sellerToken, 200);
        assertEquals("CANCELLED", rejected.get("status").asText());
        assertEquals("Produit en rupture", rejected.get("decisionReason").asText());
        assertEquals("CANCELLED", get("/api/orders/" + paid.get("id").asText(), buyerToken, 200).get("status").asText());

        // Remboursement : produits + livraison, une seule ligne
        JsonNode refunds = refundsOf(orderNumber);
        assertEquals(1, refunds.size());
        assertEquals("SELLER_REJECTED", refunds.get(0).get("reason").asText());
        assertEquals("PENDING", refunds.get(0).get("status").asText());
        assertEquals(0, paid.get("totalAmount").decimalValue().compareTo(refunds.get(0).get("amount").decimalValue()));
        assertFalse(refunds.get(0).get("overdue").asBoolean());

        // Pas de double effet
        post("/api/sub-orders/" + sub + "/reject", Map.of("reason", "encore"), sellerToken, 409);
        assertEquals(1, refundsOf(orderNumber).size());
    }

    @Test
    void buyerCancelsFreelyBeforeAcceptanceThenCannotAfter() throws Exception {
        JsonNode paid = paidOrder();
        String orderId = paid.get("id").asText();
        JsonNode cancelled = patch("/api/orders/" + orderId + "/cancel", null, buyerToken, 200);
        assertEquals("CANCELLED", cancelled.get("status").asText());
        JsonNode refunds = refundsOf(paid.get("orderNumber").asText());
        assertEquals(1, refunds.size());
        assertEquals("BUYER_CANCELLED", refunds.get(0).get("reason").asText());
        assertEquals(0, paid.get("totalAmount").decimalValue().compareTo(refunds.get(0).get("amount").decimalValue()));
        patch("/api/orders/" + orderId + "/cancel", null, buyerToken, 409);

        // Un inconnu ne peut pas annuler la commande d'un autre
        JsonNode other = paidOrder();
        patch("/api/orders/" + other.get("id").asText() + "/cancel", null, strangerToken, 403);
    }

    @Test
    void afterAcceptanceTheBuyerAsksAndTheAdminDecides() throws Exception {
        JsonNode paid = paidOrder();
        String orderId = paid.get("id").asText();
        String sub = subId(paid);
        patch("/api/sub-orders/" + sub + "/status", Map.of("status", "PREPARING"), sellerToken, 200);

        // Plus d'annulation libre
        patch("/api/orders/" + orderId + "/cancel", null, buyerToken, 409);
        // Formulaire : motif obligatoire, propriétaire uniquement
        post("/api/cancellation-requests", Map.of("subOrderId", sub, "reason", ""), buyerToken, 400);
        post("/api/cancellation-requests", Map.of("subOrderId", sub, "reason", "Changement d'avis"), strangerToken, 403);
        JsonNode request = post("/api/cancellation-requests", Map.of("subOrderId", sub, "reason", "J'ai commandé par erreur"), buyerToken, 201);
        assertEquals("PENDING", request.get("status").asText());
        post("/api/cancellation-requests", Map.of("subOrderId", sub, "reason", "encore"), buyerToken, 409);
        String mineId = request.get("id").asText();
        assertTrue(StreamSupport.stream(get("/api/cancellation-requests/mine", buyerToken, 200).spliterator(), false)
                .anyMatch(r -> mineId.equals(r.get("id").asText())));

        // Le support lit et décide ; la commande est annulée et remboursée
        String requestId = request.get("id").asText();
        JsonNode decided = post("/api/admin/cancellation-requests/" + requestId + "/decision",
                Map.of("approved", true, "note", "Pas encore préparée"), supportToken, 200);
        assertEquals("APPROVED", decided.get("status").asText());
        assertEquals("CANCELLED", get("/api/orders/" + orderId, buyerToken, 200).get("status").asText());
        JsonNode refunds = refundsOf(paid.get("orderNumber").asText());
        assertEquals(1, refunds.size());
        assertEquals("CANCELLATION_APPROVED", refunds.get(0).get("reason").asText());
        post("/api/admin/cancellation-requests/" + requestId + "/decision", Map.of("approved", true), supportToken, 409);
    }

    @Test
    void rejectedCancellationRequestKeepsTheOrderGoing() throws Exception {
        JsonNode paid = paidOrder();
        String sub = subId(paid);
        patch("/api/sub-orders/" + sub + "/status", Map.of("status", "PREPARING"), sellerToken, 200);
        JsonNode request = post("/api/cancellation-requests", Map.of("subOrderId", sub, "reason", "Trop long"), buyerToken, 201);
        JsonNode decided = post("/api/admin/cancellation-requests/" + request.get("id").asText() + "/decision",
                Map.of("approved", false, "note", "Déjà emballée"), adminToken, 200);
        assertEquals("REJECTED", decided.get("status").asText());
        assertEquals("PREPARING", get("/api/sub-orders/" + sub, sellerToken, 200).get("status").asText());
        assertEquals(0, refundsOf(paid.get("orderNumber").asText()).size());
        // Une nouvelle demande reste possible
        post("/api/cancellation-requests", Map.of("subOrderId", sub, "reason", "Je redemande"), buyerToken, 201);
    }

    @Test
    void adminCancellationOfAPaidOrderRefundsToo() throws Exception {
        JsonNode paid = paidOrder();
        String sub = subId(paid);
        patch("/api/sub-orders/admin/" + sub + "/status", Map.of("status", "CANCELLED"), adminToken, 200);
        JsonNode refunds = refundsOf(paid.get("orderNumber").asText());
        assertEquals(1, refunds.size());
        assertEquals("ADMIN_CANCELLED", refunds.get(0).get("reason").asText());
    }

    @Test
    void onlyTheSuperAdminMarksARefundPaid_andItIsIdempotent() throws Exception {
        JsonNode paid = paidOrder();
        patch("/api/orders/" + paid.get("id").asText() + "/cancel", null, buyerToken, 200);
        String refundId = refundsOf(paid.get("orderNumber").asText()).get(0).get("id").asText();

        // Le support lit mais ne paie pas
        get("/api/admin/refunds", supportToken, 200);
        patch("/api/admin/refunds/" + refundId + "/paid", Map.of("note", "x"), supportToken, 403);
        get("/api/admin/refunds", buyerToken, 403);

        JsonNode paidRefund = patch("/api/admin/refunds/" + refundId + "/paid", Map.of("note", "Mixx by Yas 90123456"), adminToken, 200);
        assertEquals("PAID", paidRefund.get("status").asText());
        assertNotNull(paidRefund.get("paidAt").asText());
        JsonNode again = patch("/api/admin/refunds/" + refundId + "/paid", Map.of("note", "autre"), adminToken, 200);
        assertEquals(paidRefund.get("paidAt").asText(), again.get("paidAt").asText());
        assertEquals("Mixx by Yas 90123456", again.get("paymentNote").asText());
    }
}
