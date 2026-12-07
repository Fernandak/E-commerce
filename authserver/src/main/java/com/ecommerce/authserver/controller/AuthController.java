package com.ecommerce.authserver.controller;

import com.ecommerce.authserver.config.CustomUserDetails;
import com.ecommerce.authserver.dto.AuthRequest;
import com.ecommerce.authserver.service.AuthService;
import io.jsonwebtoken.JwtException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/auth")
public class AuthController {
    @Autowired private AuthService service;
    @Autowired private AuthenticationManager authenticationManager;

    @PostMapping("/token")
    public String getToken(@RequestBody AuthRequest request) {
        if (request == null || request.getUsername() == null || request.getPassword() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication failed");
        }
        try {
            var authenticated = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.getUsername(), request.getPassword()));
            if (authenticated == null || !authenticated.isAuthenticated()
                    || !(authenticated.getPrincipal() instanceof CustomUserDetails identity)
                    || !identity.isEnabled() || identity.getAccountId() == null || identity.getAccountId() <= 0) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication failed");
            }
            return service.generateToken(identity.getAccountId());
        } catch (AuthenticationServiceException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Authentication unavailable");
        } catch (AuthenticationException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication failed");
        }
    }

    @GetMapping("/validate")
    public String validateToken(@RequestHeader HttpHeaders headers) {
        var values = headers.get(HttpHeaders.AUTHORIZATION);
        if (values == null || values.size() != 1 || !values.get(0).regionMatches(true, 0, "Bearer ", 0, 7)
                || values.get(0).substring(7).isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid bearer");
        }
        try {
            service.validateToken(values.get(0).substring(7));
            return "Token is valid";
        } catch (JwtException | IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid bearer");
        }
    }
}
