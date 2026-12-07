package com.ecommerce.authserver.serviceimpl;

import java.security.Key;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.ecommerce.authserver.service.JwtService;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

@Component
public class JwtServiceImpl implements JwtService {
    private final Key signingKey;

    public JwtServiceImpl(@Value("${ECOMMERCE_JWT_SECRET}") String secret) {
        try {
            byte[] bytes = Decoders.BASE64.decode(secret);
            if (bytes.length != 32) {
                throw new IllegalArgumentException("JWT signing key must contain 32 bytes");
            }
            signingKey = Keys.hmacShaKeyFor(bytes);
        } catch (RuntimeException e) {
            // Do not include the supplied configuration value or decoding exception.
            throw new IllegalArgumentException("Configure ECOMMERCE_JWT_SECRET as a Base64-encoded 32-byte key");
        }
    }

    public void validateToken(final String token) {
        Jwts.parserBuilder().setSigningKey(signingKey).build().parseClaimsJws(token);
    }

    public String generateToken(String email) {
        return createToken(new HashMap<>(), email);
    }

    private String createToken(Map<String, Object> claims, String email) {
        return Jwts.builder()
                .setClaims(claims)
                .setSubject(email)
                .setIssuedAt(new Date(System.currentTimeMillis()))
                .setExpiration(new Date(System.currentTimeMillis() + 1000L * 60 * 240))
                .signWith(signingKey, SignatureAlgorithm.HS256).compact();
    }
}
