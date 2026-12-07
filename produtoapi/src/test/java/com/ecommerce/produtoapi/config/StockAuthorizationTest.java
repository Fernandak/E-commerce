package com.ecommerce.produtoapi.config;

import com.ecommerce.produtoapi.controller.ProdutoController;
import com.ecommerce.produtoapi.service.ProdutoService;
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
        @Bean ProdutoController controller() { return new ProdutoController(); }
    }
    @Autowired WebApplicationContext context;
    @Autowired ProdutoService products;
    MockMvc mvc;
    @BeforeEach void setup() {
        reset(products);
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
        mvc.perform(post("/produto/reservarEstoque/1/2")).andExpect(status().isUnauthorized());
        verifyNoInteractions(products);
    }
    @Test void customerClaimsCannotAuthorizeStockOrCatalogWrites() throws Exception {
        mvc.perform(post("/produto/reservarEstoque/1/2").header("Authorization",customer())).andExpect(status().isForbidden());
        mvc.perform(post("/produto/registerProduct").header("Authorization",customer())).andExpect(status().isForbidden());
        verifyNoInteractions(products);
    }
    @Test void wrongTrustDomainAudienceAndLifetimeRejected() throws Exception {
        for (String bad : List.of(service(USER,"produtoapi",60000),service(STOCK,"other-api",60000),
                service(STOCK,"produtoapi",120000),service(STOCK,"produtoapi",-60000))) {
            mvc.perform(post("/produto/reservarEstoque/1/2").header("Authorization",bad)).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(products);
    }
    @Test void customerAndServiceCanReadProductById() throws Exception {
        when(products.findById(1L)).thenReturn(Optional.of(new com.ecommerce.produtoapi.model.ProdutoModel()));
        mvc.perform(get("/produto/id/1").header("Authorization",customer())).andExpect(status().isOk());
        mvc.perform(get("/produto/id/1").header("Authorization",service(STOCK,"produtoapi",60000))).andExpect(status().isOk());
        verify(products,times(2)).findById(1L);
    }
    @Test void serviceCanReserveButCannotWriteCatalogOrUseOldRoute() throws Exception {
        String token = service(STOCK,"produtoapi",60000);
        when(products.reserveStock(1L,2)).thenReturn(1);
        mvc.perform(post("/produto/reservarEstoque/1/2").header("Authorization",token)).andExpect(status().isNoContent());
        mvc.perform(post("/produto/registerProduct").header("Authorization",token)).andExpect(status().isForbidden());
        mvc.perform(post("/produto/baixaEstoque/1/2").header("Authorization",token)).andExpect(status().isForbidden());
        verify(products).reserveStock(1L,2);
        verifyNoMoreInteractions(products);
    }
    @Test void insufficientOrMissingStockReturnsConflict() throws Exception {
        mvc.perform(post("/produto/reservarEstoque/1/2").header("Authorization",service(STOCK,"produtoapi",60000)))
                .andExpect(status().isConflict());
        verify(products).reserveStock(1L,2);
    }
    @Test void nonpositiveQuantityRejectedBeforeService() throws Exception {
        mvc.perform(post("/produto/reservarEstoque/1/0").header("Authorization",service(STOCK,"produtoapi",60000)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(products);
    }
    @Test void equalKeysRejectedAtConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> new ProductBearerFilter(encode(USER),encode(USER)));
    }
}
