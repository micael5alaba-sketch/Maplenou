package com.maplenou.backend.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.maplenou.backend.auth.dto.RegisterRequest;
import com.maplenou.backend.seller.dto.ApplySellerRequest;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.*;

/** Mise à jour du 1er décembre 2026 : âge minimum 18 ans, acceptation des documents et journal d'acceptation. */
class LegalAndAgeIntegrationTest extends AbstractIntegrationTest {

    private final long rand = System.nanoTime() % 10_000_000L;

    private String phone(int n) {
        return "+22894" + String.format("%07d", (rand + n) % 10_000_000L);
    }

    private Set<String> acceptedTypes(String token) throws Exception {
        JsonNode mine = get("/api/legal/acceptances/me", token, 200);
        return StreamSupport.stream(mine.spliterator(), false)
                .map(n -> n.get("documentType").asText()).collect(Collectors.toSet());
    }

    @Test
    void minorsAndMissingConsentAreRejected() throws Exception {
        LocalDate seventeen = LocalDate.now().minusYears(18).plusDays(1); // aura 18 ans demain
        post("/api/auth/register", new RegisterRequest("Mineur", phone(1), "Passw0rd!", null, seventeen, true), null, 400);
        post("/api/auth/register", new RegisterRequest("Sans accord", phone(2), "Passw0rd!", null,
                LocalDate.now().minusYears(30), false), null, 400);
        // Sans date de naissance : refusé par la validation
        post("/api/auth/register", Map.of("fullName", "Sans date", "phoneNumber", phone(3), "password", "Passw0rd!",
                "termsAccepted", true), null, 400);
    }

    @Test
    void exactlyEighteenIsAcceptedAndAcceptanceIsJournaled() throws Exception {
        LocalDate eighteen = LocalDate.now().minusYears(18);
        JsonNode reg = post("/api/auth/register",
                new RegisterRequest("Majeur", phone(4), "Passw0rd!", null, eighteen, true), null, 201);
        String token = reg.get("accessToken").asText();
        assertEquals(Set.of("BUYER_TERMS", "PRIVACY_POLICY"), acceptedTypes(token));

        JsonNode mine = get("/api/legal/acceptances/me", token, 200);
        assertEquals("1.0", mine.get(0).get("version").asText());
        assertTrue(mine.get(0).get("currentVersion").asBoolean());
        assertNotNull(mine.get(0).get("acceptedAt"));
    }

    @Test
    void courierAndSellerSignupsRecordTheirOwnContract() throws Exception {
        LocalDate adult = LocalDate.now().minusYears(25);
        JsonNode courier = post("/api/auth/register",
                new RegisterRequest("Agent", phone(5), "Passw0rd!", "DELIVERY_AGENT", adult, true), null, 201);
        assertEquals(Set.of("BUYER_TERMS", "PRIVACY_POLICY", "DELIVERY_AGENT_CONTRACT"), acceptedTypes(courier.get("accessToken").asText()));

        JsonNode buyer = post("/api/auth/register",
                new RegisterRequest("Futur vendeur", phone(6), "Passw0rd!", null, adult, true), null, 201);
        String token = buyer.get("accessToken").asText();
        // Sans cocher le contrat : refusé
        post("/api/sellers/apply", new ApplySellerRequest("Boutique Test Loi", null, false), token, 400);
        post("/api/sellers/apply", new ApplySellerRequest("Boutique Test Loi", null, true), token, 201);
        assertEquals(Set.of("BUYER_TERMS", "PRIVACY_POLICY", "SELLER_CONTRACT"), acceptedTypes(token));
    }

    @Test
    void documentsAreReadableWithoutAccountAndStaleVersionIsRefused() throws Exception {
        JsonNode list = get("/api/legal/documents", null, 200);
        assertTrue(list.size() >= 8);
        for (JsonNode d : list) {
            JsonNode doc = get("/api/legal/documents/" + d.get("type").asText(), null, 200);
            assertTrue(doc.get("content").asText().length() > 500, d.get("type").asText());
            assertFalse(doc.get("content").asText().contains("À VÉRIFIER"));
        }
        JsonNode reg = post("/api/auth/register",
                new RegisterRequest("Lecteur", phone(7), "Passw0rd!", null, LocalDate.now().minusYears(40), true), null, 201);
        String token = reg.get("accessToken").asText();
        post("/api/legal/acceptances", Map.of("documentType", "BUYER_TERMS", "version", "0.1"), token, 409);
        post("/api/legal/acceptances", Map.of("documentType", "BUYER_TERMS", "version", "1.0"), token, 200);
        // Idempotent : toujours une seule ligne pour cette version
        assertEquals(2, StreamSupport.stream(get("/api/legal/acceptances/me", token, 200).spliterator(), false).count());
    }
}
