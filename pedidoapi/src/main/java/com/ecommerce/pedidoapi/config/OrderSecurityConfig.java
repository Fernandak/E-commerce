package com.ecommerce.pedidoapi.config;

import com.ecommerce.pedidoapi.feignclients.ActiveAccountClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.MvcRequestMatcher;
import org.springframework.web.servlet.handler.HandlerMappingIntrospector;

@Configuration
@EnableWebSecurity
public class OrderSecurityConfig {
    @Bean SecurityFilterChain orderSecurity(HttpSecurity http, HandlerMappingIntrospector introspector,
            ActiveAccountClient accounts, @Value("${ECOMMERCE_JWT_SECRET}") String secret) throws Exception {
        var mvc = new MvcRequestMatcher.Builder(introspector);
        return http.csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable()).httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable()).logout(logout -> logout.disable())
                .exceptionHandling(errors -> errors.authenticationEntryPoint((req, res, ex) -> {
                    res.setHeader("WWW-Authenticate", "Bearer");
                    res.setStatus(401);
                }).accessDeniedHandler((req, res, ex) -> res.setStatus(403)))
                .addFilterBefore(new OrderBearerFilter(secret, accounts), UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(routes -> routes
                        .requestMatchers(mvc.pattern(HttpMethod.GET, "/pedido/findall/{idUsuario}"),
                                mvc.pattern(HttpMethod.GET, "/pedido/status/{id}/{statusPedido}"),
                                mvc.pattern(HttpMethod.GET, "/pedido/{id}"),
                                mvc.pattern(HttpMethod.DELETE, "/pedido/excluir/{id}"),
                                mvc.pattern(HttpMethod.POST, "/pedido/register")).authenticated()
                        .anyRequest().denyAll()).build();
    }
}
