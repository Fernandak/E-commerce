package com.ecommerce.pedidoapi.repository;

import com.ecommerce.pedidoapi.model.*;
import com.ecommerce.pedidoapi.enums.StatusPedido;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import java.math.BigDecimal;
import java.util.Date;
import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties={
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
    "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
    "spring.cloud.discovery.enabled=false", "eureka.client.enabled=false"
})
@ContextConfiguration(classes=OrderPersistenceTest.Config.class)
@Transactional(propagation=Propagation.NOT_SUPPORTED)
class OrderPersistenceTest {
    @Configuration @EntityScan(basePackageClasses=PedidoModel.class)
    @EnableJpaRepositories(basePackageClasses=PedidoRepository.class)
    static class Config {}
    @Autowired PedidoRepository orders;
    @Autowired DetalhesPedidoRepository details;
    @Autowired JdbcTemplate jdbc;

    @AfterEach void clean() {
        jdbc.update("delete from detalhes_pedido");
        jdbc.update("delete from pedido");
    }

    private PedidoModel seed(Long owner,StatusPedido status,BigDecimal total) {
        var order=new PedidoModel();
        order.setIdUsuario(owner);
        order.setOrderStatus(status);
        order.setTotalPedido(total);
        order.setDataCriacao(new Date());
        return orders.saveAndFlush(order);
    }

    @Test void amountsRoundTripExactly() {
        var order=seed(10L,StatusPedido.AGPAGAMENTO,new BigDecimal("54.98"));
        var detail=new DetalhesPedidoModel();
        detail.setIdPedido(order.getIdPedido());
        detail.setIdProduto(100L);
        detail.setQuantidade(3L);
        detail.setSubTotal(new BigDecimal("30.30"));
        detail=details.saveAndFlush(detail);
        assertEquals(new BigDecimal("54.98"),orders.findById(order.getIdPedido()).orElseThrow().getTotalPedido());
        assertEquals(new BigDecimal("30.30"),details.findById(detail.getIdDetalhesPedido()).orElseThrow().getSubTotal());
    }
    @Test void cancellationAndReadRequireOwnerAndPendingStatus() {
        var pending=seed(10L,StatusPedido.AGPAGAMENTO,new BigDecimal("10.00"));
        var paid=seed(10L,StatusPedido.EFETUADO,new BigDecimal("20.00"));
        assertTrue(orders.findByIdPedidoAndIdUsuario(pending.getIdPedido(),20L).isEmpty());
        assertTrue(orders.findByIdPedidoAndIdUsuario(pending.getIdPedido(),10L).isPresent());
        assertEquals(0,orders.cancelOwnedPending(pending.getIdPedido(),20L));
        assertEquals(0,orders.cancelOwnedPending(paid.getIdPedido(),10L));
        assertEquals(1,orders.cancelOwnedPending(pending.getIdPedido(),10L));
        assertEquals(0,orders.cancelOwnedPending(pending.getIdPedido(),10L));
        assertEquals(StatusPedido.CANCELADO,orders.findById(pending.getIdPedido()).orElseThrow().getStatusPedido());
        assertEquals(StatusPedido.EFETUADO,orders.findById(paid.getIdPedido()).orElseThrow().getStatusPedido());
    }
}
