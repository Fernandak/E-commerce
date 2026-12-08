package com.ecommerce.cloudgateway.filter;

import com.ecommerce.cloudgateway.util.JwtUtil;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import java.security.Key;
import java.util.Base64;
import java.util.Date;
import java.util.concurrent.atomic.AtomicBoolean;
import reactor.core.publisher.Mono;
import static org.junit.jupiter.api.Assertions.*;

class AuthenticationFilterTest {
    private Key key;
    private AuthenticationFilter filter;
    @BeforeEach void setUp() {
        key = Keys.secretKeyFor(SignatureAlgorithm.HS256);
        filter = new AuthenticationFilter(new RouteValidator(), new JwtUtil(Base64.getEncoder().encodeToString(key.getEncoded())));
    }
    private String token(Key signingKey, long expiration) {
        return Jwts.builder().setIssuer("ecommerce-auth").setAudience("ecommerce-api").setSubject("10").setExpiration(new Date(expiration))
            .signWith(signingKey, SignatureAlgorithm.HS256).compact();
    }
    private boolean forwarded(MockServerWebExchange exchange) {
        AtomicBoolean called = new AtomicBoolean(false);
        filter.apply(new AuthenticationFilter.Config()).filter(exchange, ex -> {
            called.set(true);
            return Mono.empty();
        }).block();
        return called.get();
    }
    @Test void allowsOnlyExplicitPublicPostRoutes() {
        assertTrue(forwarded(MockServerWebExchange.from(MockServerHttpRequest.post("/auth/token").build())));
        assertTrue(forwarded(MockServerWebExchange.from(MockServerHttpRequest.post("/user/register").build())));
    }
    @Test void requiresBearerOnOtherRoutes() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/produto/1").build());
        assertFalse(forwarded(exchange));
        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
    }
    @Test void rejectsNonExactRouteAndWrongMethod() {
        assertFalse(forwarded(MockServerWebExchange.from(MockServerHttpRequest.post("/user/register/extra").build())));
        assertFalse(forwarded(MockServerWebExchange.from(MockServerHttpRequest.get("/auth/token").build())));
    }
    @Test void acceptsValidSignature() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/produto/1")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(key, System.currentTimeMillis()+60000)).build());
        assertTrue(forwarded(exchange));
    }
    @Test void rejectsExpiredAndWrongKey() {
        for (String value : new String[]{token(key, 0), token(Keys.secretKeyFor(SignatureAlgorithm.HS256), System.currentTimeMillis()+60000)}) {
            var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/produto/1")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + value).build());
            assertFalse(forwarded(exchange));
            assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
        }
    }
    @Test void rejectsLegacyIdentityAndWrongAudience() {
        String legacy = Jwts.builder().setSubject("legacy@example.invalid")
                .setExpiration(new Date(System.currentTimeMillis() + 60000))
                .signWith(key, SignatureAlgorithm.HS256).compact();
        String wrongAudience = Jwts.builder().setIssuer("ecommerce-auth").setAudience("other-api").setSubject("10")
                .setExpiration(new Date(System.currentTimeMillis() + 60000))
                .signWith(key, SignatureAlgorithm.HS256).compact();
        for (String value : new String[]{legacy, wrongAudience}) {
            var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/produto/1")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + value).build());
            assertFalse(forwarded(exchange));
            assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
        }
    }

    @Test void rejectsInvalidConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> new JwtUtil(""));
        assertThrows(IllegalArgumentException.class, () -> new JwtUtil("not-base64!"));
    }
}
