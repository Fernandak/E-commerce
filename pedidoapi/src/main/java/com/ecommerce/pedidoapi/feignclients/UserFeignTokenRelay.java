package com.ecommerce.pedidoapi.feignclients;

import feign.RequestInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import java.util.Collections;

// Feign child context only. The downstream API independently verifies the bearer.
public class UserFeignTokenRelay {
    @Bean
    RequestInterceptor userBearerRelay() {
        return template -> {
            template.removeHeader(HttpHeaders.AUTHORIZATION);
            if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
                var headers = Collections.list(attributes.getRequest().getHeaders(HttpHeaders.AUTHORIZATION));
                if (headers.size() == 1 && headers.get(0).regionMatches(true, 0, "Bearer ", 0, 7)
                        && !headers.get(0).substring(7).isBlank()) {
                    template.header(HttpHeaders.AUTHORIZATION, headers.get(0));
                }
            }
        };
    }
}
