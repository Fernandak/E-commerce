package com.ecommerce.cloudgateway.filter;

import java.util.function.Predicate;
import org.springframework.http.HttpMethod;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;

@Component
public class RouteValidator {
    public final Predicate<ServerHttpRequest> isSecured = request -> {
        String path = request.getURI().getRawPath();
        return !(HttpMethod.POST.equals(request.getMethod())
                && ("/auth/token".equals(path) || "/user/register".equals(path)));
    };
}
