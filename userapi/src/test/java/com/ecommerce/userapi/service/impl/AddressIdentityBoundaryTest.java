package com.ecommerce.userapi.service.impl;

import com.ecommerce.userapi.model.EnderecoModel;
import com.ecommerce.userapi.model.PaisModel;
import com.ecommerce.userapi.model.UserModel;
import com.ecommerce.userapi.repository.EnderecoRepository;
import com.ecommerce.userapi.repository.PaisRepository;
import com.ecommerce.userapi.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AddressIdentityBoundaryTest {
    private final EnderecoRepository addresses = mock(EnderecoRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final PaisRepository countries = mock(PaisRepository.class);
    private final EnderecoServiceImpl service = new EnderecoServiceImpl();

    @BeforeEach void setup() {
        ReflectionTestUtils.setField(service, "enderecoRepository", addresses);
        ReflectionTestUtils.setField(service, "userRepository", users);
        ReflectionTestUtils.setField(service, "countryRepository", countries);
        UserModel user = new UserModel();
        user.setIdUsuario(10L);
        when(users.findById(10L)).thenReturn(Optional.of(user));
    }

    @Test void creationIgnoresBodyIdAndOwner() {
        EnderecoModel request = new EnderecoModel();
        request.setIdEndereco(99L);
        request.setIdUsuario(20L);
        PaisModel country = new PaisModel();
        country.setNome("Synthetic");
        request.setPaisModel(country);
        when(addresses.findEnderecoByIdUsuario(10L)).thenReturn(Optional.of(List.of()));
        when(countries.buscaPorNome("Synthetic")).thenReturn(Optional.of(country));
        when(addresses.save(any(EnderecoModel.class))).thenAnswer(call -> call.getArgument(0));
        EnderecoModel saved = service.registerEndereco(10L, request).orElseThrow();
        assertNull(saved.getIdEndereco());
        assertEquals(10L, saved.getIdUsuario());
        verify(addresses).save(saved);
    }

    @Test void nonexistentOwnedAddressCannotBecomeAnUpdate() {
        EnderecoModel request = new EnderecoModel();
        request.setIdEndereco(99L);
        when(addresses.findEnderecoByUsuario(50L, 10L)).thenReturn(Optional.empty());
        var ex = assertThrows(ResponseStatusException.class, () -> service.updateEndereco(50L, 10L, request));
        assertEquals(404, ex.getStatusCode().value());
        verify(addresses, never()).save(any());
        verifyNoInteractions(countries);
    }
}
