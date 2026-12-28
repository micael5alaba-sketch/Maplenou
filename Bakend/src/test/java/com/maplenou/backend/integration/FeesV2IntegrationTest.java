package com.maplenou.backend.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.maplenou.backend.auth.dto.RegisterRequest;
import com.maplenou.backend.cart.dto.AddToCartRequest;
import com.maplenou.backend.catalog.ProductStatus;
import com.maplenou.backend.catalog.ShopStatus;
import com.maplenou.backend.catalog.dto.*;
import com.maplenou.backend.order.dto.PaymentWebhookRequest;
import com.maplenou.backend.order.dto.PlaceOrderRequest;
import com.maplenou.backend.seller.SellerFeeCategory;
import com.maplenou.backend.seller.SellerStatus;
import com.maplenou.backend.seller.dto.ApplySellerRequest;
import com.maplenou.backend.seller.dto.UpdateSellerStatusRequest;
import com.maplenou.backend.user.dto.CreateAddressRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Mise à jour des frais V2 (26/12/2026) : commission unique de 5 %, frais de service de 150 FCFA par commande,
 * remboursement des frais de service, paramètres modifiables sans toucher aux commandes existantes.
 */
class FeesV2IntegrationTest extends AbstractIntegrationTest {

    @Value("${app.webhook.secret}")
    private String webhookSecret;

    private final long rand = System.nanoTime() % 100_000_000L;

    private String adminToken, buyerToken, supportToken;
    private String standardSellerToken, highPriceSellerToken;
    private UUID standardVariantId, highPriceVariantId, addressId;
    private String highPriceSlug;
    private String standardProfileId;
    private boolean ready;

    private String newSeller(String label, SellerFeeCategory category, String phonePrefix) throws Exception {
        String phone = phonePrefix + String.format("%07d", rand % 10_000_000L);
        JsonNode auth = post("/api/auth/register", new RegisterRequest("Vendeur " + label, phone, "Passw0rd!", null), null, 201);
        JsonNode apply = post("/api/sellers/apply", new ApplySellerRequest("Boutique " + label + " " + rand, category),
                auth.get("accessToken").asText(), 201);
        patch("/api/sellers/admin/" + apply.get("id").asText() + "/status",
                new UpdateSellerStatusRequest(SellerStatus.APPROVED, "ok"), adminToken, 200);
        lastProfileId = apply.get("id").asText();
        return login(phone, "Passw0rd!");
    }

    private String lastProfileId;

    private JsonNode newProduct(String sellerToken, String name, String basePrice, UUID categoryId) throws Exception {
        JsonNode shop = post("/api/shops", new CreateShopRequest("Boutique " + name + " " + rand, "d", "Lomé", "Centre", null,
                new BigDecimal("6.13"), new BigDecimal("1.22")), sellerToken, 201);
        patch("/api/admin/shops/" + shop.get("id").asText() + "/status", new UpdateShopStatusRequest(ShopStatus.APPROVED), adminToken, 200);
        JsonNode product = post("/api/shops/mine/products",
                new CreateProductRequest(name + " " + rand, "desc", new BigDecimal(basePrice), null, categoryId,
                        List.of(new CreateVariantRequest("Standard", null, 500, "SKU-" + name.replace(' ', '-') + "-" + rand)),
                        null, null, null, null), sellerToken, 201);
        patch("/api/shops/mine/products/" + product.get("id").asText(),
                new UpdateProductRequest(null, null, null, null, null, ProductStatus.ACTIVE, null, null, null, null), sellerToken, 200);
        return product;
    }

    @BeforeEach
    void setup() throws Exception {
        if (ready) return;
        adminToken = login("+22890000000", "Micael2005@");
        supportToken = createStaffWithMfa(adminToken, "SUPPORT_AGENT", false).token();
        buyerToken = post("/api/auth/register", new RegisterRequest("Acheteur Frais", "+22876" + String.format("%07d", rand % 10_000_000L),
                "Passw0rd!", null), null, 201).get("accessToken").asText();
        UUID categoryId = UUID.fromString(post("/api/categories", new CreateCategoryRequest("Cat Frais " + rand, null, null, null), adminToken, 201)
                .get("id").asText());

        standardSellerToken = newSeller("Standard", SellerFeeCategory.STANDARD, "+22877");
        standardProfileId = lastProfileId;
        highPriceSellerToken = newSeller("Prix eleves", SellerFeeCategory.HIGH_PRICE, "+22878");
        JsonNode standard = newProduct(standardSellerToken, "Produit cinq mille", "5000.00", categoryId);
        JsonNode high = newProduct(highPriceSellerToken, "Produit vingt mille", "20000.00", categoryId);
        standardVariantId = UUID.fromString(standard.get("variants").get(0).get("id").asText());
        highPriceVariantId = UUID.fromString(high.get("variants").get(0).get("id").asText());
        highPriceSlug = high.get("slug").asText();
        addressId = UUID.fromString(post("/api/users/me/addresses",
                new CreateAddressRequest("Maison", "Lomé", "Bè", "detail", 6.13, 1.22, true), buyerToken, 201).get("id").asText());
        ready = true;
    }

    private JsonNode placeOrder(UUID variantId, int quantity) throws Exception {
        post("/api/cart/items", new AddToCartRequest(variantId, quantity), buyerToken, 200);
        return post("/api/orders", new PlaceOrderRequest(addressId, null, null, null), buyerToken, 201);
    }

    private void pay(JsonNode order) throws Exception {
        postWithHeader("/api/webhooks/payment/confirmed", new PaymentWebhookRequest(order.get("id").asText(), "REF-" + System.nanoTime()),
                "X-Webhook-Secret", webhookSecret, 200);
    }

    private BigDecimal sumSubOrders(JsonNode order) {
        BigDecimal sum = BigDecimal.ZERO;
        for (JsonNode so : order.get("subOrders")) {
            sum = sum.add(so.get("subtotal").decimalValue()).add(so.get("deliveryFee").decimalValue());
        }
        return sum;
    }

    @Test
    void productOfTwentyThousandInCategoryTwoIsDisplayedAt21000WithFivePercent() throws Exception {
        JsonNode detail = get("/api/products/" + highPriceSlug, null, 200);
        assertEquals(0, new BigDecimal("21000").compareTo(detail.get("displayPrice").decimalValue()));
        assertEquals(0, new BigDecimal("20000").compareTo(detail.get("basePrice").decimalValue()));
    }

    @Test
    void serviceFeeOf150IsAddedOncePerPaymentWhateverTheNumberOfItems() throws Exception {
        JsonNode order = placeOrder(standardVariantId, 3);
        assertEquals(0, new BigDecimal("150").compareTo(order.get("serviceFee").decimalValue()));
        // Total payé = produits affichés (5 250 x 3) + livraison + 150, une seule fois
        assertEquals(0, new BigDecimal("15750").compareTo(order.get("subOrders").get(0).get("subtotal").decimalValue()));
        assertEquals(0, sumSubOrders(order).add(new BigDecimal("150")).compareTo(order.get("totalAmount").decimalValue()));
        // Vendeur : prix de base complet, commission de 5 % ; les frais de service n'entrent ni dans l'un ni dans l'autre
        assertEquals(0, new BigDecimal("15000").compareTo(order.get("subOrders").get(0).get("netAmount").decimalValue()));
        assertEquals(0, new BigDecimal("750").compareTo(order.get("subOrders").get(0).get("commissionAmount").decimalValue()));
        // Relecture : le détail de la commande affiche les mêmes frais de service
        assertEquals(0, new BigDecimal("150").compareTo(get("/api/orders/" + order.get("id").asText(), buyerToken, 200)
                .get("serviceFee").decimalValue()));
        // Le montant envoyé à FedaPay est ce même total (voir FedaPayCheckoutService) : totalAmount ne change plus
        patch("/api/orders/" + order.get("id").asText() + "/cancel", null, buyerToken, 200);
    }

    @Test
    void publicEndpointExposesTheServiceFeeForTheCart() throws Exception {
        assertEquals(0, new BigDecimal("150").compareTo(get("/api/fees", buyerToken, 200).get("serviceFee").decimalValue()));
    }

    @Test
    void cancellingBeforeAcceptanceRefundsTheWholeTotalServiceFeeIncluded() throws Exception {
        JsonNode order = placeOrder(standardVariantId, 1);
        pay(order);
        patch("/api/orders/" + order.get("id").asText() + "/cancel", null, buyerToken, 200);
        JsonNode refunds = get("/api/admin/refunds?size=200", adminToken, 200).get("content");
        var mine = StreamSupport.stream(refunds.spliterator(), false)
                .filter(r -> order.get("orderNumber").asText().equals(r.get("orderNumber").asText())).toList();
        assertEquals(1, mine.size());
        assertEquals(0, order.get("totalAmount").decimalValue().compareTo(mine.get(0).get("amount").decimalValue()),
                "remboursement = total payé, frais de service compris");
    }

    @Test
    void parametersAreEditableOnlyByTheSuperAdminAndOnlyAffectNewOrders() throws Exception {
        JsonNode before = placeOrder(standardVariantId, 1);
        assertEquals(0, new BigDecimal("150").compareTo(before.get("serviceFee").decimalValue()));

        Map<String, Object> change = Map.of("commissionRate", 0.06, "serviceFee", 200, "reason", "Test des paramètres");
        put("/api/admin/fee-settings", change, supportToken, 403);
        put("/api/admin/fee-settings", Map.of("commissionRate", 0.9, "serviceFee", 200, "reason", "trop haut"), adminToken, 400);
        put("/api/admin/fee-settings", Map.of("commissionRate", 0.06, "serviceFee", 200, "reason", ""), adminToken, 400);
        try {
            put("/api/admin/fee-settings", change, adminToken, 200);
            JsonNode after = placeOrder(standardVariantId, 1);
            assertEquals(0, new BigDecimal("200").compareTo(after.get("serviceFee").decimalValue()));
            assertEquals(0, new BigDecimal("0.06").compareTo(after.get("subOrders").get(0).get("commissionAmount").decimalValue()
                    .divide(new BigDecimal("5000"), 2, java.math.RoundingMode.HALF_UP)));
            // La commande passée avant le changement garde ses frais
            assertEquals(0, new BigDecimal("150").compareTo(get("/api/orders/" + before.get("id").asText(), buyerToken, 200)
                    .get("serviceFee").decimalValue()));
            patch("/api/orders/" + after.get("id").asText() + "/cancel", null, buyerToken, 200);
        } finally {
            put("/api/admin/fee-settings", Map.of("commissionRate", 0.05, "serviceFee", 150, "reason", "Retour aux valeurs de lancement"),
                    adminToken, 200);
        }
        assertEquals(0, new BigDecimal("0.05").compareTo(get("/api/admin/fee-settings", adminToken, 200).get("commissionRate").decimalValue()));
        assertTrue(get("/api/admin/fee-settings/history", adminToken, 200).get("content").size() >= 2);
        patch("/api/orders/" + before.get("id").asText() + "/cancel", null, buyerToken, 200);
    }

    @Test
    void adminCorrectsASellerCategoryEffectiveNextMonthWithHistory() throws Exception {
        Map<String, Object> body = Map.of("sellerProfileId", standardProfileId, "category", "HIGH_PRICE", "notes", "Produit à plus de 10 000 FCFA");
        post("/api/admin/seller-fees/category-corrections", body, standardSellerToken, 403);
        JsonNode done = post("/api/admin/seller-fees/category-corrections", body, adminToken, 200);
        assertEquals("APPROVED", done.get("status").asText());
        assertEquals(java.time.LocalDate.now(java.time.ZoneOffset.UTC).withDayOfMonth(1).plusMonths(1).toString(),
                done.get("effectiveFrom").asText(), "jamais rétroactif : au 1er du mois suivant");
        // Pas de seconde correction tant que la première n'est pas appliquée ? Elle est approuvée donc le profil garde l'ancienne catégorie :
        // la même catégorie demandée à nouveau est acceptée par le serveur (la dernière approuvée l'emporte), un motif vide est refusé.
        post("/api/admin/seller-fees/category-corrections", Map.of("sellerProfileId", standardProfileId, "category", "HIGH_PRICE", "notes", ""), adminToken, 400);
        JsonNode history = get("/api/admin/seller-fees/category-changes?status=APPROVED&size=100", adminToken, 200).get("content");
        assertTrue(StreamSupport.stream(history.spliterator(), false).anyMatch(r -> done.get("id").asText().equals(r.get("id").asText())));
    }

    @Test
    void serviceFeesAppearInThePlatformRevenue() throws Exception {
        JsonNode order = placeOrder(standardVariantId, 1);
        pay(order);
        JsonNode summary = get("/api/admin/revenue?from=" + java.time.LocalDate.now(java.time.ZoneOffset.UTC)
                + "&to=" + java.time.LocalDate.now(java.time.ZoneOffset.UTC), adminToken, 200);
        assertTrue(summary.get("serviceFees").decimalValue().compareTo(new BigDecimal("150")) >= 0);
        patch("/api/orders/" + order.get("id").asText() + "/cancel", null, buyerToken, 200);
    }
}
