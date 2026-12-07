package com.ecommerce.produtoapi.config;

import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

@Configuration
@EnableWebSecurity
public class ProductSecurityConfig {
    @Bean SecurityFilterChain productSecurity(HttpSecurity http,
            @Value("${ECOMMERCE_JWT_SECRET}") String userSecret,
            @Value("${ECOMMERCE_ORDER_STOCK_SECRET}") String stockSecret) throws Exception {
        var mvc = PathPatternRequestMatcher.withDefaults();
        return http.csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable()).httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable()).logout(logout -> logout.disable())
                .exceptionHandling(errors -> errors.authenticationEntryPoint((req, res, ex) -> {
                    res.setHeader("WWW-Authenticate", "Bearer"); res.setStatus(401);
                }).accessDeniedHandler((req, res, ex) -> res.setStatus(403)))
                .addFilterBefore(new ProductBearerFilter(userSecret, stockSecret), UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(routes -> routes
                        // Preserve status from MVC error handling; never expose /error as an external route.
                        .requestMatchers(request -> request.getDispatcherType() == DispatcherType.ERROR
                                && (request.getContextPath() + "/error").equals(request.getRequestURI())).permitAll()
                        .requestMatchers(mvc.matcher(HttpMethod.POST, "/produto/reservarEstoque/{id}/{quantidade}"),
                                mvc.matcher(HttpMethod.POST, "/produto/liberarEstoque/{id}/{quantidade}")).hasRole("STOCK_SERVICE")
                        .requestMatchers(mvc.matcher(HttpMethod.GET, "/produto/id/{id}")).hasAnyRole("CUSTOMER", "STOCK_SERVICE")
                        .requestMatchers(mvc.matcher(HttpMethod.GET, "/produto/nomeProduto/{nomeProduto}"),
                                mvc.matcher(HttpMethod.GET, "/produto/sku/{sku}"),
                                mvc.matcher(HttpMethod.GET, "/produto/buscacategoria/{idCategoria}"),
                                mvc.matcher(HttpMethod.GET, "/categoria/findall"),
                                mvc.matcher(HttpMethod.GET, "/categoria/idcategoria/{id}"),
                                mvc.matcher(HttpMethod.GET, "/categoria/nomeCategoria/{nomeCategoria}"),
                                mvc.matcher(HttpMethod.GET, "/subcategoria/findall"),
                                mvc.matcher(HttpMethod.GET, "/subcategoria/id/{id}"),
                                mvc.matcher(HttpMethod.GET, "/subcategoria/buscacategoria/{idCategoria}")).hasRole("CUSTOMER")
                        .anyRequest().denyAll()).build();
    }
}
