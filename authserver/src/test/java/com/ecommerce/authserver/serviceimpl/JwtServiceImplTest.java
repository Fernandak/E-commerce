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
        String token = new JwtServiceImpl(key).generateToken("fixture@example.invalid");
        assertDoesNotThrow(() -> new JwtServiceImpl(key).validateToken(token));
    }
    @Test void rejectsDifferentKey() {
        String token = new JwtServiceImpl(syntheticKey()).generateToken("fixture@example.invalid");
        assertThrows(JwtException.class, () -> new JwtServiceImpl(syntheticKey()).validateToken(token));
    }
    @Test void rejectsExpiredToken() {
        String key = syntheticKey();
        String token = Jwts.builder().setSubject("fixture")
            .setExpiration(new Date(0))
            .signWith(Keys.hmacShaKeyFor(Base64.getDecoder().decode(key)), SignatureAlgorithm.HS256).compact();
        assertThrows(JwtException.class, () -> new JwtServiceImpl(key).validateToken(token));
    }
    @Test void rejectsMissingWeakOrMalformedKey() {
        assertThrows(IllegalArgumentException.class, () -> new JwtServiceImpl(""));
        assertThrows(IllegalArgumentException.class, () -> new JwtServiceImpl("not-base64!"));
        assertThrows(IllegalArgumentException.class, () -> new JwtServiceImpl(Base64.getEncoder().encodeToString(new byte[16])));
    }
}
