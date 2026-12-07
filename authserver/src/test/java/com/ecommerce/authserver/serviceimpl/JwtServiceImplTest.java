package com.ecommerce.authserver.serviceimpl;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import java.util.Base64;
import java.util.Date;
import static org.junit.jupiter.api.Assertions.*;

class JwtServiceImplTest {
    private String syntheticKey() {
        return Base64.getEncoder().encodeToString(Keys.secretKeyFor(SignatureAlgorithm.HS256).getEncoded());
    }

    @Test void signsAndValidatesWithConfiguredKey() {
        String key = syntheticKey();
        String token = new JwtServiceImpl(key).generateToken(10L);
        assertDoesNotThrow(() -> new JwtServiceImpl(key).validateToken(token));
    }
    @Test void rejectsDifferentKey() {
        String token = new JwtServiceImpl(syntheticKey()).generateToken(10L);
        assertThrows(JwtException.class, () -> new JwtServiceImpl(syntheticKey()).validateToken(token));
    }
    @Test void rejectsExpiredToken() {
        String key = syntheticKey();
        String token = Jwts.builder().setIssuer("ecommerce-auth").setAudience("ecommerce-api").setSubject("10")
            .setExpiration(new Date(0))
            .signWith(Keys.hmacShaKeyFor(Base64.getDecoder().decode(key)), SignatureAlgorithm.HS256).compact();
        assertThrows(JwtException.class, () -> new JwtServiceImpl(key).validateToken(token));
    }
    @Test void issuedTokenContainsOnlyStableAccountIdentity() {
        String key = syntheticKey();
        var token = new JwtServiceImpl(key).generateToken(42L);
        var claims = Jwts.parserBuilder().setSigningKey(Keys.hmacShaKeyFor(Base64.getDecoder().decode(key)))
                .build().parseClaimsJws(token).getBody();
        assertEquals("42", claims.getSubject());
        assertEquals("ecommerce-auth", claims.getIssuer());
        assertEquals("ecommerce-api", claims.getAudience());
        assertNotNull(claims.getExpiration());
        assertFalse(claims.containsKey("email"));
        assertThrows(IllegalArgumentException.class, () -> new JwtServiceImpl(key).generateToken(0L));
    }

    @Test void rejectsLegacyOrMissingExpiry() {
        String key = syntheticKey();
        var signingKey = Keys.hmacShaKeyFor(Base64.getDecoder().decode(key));
        String legacy = Jwts.builder().setSubject("legacy@example.invalid")
                .setExpiration(new Date(System.currentTimeMillis() + 60000))
                .signWith(signingKey, SignatureAlgorithm.HS256).compact();
        String noExpiry = Jwts.builder().setIssuer("ecommerce-auth").setAudience("ecommerce-api")
                .setSubject("42").signWith(signingKey, SignatureAlgorithm.HS256).compact();
        assertThrows(JwtException.class, () -> new JwtServiceImpl(key).validateToken(legacy));
        assertThrows(JwtException.class, () -> new JwtServiceImpl(key).validateToken(noExpiry));
    }

    @Test void rejectsMissingWeakOrMalformedKey() {
        assertThrows(IllegalArgumentException.class, () -> new JwtServiceImpl(""));
        assertThrows(IllegalArgumentException.class, () -> new JwtServiceImpl("not-base64!"));
        assertThrows(IllegalArgumentException.class, () -> new JwtServiceImpl(Base64.getEncoder().encodeToString(new byte[16])));
    }
}
