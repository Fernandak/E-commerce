package com.ecommerce.cloudgateway.filter;

import com.ecommerce.cloudgateway.util.JwtUtil;
import io.jsonwebtoken.JwtException;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@Component
public class AuthenticationFilter extends AbstractGatewayFilterFactory<AuthenticationFilter.Config> {
    private final RouteValidator validator;
    private final JwtUtil jwtUtil;

    public AuthenticationFilter(RouteValidator validator, JwtUtil jwtUtil) {
        super(Config.class);
        this.validator = validator;
        this.jwtUtil = jwtUtil;
    }

    @Override
    public GatewayFilter apply(Config config) {
        return (exchange, chain) -> {
            if (validator.isSecured.test(exchange.getRequest())) {
                var headers = exchange.getRequest().getHeaders().get(HttpHeaders.AUTHORIZATION);
                if (headers == null || headers.size() != 1) {
                    return unauthorized(exchange);
                }
                String header = headers.get(0);
                if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)
                        || header.substring(7).isBlank()) {
                    return unauthorized(exchange);
                }
                try {
                    jwtUtil.validateToken(header.substring(7));
                } catch (JwtException | IllegalArgumentException e) {
                    return unauthorized(exchange);
                }
            }
            return chain.filter(exchange);
        };
    }

    private Mono<Void> unauthorized(ServerWebExchange exchange) {
        exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
        exchange.getResponse().getHeaders().set(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        return exchange.getResponse().setComplete();
    }

    public static class Config {
    }
}
