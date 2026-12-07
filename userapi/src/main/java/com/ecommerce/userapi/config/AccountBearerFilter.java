package com.ecommerce.userapi.config;

import com.ecommerce.userapi.model.UserModel;
import com.ecommerce.userapi.repository.UserRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.Collections;
import java.util.Date;
import java.util.List;

final class AccountBearerFilter extends OncePerRequestFilter {
    private final JwtParser parser;
    private final UserRepository users;

    AccountBearerFilter(String secret, UserRepository users) {
        this.users = users;
        try {
            byte[] bytes = Decoders.BASE64.decode(secret);
            if (bytes.length != 32) throw new IllegalArgumentException();
            parser = Jwts.parserBuilder().setSigningKey(Keys.hmacShaKeyFor(bytes)).build();
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Configure ECOMMERCE_JWT_SECRET as a Base64-encoded 32-byte key");
        }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var headers = Collections.list(request.getHeaders(HttpHeaders.AUTHORIZATION));
        if (headers.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }
        if (headers.size() != 1) {
            unauthorized(response);
            return;
        }
        String header = headers.get(0);
        if (!header.regionMatches(true, 0, "Bearer ", 0, 7) || header.substring(7).isBlank()) {
            unauthorized(response);
            return;
        }

        String subject;
        try {
            Jws<Claims> token = parser.parseClaimsJws(header.substring(7));
            Claims claims = token.getBody();
            if (!"HS256".equals(token.getHeader().getAlgorithm())
                    || claims.getExpiration() == null || !claims.getExpiration().after(new Date())
                    || claims.getSubject() == null || claims.getSubject().isBlank()) {
                unauthorized(response);
                return;
            }
            subject = claims.getSubject();
        } catch (JwtException | IllegalArgumentException ex) {
            unauthorized(response);
            return;
        }

        var account = users.findByEmail(subject).filter(UserModel::isAtivo);
        if (account.isEmpty() || account.get().getIdUsuario() == null) {
            unauthorized(response);
            return;
        }
        var context = SecurityContextHolder.createEmptyContext();
        // Historical roles are deliberately not trusted for privilege escalation.
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new AccountIdentity(account.get().getIdUsuario()), null, List.of()));
        SecurityContextHolder.setContext(context);
        chain.doFilter(request, response);
    }

    private void unauthorized(HttpServletResponse response) {
        SecurityContextHolder.clearContext();
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        response.setStatus(401);
    }
}
