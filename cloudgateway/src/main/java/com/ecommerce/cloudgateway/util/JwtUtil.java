package com.ecommerce.cloudgateway.util;

import io.jsonwebtoken.*;
import java.util.Date;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.Key;

@Component
public class JwtUtil {
    private final Key signingKey;

    public JwtUtil(@Value("${ECOMMERCE_JWT_SECRET}") String secret) {
        try {
            byte[] bytes = Decoders.BASE64.decode(secret);
            if (bytes.length != 32) {
                throw new IllegalArgumentException("JWT signing key must contain 32 bytes");
            }
            signingKey = Keys.hmacShaKeyFor(bytes);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Configure ECOMMERCE_JWT_SECRET as a Base64-encoded 32-byte key");
        }
    }

    public void validateToken(final String token) {
        // Validate signature and expiration without logging token or claims.
        Jws<Claims> jwt = Jwts.parserBuilder().setSigningKey(signingKey)
                .requireIssuer("ecommerce-auth").requireAudience("ecommerce-api").build().parseClaimsJws(token);
        Claims claims = jwt.getBody();
        if (!"HS256".equals(jwt.getHeader().getAlgorithm()) || claims.getExpiration() == null
                || !claims.getExpiration().after(new Date())) {
            throw new MalformedJwtException("Invalid token contract");
        }
        try {
            long id = Long.parseLong(claims.getSubject());
            if (id <= 0 || !Long.toString(id).equals(claims.getSubject())) throw new NumberFormatException();
        } catch (NumberFormatException ex) {
            throw new MalformedJwtException("Invalid token identity");
        }
    }
}
