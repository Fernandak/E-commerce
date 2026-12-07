package com.ecommerce.userapi.config;

import com.ecommerce.userapi.repository.UserRepository;
import com.ecommerce.userapi.repository.EnderecoRepository;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

@Configuration
@EnableWebSecurity
public class AuthConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
            UserRepository users, EnderecoRepository addresses,
            @Value("${ECOMMERCE_JWT_SECRET}") String secret) throws Exception {
        PathPatternRequestMatcher.Builder mvc = PathPatternRequestMatcher.withDefaults();
        AccountAccess access = new AccountAccess(addresses);
        return http
            .csrf(csrf -> csrf.disable()) // Stateless bearer API: no cookie/session authentication.
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .requestCache(cache -> cache.disable())
            .httpBasic(basic -> basic.disable())
            .formLogin(form -> form.disable())
            .logout(logout -> logout.disable())
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint((request, response, exception) -> {
                    response.setHeader("WWW-Authenticate", "Bearer");
                    response.setStatus(401);
                })
                .accessDeniedHandler((request, response, exception) -> response.setStatus(403)))
            .addFilterBefore(new AccountBearerFilter(secret, users), UsernamePasswordAuthenticationFilter.class)
            .authorizeHttpRequests(routes -> routes
                // Preserve status from MVC error handling; never expose /error as an external route.
                .requestMatchers(request -> request.getDispatcherType() == DispatcherType.ERROR
                        && (request.getContextPath() + "/error").equals(request.getRequestURI())).permitAll()
                .requestMatchers(mvc.matcher(HttpMethod.POST, "/user/register")).permitAll()
                .requestMatchers(mvc.matcher(HttpMethod.GET, "/user/{id}"),
                                 mvc.matcher(HttpMethod.PUT, "/user/update/{id}"),
                                 mvc.matcher(HttpMethod.DELETE, "/user/excluir/{id}"))
                    .access((authentication, context) -> new AuthorizationDecision(
                        access.ownsUser(authentication.get(), context.getVariables().get("id"))))
                .requestMatchers(mvc.matcher(HttpMethod.GET, "/endereco/usuario/{idUsuario}"),
                                 mvc.matcher(HttpMethod.PUT, "/endereco/register/{idUsuario}"))
                    .access((authentication, context) -> new AuthorizationDecision(
                        access.ownsUser(authentication.get(), context.getVariables().get("idUsuario"))))
                .requestMatchers(mvc.matcher(HttpMethod.GET, "/endereco/{id}"),
                                 mvc.matcher(HttpMethod.DELETE, "/endereco/excluir/{id}"))
                    .access((authentication, context) -> new AuthorizationDecision(
                        access.ownsAddress(authentication.get(), context.getVariables().get("id"))))
                .requestMatchers(mvc.matcher(HttpMethod.PUT, "/endereco/update/{idEndereco}/{idUsuario}"))
                    .access((authentication, context) -> new AuthorizationDecision(
                        access.ownsUser(authentication.get(), context.getVariables().get("idUsuario"))
                        && access.ownsAddress(authentication.get(), context.getVariables().get("idEndereco"))))
                .anyRequest().denyAll())
            .build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
