package com.ecommerce.produtoapi.config;

import io.jsonwebtoken.*;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.*;

final class ProductBearerFilter extends OncePerRequestFilter {
    private final JwtParser customer;
    private final JwtParser service;

    ProductBearerFilter(String userSecret, String stockSecret) {
        try {
            byte[] user = Decoders.BASE64.decode(userSecret), stock = Decoders.BASE64.decode(stockSecret);
            if (user.length != 32 || stock.length != 32 || MessageDigest.isEqual(user, stock))
                throw new IllegalArgumentException();
            customer = Jwts.parserBuilder().setSigningKey(Keys.hmacShaKeyFor(user))
                    .requireIssuer("ecommerce-auth").requireAudience("ecommerce-api").build();
            service = Jwts.parserBuilder().setSigningKey(Keys.hmacShaKeyFor(stock))
                    .requireIssuer("pedidoapi").requireAudience("produtoapi")
                    .requireSubject("pedidoapi").require("scope", "stock:reserve").build();
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Configure separate Base64-encoded 32-byte user and stock keys");
        }
    }

    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        var headers = Collections.list(request.getHeaders(HttpHeaders.AUTHORIZATION));
        if (headers.isEmpty()) { chain.doFilter(request, response); return; }
        if (headers.size() != 1 || !headers.get(0).regionMatches(true, 0, "Bearer ", 0, 7)
                || headers.get(0).substring(7).isBlank()) { reject(response); return; }
        String raw = headers.get(0).substring(7);
        String identity = null, authority = null;
        try {
            var token = customer.parseClaimsJws(raw);
            var claims = token.getBody();
            long id = Long.parseLong(claims.getSubject());
            if (validExpiry(token) && id > 0 && Long.toString(id).equals(claims.getSubject())) {
                identity = "customer:" + id; authority = "ROLE_CUSTOMER";
            }
        } catch (JwtException | IllegalArgumentException ignored) { /* try separate service trust domain */ }
        if (authority == null) {
            try {
                var token = service.parseClaimsJws(raw);
                var claims = token.getBody();
                Date issued = claims.getIssuedAt(), expires = claims.getExpiration();
                if (validExpiry(token) && issued != null && issued.getTime() <= System.currentTimeMillis()
                        && expires.after(issued) && expires.getTime() - issued.getTime() <= 60000L) {
                    identity = "pedidoapi"; authority = "ROLE_STOCK_SERVICE";
                }
            } catch (JwtException | IllegalArgumentException ignored) { /* fail closed */ }
        }
        if (authority == null) { reject(response); return; }
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                identity, null, List.of(new SimpleGrantedAuthority(authority))));
        SecurityContextHolder.setContext(context);
        chain.doFilter(request, response);
    }

    private boolean validExpiry(Jws<Claims> token) {
        Date expiry = token.getBody().getExpiration();
        return "HS256".equals(token.getHeader().getAlgorithm()) && expiry != null && expiry.after(new Date());
    }

    private void reject(HttpServletResponse response) {
        SecurityContextHolder.clearContext();
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        response.setStatus(401);
    }
}
