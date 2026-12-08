package com.ecommerce.produtoapi.config;

import com.ecommerce.produtoapi.controller.ProdutoController;
import com.ecommerce.produtoapi.service.ProdutoService;
import com.ecommerce.produtoapi.service.StockMovementService;
import io.jsonwebtoken.*;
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
import java.security.Key;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringJUnitWebConfig(StockAuthorizationTest.Config.class)
class StockAuthorizationTest {
    static final UUID OPERATION = UUID.randomUUID();
    static final Key USER = Keys.secretKeyFor(SignatureAlgorithm.HS256);
    static final Key STOCK = Keys.secretKeyFor(SignatureAlgorithm.HS256);
    static String encode(Key key) { return Base64.getEncoder().encodeToString(key.getEncoded()); }
    @DynamicPropertySource static void secrets(DynamicPropertyRegistry registry) {
        registry.add("ECOMMERCE_JWT_SECRET", () -> encode(USER));
        registry.add("ECOMMERCE_ORDER_STOCK_SECRET", () -> encode(STOCK));
    }
    @Configuration @EnableWebMvc @Import(ProductSecurityConfig.class)
    static class Config {
        @Bean ProdutoService products() { return mock(ProdutoService.class); }
        @Bean StockMovementService movements() { return mock(StockMovementService.class); }
        @Bean ProdutoController controller() { return new ProdutoController(); }
    }
    @Autowired WebApplicationContext context;
    @Autowired ProdutoService products;
    @Autowired StockMovementService movements;
    MockMvc mvc;
    @BeforeEach void setup() {
        reset(products, movements);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }
    String customer() {
        return "Bearer " + Jwts.builder().setIssuer("ecommerce-auth").setAudience("ecommerce-api")
                .setSubject("10").claim("role","admin").claim("scope","stock:reserve")
                .setExpiration(new Date(System.currentTimeMillis()+60000)).signWith(USER,SignatureAlgorithm.HS256).compact();
    }
    String service(Key key, String audience, long ttl) {
        long now = System.currentTimeMillis();
        return "Bearer " + Jwts.builder().setIssuer("pedidoapi").setAudience(audience).setSubject("pedidoapi")
                .claim("scope","stock:reserve").setIssuedAt(new Date(now)).setExpiration(new Date(now+ttl))
                .signWith(key,SignatureAlgorithm.HS256).compact();
    }
    @Test void noBearerCannotReserve() throws Exception {
        mvc.perform(post("/produto/reservarEstoque/1/2").header("Idempotency-Key",OPERATION.toString())).andExpect(status().isUnauthorized());
        verifyNoInteractions(products, movements);
    }
    @Test void customerClaimsCannotAuthorizeStockOrCatalogWrites() throws Exception {
        mvc.perform(post("/produto/reservarEstoque/1/2").header("Idempotency-Key",OPERATION.toString()).header("Authorization",customer())).andExpect(status().isForbidden());
        mvc.perform(post("/produto/registerProduct").header("Authorization",customer())).andExpect(status().isForbidden());
        verifyNoInteractions(products, movements);
    }
    @Test void wrongTrustDomainAudienceAndLifetimeRejected() throws Exception {
        for (String bad : List.of(service(USER,"produtoapi",60000),service(STOCK,"other-api",60000),
                service(STOCK,"produtoapi",120000),service(STOCK,"produtoapi",-60000))) {
            mvc.perform(post("/produto/reservarEstoque/1/2").header("Idempotency-Key",OPERATION.toString()).header("Authorization",bad)).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(products, movements);
    }
    @Test void customerAndServiceCanReadProductById() throws Exception {
        when(products.findById(1L)).thenReturn(Optional.of(new com.ecommerce.produtoapi.model.ProdutoModel()));
        mvc.perform(get("/produto/id/1").header("Authorization",customer())).andExpect(status().isOk());
        mvc.perform(get("/produto/id/1").header("Authorization",service(STOCK,"produtoapi",60000))).andExpect(status().isOk());
        verify(products,times(2)).findById(1L);
    }
    @Test void serviceCanReserveButCannotWriteCatalogOrUseOldRoute() throws Exception {
        String token = service(STOCK,"produtoapi",60000);
        when(movements.reserve(OPERATION,1L,2)).thenReturn(204);
        mvc.perform(post("/produto/reservarEstoque/1/2").header("Idempotency-Key",OPERATION.toString()).header("Authorization",token)).andExpect(status().isNoContent());
        mvc.perform(post("/produto/registerProduct").header("Authorization",token)).andExpect(status().isForbidden());
        mvc.perform(post("/produto/baixaEstoque/1/2").header("Authorization",token)).andExpect(status().isForbidden());
        verify(movements).reserve(OPERATION,1L,2);
        verifyNoMoreInteractions(products, movements);
    }
    @Test void insufficientOrMissingStockReturnsConflict() throws Exception {
        when(movements.reserve(OPERATION,1L,2)).thenReturn(409);
        mvc.perform(post("/produto/reservarEstoque/1/2").header("Idempotency-Key",OPERATION.toString()).header("Authorization",service(STOCK,"produtoapi",60000)))
                .andExpect(status().isConflict());
        verify(movements).reserve(OPERATION,1L,2);
    }
    @Test void nonpositiveQuantityRejectedBeforeService() throws Exception {
        mvc.perform(post("/produto/reservarEstoque/1/0").header("Idempotency-Key",OPERATION.toString()).header("Authorization",service(STOCK,"produtoapi",60000)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(products, movements);
    }
    @Test void missingOrMalformedOperationKeyRejected() throws Exception {
        String token=service(STOCK,"produtoapi",60000);
        mvc.perform(post("/produto/reservarEstoque/1/2").header("Authorization",token)).andExpect(status().isBadRequest());
        mvc.perform(post("/produto/reservarEstoque/1/2").header("Authorization",token)
                .header("Idempotency-Key","not-a-uuid")).andExpect(status().isBadRequest());
        verifyNoInteractions(products,movements);
    }
    @Test void equalKeysRejectedAtConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> new ProductBearerFilter(encode(USER),encode(USER)));
    }
    @Test void releaseRequiresStockServiceIdentity() throws Exception {
        mvc.perform(post("/produto/liberarEstoque/1/2").header("Idempotency-Key",OPERATION.toString()))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/produto/liberarEstoque/1/2").header("Idempotency-Key",OPERATION.toString()).header("Authorization",customer()))
                .andExpect(status().isForbidden());
        verifyNoInteractions(products,movements);
    }
    @Test void serviceCanReleaseOnlyWithCanonicalOriginalKey() throws Exception {
        String token=service(STOCK,"produtoapi",60000);
        mvc.perform(post("/produto/liberarEstoque/1/2").header("Authorization",token))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/produto/liberarEstoque/1/2").header("Authorization",token).header("Idempotency-Key","bad"))
                .andExpect(status().isBadRequest());
        when(movements.release(OPERATION,1L,2)).thenReturn(204);
        mvc.perform(post("/produto/liberarEstoque/1/2").header("Authorization",token).header("Idempotency-Key",OPERATION.toString()))
                .andExpect(status().isNoContent());
        verify(movements).release(OPERATION,1L,2);
        verifyNoMoreInteractions(products,movements);
    }
}
