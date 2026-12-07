package com.ecommerce.pedidoapi.feignclients;

import feign.RequestTemplate;
import feign.Retryer;
import feign.Logger;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import java.util.Base64;
import static org.junit.jupiter.api.Assertions.*;

class StockServiceAuthenticationTest {
    @Test void serviceCredentialHasSeparateBoundedTrustDomain() {
        var user=Keys.secretKeyFor(SignatureAlgorithm.HS256);
        var stock=Keys.secretKeyFor(SignatureAlgorithm.HS256);
        var config=new StockServiceAuthentication();
        RequestTemplate template=new RequestTemplate();
        template.header(HttpHeaders.AUTHORIZATION,"Bearer synthetic-user");
        config.stockBearer(Base64.getEncoder().encodeToString(user.getEncoded()),
                Base64.getEncoder().encodeToString(stock.getEncoded())).apply(template);
        var values=template.headers().get(HttpHeaders.AUTHORIZATION);
        assertEquals(1,values.size());
        String raw=values.iterator().next().substring(7);
        var claims=Jwts.parserBuilder().setSigningKey(stock).requireIssuer("pedidoapi").requireAudience("produtoapi")
                .requireSubject("pedidoapi").require("scope","stock:reserve").build().parseClaimsJws(raw).getBody();
        assertEquals(60000L,claims.getExpiration().getTime()-claims.getIssuedAt().getTime());
        assertNotNull(claims.getId());
        assertThrows(JwtException.class,()->Jwts.parserBuilder().setSigningKey(user).build().parseClaimsJws(raw));
        assertSame(Retryer.NEVER_RETRY,config.stockRetryer());
        assertEquals(Logger.Level.NONE,config.stockLogLevel());
    }
    @Test void sameKeyCannotBeUsedForBothTrustDomains() {
        String key=Base64.getEncoder().encodeToString(Keys.secretKeyFor(SignatureAlgorithm.HS256).getEncoded());
        assertThrows(IllegalArgumentException.class,()->new StockServiceAuthentication().stockBearer(key,key));
    }
}
