package com.ecommerce.produtoapi.repository;

import com.ecommerce.produtoapi.model.ProdutoModel;
import com.ecommerce.produtoapi.service.StockMovementService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.*;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties = {
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
    "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
    "spring.cloud.discovery.enabled=false", "eureka.client.enabled=false"
})
@ContextConfiguration(classes=StockIdempotencyTest.Config.class)
@Transactional(propagation=Propagation.NOT_SUPPORTED)
class StockIdempotencyTest {
    @Configuration @EntityScan(basePackageClasses=ProdutoModel.class)
    @EnableJpaRepositories(basePackageClasses=ProdutoRepository.class)
    @Import(StockMovementService.class)
    static class Config {}
    @Autowired StockMovementService movements;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach void seed() {
        jdbc.update("delete from stock_movement");
        jdbc.update("delete from produto where id_produto in (100,101)");
        for (int id : new int[]{100,101}) {
            jdbc.update("insert into produto (id_produto, estoque, sku, nome_produto, descricao, valor_unitario) values (?,10,?,'Fixture','Synthetic product fixture',12.50)",id,id);
        }
    }
    @AfterEach void cleanup() {
        jdbc.update("delete from stock_movement");
        jdbc.update("delete from produto where id_produto in (100,101)");
    }
    int balance(long id) { return jdbc.queryForObject("select estoque from produto where id_produto=?",Integer.class,id); }
    int count() { return jdbc.queryForObject("select count(*) from stock_movement",Integer.class); }

    @Test void identicalReplayDoesNotDecrementTwice() {
        UUID key=UUID.randomUUID();
        assertEquals(204,movements.reserve(key,100L,4));
        assertEquals(204,movements.reserve(key,100L,4));
        assertEquals(6,balance(100)); assertEquals(1,count());
    }

    @Test void sameKeyCannotChangeProductOrQuantity() {
        UUID key=UUID.randomUUID();
        assertEquals(204,movements.reserve(key,100L,4));
        assertEquals(409,movements.reserve(key,100L,3));
        assertEquals(409,movements.reserve(key,101L,4));
        assertEquals(6,balance(100)); assertEquals(10,balance(101)); assertEquals(1,count());
    }

    @Test void rejectedReservationRemainsRejectedEvenAfterRestocking() {
        UUID key=UUID.randomUUID();
        assertEquals(409,movements.reserve(key,100L,11));
        jdbc.update("update produto set estoque=20 where id_produto=100");
        assertEquals(409,movements.reserve(key,100L,11));
        assertEquals(20,balance(100)); assertEquals(1,count());
    }

    @Test void concurrentIdenticalRequestsReturnSameOutcomeAndDecrementOnce() throws Exception {
        UUID key=UUID.randomUUID();
        ExecutorService pool=Executors.newFixedThreadPool(2);
        CountDownLatch start=new CountDownLatch(1);
        try {
            Callable<Integer> task=()->{if(!start.await(5,TimeUnit.SECONDS)) throw new IllegalStateException(); return movements.reserve(key,100L,7);};
            Future<Integer> a=pool.submit(task), b=pool.submit(task); start.countDown();
            assertEquals(204,a.get(10,TimeUnit.SECONDS)); assertEquals(204,b.get(10,TimeUnit.SECONDS));
            assertEquals(3,balance(100)); assertEquals(1,count());
        } finally {pool.shutdownNow(); assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }

    @Test void concurrentDifferentPayloadsCannotBothConsumeSameKey() throws Exception {
        UUID key=UUID.randomUUID();
        ExecutorService pool=Executors.newFixedThreadPool(2);
        CountDownLatch start=new CountDownLatch(1);
        try {
            Future<Integer> a=pool.submit(()->{if(!start.await(5,TimeUnit.SECONDS)) throw new IllegalStateException(); return movements.reserve(key,100L,4);});
            Future<Integer> b=pool.submit(()->{if(!start.await(5,TimeUnit.SECONDS)) throw new IllegalStateException(); return movements.reserve(key,101L,4);});
            start.countDown();
            int x=a.get(10,TimeUnit.SECONDS), y=b.get(10,TimeUnit.SECONDS);
            assertTrue((x==204 && y==409)||(x==409 && y==204));
            assertEquals(16,balance(100)+balance(101)); assertEquals(1,count());
        } finally {pool.shutdownNow(); assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }
    @Test void invalidInputCannotCreateLedgerEntry() {
        assertEquals(400,movements.reserve(null,100L,1));
        assertEquals(400,movements.reserve(UUID.randomUUID(),100L,0));
        assertEquals(400,movements.reserve(UUID.randomUUID(),-1L,1));
        assertEquals(10,balance(100)); assertEquals(0,count());
    }
    @Test void failedFinalLedgerWriteRollsBackStockAndInitialInsert() {
        // A temporary synthetic constraint rejects successful terminal status, after stock decrement.
        jdbc.execute("alter table stock_movement add constraint fixture_reject_success check (result_status <> 204)");
        try {
            assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                    () -> movements.reserve(UUID.randomUUID(),100L,4));
            assertEquals(10,balance(100)); assertEquals(0,count());
        } finally {
            jdbc.execute("alter table stock_movement drop constraint fixture_reject_success");
        }
    }
    @Test void releaseRestoresOnlyOriginalDebitAndIsIdempotent() {
        UUID key=UUID.randomUUID();
        assertEquals(204,movements.reserve(key,100L,4));
        assertEquals(409,movements.release(key,100L,3));
        assertEquals(409,movements.release(key,101L,4));
        assertEquals(6,balance(100)); assertEquals(10,balance(101));
        assertEquals(204,movements.release(key,100L,4));
        assertEquals(204,movements.release(key,100L,4));
        assertEquals(409,movements.reserve(key,100L,4));
        assertEquals(10,balance(100)); assertEquals(1,count());
    }
    @Test void releaseBeforeReservePreventsLateDebitAndNeverCredits() {
        UUID key=UUID.randomUUID();
        assertEquals(204,movements.release(key,100L,4));
        assertEquals(204,movements.release(key,100L,4));
        assertEquals(409,movements.reserve(key,100L,4));
        assertEquals(409,movements.reserve(key,101L,4));
        assertEquals(10,balance(100)); assertEquals(10,balance(101)); assertEquals(1,count());
    }
    @Test void releaseOfRejectedOperationNeverCredits() {
        UUID key=UUID.randomUUID();
        assertEquals(409,movements.reserve(key,100L,11));
        assertEquals(204,movements.release(key,100L,11));
        assertEquals(204,movements.release(key,100L,11));
        assertEquals(409,movements.reserve(key,100L,11));
        assertEquals(10,balance(100)); assertEquals(1,count());
    }
    @Test void concurrentReleasesRestoreExactlyOnce() throws Exception {
        UUID key=UUID.randomUUID();
        assertEquals(204,movements.reserve(key,100L,7));
        ExecutorService pool=Executors.newFixedThreadPool(2);
        CountDownLatch start=new CountDownLatch(1);
        try {
            Callable<Integer> task=()->{if(!start.await(5,TimeUnit.SECONDS)) throw new IllegalStateException(); return movements.release(key,100L,7);};
            Future<Integer> a=pool.submit(task),b=pool.submit(task); start.countDown();
            assertEquals(204,a.get(10,TimeUnit.SECONDS)); assertEquals(204,b.get(10,TimeUnit.SECONDS));
            assertEquals(10,balance(100)); assertEquals(1,count());
        } finally {pool.shutdownNow(); assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }
    @Test void concurrentReserveAndReleaseEndInReleasedState() throws Exception {
        UUID key=UUID.randomUUID();
        ExecutorService pool=Executors.newFixedThreadPool(2);
        CountDownLatch start=new CountDownLatch(1);
        try {
            Future<Integer> a=pool.submit(()->{if(!start.await(5,TimeUnit.SECONDS)) throw new IllegalStateException(); return movements.reserve(key,100L,7);});
            Future<Integer> b=pool.submit(()->{if(!start.await(5,TimeUnit.SECONDS)) throw new IllegalStateException(); return movements.release(key,100L,7);});
            start.countDown();
            int result=a.get(10,TimeUnit.SECONDS);
            assertTrue(result==204 || result==409); assertEquals(204,b.get(10,TimeUnit.SECONDS));
            assertEquals(10,balance(100)); assertEquals(1,count());
            assertEquals(409,movements.reserve(key,100L,7));
        } finally {pool.shutdownNow(); assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }
    @Test void failedTerminalReleaseWriteRollsBackRestoration() {
        UUID key=UUID.randomUUID();
        assertEquals(204,movements.reserve(key,100L,4));
        jdbc.execute("alter table stock_movement add constraint fixture_reject_release check (result_status <> 410)");
        try {
            assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->movements.release(key,100L,4));
            assertEquals(6,balance(100)); assertEquals(204,movements.reserve(key,100L,4));
        } finally {jdbc.execute("alter table stock_movement drop constraint fixture_reject_release");}
        assertEquals(204,movements.release(key,100L,4)); assertEquals(10,balance(100));
    }
    @Test void overflowPreservesReservationForReconciliation() {
        UUID key=UUID.randomUUID();
        assertEquals(204,movements.reserve(key,100L,4));
        jdbc.update("update produto set estoque=2147483647 where id_produto=100");
        assertEquals(409,movements.release(key,100L,4));
        assertEquals(Integer.MAX_VALUE,balance(100));
        assertEquals(204,movements.reserve(key,100L,4));
    }
}
