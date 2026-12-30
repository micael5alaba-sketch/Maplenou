package com.maplenou.backend.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Journal des appels lents ou en erreur : sans lui, les logs ne disent pas quelle page de l'application est lente
 * ou renvoie une erreur. Ne logue que ce qui mérite attention (lent, ou statut 4xx/5xx hors 401 de session expirée),
 * avec la méthode, le chemin (jamais les paramètres ni le corps) et la durée : aucune donnée personnelle.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestTimingFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RequestTimingFilter.class);
    private static final long SLOW_MS = 1500;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getRequestURI().startsWith("/actuator");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long start = System.currentTimeMillis();
        try {
            chain.doFilter(request, response);
        } finally {
            long ms = System.currentTimeMillis() - start;
            int status = response.getStatus();
            boolean error = status >= 500 || (status >= 400 && status != 401);
            if (ms >= SLOW_MS || error) {
                log.warn("REQ {} {} -> {} en {} ms", request.getMethod(), request.getRequestURI(), status, ms);
            }
        }
    }
}
