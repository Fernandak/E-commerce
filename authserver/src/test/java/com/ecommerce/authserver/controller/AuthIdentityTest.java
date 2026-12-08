package com.ecommerce.authserver.controller;

import com.ecommerce.authserver.config.CustomUserDetails;
import com.ecommerce.authserver.dto.AuthRequest;
import com.ecommerce.authserver.model.UserModel;
import com.ecommerce.authserver.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpHeaders;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthIdentityTest {
    private final AuthenticationManager manager = mock(AuthenticationManager.class);
    private final AuthService service = mock(AuthService.class);
    private final AuthController controller = new AuthController();

    @BeforeEach void setup() {
        ReflectionTestUtils.setField(controller, "authenticationManager", manager);
        ReflectionTestUtils.setField(controller, "service", service);
    }

    private AuthRequest fixture() {
        AuthRequest request = new AuthRequest();
        request.setUsername("synthetic@example.invalid");
        request.setPassword("synthetic-fixture");
        return request;
    }

    private CustomUserDetails principal(boolean active) {
        UserModel user = new UserModel();
        user.setIdUsuario(42L);
        user.setEmail("synthetic@example.invalid");
        user.setPassword("synthetic-fixture");
        user.setAtivo(active);
        return new CustomUserDetails(user);
    }

    @Test void issuesOnlyForAuthenticatedDatabaseIdentity() {
        var user = principal(true);
        var auth = UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities());
        when(manager.authenticate(any())).thenReturn(auth);
        when(service.generateToken(42L)).thenReturn("synthetic-token");
        assertEquals("synthetic-token", controller.getToken(fixture()));
        verify(service).generateToken(42L);
    }

    @Test void rejectsInactiveAndBadCredentialsWithoutToken() {
        var user = principal(false);
        when(manager.authenticate(any())).thenReturn(
                UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));
        assertEquals(401, assertThrows(ResponseStatusException.class, () -> controller.getToken(fixture()))
                .getStatusCode().value());
        when(manager.authenticate(any())).thenThrow(new BadCredentialsException("synthetic"));
        assertEquals(401, assertThrows(ResponseStatusException.class, () -> controller.getToken(fixture()))
                .getStatusCode().value());
        verifyNoInteractions(service);
    }

    @Test void validationAcceptsHeaderOnlyAndRejectsDuplicate() {
        HttpHeaders headers = new HttpHeaders();
        assertEquals(401, assertThrows(ResponseStatusException.class, () -> controller.validateToken(headers))
                .getStatusCode().value());
        headers.add(HttpHeaders.AUTHORIZATION, "Bearer synthetic");
        assertEquals("Token is valid", controller.validateToken(headers));
        verify(service).validateToken("synthetic");
        headers.add(HttpHeaders.AUTHORIZATION, "Bearer duplicate");
        assertEquals(401, assertThrows(ResponseStatusException.class, () -> controller.validateToken(headers))
                .getStatusCode().value());
        verifyNoMoreInteractions(service);
    }
}
