package com.ecommerce.userapi.config;

import com.ecommerce.userapi.controller.UserController;
import com.ecommerce.userapi.controller.EnderecoController;
import com.ecommerce.userapi.model.UserModel;
import com.ecommerce.userapi.model.EnderecoModel;
import com.ecommerce.userapi.repository.UserRepository;
import com.ecommerce.userapi.repository.EnderecoRepository;
import com.ecommerce.userapi.service.UserService;
import com.ecommerce.userapi.service.EnderecoService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.http.MediaType;
import java.security.Key;
import java.util.Base64;
import java.util.Date;
import java.util.Optional;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringJUnitWebConfig(AccountAuthorizationTest.WebConfig.class)
class AccountAuthorizationTest {
    private static final Key KEY = Keys.secretKeyFor(SignatureAlgorithm.HS256);
    private static final String EMAIL = "owner@example.invalid";
    @DynamicPropertySource
    static void secret(DynamicPropertyRegistry registry) {
        registry.add("ECOMMERCE_JWT_SECRET", () -> Base64.getEncoder().encodeToString(KEY.getEncoded()));
    }

    @Configuration
    @EnableWebMvc
    @Import(AuthConfig.class)
    static class WebConfig {
        @Bean UserRepository userRepository() { return mock(UserRepository.class); }
        @Bean EnderecoRepository enderecoRepository() { return mock(EnderecoRepository.class); }
        @Bean UserService userService() { return mock(UserService.class); }
        @Bean EnderecoService enderecoService() { return mock(EnderecoService.class); }
        @Bean UserController userController() { return new UserController(); }
        @Bean EnderecoController enderecoController() { return new EnderecoController(); }
    }

    @Autowired WebApplicationContext context;
    @Autowired UserRepository users;
    @Autowired EnderecoRepository addresses;
    @Autowired UserService userService;
    @Autowired EnderecoService enderecoService;
    MockMvc mvc;

    @BeforeEach void setup() {
        reset(users, addresses, userService, enderecoService);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        UserModel account = new UserModel();
        account.setIdUsuario(10L);
        account.setEmail(EMAIL);
        account.setAtivo(true);
        account.setRole("admin"); // Historical role must not grant administrative access.
        when(users.findById(10L)).thenReturn(Optional.of(account));
        EnderecoModel own = new EnderecoModel();
        own.setIdEndereco(50L);
        own.setIdUsuario(10L);
        EnderecoModel other = new EnderecoModel();
        other.setIdEndereco(60L);
        other.setIdUsuario(20L);
        when(addresses.findById(50L)).thenReturn(Optional.of(own));
        when(addresses.findById(60L)).thenReturn(Optional.of(other));
    }

    private String signed(Key key, String subject, long lifetime) {
        return "Bearer " + Jwts.builder().setIssuer("ecommerce-auth").setAudience("ecommerce-api").setSubject(subject)
                .setExpiration(new Date(System.currentTimeMillis() + lifetime))
                .signWith(key, SignatureAlgorithm.HS256).compact();
    }

    private String bearer() { return signed(KEY, "10", 120000); }

    @Test void noBearerCannotReachOwnResource() throws Exception {
        mvc.perform(get("/user/10")).andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"));
        verifyNoInteractions(userService, enderecoService);
    }

    @Test void wrongSignatureCannotReachResource() throws Exception {
        mvc.perform(get("/user/10").header("Authorization",
                signed(Keys.secretKeyFor(SignatureAlgorithm.HS256), "10", 120000)))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(users, userService);
    }

    @Test void expiredTokenRejected() throws Exception {
        mvc.perform(get("/user/10").header("Authorization", signed(KEY, "10", -120000)))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(users, userService);
    }

    @Test void missingExpirationRejected() throws Exception {
        String token = Jwts.builder().setIssuer("ecommerce-auth").setAudience("ecommerce-api").setSubject("10").signWith(KEY, SignatureAlgorithm.HS256).compact();
        mvc.perform(get("/user/10").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(users, userService);
    }

    @Test void duplicateAuthorizationRejected() throws Exception {
        mvc.perform(get("/user/10").header("Authorization", bearer(), bearer()))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(users, userService);
    }

    @Test void unknownOrInactiveAccountRejected() throws Exception {
        mvc.perform(get("/user/10").header("Authorization", signed(KEY, "999", 120000)))
                .andExpect(status().isUnauthorized());
        UserModel inactive = new UserModel();
        inactive.setIdUsuario(10L);
        inactive.setAtivo(false);
        when(users.findById(10L)).thenReturn(Optional.of(inactive));
        mvc.perform(get("/user/10").header("Authorization", bearer())).andExpect(status().isUnauthorized());
        verifyNoInteractions(userService);
    }

    @Test void legacyEmailIdentityAndWrongAudienceRejected() throws Exception {
        String legacy = Jwts.builder().setSubject(EMAIL)
                .setExpiration(new Date(System.currentTimeMillis() + 60000))
                .signWith(KEY, SignatureAlgorithm.HS256).compact();
        String wrongAudience = Jwts.builder().setIssuer("ecommerce-auth").setAudience("other-api")
                .setSubject("10").setExpiration(new Date(System.currentTimeMillis() + 60000))
                .signWith(KEY, SignatureAlgorithm.HS256).compact();
        for (String token : new String[]{legacy, wrongAudience}) {
            mvc.perform(get("/user/10").header("Authorization", "Bearer " + token))
                    .andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(users, userService);
    }

    @Test void changedEmailDoesNotTransferIdentity() throws Exception {
        UserModel account = new UserModel();
        account.setIdUsuario(10L);
        account.setEmail("renamed@example.invalid");
        account.setAtivo(true);
        when(users.findById(10L)).thenReturn(Optional.of(account));
        when(userService.findById(10L)).thenReturn(Optional.empty());
        mvc.perform(get("/user/10").header("Authorization", bearer())).andExpect(status().isNotFound());
        mvc.perform(get("/user/20").header("Authorization", bearer())).andExpect(status().isForbidden());
        verify(userService).findById(10L);
        verifyNoMoreInteractions(userService);
    }

    @Test void ownUserReadReachesController() throws Exception {
        when(userService.findById(10L)).thenReturn(Optional.empty());
        mvc.perform(get("/user/10").header("Authorization", bearer())).andExpect(status().isNotFound());
        verify(userService).findById(10L);
    }

    @Test void crossAccountReadUpdateAndDeleteDenied() throws Exception {
        mvc.perform(get("/user/20").header("Authorization", bearer())).andExpect(status().isForbidden());
        mvc.perform(put("/user/update/20").header("Authorization", bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(delete("/user/excluir/20").header("Authorization", bearer())).andExpect(status().isForbidden());
        verifyNoInteractions(userService);
    }

    @Test void historicalAdminCannotSearchOrReactivate() throws Exception {
        mvc.perform(get("/user/nome/Synthetic").header("Authorization", bearer())).andExpect(status().isForbidden());
        mvc.perform(put("/user/reativar/10").header("Authorization", bearer())).andExpect(status().isForbidden());
        verifyNoInteractions(userService);
    }

    @Test void addressOwnerCanReadButOtherAccountCannot() throws Exception {
        when(enderecoService.findByIdEndereco(50L)).thenReturn(Optional.empty());
        mvc.perform(get("/endereco/50").header("Authorization", bearer())).andExpect(status().isNotFound());
        mvc.perform(get("/endereco/60").header("Authorization", bearer())).andExpect(status().isForbidden());
        mvc.perform(get("/endereco/999").header("Authorization", bearer())).andExpect(status().isForbidden());
        verify(enderecoService).findByIdEndereco(50L);
        verifyNoMoreInteractions(enderecoService);
    }

    @Test void crossAccountAddressMutationDeniedBeforeService() throws Exception {
        mvc.perform(put("/endereco/register/20").header("Authorization", bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(put("/endereco/update/60/10").header("Authorization", bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(put("/endereco/update/50/20").header("Authorization", bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(delete("/endereco/excluir/60").header("Authorization", bearer())).andExpect(status().isForbidden());
        verifyNoInteractions(enderecoService);
    }

    @Test void ownerCanDeleteOwnAddress() throws Exception {
        mvc.perform(delete("/endereco/excluir/50").header("Authorization", bearer())).andExpect(status().isOk());
        verify(enderecoService).deleteById(50L);
    }

    @Test void registrationIsTheOnlyPublicBusinessRoute() throws Exception {
        mvc.perform(post("/user/register").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/actuator/health")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health").header("Authorization", bearer())).andExpect(status().isForbidden());
        verifyNoInteractions(userService);
    }
}
