package com.ecommerce.pedidoapi.feignclients;

import feign.Logger;
import feign.Request;
import java.util.concurrent.TimeUnit;
import feign.RequestInterceptor;
import feign.Retryer;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import java.security.MessageDigest;
import java.util.Date;
import java.util.UUID;

// Feign child context only: the service credential must not leak to other clients.
public class StockServiceAuthentication {
    @Bean RequestInterceptor stockBearer(
            @Value("${ECOMMERCE_JWT_SECRET}") String userSecret,
            @Value("${ECOMMERCE_ORDER_STOCK_SECRET}") String stockSecret) {
        final java.security.Key key;
        try {
            byte[] user = Decoders.BASE64.decode(userSecret), stock = Decoders.BASE64.decode(stockSecret);
            if (user.length != 32 || stock.length != 32 || MessageDigest.isEqual(user, stock))
                throw new IllegalArgumentException();
            key = Keys.hmacShaKeyFor(stock);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Configure separate Base64-encoded 32-byte user and stock keys");
        }
        return template -> {
            long now = System.currentTimeMillis();
            String bearer = Jwts.builder().setIssuer("pedidoapi").setAudience("produtoapi").setSubject("pedidoapi")
                    .claim("scope", "stock:reserve").setId(UUID.randomUUID().toString())
                    .setIssuedAt(new Date(now)).setExpiration(new Date(now + 60000))
                    .signWith(key, SignatureAlgorithm.HS256).compact();
            template.removeHeader(HttpHeaders.AUTHORIZATION);
            template.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer);
        };
    }

    @Bean Request.Options stockTimeouts() {
        return new Request.Options(2, TimeUnit.SECONDS, 5, TimeUnit.SECONDS, false);
    }

    @Bean Retryer stockRetryer() { return Retryer.NEVER_RETRY; }
    @Bean Logger.Level stockLogLevel() { return Logger.Level.NONE; }
}
