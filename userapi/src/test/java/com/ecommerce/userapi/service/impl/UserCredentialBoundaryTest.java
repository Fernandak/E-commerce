package com.ecommerce.userapi.service.impl;

import com.ecommerce.userapi.model.UserModel;
import com.ecommerce.userapi.repository.UserRepository;
import com.ecommerce.userapi.config.CustomUserDetailsService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.Date;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UserCredentialBoundaryTest {
    private static final String INPUT = "synthetic-password";
    private final UserRepository repository = mock(UserRepository.class);
    private final BCryptPasswordEncoder encoder = spy(new BCryptPasswordEncoder(4));
    private final UserServiceImpl service = new UserServiceImpl();

    @BeforeEach void setup() {
        ReflectionTestUtils.setField(service, "userRepository", repository);
        ReflectionTestUtils.setField(service, "passwordEncoder", encoder);
        when(repository.save(any(UserModel.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private UserModel fixture() {
        UserModel user = new UserModel();
        user.setCpf("000.000.000-00");
        user.setEmail("synthetic@example.invalid");
        user.setPassword(INPUT);
        user.setRole("admin");
        user.setIdUsuario(99L);
        user.setAtivo(false);
        return user;
    }

    @Test void registrationCannotSetAdminOrExistingIdAndHashesOnce() {
        UserModel input = fixture();
        when(repository.buscaPorCpf(input.getCpf())).thenReturn(Optional.empty());
        UserModel saved = service.registerUser2(input).orElseThrow();
        assertNull(saved.getIdUsuario());
        assertEquals("user", saved.getRole());
        assertTrue(saved.isAtivo());
        assertTrue(encoder.matches(INPUT, saved.getPassword()));
        verify(encoder, times(1)).encode(INPUT);
        verify(repository).save(saved);
    }

    @Test void legacyRegistrationUsesSameSafePath() {
        UserModel input = fixture();
        when(repository.buscaPorCpf(input.getCpf())).thenReturn(Optional.empty());
        UserModel saved = service.registerUser(input).orElseThrow();
        assertEquals("user", saved.getRole());
        assertNull(saved.getIdUsuario());
        assertTrue(encoder.matches(INPUT, saved.getPassword()));
        verify(encoder, times(1)).encode(INPUT);
    }

    @Test void updatePreservesServerOwnedAttributesAndHashesPassword() {
        UserModel existing = fixture();
        existing.setIdUsuario(1L);
        existing.setRole("user");
        existing.setAtivo(true);
        Date created = new Date(1000L);
        existing.setDataCriacao(created);
        when(repository.findById(1L)).thenReturn(Optional.of(existing));
        UserModel saved = service.updateUser(1L, fixture()).orElseThrow();
        assertEquals(1L, saved.getIdUsuario());
        assertEquals("user", saved.getRole());
        assertTrue(saved.isAtivo());
        assertEquals(created, saved.getDataCriacao());
        assertTrue(encoder.matches(INPUT, saved.getPassword()));
        verify(encoder, times(1)).encode(INPUT);
    }

    @Test void duplicateRegistrationDoesNotPersist() {
        UserModel input = fixture();
        when(repository.buscaPorCpf(input.getCpf())).thenReturn(Optional.of(input));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> service.registerUser2(input));
        verify(repository, never()).save(any());
        verify(encoder, never()).encode(any());
    }

    @Test void passwordIsWritableButNeverSerializedOrPrinted() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        UserModel user = mapper.readValue("{\"password\":\"synthetic-password\"}", UserModel.class);
        assertEquals(INPUT, user.getPassword());
        assertFalse(mapper.readTree(mapper.writeValueAsString(user)).has("password"));
        assertFalse(user.toString().contains(INPUT));
        assertEquals("user", user.getAuthorities().iterator().next().getAuthority());
    }

    @Test void inactiveAccountIsRejectedByUserDetailsLookup() {
        CustomUserDetailsService details = new CustomUserDetailsService();
        ReflectionTestUtils.setField(details, "repository", repository);
        UserModel user = fixture();
        when(repository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        assertFalse(user.isEnabled());
        assertThrows(UsernameNotFoundException.class, () -> details.loadUserByUsername(user.getEmail()));
        user.setAtivo(true);
        assertEquals(user.getEmail(), details.loadUserByUsername(user.getEmail()).getUsername());
    }
}
