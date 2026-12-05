package com.maplenou.backend.config;

import com.maplenou.backend.security.JwtAuthenticationFilter;
import com.maplenou.backend.security.StaffOnboardingFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final UserDetailsService userDetailsService;

    @Value("${app.staff.enforce-mfa-super-admin:false}")
    private boolean enforceMfaSuperAdmin;

    @Value("${app.cors.allowed-origins}")
    private String allowedOrigins;

    private static final String[] PUBLIC_ENDPOINTS = {
            "/api/auth/**",
            "/api/auth/2fa/verify-login",
            "/api/webhooks/**",
            "/api/newsletter/**",
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/actuator/health"
    };

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // En-têtes de sécurité HTTP
                .headers(headers -> headers
                        .frameOptions(fo -> fo.deny())
                        .contentTypeOptions(cto -> {})
                        .httpStrictTransportSecurity(hsts -> hsts
                                .includeSubDomains(true)
                                .maxAgeInSeconds(31536000))
                )
                .authorizeHttpRequests(auth -> auth
                        // Exception au sein de /api/auth/** (public par défaut) : ce endpoint
                        // a besoin de l'utilisateur connecté, doit donc être évalué avant le
                        // permitAll générique ci-dessous (Spring Security s'arrête au premier match).
                        .requestMatchers(HttpMethod.GET, "/api/auth/firebase-token").authenticated()
                        .requestMatchers(PUBLIC_ENDPOINTS).permitAll()
                        // API interne du Service client : pas de JWT utilisateur, le jeton de service est vérifié
                        // par supportbridge.SupportBridgeTokenFilter (404 tant que SUPPORT_SERVICE_TOKEN est vide)
                        .requestMatchers("/internal/v1/**").permitAll()
                        // Lecture catalogue publique ; écriture protégée par @PreAuthorize
                        .requestMatchers(HttpMethod.GET, "/api/categories/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/shops/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/products/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/delivery-pricing-tiers").permitAll()
                        // Readiness Render (voir application.properties) -- jamais de JWT disponible
                        // au moment où le load balancer vérifie qu'une nouvelle instance est prête.
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/pages/**").permitAll()
                        // Documents légaux (CGU/CGV, contrats, politiques) : lisibles avant même de créer un compte
                        .requestMatchers(HttpMethod.GET, "/api/legal/documents", "/api/legal/documents/*").permitAll()
                        // Programme revendeur : lien partenaire public (redirection) et enregistrement du clic
                        .requestMatchers(HttpMethod.GET, "/r/*").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/reseller/clicks").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/delivery-agents/*/reviews/**").permitAll()
                        // Panier et favoris : authentification requise (géré par les controllers)
                        .anyRequest().authenticated()
                )
                // Requete sans session valide (aucun jeton, jeton expire ou invalide) : 401, jamais 403.
                // Les applications ne renouvellent la session (refresh) que sur un 401 : sans cela, un
                // jeton d'acces expire (15 min) sur une route protegee au niveau HTTP renvoyait 403 et
                // bloquait l'utilisateur jusqu'a une reconnexion manuelle.
                .exceptionHandling(ex -> ex.authenticationEntryPoint(
                        new org.springframework.security.web.authentication.HttpStatusEntryPoint(
                                org.springframework.http.HttpStatus.UNAUTHORIZED)))
                .authenticationProvider(authenticationProvider())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                // Premiere connexion du personnel : mot de passe + MFA obligatoires avant tout acces
                // (instancie ici et non declare comme bean, voir StaffOnboardingFilter).
                .addFilterAfter(new StaffOnboardingFilter(enforceMfaSuperAdmin), JwtAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public AuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder());
        return provider;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of(allowedOrigins.split(",")));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Content-Type", "Authorization", "Accept", "X-Webhook-Secret"));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
