package com.ecommerce.authserver.serviceimpl;

import com.ecommerce.authserver.service.JwtService;
import io.jsonwebtoken.*;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.security.Key;
import java.util.Date;

@Component
public class JwtServiceImpl implements JwtService {
    private final Key signingKey;
    private final JwtParser parser;

    public JwtServiceImpl(@Value("${ECOMMERCE_JWT_SECRET}") String secret) {
        try {
            byte[] bytes = Decoders.BASE64.decode(secret);
            if (bytes.length != 32) throw new IllegalArgumentException();
            signingKey = Keys.hmacShaKeyFor(bytes);
            parser = Jwts.parserBuilder().setSigningKey(signingKey)
                    .requireIssuer("ecommerce-auth").requireAudience("ecommerce-api").build();
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Configure ECOMMERCE_JWT_SECRET as a Base64-encoded 32-byte key");
        }
    }

    @Override public String generateToken(Long accountId) {
        if (accountId == null || accountId <= 0) throw new IllegalArgumentException("Invalid account identity");
        long now = System.currentTimeMillis();
        return Jwts.builder().setIssuer("ecommerce-auth").setAudience("ecommerce-api")
                .setSubject(accountId.toString()).setIssuedAt(new Date(now))
                .setExpiration(new Date(now + 1000L * 60 * 240))
                .signWith(signingKey, SignatureAlgorithm.HS256).compact();
    }

    @Override public void validateToken(String token) {
        Jws<Claims> jwt = parser.parseClaimsJws(token);
        Claims claims = jwt.getBody();
        if (!"HS256".equals(jwt.getHeader().getAlgorithm())
                || claims.getExpiration() == null || !claims.getExpiration().after(new Date())) {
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
