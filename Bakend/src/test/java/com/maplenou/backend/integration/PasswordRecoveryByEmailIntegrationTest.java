package com.maplenou.backend.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.maplenou.backend.auth.dto.ForgotPasswordRequest;
import com.maplenou.backend.auth.dto.LoginRequest;
import com.maplenou.backend.auth.dto.RefreshRequest;
import com.maplenou.backend.auth.dto.RegisterRequest;
import com.maplenou.backend.auth.dto.ResetPasswordRequest;
import com.maplenou.backend.common.Sha256Utils;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Mot de passe oublié par adresse email : l'utilisateur saisit l'email de son compte, reçoit le code, le saisit et choisit
 * un nouveau mot de passe. L'adresse est demandée à l'inscription et ne peut servir qu'à un seul compte.
 */
class PasswordRecoveryByEmailIntegrationTest extends AbstractIntegrationTest {

    @Autowired private StringRedisTemplate redisTemplate;

    private final long rand = System.nanoTime() % 100_000_000L;

    /** Numéro aléatoire sur 8 chiffres : la base de développement est partagée, un numéro fixe finirait par entrer en collision. */
    private String phone(int n) {
        return "+226" + String.format("%08d", java.util.concurrent.ThreadLocalRandom.current().nextInt(100_000_000));
    }

    private JsonNode register(String phone, String email) throws Exception {
        return post("/api/auth/register", new RegisterRequest("Recup Email", phone, "Passw0rd!", null,
                LocalDate.of(1990, 1, 1), true, email), null, 201);
    }

    @Test
    void emailIsStoredAtRegistrationAndCannotBeUsedByTwoAccounts() throws Exception {
        String email = "recup" + rand + "@exemple.com";
        register(phone(1), email);
        post("/api/auth/register", new RegisterRequest("Autre", phone(2), "Passw0rd!", null,
                LocalDate.of(1990, 1, 1), true, email.toUpperCase()), null, 409);
        post("/api/auth/register", new RegisterRequest("Mauvais", phone(3), "Passw0rd!", null,
                LocalDate.of(1990, 1, 1), true, "pas-un-email"), null, 400);
    }

    @Test
    void forgotPasswordAnswersTheSameForAKnownOrUnknownEmail() throws Exception {
        String email = "connu" + rand + "@exemple.com";
        register(phone(4), email);
        JsonNode known = post("/api/auth/forgot-password", new ForgotPasswordRequest(null, email), null, 202);
        JsonNode unknown = post("/api/auth/forgot-password", new ForgotPasswordRequest(null, "inconnu" + rand + "@exemple.com"), null, 202);
        assertEquals(known.toString(), unknown.toString(), "aucune différence visible : on ne révèle pas quels emails existent");
        post("/api/auth/forgot-password", new ForgotPasswordRequest(null, null), null, 400);
    }

    @Test
    void theCodeSentToTheEmailResetsThePasswordAndEndsOldSessions() throws Exception {
        String phone = phone(5);
        String email = "reset" + rand + "@exemple.com";
        JsonNode registered = register(phone, email);
        String oldRefresh = registered.get("refreshToken").asText();

        // Le code est stocké haché, associé au compte qui porte cette adresse
        redisTemplate.opsForValue().set("password_reset:" + phone, Sha256Utils.hex("424242"), Duration.ofMinutes(10));

        // Mauvais code, ou autre adresse : refusé
        post("/api/auth/reset-password", new ResetPasswordRequest(null, email, "000000", "NouveauPass1!"), null, 400);
        post("/api/auth/reset-password", new ResetPasswordRequest(null, "autre" + rand + "@exemple.com", "424242", "NouveauPass1!"), null, 400);

        post("/api/auth/reset-password", new ResetPasswordRequest(null, email, "424242", "NouveauPass1!"), null, 204);
        post("/api/auth/login", new LoginRequest(phone, "Passw0rd!"), null, 401);
        post("/api/auth/login", new LoginRequest(phone, "NouveauPass1!"), null, 200);
        post("/api/auth/refresh", new RefreshRequest(oldRefresh), null, 401);
        // Le code ne sert qu'une fois
        post("/api/auth/reset-password", new ResetPasswordRequest(null, email, "424242", "EncoreUnAutre1!"), null, 400);
        assertNull(redisTemplate.opsForValue().get("password_reset:" + phone));
    }

    @Test
    void anAccountCanAddItsEmailLaterFromItsProfile() throws Exception {
        String phone = phone(6);
        String token = register(phone, null).get("accessToken").asText();
        String email = "tard" + rand + "@exemple.com";
        put("/api/users/me", Map.of("email", email), token, 200);
        // Une autre personne ne peut pas prendre la même adresse
        String other = register(phone(7), null).get("accessToken").asText();
        put("/api/users/me", Map.of("email", email), other, 409);
    }
}
