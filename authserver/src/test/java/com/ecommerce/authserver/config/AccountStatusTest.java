package com.ecommerce.authserver.config;

import com.ecommerce.authserver.model.UserModel;
import com.ecommerce.authserver.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AccountStatusTest {
    @Test void inactiveAccountsCannotAuthenticateThroughLookup() {
        UserRepository repository = mock(UserRepository.class);
        CustomUserDetailsService details = new CustomUserDetailsService();
        ReflectionTestUtils.setField(details, "repository", repository);
        UserModel user = new UserModel();
        user.setEmail("synthetic@example.invalid");
        user.setIdUsuario(42L);
        user.setAtivo(false);
        when(repository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        assertFalse(user.isEnabled());
        assertThrows(UsernameNotFoundException.class, () -> details.loadUserByUsername(user.getEmail()));
        user.setAtivo(true);
        assertEquals(user.getEmail(), details.loadUserByUsername(user.getEmail()).getUsername());
        assertTrue(details.loadUserByUsername(user.getEmail()).isEnabled());
    }
}
