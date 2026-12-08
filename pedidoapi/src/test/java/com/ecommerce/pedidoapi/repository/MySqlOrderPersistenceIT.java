package com.ecommerce.pedidoapi.repository;

import com.ecommerce.pedidoapi.model.*;
import com.ecommerce.pedidoapi.enums.StatusPedido;
import java.util.Date;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import java.math.BigDecimal;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="EC_DISPOSABLE_MYSQL",matches="true")
@DataJpaTest(properties={
    "spring.datasource.url=jdbc:mysql://127.0.0.1:33306/ec_fixture?sslMode=DISABLED&allowPublicKeyRetrieval=true",
    "spring.datasource.username=fixture",
    "spring.datasource.password=fixture-only-not-a-secret",
    "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
    "spring.jpa.hibernate.ddl-auto=validate",
    "spring.jpa.database-platform=org.hibernate.dialect.MySQLDialect",
    "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.MySQLDialect",
    "spring.sql.init.mode=never",
    "spring.cloud.discovery.enabled=false", "eureka.client.enabled=false"
})
@AutoConfigureTestDatabase(replace=AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation=Propagation.NOT_SUPPORTED)
@ContextConfiguration(classes=MySqlOrderPersistenceIT.Config.class)
class MySqlOrderPersistenceIT {
    @Configuration @EntityScan(basePackageClasses=PedidoModel.class)
    @EnableJpaRepositories(basePackageClasses=PedidoRepository.class)
    static class Config {}
    @Autowired PedidoRepository orders;
    @Autowired DetalhesPedidoRepository details;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach void verifyDisposableDatabase() {
        assertTrue(jdbc.queryForObject("SELECT VERSION()",String.class).startsWith("8.4."));
        assertEquals("ec_fixture",jdbc.queryForObject("SELECT DATABASE()",String.class));
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM ec_disposable_marker",Integer.class));
    }

    @Test void migratedLegacyDataAndExactAmountsRoundTrip() {
        assertEquals(new BigDecimal("25.00"),orders.findById(50L).orElseThrow().getTotalPedido());
        assertNull(orders.findById(50L).orElseThrow().getRequestKey());
        assertEquals(new BigDecimal("25.00"),details.findById(80L).orElseThrow().getSubTotal());
        var order=new PedidoModel();
        order.setIdUsuario(200L);
        order.setOrderStatus(StatusPedido.AGPAGAMENTO);
        order.setTotalPedido(new BigDecimal("37.50"));
        order.setDataCriacao(new Date());
        order.setRequestKey(UUID.randomUUID().toString());
        order.setRequestFingerprint("a".repeat(64));
        order=orders.saveAndFlush(order);
        var line=new DetalhesPedidoModel();
        line.setIdPedido(order.getIdPedido());
        line.setIdProduto(100L);
        line.setQuantidade(3L);
        line.setSubTotal(new BigDecimal("37.50"));
        line.setStockOperationId(UUID.randomUUID().toString());
        line=details.saveAndFlush(line);
        assertEquals(new BigDecimal("37.50"),orders.findById(order.getIdPedido()).orElseThrow().getTotalPedido());
        assertEquals(new BigDecimal("37.50"),details.findById(line.getIdDetalhesPedido()).orElseThrow().getSubTotal());
        assertTrue(orders.findByIdUsuarioAndRequestKey(200L,order.getRequestKey()).isPresent());
        assertEquals(0,orders.cancelOwnedPending(order.getIdPedido(),201L));
        assertEquals(1,orders.cancelOwnedPending(order.getIdPedido(),200L));
        assertEquals(StatusPedido.CANCELADO,orders.findById(order.getIdPedido()).orElseThrow().getStatusPedido());
    }
}
