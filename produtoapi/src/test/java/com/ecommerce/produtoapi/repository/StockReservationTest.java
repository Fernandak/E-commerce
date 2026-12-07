package com.ecommerce.produtoapi.repository;

import com.ecommerce.produtoapi.model.ProdutoModel;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties = {
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
    "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
    "spring.cloud.discovery.enabled=false", "eureka.client.enabled=false"
})
@ContextConfiguration(classes=StockReservationTest.Config.class)
@Transactional(propagation=Propagation.NOT_SUPPORTED)
class StockReservationTest {
    @Configuration @EntityScan(basePackageClasses=ProdutoModel.class)
    @EnableJpaRepositories(basePackageClasses=ProdutoRepository.class)
    static class Config {}
    @Autowired ProdutoRepository products;
    @Autowired JdbcTemplate jdbc;
    @BeforeEach void seed() {
        jdbc.update("delete from produto where id_produto=100");
        jdbc.update("insert into produto (id_produto, estoque, sku, nome_produto, descricao, valor_unitario) values (100,10,100,'Fixture','Synthetic product fixture',12.50)");
    }
    @AfterEach void cleanup() { jdbc.update("delete from produto where id_produto=100"); }
    int balance() { return jdbc.queryForObject("select estoque from produto where id_produto=100",Integer.class); }
    @Test void decrementIsConditionalAndNeverNegative() {
        assertEquals(1,products.reserveStock(100L,7));
        assertEquals(3,balance());
        assertEquals(0,products.reserveStock(100L,4));
        assertEquals(0,products.reserveStock(100L,0));
        assertEquals(0,products.reserveStock(100L,-2));
        assertEquals(0,products.reserveStock(999L,1));
        assertEquals(3,balance());
        assertEquals(1,products.reserveStock(100L,3));
        assertEquals(0,balance());
    }
    @Test void concurrentReservationsCannotBothConsumeSameBalance() throws Exception {
        ExecutorService pool=Executors.newFixedThreadPool(2);
        CountDownLatch start=new CountDownLatch(1);
        try {
            Callable<Integer> task=()->{ if(!start.await(5,TimeUnit.SECONDS)) throw new IllegalStateException(); return products.reserveStock(100L,7); };
            Future<Integer> a=pool.submit(task), b=pool.submit(task);
            start.countDown();
            assertEquals(1,a.get(10,TimeUnit.SECONDS)+b.get(10,TimeUnit.SECONDS));
            assertEquals(3,balance());
        } finally { pool.shutdownNow(); assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS)); }
    }
}
