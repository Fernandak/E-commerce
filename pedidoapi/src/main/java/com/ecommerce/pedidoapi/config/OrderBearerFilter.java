package com.ecommerce.pedidoapi.config;

import com.ecommerce.pedidoapi.feignclients.ActiveAccountClient;
import feign.FeignException;
import io.jsonwebtoken.*;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.Collections;
import java.util.Date;
import java.util.List;

final class OrderBearerFilter extends OncePerRequestFilter {
    private final JwtParser parser;
    private final ActiveAccountClient accounts;

    OrderBearerFilter(String secret, ActiveAccountClient accounts) {
        this.accounts = accounts;
        try {
            byte[] bytes = Decoders.BASE64.decode(secret);
            if (bytes.length != 32) throw new IllegalArgumentException();
            parser = Jwts.parserBuilder().setSigningKey(Keys.hmacShaKeyFor(bytes))
                    .requireIssuer("ecommerce-auth").requireAudience("ecommerce-api").build();
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Configure ECOMMERCE_JWT_SECRET as a Base64-encoded 32-byte key");
        }
    }

    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws IOException, ServletException {
        var headers = Collections.list(request.getHeaders(HttpHeaders.AUTHORIZATION));
        if (headers.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }
        if (headers.size() != 1 || !headers.get(0).regionMatches(true, 0, "Bearer ", 0, 7)
                || headers.get(0).substring(7).isBlank()) {
            reject(response, 401); return;
        }
        Long id;
        try {
            Jws<Claims> token = parser.parseClaimsJws(headers.get(0).substring(7));
            Claims claims = token.getBody();
            if (!"HS256".equals(token.getHeader().getAlgorithm()) || claims.getExpiration() == null
                    || !claims.getExpiration().after(new Date())) {
                reject(response, 401); return;
            }
            id = Long.parseLong(claims.getSubject());
            if (id <= 0 || !id.toString().equals(claims.getSubject())) {
                reject(response, 401); return;
            }
        } catch (JwtException | IllegalArgumentException ex) {
            reject(response, 401); return;
        }
        try {
            var account = accounts.findActive(id, headers.get(0));
            if (account == null || !id.equals(account.idUsuario()) || !Boolean.TRUE.equals(account.ativo())) {
                reject(response, 401); return;
            }
        } catch (FeignException ex) {
            reject(response, ex.status() == 401 || ex.status() == 403 || ex.status() == 404 ? 401 : 503);
            return;
        }
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new OrderIdentity(id), null, List.of()));
        SecurityContextHolder.setContext(context);
        chain.doFilter(request, response);
    }

    private void reject(HttpServletResponse response, int status) {
        SecurityContextHolder.clearContext();
        if (status == 401) response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        response.setStatus(status);
    }
}
