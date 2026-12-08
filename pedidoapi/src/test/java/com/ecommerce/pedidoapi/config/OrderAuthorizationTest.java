package com.ecommerce.pedidoapi.config;

import com.ecommerce.pedidoapi.controller.PedidoController;
import com.ecommerce.pedidoapi.dto.CreateOrderRequest;
import com.ecommerce.pedidoapi.feignclients.ActiveAccountClient;
import com.ecommerce.pedidoapi.model.PedidoModel;
import com.ecommerce.pedidoapi.service.PedidoService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.test.context.*;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.security.Key;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringJUnitWebConfig(OrderAuthorizationTest.Config.class)
class OrderAuthorizationTest {
    static final UUID REQUEST = UUID.randomUUID();
    static final Key KEY = Keys.secretKeyFor(SignatureAlgorithm.HS256);
    @DynamicPropertySource static void secret(DynamicPropertyRegistry registry) {
        registry.add("ECOMMERCE_JWT_SECRET", () -> Base64.getEncoder().encodeToString(KEY.getEncoded()));
    }
    @Configuration @EnableWebMvc @Import(OrderSecurityConfig.class)
    static class Config {
        @Bean ActiveAccountClient accounts() { return mock(ActiveAccountClient.class); }
        @Bean PedidoService orders() { return mock(PedidoService.class); }
        @Bean PedidoController controller() { return new PedidoController(); }
    }
    @Autowired WebApplicationContext context;
    @Autowired ActiveAccountClient accounts;
    @Autowired PedidoService orders;
    MockMvc mvc;
    String bearer;
    @BeforeEach void setup() {
        reset(accounts, orders);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        bearer = token(KEY, "ecommerce-api", 60000);
        when(accounts.findActive(eq(10L), anyString())).thenReturn(new ActiveAccountClient.AccountStatus(10L, true));
    }
    private String token(Key key, String audience, long lifetime) {
        return "Bearer " + Jwts.builder().setIssuer("ecommerce-auth").setAudience(audience).setSubject("10")
                .setExpiration(new Date(System.currentTimeMillis()+lifetime)).signWith(key, SignatureAlgorithm.HS256).compact();
    }
    @Test void rejectsMissingBearerAndUntrustedIdentityHeader() throws Exception {
        mvc.perform(get("/pedido/50").header("X-User-Id","10")).andExpect(status().isUnauthorized());
        verifyNoInteractions(accounts, orders);
    }
    @Test void rejectsWrongKeyAudienceAndExpiry() throws Exception {
        for (String bad : List.of(token(Keys.secretKeyFor(SignatureAlgorithm.HS256),"ecommerce-api",60000),
                token(KEY,"other",60000),token(KEY,"ecommerce-api",-60000))) {
            mvc.perform(get("/pedido/50").header("Authorization",bad)).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(accounts, orders);
    }
    @Test void rejectsInactiveOrMismatchedAccount() throws Exception {
        for (var account : List.of(new ActiveAccountClient.AccountStatus(10L,false),
                new ActiveAccountClient.AccountStatus(20L,true), new ActiveAccountClient.AccountStatus(10L,null))) {
            when(accounts.findActive(10L,bearer)).thenReturn(account);
            mvc.perform(get("/pedido/50").header("Authorization",bearer)).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(orders);
    }
    @Test void duplicateHeaderDenied() throws Exception {
        mvc.perform(get("/pedido/50").header("Authorization",bearer,bearer)).andExpect(status().isUnauthorized());
        verifyNoInteractions(accounts, orders);
    }
    @Test void ownOrderLookupUsesVerifiedOwner() throws Exception {
        when(orders.findById(50L,10L)).thenReturn(Optional.empty());
        mvc.perform(get("/pedido/50").header("Authorization",bearer).header("X-User-Id","20"))
                .andExpect(status().isNotFound());
        verify(accounts).findActive(10L,bearer);
        verify(orders).findById(50L,10L);
    }
    @Test void crossAccountListAndStatusDenied() throws Exception {
        mvc.perform(get("/pedido/findall/20").header("Authorization",bearer)).andExpect(status().isForbidden());
        mvc.perform(get("/pedido/status/20/1").header("Authorization",bearer)).andExpect(status().isForbidden());
        verifyNoInteractions(orders);
    }
    @Test void ownListAndStatusUseOwner() throws Exception {
        when(orders.findAllByUsuario(10L)).thenReturn(List.of());
        when(orders.findAllByStatus(10L,1)).thenReturn(List.of());
        mvc.perform(get("/pedido/findall/10").header("Authorization",bearer)).andExpect(status().isNotFound());
        mvc.perform(get("/pedido/status/10/1").header("Authorization",bearer)).andExpect(status().isNotFound());
        verify(orders).findAllByUsuario(10L); verify(orders).findAllByStatus(10L,1);
    }
    @Test void cancelUsesVerifiedOwnerAndPreserves404() throws Exception {
        doThrow(new ResponseStatusException(HttpStatus.NOT_FOUND)).when(orders).deleteById(50L,10L);
        mvc.perform(delete("/pedido/excluir/50").header("Authorization",bearer)).andExpect(status().isNotFound());
        verify(orders).deleteById(50L,10L);
    }
    @Test void registrationRejectsConflictingOwner() throws Exception {
        mvc.perform(post("/pedido/register").header("Authorization",bearer).header("Idempotency-Key",REQUEST.toString()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"idUsuario\":20,\"detalhesPedidoModel\":[{\"idProduto\":1,\"quantidade\":1}]}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(orders);
    }
    @Test void registrationIgnoresServerControlledFields() throws Exception {
        when(orders.registerPedido(eq(10L),eq(REQUEST),any())).thenReturn(Optional.of(new PedidoModel()));
        mvc.perform(post("/pedido/register").header("Authorization",bearer).header("Idempotency-Key",REQUEST.toString()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"idPedido\":99,\"statusPedido\":4,\"totalPedido\":0,\"detalhesPedidoModel\":[{\"idProduto\":1,\"quantidade\":2,\"idDetalhesPedido\":99}]}"))
                .andExpect(status().isCreated());
        verify(orders).registerPedido(10L,REQUEST,new CreateOrderRequest(null,List.of(new CreateOrderRequest.Item(1L,2L))));
    }
    @Test void invalidQuantityRejectedBeforeService() throws Exception {
        mvc.perform(post("/pedido/register").header("Authorization",bearer).header("Idempotency-Key",REQUEST.toString()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"detalhesPedidoModel\":[{\"idProduto\":1,\"quantidade\":0}]}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(orders);
    }
    @Test void unspecifiedRoutesDenied() throws Exception {
        mvc.perform(get("/actuator/health").header("Authorization",bearer)).andExpect(status().isForbidden());
        verifyNoInteractions(orders);
    }
    @Test void missingOrMalformedOrderKeyIsRejected() throws Exception {
        String payload="{\"detalhesPedidoModel\":[{\"idProduto\":1,\"quantidade\":1}]}";
        mvc.perform(post("/pedido/register").header("Authorization",bearer).contentType(MediaType.APPLICATION_JSON)
                .content(payload)).andExpect(status().isBadRequest());
        mvc.perform(post("/pedido/register").header("Authorization",bearer).header("Idempotency-Key","bad")
                .contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isBadRequest());
        verifyNoInteractions(orders);
    }
}
