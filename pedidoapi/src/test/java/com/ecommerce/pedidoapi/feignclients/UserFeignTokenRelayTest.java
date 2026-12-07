package com.ecommerce.pedidoapi.feignclients;

import feign.RequestTemplate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import static org.junit.jupiter.api.Assertions.*;

class UserFeignTokenRelayTest {
    private final UserFeignTokenRelay relay = new UserFeignTokenRelay();

    @AfterEach void clearContext() { RequestContextHolder.resetRequestAttributes(); }

    private RequestTemplate template(String... values) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        for (String value : values) request.addHeader(HttpHeaders.AUTHORIZATION, value);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        RequestTemplate template = new RequestTemplate();
        template.header(HttpHeaders.AUTHORIZATION, "Bearer stale-synthetic");
        return template;
    }

    @Test void relaysExactlyOneBearer() {
        RequestTemplate template = template("Bearer synthetic-fixture");
        relay.userBearerRelay().apply(template);
        assertEquals(java.util.List.of("Bearer synthetic-fixture"),
                java.util.List.copyOf(template.headers().get(HttpHeaders.AUTHORIZATION)));
    }

    @Test void refusesDuplicateBearer() {
        RequestTemplate template = template("Bearer synthetic-a", "Bearer synthetic-b");
        relay.userBearerRelay().apply(template);
        assertFalse(template.headers().containsKey(HttpHeaders.AUTHORIZATION));
    }

    @Test void refusesOtherSchemes() {
        RequestTemplate template = template("Basic synthetic");
        relay.userBearerRelay().apply(template);
        assertFalse(template.headers().containsKey(HttpHeaders.AUTHORIZATION));
    }

    @Test void doesNotInventCredentialWithoutRequestContext() {
        RequestContextHolder.resetRequestAttributes();
        RequestTemplate template = new RequestTemplate();
        relay.userBearerRelay().apply(template);
        assertFalse(template.headers().containsKey(HttpHeaders.AUTHORIZATION));
    }
}
