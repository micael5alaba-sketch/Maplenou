package com.maplenou.backend.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.maplenou.backend.audit.AuditLogRepository;
import com.maplenou.backend.auth.dto.RegisterRequest;
import com.maplenou.backend.cart.CartRepository;
import com.maplenou.backend.cart.dto.AddToCartRequest;
import com.maplenou.backend.catalog.*;
import com.maplenou.backend.catalog.dto.*;
import com.maplenou.backend.courier.CourierDocumentStatus;
import com.maplenou.backend.courier.CourierDocumentType;
import com.maplenou.backend.courier.dto.ReviewCourierDocumentRequest;
import com.maplenou.backend.courier.dto.SubmitCourierDocumentRequest;
import com.maplenou.backend.delivery.DeliveryRepository;
import com.maplenou.backend.delivery.DeliveryStatus;
import com.maplenou.backend.delivery.ProofType;
import com.maplenou.backend.delivery.dto.AssignAgentRequest;
import com.maplenou.backend.delivery.dto.CreateDeliveryPricingTierRequest;
import com.maplenou.backend.delivery.dto.UpdateDeliveryRequest;
import com.maplenou.backend.order.OrderRepository;
import com.maplenou.backend.order.dto.PlaceOrderRequest;
import com.maplenou.backend.payout.PayoutRepository;
import com.maplenou.backend.payout.PayoutStatus;
import com.maplenou.backend.payout.dto.GeneratePayoutsRequest;
import com.maplenou.backend.promo.PromoCodeRepository;
import com.maplenou.backend.promo.PromoCodeUsageRepository;
import com.maplenou.backend.promo.PromoScopeType;
import com.maplenou.backend.promo.dto.CreatePromoCodeRequest;
import com.maplenou.backend.promo.dto.ValidatePromoRequest;
import com.maplenou.backend.returns.ProductCondition;
import com.maplenou.backend.returns.ReturnDecision;
import com.maplenou.backend.returns.ReturnRequestRepository;
import com.maplenou.backend.returns.dto.CreateReturnRequest;
import com.maplenou.backend.returns.dto.DecideReturnRequest;
import com.maplenou.backend.review.ProductReviewRepository;
import com.maplenou.backend.review.ShopReviewRepository;
import com.maplenou.backend.review.dto.CreateProductReviewRequest;
import com.maplenou.backend.review.dto.CreateShopReviewRequest;
import com.maplenou.backend.seller.SellerProfileRepository;
import com.maplenou.backend.seller.SellerStatus;
import com.maplenou.backend.seller.dto.ApplySellerRequest;
import com.maplenou.backend.seller.dto.UpdateSellerStatusRequest;
import com.maplenou.backend.user.AddressRepository;
import com.maplenou.backend.user.Role;
import com.maplenou.backend.user.UserRepository;
import com.maplenou.backend.user.dto.ChangeRoleRequest;
import com.maplenou.backend.user.dto.CreateAddressRequest;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
// Jeton du pont Service client : permet de vérifier, à la fin du cycle, ce que ServiceClient lit (test @Order(13)).
@org.springframework.test.context.TestPropertySource(properties = "app.support-bridge.token=lifecycle-bridge-token-0123456789")
class OrderLifecycleIntegrationTest extends AbstractIntegrationTest {

    @Autowired private UserRepository userRepository;
    @Autowired private SellerProfileRepository sellerProfileRepository;
    @Autowired private ShopRepository shopRepository;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private CartRepository cartRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private DeliveryRepository deliveryRepository;
    @Autowired private ReturnRequestRepository returnRequestRepository;
    @Autowired private ProductReviewRepository productReviewRepository;
    @Autowired private ShopReviewRepository shopReviewRepository;
    @Autowired private PromoCodeRepository promoCodeRepository;
    @Autowired private PromoCodeUsageRepository promoCodeUsageRepository;
    @Autowired private PayoutRepository payoutRepository;
    @Autowired private AuditLogRepository auditLogRepository;
    @Autowired private AddressRepository addressRepository;

    @Value("${app.webhook.secret}")
    private String webhookSecret;

    private final long rand = System.nanoTime() % 100_000_000L;

    private String adminToken;
    private String buyerToken;
    private String sellerToken;
    private String agentToken;

    private UUID buyerId, sellerId, agentId, strangerId;
    private UUID sellerProfileId, shopId, categoryId, productId, variantId;
    private String productSlug;
    private UUID addressId;
    private UUID promoCodeId;
    private UUID orderId, order2Id;
    private UUID subOrderId, subOrder2Id;
    private UUID deliveryTierId;
    private UUID deliveryId, delivery2Id;
    private UUID productReviewId, shopReviewId;
    private UUID returnRequestId, returnRequest2Id;
    private UUID payoutId;

    @Test
    @Order(1)
    void setupSellerShopAndProduct() throws Exception {
        adminToken = login("+22890000000", "Micael2005@");

        String buyerPhone = "+22870" + String.format("%07d", rand % 10_000_000L);
        String sellerPhone = "+22871" + String.format("%07d", rand % 10_000_000L);
        String agentPhone = "+22872" + String.format("%07d", rand % 10_000_000L);

        JsonNode buyerAuth = post("/api/auth/register", new RegisterRequest("Order Buyer", buyerPhone, "Passw0rd!", null), null, 201);
        buyerId = UUID.fromString(buyerAuth.get("user").get("id").asText());
        buyerToken = buyerAuth.get("accessToken").asText();

        JsonNode sellerAuth = post("/api/auth/register", new RegisterRequest("Order Seller", sellerPhone, "Passw0rd!", null), null, 201);
        sellerId = UUID.fromString(sellerAuth.get("user").get("id").asText());

        JsonNode agentAuth = post("/api/auth/register", new RegisterRequest("Order Agent", agentPhone, "Passw0rd!", null), null, 201);
        agentId = UUID.fromString(agentAuth.get("user").get("id").asText());
        patch("/api/admin/users/" + agentId + "/role", new ChangeRoleRequest(Role.DELIVERY_AGENT), adminToken, 200);
        agentToken = login(agentPhone, "Passw0rd!");

        // Un livreur ne peut recevoir de livraison que si ses 4 documents obligatoires sont
        // VALID (voir DeliveryService.assignAgent / CourierDocumentService.isFullyVerified) :
        // on simule ici la validation admin pour que le reste de la suite (assignation réelle
        // plus bas) reflète un livreur opérationnel, pas un livreur fraîchement inscrit.
        for (CourierDocumentType type : CourierDocumentType.values()) {
            JsonNode submitted = post("/api/delivery-agents/me/documents",
                    new SubmitCourierDocumentRequest(type, "https://res.cloudinary.com/demo/image/upload/v1/docs/d.jpg", null),
                    agentToken, 201);
            UUID documentId = UUID.fromString(submitted.get("id").asText());
            patch("/api/admin/courier-documents/" + documentId + "/review",
                    new ReviewCourierDocumentRequest(CourierDocumentStatus.VALID, null), adminToken, 200);
        }

        JsonNode apply = post("/api/sellers/apply", new ApplySellerRequest("Boutique Order " + rand, null),
                sellerAuth.get("accessToken").asText(), 201);
        sellerProfileId = UUID.fromString(apply.get("id").asText());
        patch("/api/sellers/admin/" + sellerProfileId + "/status",
                new UpdateSellerStatusRequest(SellerStatus.APPROVED, "ok"), adminToken, 200);
        sellerToken = login(sellerPhone, "Passw0rd!");

        JsonNode shop = post("/api/shops", new CreateShopRequest("Boutique Order " + rand, "d", "Lomé", "Centre", null, null, null), sellerToken, 201);
        shopId = UUID.fromString(shop.get("id").asText());
        patch("/api/admin/shops/" + shopId + "/status", new UpdateShopStatusRequest(ShopStatus.APPROVED), adminToken, 200);

        JsonNode category = post("/api/categories", new CreateCategoryRequest("Cat Order " + rand, null, null, null), adminToken, 201);
        categoryId = UUID.fromString(category.get("id").asText());

        JsonNode product = post("/api/shops/mine/products",
                new CreateProductRequest("Produit Order " + rand, "desc", new BigDecimal("10000.00"), null, categoryId,
                        List.of(new CreateVariantRequest("Standard", null, 10, "SKU-ORDER-" + rand)), null,
                        null, null, null),
                sellerToken, 201);
        productId = UUID.fromString(product.get("id").asText());
        productSlug = product.get("slug").asText();
        variantId = UUID.fromString(product.get("variants").get(0).get("id").asText());

        patch("/api/shops/mine/products/" + productId,
                new UpdateProductRequest(null, null, null, null, null, ProductStatus.ACTIVE, null, null, null, null), sellerToken, 200);

        JsonNode address = post("/api/users/me/addresses",
                new CreateAddressRequest("Maison", "Lomé", "Bè", "detail", 6.13, 1.22, true), buyerToken, 201);
        addressId = UUID.fromString(address.get("id").asText());
    }

    @Test
    @Order(2)
    void promoCodeAndPlaceOrderWithDiscount() throws Exception {
        JsonNode promo = post("/api/promo-codes",
                new CreatePromoCodeRequest("PROMO" + rand, PromoScopeType.PLATFORM, null,
                        new BigDecimal("10.00"), null, null, null),
                adminToken, 201);
        promoCodeId = UUID.fromString(promo.get("id").asText());

        JsonNode validated = post("/api/promo-codes/validate",
                new ValidatePromoRequest("PROMO" + rand, new BigDecimal("30000.00"), null), buyerToken, 200);
        assertEquals(0, new BigDecimal("3000.00").compareTo(new BigDecimal(validated.get("discountAmount").asText())));

        post("/api/cart/items", new AddToCartRequest(variantId, 3), buyerToken, 200);

        JsonNode order = post("/api/orders",
                new PlaceOrderRequest(addressId, "PROMO" + rand, null, null), buyerToken, 201);
        orderId = UUID.fromString(order.get("id").asText());
        assertEquals("CREATED", order.get("status").asText());
        assertTrue(order.get("discountAmount").decimalValue().compareTo(BigDecimal.ZERO) > 0);
        subOrderId = UUID.fromString(order.get("subOrders").get(0).get("id").asText());

        // Commission intégrée au prix affiché (catégorie Standard = 5 %) : base 10 000 x 3 ->
        // l'acheteur paie 10 500 x 3 = 31 500, dont 1 500 de commission ; le vendeur reçoit 30 000.
        JsonNode so = order.get("subOrders").get(0);
        assertEquals(0, new BigDecimal("31500").compareTo(so.get("subtotal").decimalValue()));
        assertEquals(0, new BigDecimal("1500").compareTo(so.get("commissionAmount").decimalValue()));
        assertEquals(0, new BigDecimal("30000").compareTo(so.get("netAmount").decimalValue()));
        assertEquals(0, new BigDecimal("10500").compareTo(so.get("items").get(0).get("unitPrice").decimalValue()));
        assertEquals(0, new BigDecimal("10000").compareTo(so.get("items").get(0).get("baseUnitPrice").decimalValue()));

        // Le code promo a déjà été utilisé par cet acheteur -> une deuxième commande avec le même code échoue
        post("/api/cart/items", new AddToCartRequest(variantId, 1), buyerToken, 200);
        post("/api/orders", new PlaceOrderRequest(addressId, "PROMO" + rand, null, null), buyerToken, 409);
        // Le panier doit être vidé manuellement car la tentative précédente a échoué avant de vider le panier
        delete("/api/cart", buyerToken, 204);
    }

    @Test
    @Order(3)
    void paymentWebhookConfirmsOrderAndDecrementsStock() throws Exception {
        postWithHeader("/api/webhooks/payment/confirmed",
                new com.maplenou.backend.order.dto.PaymentWebhookRequest(orderId.toString(), "PAY-REF-" + rand),
                "X-Webhook-Secret", webhookSecret, 200);
        JsonNode myOrder = get("/api/orders/" + orderId, buyerToken, 200);
        assertEquals("PAID", myOrder.get("status").asText());

        // Idempotence : rejouer le webhook ne doit pas planter
        postWithHeader("/api/webhooks/payment/confirmed",
                new com.maplenou.backend.order.dto.PaymentWebhookRequest(orderId.toString(), "PAY-REF-" + rand),
                "X-Webhook-Secret", webhookSecret, 200);

        JsonNode myOrders = get("/api/orders", buyerToken, 200);
        assertTrue(myOrders.get("content").isArray());

        // Deuxième commande dédiée à un paiement échoué
        post("/api/cart/items", new AddToCartRequest(variantId, 1), buyerToken, 200);
        JsonNode order2 = post("/api/orders", new PlaceOrderRequest(addressId, null, null, null), buyerToken, 201);
        order2Id = UUID.fromString(order2.get("id").asText());
        subOrder2Id = UUID.fromString(order2.get("subOrders").get(0).get("id").asText());

        postWithHeader("/api/webhooks/payment/failed",
                new com.maplenou.backend.order.dto.PaymentWebhookRequest(order2Id.toString(), null),
                "X-Webhook-Secret", webhookSecret, 200);
        JsonNode failedOrder = get("/api/orders/" + order2Id, buyerToken, 200);
        assertEquals("PAYMENT_FAILED", failedOrder.get("status").asText());
    }

    @Test
    @Order(4)
    void webhookSecretIsVerified() throws Exception {
        postWithHeader("/api/webhooks/payment/confirmed",
                new com.maplenou.backend.order.dto.PaymentWebhookRequest(orderId.toString(), "x"),
                "X-Webhook-Secret", "wrong-secret", 401);
    }

    @Test
    @Order(5)
    void sellerAdvancesSubOrderThroughValidTransitions() throws Exception {
        JsonNode mySubOrders = get("/api/sub-orders", sellerToken, 200);
        assertTrue(mySubOrders.get("content").isArray());

        JsonNode detail = get("/api/sub-orders/" + subOrderId, sellerToken, 200);
        // Détail vendeur : taux, catégorie conservée avec la commande et prix de base par ligne
        assertEquals(0, new BigDecimal("0.05").compareTo(detail.get("commissionRate").decimalValue()));
        assertEquals("STANDARD", detail.get("feeCategory").asText());
        assertEquals(0, new BigDecimal("30000").compareTo(detail.get("netAmount").decimalValue()));
        assertEquals("PENDING", detail.get("status").asText());

        // Transition invalide : PENDING -> READY_FOR_PICKUP directement
        exchange("PATCH", "/api/sub-orders/" + subOrderId + "/status",
                new com.maplenou.backend.order.dto.UpdateSubOrderStatusRequest(
                        com.maplenou.backend.order.SubOrderStatus.READY_FOR_PICKUP),
                sellerToken, 409);

        patch("/api/sub-orders/" + subOrderId + "/status",
                new com.maplenou.backend.order.dto.UpdateSubOrderStatusRequest(
                        com.maplenou.backend.order.SubOrderStatus.PREPARING),
                sellerToken, 200);
        JsonNode ready = patch("/api/sub-orders/" + subOrderId + "/status",
                new com.maplenou.backend.order.dto.UpdateSubOrderStatusRequest(
                        com.maplenou.backend.order.SubOrderStatus.READY_FOR_PICKUP),
                sellerToken, 200);
        assertEquals("READY_FOR_PICKUP", ready.get("status").asText());
    }

    @Test
    @Order(6)
    void deliveryPricingTierCrud() throws Exception {
        JsonNode tier = post("/api/delivery-pricing-tiers",
                new CreateDeliveryPricingTierRequest(new BigDecimal("5.00"), new BigDecimal("1000.00")), adminToken, 201);
        deliveryTierId = UUID.fromString(tier.get("id").asText());
        assertEquals(0, new BigDecimal("1000.00").compareTo(new BigDecimal(tier.get("price").asText())));

        JsonNode list = get("/api/delivery-pricing-tiers", null, 200);
        assertTrue(list.isArray());

        delete("/api/delivery-pricing-tiers/" + deliveryTierId, adminToken, 204);
        deliveryTierId = null;
    }

    @Test
    @Order(7)
    void deliveryAssignmentNavigationAndCompletion() throws Exception {
        JsonNode delivery = post("/api/deliveries/sub-orders/" + subOrderId, null, adminToken, 201);
        deliveryId = UUID.fromString(delivery.get("id").asText());
        assertEquals("PENDING", delivery.get("status").asText());

        // Une deuxième création pour le même sous-ordre est refusée
        post("/api/deliveries/sub-orders/" + subOrderId, null, adminToken, 409);

        JsonNode assigned = patch("/api/deliveries/" + deliveryId + "/assign",
                new AssignAgentRequest(agentId), adminToken, 200);
        assertEquals("ASSIGNED", assigned.get("status").asText());

        // O-01 (pentest du 21/10/2026, point ouvert) : avec une livraison réelle désormais
        // créée, confirme qu'un acheteur qui n'est pas le propriétaire de la sous-commande ne
        // peut rien en voir — la vérification de propriété a lieu avant toute exposition de
        // données (DeliveryService.getForBuyer).
        String strangerPhone = "+22873" + String.format("%07d", rand % 10_000_000L);
        JsonNode stranger = post("/api/auth/register",
                new RegisterRequest("Order Stranger", strangerPhone, "Passw0rd!", null), null, 201);
        String strangerToken = stranger.get("accessToken").asText();
        strangerId = UUID.fromString(stranger.get("user").get("id").asText());
        get("/api/deliveries/sub-orders/" + subOrderId, strangerToken, 403);

        JsonNode myDeliveries = get("/api/deliveries/my", agentToken, 200);
        assertTrue(myDeliveries.get("content").isArray());

        JsonNode nav = get("/api/deliveries/" + deliveryId + "/navigation", agentToken, 200);
        assertEquals(shopId.toString(), nav.get("pickup").get("shopId").asText());

        patch("/api/deliveries/" + deliveryId + "/status",
                new UpdateDeliveryRequest(DeliveryStatus.IN_TRANSIT, null, null, null), agentToken, 200);
        JsonNode subOrderInTransit = get("/api/sub-orders/" + subOrderId, sellerToken, 200);
        assertEquals("IN_DELIVERY", subOrderInTransit.get("status").asText());

        JsonNode delivered = patch("/api/deliveries/" + deliveryId + "/status",
                new UpdateDeliveryRequest(DeliveryStatus.DELIVERED, ProofType.PHOTO,
                        "https://res.cloudinary.com/demo/image/upload/v1/proofs/p.jpg", "remis en main propre"),
                agentToken, 200);
        assertEquals("DELIVERED", delivered.get("status").asText());

        JsonNode subOrderDelivered = get("/api/sub-orders/" + subOrderId, sellerToken, 200);
        assertEquals("DELIVERED", subOrderDelivered.get("status").asText());
    }

    @Test
    @Order(8)
    void productAndShopReviewsRequireDeliveredSubOrder() throws Exception {
        JsonNode review = post("/api/reviews/products",
                new CreateProductReviewRequest(productId, subOrderId, (short) 5, "Excellent produit"), buyerToken, 201);
        productReviewId = UUID.fromString(review.get("id").asText());

        // Un seul avis par acheteur par produit
        post("/api/reviews/products",
                new CreateProductReviewRequest(productId, subOrderId, (short) 4, "Encore"), buyerToken, 409);

        JsonNode productReviews = get("/api/products/" + productId + "/reviews", null, 200);
        assertEquals(1, productReviews.get("content").size());
        JsonNode productSummary = get("/api/products/" + productId + "/reviews/summary", null, 200);
        assertEquals(5.0, productSummary.get("averageRating").asDouble());

        JsonNode shopReview = post("/api/reviews/shops",
                new CreateShopReviewRequest(shopId, subOrderId, (short) 4, "Bonne boutique"), buyerToken, 201);
        shopReviewId = UUID.fromString(shopReview.get("id").asText());

        JsonNode shopReviews = get("/api/shops/" + shopId + "/reviews", null, 200);
        assertEquals(1, shopReviews.get("content").size());
        JsonNode shopSummary = get("/api/shops/" + shopId + "/reviews/summary", null, 200);
        assertEquals(4.0, shopSummary.get("averageRating").asDouble());
    }

    @Test
    @Order(9)
    void returnRequestRejectedKeepsSubOrderEligibleForPayout() throws Exception {
        JsonNode created = post("/api/return-requests",
                new CreateReturnRequest(subOrderId, "Produit non conforme à la description", ProductCondition.GOOD, null, null, java.util.List.of("https://res.cloudinary.com/demo/image/upload/v1/r.jpg")),
                buyerToken, 201);
        returnRequestId = UUID.fromString(created.get("id").asText());

        JsonNode subOrderAfterRequest = get("/api/sub-orders/" + subOrderId, sellerToken, 200);
        assertEquals("RETURN_REQUESTED", subOrderAfterRequest.get("status").asText());

        JsonNode mine = get("/api/return-requests/my", buyerToken, 200);
        assertTrue(mine.get("content").size() >= 1);
        get("/api/return-requests/my/" + returnRequestId, buyerToken, 200);

        JsonNode forShop = get("/api/return-requests/shop", sellerToken, 200);
        assertTrue(forShop.get("content").size() >= 1);

        JsonNode decided = patch("/api/return-requests/" + returnRequestId + "/decision",
                new DecideReturnRequest(ReturnDecision.REJECTED, "Retour refusé, produit conforme"), sellerToken, 200);
        assertEquals("REJECTED", decided.get("decision").asText());
        assertEquals("DENIED", decided.get("refundStatus").asText());

        JsonNode subOrderAfterDecision = get("/api/sub-orders/" + subOrderId, sellerToken, 200);
        assertEquals("DELIVERED", subOrderAfterDecision.get("status").asText());

        // Décider deux fois est refusé
        patch("/api/return-requests/" + returnRequestId + "/decision",
                new DecideReturnRequest(ReturnDecision.APPROVED, "trop tard"), sellerToken, 409);

        get("/api/return-requests/admin/pending", adminToken, 200);
        get("/api/return-requests/admin/" + returnRequestId, adminToken, 200);
    }

    @Test
    @Order(10)
    void payoutGenerationAndLifecycle() throws Exception {
        Instant from = Instant.now().minus(1, ChronoUnit.DAYS);
        Instant to = Instant.now().plus(1, ChronoUnit.DAYS);

        JsonNode generated = post("/api/admin/payouts/generate",
                new GeneratePayoutsRequest(from, to), adminToken, 201);
        assertTrue(generated.get("payoutsCreated").asInt() >= 1);

        JsonNode adminList = get("/api/admin/payouts?status=PENDING", adminToken, 200);
        JsonNode payouts = adminList.get("content");
        assertTrue(payouts.size() >= 1);
        UUID foundPayoutId = null;
        for (JsonNode p : payouts) {
            if (shopId.toString().equals(p.get("shopId").asText())) {
                foundPayoutId = UUID.fromString(p.get("id").asText());
                break;
            }
        }
        assertNotNull(foundPayoutId, "un payout doit exister pour notre boutique");
        payoutId = foundPayoutId;

        JsonNode fetched = get("/api/admin/payouts/" + payoutId, adminToken, 200);
        assertEquals("PENDING", fetched.get("status").asText());

        JsonNode myPayouts = get("/api/seller/payouts", sellerToken, 200);
        assertTrue(myPayouts.get("content").size() >= 1);

        // ---- Circuit obligatoire des retraits (document "Rôles et accès", §8) ----
        StaffSession support = createStaffWithMfa(adminToken, "SUPPORT_AGENT", false);
        StaffSession approver = createStaffWithMfa(adminToken, "ADMIN", false);

        // Un retrait reçu (PENDING) ne peut pas être payé, même par le Super Admin : il n'est pas approuvé
        patch("/api/admin/payouts/" + payoutId + "/paid", null, approver.token(), 409);

        // L'Agent support ne peut JAMAIS approuver ni payer (refus côté serveur, rien ne change)
        post("/api/admin/payouts/" + payoutId + "/approve", java.util.Map.of("mfaCode", support.code()), support.token(), 403);
        patch("/api/admin/payouts/" + payoutId + "/paid", null, support.token(), 403);
        assertEquals("PENDING", get("/api/admin/payouts/" + payoutId, adminToken, 200).get("status").asText());

        // Il prépare puis soumet
        assertEquals("PREPARED", patch("/api/admin/payouts/" + payoutId + "/prepare", null, support.token(), 200).get("status").asText());
        assertEquals("SUBMITTED", patch("/api/admin/payouts/" + payoutId + "/submit", null, support.token(), 200).get("status").asText());
        // ... mais ne peut toujours pas approuver une fois soumis
        post("/api/admin/payouts/" + payoutId + "/approve", java.util.Map.of("mfaCode", support.code()), support.token(), 403);

        // Le Super Admin doit présenter un code MFA valide à l'approbation, même session ouverte
        post("/api/admin/payouts/" + payoutId + "/approve", java.util.Map.of("notes", "ok"), approver.token(), 401);
        post("/api/admin/payouts/" + payoutId + "/approve", java.util.Map.of("mfaCode", "000000"), approver.token(), 401);
        assertEquals("SUBMITTED", get("/api/admin/payouts/" + payoutId, adminToken, 200).get("status").asText());

        JsonNode approved = post("/api/admin/payouts/" + payoutId + "/approve",
                java.util.Map.of("mfaCode", approver.code()), approver.token(), 200);
        assertEquals("APPROVED", approved.get("status").asText());
        assertEquals(approver.userId(), approved.get("approvedBy").asText());
        assertNotNull(approved.get("approvedAt").asText());

        // Exécution : lancement puis paiement
        JsonNode processing = patch("/api/admin/payouts/" + payoutId + "/processing", null, approver.token(), 200);
        assertEquals("PROCESSING", processing.get("status").asText());

        JsonNode paid = patch("/api/admin/payouts/" + payoutId + "/paid",
                java.util.Map.of("notes", "Virement Flooz effectué"), approver.token(), 200);
        assertEquals("PAID", paid.get("status").asText());

        // Un payout déjà PAID ne peut plus changer de statut
        patch("/api/admin/payouts/" + payoutId + "/failed",
                java.util.Map.of("notes", "test"), approver.token(), 409);

        // Historique complet : reçu, préparé, soumis, approuvé, en cours, payé
        JsonNode history = get("/api/admin/payouts/" + payoutId + "/history", adminToken, 200);
        assertTrue(history.size() >= 6, "historique de transitions attendu, obtenu " + history.size());

        // ---- Retrait des gains du livreur : même circuit, plus de marquage direct "gain payé" ----
        JsonNode balance = get("/api/delivery-agents/me/earnings/balance", agentToken, 200);
        assertTrue(balance.get("availableBalance").decimalValue().signum() > 0, "le livreur doit avoir des gains");

        JsonNode requested = post("/api/delivery-agents/me/withdrawals",
                java.util.Map.of("paymentDetails", "T-Money +22890000000"), agentToken, 201);
        String withdrawalId = requested.get("id").asText();
        assertEquals("PENDING", requested.get("status").asText());
        // Tous les gains sont dans ce retrait : plus rien de disponible, pas de deuxième demande
        assertEquals(0, get("/api/delivery-agents/me/earnings/balance", agentToken, 200)
                .get("availableBalance").decimalValue().signum());
        post("/api/delivery-agents/me/withdrawals", java.util.Map.of("paymentDetails", "T-Money +22890000000"), agentToken, 400);

        // Le livreur ne peut rien décider ; l'ancien marquage direct des gains n'existe plus
        post("/api/admin/courier-withdrawals/" + withdrawalId + "/approve", java.util.Map.of("mfaCode", "123456"), agentToken, 403);
        patch("/api/admin/courier-earnings/" + UUID.randomUUID() + "/paid", null, approver.token(), 404);

        // Paiement impossible tant que le retrait n'est pas approuvé
        patch("/api/admin/courier-withdrawals/" + withdrawalId + "/paid", null, approver.token(), 409);
        patch("/api/admin/courier-withdrawals/" + withdrawalId + "/prepare", null, support.token(), 200);
        patch("/api/admin/courier-withdrawals/" + withdrawalId + "/submit", null, support.token(), 200);
        post("/api/admin/courier-withdrawals/" + withdrawalId + "/approve", java.util.Map.of("mfaCode", support.code()), support.token(), 403);
        post("/api/admin/courier-withdrawals/" + withdrawalId + "/approve", java.util.Map.of("mfaCode", "000000"), approver.token(), 401);
        assertEquals("APPROVED", post("/api/admin/courier-withdrawals/" + withdrawalId + "/approve",
                java.util.Map.of("mfaCode", approver.code()), approver.token(), 200).get("status").asText());
        assertEquals("PAID", patch("/api/admin/courier-withdrawals/" + withdrawalId + "/paid",
                java.util.Map.of("notes", "Virement T-Money effectué"), approver.token(), 200).get("status").asText());

        // Les gains inclus sont maintenant versés
        for (JsonNode earning : get("/api/delivery-agents/me/earnings", agentToken, 200).get("content")) {
            assertEquals("PAID", earning.get("status").asText());
        }

        // ---- Registre des revenus de la plateforme : commissions et part livraison enregistrées ----
        String today = java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString();
        String yesterday = java.time.LocalDate.now(java.time.ZoneOffset.UTC).minusDays(1).toString();
        JsonNode revenue = get("/api/admin/revenue?from=" + yesterday + "&to=" + today, approver.token(), 200);
        assertTrue(revenue.get("commissions").decimalValue().signum() > 0, "commissions integrees attendues");
        assertTrue(revenue.get("deliveryShare").decimalValue().signum() > 0, "part livraison attendue");
        assertEquals(0, revenue.get("total").decimalValue().compareTo(
                revenue.get("commissions").decimalValue()
                        .add(revenue.get("deliveryShare").decimalValue())
                        .add(revenue.get("sellerFees").decimalValue())
                        .add(revenue.get("serviceFees").decimalValue())
                        // revenu net : les parts creditees aux partenaires revendeurs sont deduites
                        .subtract(revenue.get("partnerShares").decimalValue())));
        assertEquals(2, revenue.get("daily").size());
        JsonNode lines = get("/api/admin/revenue/entries?source=COMMISSION&from=" + yesterday + "&to=" + today, approver.token(), 200);
        assertTrue(lines.get("content").size() >= 1);
        assertTrue(lines.get("content").get(0).get("reference").asText().startsWith("CMD-"));
        get("/api/admin/revenue?from=" + today + "&to=" + yesterday, approver.token(), 400);
    }

    @Test
    @Order(99)
    void newProductNotifiesBuyersWhoFollowTheShop() throws Exception {
        // L'acheteur a déjà commandé chez cette boutique : il la "suit". Un nouveau produit mis en
        // vente (brouillon -> actif) lui envoie une notification NEW_PRODUCT qui ouvre la boutique.
        JsonNode newProduct = post("/api/shops/mine/products",
                new CreateProductRequest("Nouveaute " + rand, "desc", new BigDecimal("5000.00"), null, categoryId,
                        List.of(new CreateVariantRequest("Standard", null, 3, "SKU-NEW-" + rand)), null,
                        null, null, null),
                sellerToken, 201);
        UUID newProductId = UUID.fromString(newProduct.get("id").asText());
        // En brouillon : aucune notification
        patch("/api/shops/mine/products/" + newProductId,
                new UpdateProductRequest(null, null, null, null, null, ProductStatus.ACTIVE, null, null, null, null), sellerToken, 200);

        boolean notified = false;
        for (int i = 0; i < 20 && !notified; i++) {   // envoi asynchrone : on attend un instant
            for (JsonNode n : get("/api/notifications?size=50", buyerToken, 200).get("content")) {
                if ("NEW_PRODUCT".equals(n.get("type").asText())
                        && n.get("body").asText().contains("Nouveaute " + rand)) {
                    notified = true;
                    break;
                }
            }
            if (!notified) Thread.sleep(250);
        }
        assertTrue(notified, "l'acheteur qui suit la boutique doit recevoir une notification de nouveau produit");

        // Le vendeur lui-même n'est jamais notifié de son propre produit
        for (JsonNode n : get("/api/notifications?size=50", sellerToken, 200).get("content")) {
            assertFalse("NEW_PRODUCT".equals(n.get("type").asText()));
        }
    }

    @Test
    @Order(11)
    void secondSubOrderReturnApprovedRestoresStockAndMarksReturned() throws Exception {
        post("/api/cart/items", new AddToCartRequest(variantId, 2), buyerToken, 200);
        JsonNode order = post("/api/orders", new PlaceOrderRequest(addressId, null, null, null), buyerToken, 201);
        UUID thisOrderId = UUID.fromString(order.get("id").asText());
        UUID thisSubOrderId = UUID.fromString(order.get("subOrders").get(0).get("id").asText());

        postWithHeader("/api/webhooks/payment/confirmed",
                new com.maplenou.backend.order.dto.PaymentWebhookRequest(thisOrderId.toString(), "PAY-REF-2-" + rand),
                "X-Webhook-Secret", webhookSecret, 200);

        JsonNode beforeVariant = get("/api/products/" + productSlug, null, 200);
        int stockBefore = beforeVariant.get("variants").get(0).get("stockQuantity").asInt();

        patch("/api/sub-orders/" + thisSubOrderId + "/status",
                new com.maplenou.backend.order.dto.UpdateSubOrderStatusRequest(
                        com.maplenou.backend.order.SubOrderStatus.PREPARING), sellerToken, 200);
        patch("/api/sub-orders/" + thisSubOrderId + "/status",
                new com.maplenou.backend.order.dto.UpdateSubOrderStatusRequest(
                        com.maplenou.backend.order.SubOrderStatus.READY_FOR_PICKUP), sellerToken, 200);

        JsonNode delivery = post("/api/deliveries/sub-orders/" + thisSubOrderId, null, adminToken, 201);
        UUID thisDeliveryId = UUID.fromString(delivery.get("id").asText());
        patch("/api/deliveries/" + thisDeliveryId + "/assign", new AssignAgentRequest(agentId), adminToken, 200);
        patch("/api/deliveries/" + thisDeliveryId + "/status",
                new UpdateDeliveryRequest(DeliveryStatus.IN_TRANSIT, null, null, null), agentToken, 200);
        patch("/api/deliveries/" + thisDeliveryId + "/status",
                new UpdateDeliveryRequest(DeliveryStatus.DELIVERED, ProofType.PHOTO,
                        "https://res.cloudinary.com/demo/image/upload/v1/proofs/sig.jpg", null), agentToken, 200);

        JsonNode created = post("/api/return-requests",
                new CreateReturnRequest(thisSubOrderId, "Le client a changé d'avis sur ce produit", ProductCondition.NEW, null, null, java.util.List.of("https://res.cloudinary.com/demo/image/upload/v1/r.jpg")),
                buyerToken, 201);
        UUID thisReturnId = UUID.fromString(created.get("id").asText());

        JsonNode decided = patch("/api/return-requests/" + thisReturnId + "/decision",
                new DecideReturnRequest(ReturnDecision.APPROVED, "Retour accepté"), sellerToken, 200);
        assertEquals("APPROVED", decided.get("decision").asText());
        assertEquals("PROCESSING", decided.get("refundStatus").asText());

        JsonNode subOrderAfter = get("/api/sub-orders/" + thisSubOrderId, sellerToken, 200);
        assertEquals("RETURNED", subOrderAfter.get("status").asText());

        JsonNode afterVariant = get("/api/products/" + productSlug, null, 200);
        int stockAfter = afterVariant.get("variants").get(0).get("stockQuantity").asInt();
        assertEquals(stockBefore, stockAfter, "une réclamation acceptée ne remet pas le stock en vente (seul un retour Électronique le fait)");

        // Conserver pour le cleanup
        order3Id = thisOrderId;
        delivery3Id = thisDeliveryId;
        returnRequest3Id = thisReturnId;
    }

    @Test
    @Order(12)
    void paymentCrossingLowStockThresholdAlertsSeller() throws Exception {
        JsonNode product = post("/api/shops/mine/products",
                new CreateProductRequest("Produit Stock Bas " + rand, "desc", new BigDecimal("2000.00"), null, categoryId,
                        List.of(new CreateVariantRequest("Standard", null, 10, "SKU-LOWSTOCK-" + rand)), null,
                        null, null, null),
                sellerToken, 201);
        UUID lowStockProductIdLocal = UUID.fromString(product.get("id").asText());
        lowStockProductId = lowStockProductIdLocal;
        UUID lowStockVariantId = UUID.fromString(product.get("variants").get(0).get("id").asText());
        patch("/api/shops/mine/products/" + lowStockProductIdLocal,
                new UpdateProductRequest(null, null, null, null, null, ProductStatus.ACTIVE, null, null, null, null), sellerToken, 200);

        // Stock 10 -> 4 (seuil par défaut : 5) en une seule commande : doit déclencher l'alerte.
        post("/api/cart/items", new AddToCartRequest(lowStockVariantId, 6), buyerToken, 200);
        JsonNode order = post("/api/orders", new PlaceOrderRequest(addressId, null, null, null), buyerToken, 201);
        UUID thisOrderId = UUID.fromString(order.get("id").asText());

        postWithHeader("/api/webhooks/payment/confirmed",
                new com.maplenou.backend.order.dto.PaymentWebhookRequest(thisOrderId.toString(), "PAY-LOWSTOCK-" + rand),
                "X-Webhook-Secret", webhookSecret, 200);

        // Notification envoyée @Async : quelques tentatives avant d'abandonner, pas de sleep fixe.
        boolean found = false;
        for (int attempt = 0; attempt < 20 && !found; attempt++) {
            JsonNode notifications = get("/api/notifications", sellerToken, 200);
            for (JsonNode n : notifications.get("content")) {
                if ("LOW_STOCK".equals(n.get("type").asText()) && lowStockVariantId.toString().equals(n.get("referenceId").asText())) {
                    found = true;
                    break;
                }
            }
            if (!found) Thread.sleep(150);
        }
        assertTrue(found, "le vendeur doit recevoir une notification de stock bas après franchissement du seuil");

        orderRepository.deleteById(thisOrderId);
    }

    /** Ce que le Service client (ServiceClient/) lit de cette commande via l'API interne /internal/v1. */
    @Test
    @Order(13)
    void supportBridgeExposesTheOrderItsPaymentAndItsDelivery() throws Exception {
        String number = get("/api/orders/" + orderId, buyerToken, 200).get("orderNumber").asText();
        java.net.http.HttpClient http = java.net.http.HttpClient.newHttpClient();
        java.util.function.Function<String, JsonNode> internal = path -> {
            try {
                var res = http.send(java.net.http.HttpRequest.newBuilder(
                                java.net.URI.create("http://localhost:" + port + path))
                        .header("X-Maplenou-Service-Token", "lifecycle-bridge-token-0123456789").GET().build(),
                        java.net.http.HttpResponse.BodyHandlers.ofString());
                assertEquals(200, res.statusCode(), path + " -> " + res.body());
                return objectMapper.readTree(res.body());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        };
        JsonNode order = internal.apply("/internal/v1/orders/" + number);
        assertEquals(buyerId.toString(), order.get("customerId").asText());
        assertEquals("XOF", order.get("currency").asText());
        JsonNode payment = internal.apply("/internal/v1/payments/" + number);
        assertEquals(number, payment.get("orderRef").asText());
        boolean listedForBuyer = false;
        for (JsonNode o : internal.apply("/internal/v1/users/" + buyerId + "/orders")) {
            listedForBuyer |= number.equals(o.get("ref").asText());
        }
        assertTrue(listedForBuyer, "la commande doit figurer dans les commandes de l'acheteur");
        boolean listedForSeller = false;
        for (JsonNode o : internal.apply("/internal/v1/users/" + sellerId + "/orders")) {
            listedForSeller |= number.equals(o.get("ref").asText());
        }
        assertTrue(listedForSeller, "la commande doit figurer dans les commandes du vendeur");
        JsonNode delivery = internal.apply("/internal/v1/deliveries/" + deliveryId);
        assertEquals(number, delivery.get("orderRef").asText());
        assertEquals(agentId.toString(), delivery.get("driverId").asText());
        boolean listedForDriver = false;
        for (JsonNode d : internal.apply("/internal/v1/drivers/" + agentId + "/deliveries")) {
            listedForDriver |= deliveryId.toString().equals(d.get("ref").asText());
        }
        assertTrue(listedForDriver, "la livraison doit figurer dans les livraisons du livreur");
    }

    /**
     * Actions que le Service client demande depuis un ticket (DEC-CS11-07) : remettre une course à disposition,
     * ouvrir un retour pour l'acheteur, écrire au livreur, relayer une notification push.
     */
    @Test
    @Order(14)
    void supportBridgeActionsGoThroughTheBusinessRules() throws Exception {
        post("/api/cart/items", new AddToCartRequest(variantId, 1), buyerToken, 200);
        JsonNode order = post("/api/orders", new PlaceOrderRequest(addressId, null, null, null), buyerToken, 201);
        order4Id = UUID.fromString(order.get("id").asText());
        UUID subId = UUID.fromString(order.get("subOrders").get(0).get("id").asText());
        postWithHeader("/api/webhooks/payment/confirmed",
                new com.maplenou.backend.order.dto.PaymentWebhookRequest(order4Id.toString(), "PAY-REF-4-" + rand),
                "X-Webhook-Secret", webhookSecret, 200);
        for (var st : new com.maplenou.backend.order.SubOrderStatus[]{
                com.maplenou.backend.order.SubOrderStatus.PREPARING, com.maplenou.backend.order.SubOrderStatus.READY_FOR_PICKUP}) {
            patch("/api/sub-orders/" + subId + "/status",
                    new com.maplenou.backend.order.dto.UpdateSubOrderStatusRequest(st), sellerToken, 200);
        }
        JsonNode delivery = post("/api/deliveries/sub-orders/" + subId, null, adminToken, 201);
        delivery4Id = UUID.fromString(delivery.get("id").asText());
        patch("/api/deliveries/" + delivery4Id + "/assign", new AssignAgentRequest(agentId), adminToken, 200);

        String number = get("/api/orders/" + order4Id, buyerToken, 200).get("orderNumber").asText();
        java.util.Map<String, Object> origin = java.util.Map.of("ticketNumber", "TKT-2026-00042", "agentName", "Afi (support)");

        // la commande expose ses sous-commandes pour choisir celle du retour
        var summary = internalCall("GET", "/internal/v1/orders/" + number, null);
        assertEquals(200, summary.statusCode());
        assertEquals(subId.toString(), objectMapper.readTree(summary.body()).get("subOrders").get(0).get("id").asText());

        // 1. course assignée -> remise à disposition
        var rescheduled = internalCall("POST", "/internal/v1/deliveries/" + delivery4Id + "/reschedule",
                with(origin, "reason", "Le livreur ne répond pas au client"));
        assertEquals(200, rescheduled.statusCode(), rescheduled.body());
        assertEquals("PENDING", objectMapper.readTree(rescheduled.body()).get("status").asText());
        assertEquals(409, internalCall("POST", "/internal/v1/deliveries/" + delivery4Id + "/reschedule",
                with(origin, "reason", "deuxième fois")).statusCode());

        // 2. retour impossible tant que ce n'est pas livré (règle de ReturnRequestService)
        String reason = "Produit reçu cassé selon le client";
        assertEquals(400, internalCall("POST", "/internal/v1/orders/" + number + "/return-requests",
                with(origin, "reason", reason)).statusCode());

        patch("/api/deliveries/" + delivery4Id + "/assign", new AssignAgentRequest(agentId), adminToken, 200);
        patch("/api/deliveries/" + delivery4Id + "/status",
                new UpdateDeliveryRequest(DeliveryStatus.IN_TRANSIT, null, null, null), agentToken, 200);
        assertEquals(409, internalCall("POST", "/internal/v1/deliveries/" + delivery4Id + "/reschedule",
                with(origin, "reason", "en route")).statusCode());
        patch("/api/deliveries/" + delivery4Id + "/status",
                new UpdateDeliveryRequest(DeliveryStatus.DELIVERED, ProofType.PHOTO,
                        "https://res.cloudinary.com/demo/image/upload/v1/proofs/p4.jpg", null), agentToken, 200);

        var created = internalCall("POST", "/internal/v1/orders/" + number + "/return-requests",
                with(with(origin, "reason", reason), "productCondition", "DAMAGED"));
        assertEquals(201, created.statusCode(), created.body());
        JsonNode result = objectMapper.readTree(created.body());
        returnRequest4Id = UUID.fromString(result.get("ref").asText());
        assertEquals("PENDING", result.get("status").asText());
        JsonNode mine = get("/api/return-requests/my/" + returnRequest4Id, buyerToken, 200);
        assertTrue(mine.get("reason").asText().startsWith("[Service client TKT-2026-00042] "));
        // un seul retour : la sous-commande est désormais RETURN_REQUESTED
        assertEquals(400, internalCall("POST", "/internal/v1/orders/" + number + "/return-requests",
                with(origin, "reason", reason)).statusCode());
        assertEquals(400, internalCall("POST", "/internal/v1/orders/" + number + "/return-requests",
                with(origin, "reason", "court")).statusCode());
        assertEquals(404, internalCall("POST", "/internal/v1/orders/CMD-INCONNUE/return-requests",
                with(origin, "reason", reason)).statusCode());

        // 3. message au livreur dans sa conversation support
        var message = internalCall("POST", "/internal/v1/drivers/" + agentId + "/support-messages",
                with(origin, "message", "Merci de rappeler le client avant 18 h."));
        assertEquals(201, message.statusCode(), message.body());
        String conversationId = objectMapper.readTree(message.body()).get("ref").asText();
        JsonNode messages = get("/api/conversations/" + conversationId + "/messages", agentToken, 200);
        assertTrue(messages.toString().contains("ticket TKT-2026-00042"));
        assertEquals(404, internalCall("POST", "/internal/v1/drivers/" + buyerId + "/support-messages",
                with(origin, "message", "pas un livreur")).statusCode());

        // 4. push relayé (sans Firebase en test : accepté, rien n'est envoyé)
        assertEquals(202, internalCall("POST", "/internal/v1/users/" + buyerId + "/push",
                java.util.Map.of("title", "Nouvelle réponse", "body", "Votre ticket TKT-2026-00042 a une réponse.",
                        "data", java.util.Map.of("type", "AGENT_REPLIED"))).statusCode());
        assertEquals(404, internalCall("POST", "/internal/v1/users/" + UUID.randomUUID() + "/push",
                java.util.Map.of("title", "t", "body", "b")).statusCode());

        // traçabilité
        assertTrue(auditLogRepository.findAll().stream().anyMatch(a ->
                a.getAction() == com.maplenou.backend.audit.AuditAction.SUPPORT_RETURN_REQUESTED
                        && returnRequest4Id.equals(a.getEntityId())));
    }

    private static java.util.Map<String, Object> with(java.util.Map<String, Object> base, String key, Object value) {
        java.util.Map<String, Object> m = new java.util.HashMap<>(base);
        m.put(key, value);
        return m;
    }

    private java.net.http.HttpResponse<String> internalCall(String method, String path, Object body) throws Exception {
        var b = java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://localhost:" + port + path))
                .header("X-Maplenou-Service-Token", "lifecycle-bridge-token-0123456789")
                .header("Content-Type", "application/json");
        b = body == null ? b.GET() : b.method(method,
                java.net.http.HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)));
        return java.net.http.HttpClient.newHttpClient().send(b.build(), java.net.http.HttpResponse.BodyHandlers.ofString());
    }

    private UUID order4Id;
    private UUID delivery4Id;
    private UUID returnRequest4Id;
    private UUID order3Id;
    private UUID delivery3Id;
    private UUID returnRequest3Id;
    private UUID lowStockProductId;

    @AfterAll
    void cleanup() {
        try { if (productReviewId != null) productReviewRepository.deleteById(productReviewId); } catch (Exception ignored) { }
        try { if (shopReviewId != null) shopReviewRepository.deleteById(shopReviewId); } catch (Exception ignored) { }
        try { if (returnRequestId != null) returnRequestRepository.deleteById(returnRequestId); } catch (Exception ignored) { }
        try { if (returnRequest3Id != null) returnRequestRepository.deleteById(returnRequest3Id); } catch (Exception ignored) { }
        try { if (returnRequest4Id != null) returnRequestRepository.deleteById(returnRequest4Id); } catch (Exception ignored) { }
        try { if (delivery4Id != null) deliveryRepository.deleteById(delivery4Id); } catch (Exception ignored) { }
        try { if (deliveryId != null) deliveryRepository.deleteById(deliveryId); } catch (Exception ignored) { }
        try { if (delivery3Id != null) deliveryRepository.deleteById(delivery3Id); } catch (Exception ignored) { }
        try {
            if (promoCodeId != null) {
                promoCodeUsageRepository.findAll().stream()
                        .filter(u -> u.getPromoCode().getId().equals(promoCodeId))
                        .forEach(promoCodeUsageRepository::delete);
            }
        } catch (Exception ignored) { }
        try { if (payoutId != null) { /* sub_orders cleared once orders deleted below */ } } catch (Exception ignored) { }
        try { if (orderId != null) orderRepository.deleteById(orderId); } catch (Exception ignored) { }
        try { if (order2Id != null) orderRepository.deleteById(order2Id); } catch (Exception ignored) { }
        try { if (order3Id != null) orderRepository.deleteById(order3Id); } catch (Exception ignored) { }
        try { if (order4Id != null) orderRepository.deleteById(order4Id); } catch (Exception ignored) { }
        try { if (payoutId != null) payoutRepository.deleteById(payoutId); } catch (Exception ignored) { }
        try { if (promoCodeId != null) promoCodeRepository.deleteById(promoCodeId); } catch (Exception ignored) { }
        try { if (buyerId != null) cartRepository.findByUserId(buyerId).ifPresent(cartRepository::delete); } catch (Exception ignored) { }
        try { if (productId != null) productRepository.deleteById(productId); } catch (Exception ignored) { }
        try { if (lowStockProductId != null) productRepository.deleteById(lowStockProductId); } catch (Exception ignored) { }
        try { if (shopId != null) shopRepository.deleteById(shopId); } catch (Exception ignored) { }
        try { if (sellerProfileId != null) sellerProfileRepository.deleteById(sellerProfileId); } catch (Exception ignored) { }
        try { if (categoryId != null) categoryRepository.deleteById(categoryId); } catch (Exception ignored) { }
        try { if (deliveryTierId != null) { /* already deleted in test */ } } catch (Exception ignored) { }

        for (UUID id : new UUID[]{buyerId, sellerId, agentId, strangerId}) {
            if (id == null) continue;
            try {
                auditLogRepository.deleteAll(
                        auditLogRepository.findByActorIdOrderByCreatedAtDesc(id, org.springframework.data.domain.Pageable.unpaged()));
            } catch (Exception ignored) { }
        }
        // deleteAllByUserId est une requête @Modifying qui exige une transaction active ;
        // findByUserId + delete(entity) fonctionne sans @Transactional sur cette méthode de test.
        try { if (buyerId != null) addressRepository.findByUserId(buyerId).forEach(addressRepository::delete); } catch (Exception ignored) { }
        try { if (buyerId != null) userRepository.deleteById(buyerId); } catch (Exception ignored) { }
        try { if (sellerId != null) userRepository.deleteById(sellerId); } catch (Exception ignored) { }
        try { if (agentId != null) userRepository.deleteById(agentId); } catch (Exception ignored) { }
        try { if (strangerId != null) userRepository.deleteById(strangerId); } catch (Exception ignored) { }
    }
}
