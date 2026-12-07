package com.ecommerce.produtoapi.repository;

import com.ecommerce.produtoapi.model.ProdutoModel;
import com.ecommerce.produtoapi.service.StockMovementService;
import org.springframework.context.annotation.Import;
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
@ContextConfiguration(classes=MySqlProductPersistenceIT.Config.class)
class MySqlProductPersistenceIT {
    @Configuration @EntityScan(basePackageClasses=ProdutoModel.class)
    @EnableJpaRepositories(basePackageClasses=ProdutoRepository.class)
    @Import(StockMovementService.class)
    static class Config {}
    @Autowired ProdutoRepository products;
    @Autowired StockMovementService movements;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach void verifyDisposableDatabase() {
        assertTrue(jdbc.queryForObject("SELECT VERSION()",String.class).startsWith("8.4."));
        assertEquals("ec_fixture",jdbc.queryForObject("SELECT DATABASE()",String.class));
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM ec_disposable_marker",Integer.class));
    }

    @Test void migratedPriceAndStockLedgerUseRealMySql() {
        assertEquals(new BigDecimal("12.50"),products.findById(100L).orElseThrow().getValorUnitario());
        assertEquals(10,products.getQuantidadeEstoque(100L));
        UUID key=UUID.randomUUID();
        assertEquals(204,movements.reserve(key,100L,4));
        assertEquals(204,movements.reserve(key,100L,4));
        assertEquals(6,products.getQuantidadeEstoque(100L));
        assertEquals(204,movements.release(key,100L,4));
        assertEquals(204,movements.release(key,100L,4));
        assertEquals(10,products.getQuantidadeEstoque(100L));
        assertEquals(410,jdbc.queryForObject("SELECT result_status FROM stock_movement WHERE operation_id=?",Integer.class,key.toString()));
    }
}
