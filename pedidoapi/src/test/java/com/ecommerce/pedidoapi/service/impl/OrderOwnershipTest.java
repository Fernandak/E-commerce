package com.ecommerce.pedidoapi.service.impl;

import com.ecommerce.pedidoapi.dto.CreateOrderRequest;
import com.ecommerce.pedidoapi.enums.StatusPedido;
import com.ecommerce.pedidoapi.feignclients.ProdutoFeignClient;
import com.ecommerce.pedidoapi.model.*;
import com.ecommerce.pedidoapi.repository.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.*;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DataJpaTest(properties = {
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
    "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
    "spring.cloud.discovery.enabled=false", "eureka.client.enabled=false"
})
@ContextConfiguration(classes=OrderOwnershipTest.Config.class)
@Transactional(propagation=Propagation.NOT_SUPPORTED)
class OrderOwnershipTest {
    @Configuration @EntityScan(basePackageClasses=PedidoModel.class)
    @EnableJpaRepositories(basePackageClasses=PedidoRepository.class)
    @Import({OrderWorkflow.class,PedidoServiceImpl.class})
    static class Config {
        @Bean ProdutoFeignClient products() { return mock(ProdutoFeignClient.class); }
    }
    @Autowired PedidoRepository orders;
    @Autowired DetalhesPedidoRepository details;
    @Autowired ProdutoFeignClient products;
    @Autowired PedidoServiceImpl service;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager manager;

    private final UUID key=UUID.randomUUID();
    private final Map<String,Long> reserved=new ConcurrentHashMap<>();
    private final Set<String> released=ConcurrentHashMap.newKeySet();

    @BeforeEach void setup() {
        jdbc.update("delete from detalhes_pedido");
        jdbc.update("delete from pedido");
        reset(products);
        reserved.clear(); released.clear();
        when(products.getById(anyLong())).thenAnswer(call -> {
            ProdutoModel product=new ProdutoModel();
            product.setIdProduto(call.getArgument(0)); product.setEstoque(10);
            product.setValorUnitario(new BigDecimal("12.50"));
            return ResponseEntity.ok(product);
        });
        when(products.reserveStock(anyLong(),anyInt(),anyString())).thenAnswer(call -> {
            String operation=call.getArgument(2);
            if (released.contains(operation)) return ResponseEntity.status(409).build();
            reserved.putIfAbsent(operation,call.getArgument(0));
            return ResponseEntity.noContent().build();
        });
        when(products.releaseStock(anyLong(),anyInt(),anyString())).thenAnswer(call -> {
            String operation=call.getArgument(2);
            released.add(operation); reserved.remove(operation);
            return ResponseEntity.noContent().build();
        });
    }

    CreateOrderRequest request(long... ids) {
        return new CreateOrderRequest(null,Arrays.stream(ids)
                .mapToObj(id -> new CreateOrderRequest.Item(id,2L)).toList());
    }
    PedidoModel create() {return service.registerPedido(10L,key,request(1L)).orElseThrow();}
    PedidoModel current() {return orders.findByIdUsuarioAndRequestKey(10L,key.toString()).orElseThrow();}
    List<DetalhesPedidoModel> lines(PedidoModel order) {return details.findDetalhesPedidoByPedido(order.getIdPedido());}
    void expect(int code,org.junit.jupiter.api.function.Executable action) {
        assertEquals(code,assertThrows(ResponseStatusException.class,action).getStatusCode().value());
    }

    @Test void foreignOrMissingOrderNeverLoadsDetails() {
        var order=create();
        clearInvocations(products);
        assertTrue(service.findById(order.getIdPedido(),20L).isEmpty());
        assertTrue(service.findById(Long.MAX_VALUE,10L).isEmpty());
        verifyNoInteractions(products);
    }
    @Test void cancelIsOneOwnerAndStateScopedMutation() {
        var order=create();
        service.deleteById(order.getIdPedido(),10L);
        service.deleteById(order.getIdPedido(),10L);
        assertEquals(StatusPedido.CANCELADO,current().getStatusPedido());
        assertEquals(0,reserved.size()); assertEquals(1,released.size());
        verify(products,times(1)).releaseStock(eq(1L),eq(2),anyString());
    }
    @Test void absentForeignOrNonPendingCancelSame404() {
        var order=create();
        expect(404,()->service.deleteById(order.getIdPedido(),20L));
        expect(404,()->service.deleteById(Long.MAX_VALUE,10L));
        jdbc.update("update pedido set status_pedido=2 where id_pedido=?",order.getIdPedido());
        expect(404,()->service.deleteById(order.getIdPedido(),10L));
        verify(products,never()).releaseStock(anyLong(),anyInt(),anyString());
    }
    @Test void conflictingOwnerAndDuplicateItemsNeverMutate() {
        var item=new CreateOrderRequest.Item(1L,2L);
        expect(403,()->service.registerPedido(10L,key,new CreateOrderRequest(20L,List.of(item))));
        expect(400,()->service.registerPedido(10L,key,new CreateOrderRequest(null,List.of(item,item))));
        assertEquals(0,orders.count()); assertEquals(0,details.count());
        verifyNoInteractions(products);
    }
    @Test void invalidLaterItemCannotCauseEarlierMutation() {
        when(products.getById(2L)).thenReturn(ResponseEntity.ok().build());
        expect(400,()->service.registerPedido(10L,key,request(1L,2L)));
        verify(products,never()).reserveStock(anyLong(),anyInt(),anyString());
        assertEquals(0,orders.count()); assertEquals(0,details.count());
    }
    @Test void createsOnlyServerOwnedPendingOrderAndDetails() {
        // A second transaction must already see the intent and key when the first debit is attempted.
        when(products.reserveStock(eq(1L),eq(2),anyString())).thenAnswer(call -> {
            TransactionTemplate independent=new TransactionTemplate(manager);
            independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            independent.executeWithoutResult(s -> {
                var stored=current();
                assertEquals(StatusPedido.RESERVANDO,stored.getStatusPedido());
                assertEquals(call.getArgument(2),lines(stored).get(0).getStockOperationId());
            });
            return ResponseEntity.noContent().build();
        });
        var order=create();
        assertEquals(10L,order.getIdUsuario());
        assertEquals(StatusPedido.AGPAGAMENTO,order.getStatusPedido());
        assertEquals(new BigDecimal("25.00"),order.getTotalPedido());
        var line=lines(current()).get(0);
        assertEquals(order.getIdPedido(),line.getIdPedido());
        assertEquals(new BigDecimal("25.00"),line.getSubTotal());
        assertEquals(line.getStockOperationId(),UUID.fromString(line.getStockOperationId()).toString());
    }
    @Test void sameOrderKeyAndCanonicalPayloadReplayWithoutNewMutation() {
        var first=service.registerPedido(10L,key,request(2L,1L)).orElseThrow();
        var second=service.registerPedido(10L,key,request(1L,2L)).orElseThrow();
        assertEquals(first.getIdPedido(),second.getIdPedido());
        assertEquals(1,orders.count()); assertEquals(2,details.count());
        verify(products,times(2)).reserveStock(anyLong(),anyInt(),anyString());
        expect(409,()->service.registerPedido(10L,key,request(3L)));
    }
    @Test void sameKeyAcrossOwnersCannotShareOrderOrMovement() {
        var first=create();
        var second=service.registerPedido(20L,key,request(1L)).orElseThrow();
        assertNotEquals(first.getIdPedido(),second.getIdPedido());
        assertNotEquals(lines(first).get(0).getStockOperationId(),lines(second).get(0).getStockOperationId());
        assertEquals(2,orders.count());
    }
    @Test void ambiguousSecondDebitCompensatesAllLinesIncludingUnexecuted() {
        when(products.reserveStock(eq(2L),eq(2),anyString())).thenAnswer(call -> {
            reserved.put(call.getArgument(2),2L);
            throw new IllegalStateException("synthetic lost response");
        });
        expect(409,()->service.registerPedido(10L,key,request(1L,2L,3L)));
        assertEquals(StatusPedido.FALHA_RESERVA,current().getStatusPedido());
        assertEquals(0,reserved.size()); assertEquals(3,released.size());
        verify(products,never()).reserveStock(eq(3L),anyInt(),anyString());
        expect(409,()->service.registerPedido(10L,key,request(1L,2L,3L)));
        verify(products,times(3)).releaseStock(anyLong(),anyInt(),anyString());
    }
    @Test void failedReleasePersistsCompensationIntentAndRetryUsesSameKeys() {
        when(products.reserveStock(eq(2L),eq(2),anyString())).thenReturn(ResponseEntity.status(409).build());
        AtomicBoolean fail=new AtomicBoolean(true);
        when(products.releaseStock(eq(1L),eq(2),anyString())).thenAnswer(call -> {
            if(fail.getAndSet(false)) throw new IllegalStateException("synthetic unavailable");
            String operation=call.getArgument(2); released.add(operation); reserved.remove(operation);
            return ResponseEntity.noContent().build();
        });
        expect(503,()->service.registerPedido(10L,key,request(1L,2L)));
        assertEquals(StatusPedido.COMPENSANDO,current().getStatusPedido());
        var operation=lines(current()).stream().filter(x->x.getIdProduto()==1L).findFirst().orElseThrow().getStockOperationId();
        expect(409,()->service.registerPedido(10L,key,request(1L,2L)));
        assertEquals(StatusPedido.FALHA_RESERVA,current().getStatusPedido());
        assertEquals(0,reserved.size());
        verify(products,times(2)).releaseStock(1L,2,operation);
        verify(products,times(2)).reserveStock(anyLong(),anyInt(),anyString());
    }
    @Test void crashBeforeReservePhaseCommitCanResumeWithOriginalKeys() {
        AtomicBoolean crash=new AtomicBoolean(true);
        when(products.reserveStock(eq(1L),eq(2),anyString())).thenAnswer(call -> {
            String operation=call.getArgument(2);
            reserved.putIfAbsent(operation,1L);
            if(crash.getAndSet(false)) throw new AssertionError("synthetic abrupt termination");
            return ResponseEntity.noContent().build();
        });
        assertThrows(AssertionError.class,()->service.registerPedido(10L,key,request(1L)));
        assertEquals(StatusPedido.RESERVANDO,current().getStatusPedido());
        String operation=lines(current()).get(0).getStockOperationId();
        var order=create();
        assertEquals(StatusPedido.AGPAGAMENTO,order.getStatusPedido());
        verify(products,times(2)).reserveStock(1L,2,operation);
        assertEquals(1,reserved.size()); assertEquals(1,orders.count());
    }
    @Test void cancelFailurePersistsIntentAndRetriesWithoutNewDebit() {
        var order=create();
        AtomicBoolean fail=new AtomicBoolean(true);
        when(products.releaseStock(eq(1L),eq(2),anyString())).thenAnswer(call -> {
            String operation=call.getArgument(2); released.add(operation); reserved.remove(operation);
            if(fail.getAndSet(false)) throw new IllegalStateException("synthetic lost release acknowledgement");
            return ResponseEntity.noContent().build();
        });
        expect(503,()->service.deleteById(order.getIdPedido(),10L));
        assertEquals(StatusPedido.CANCELANDO,current().getStatusPedido());
        service.deleteById(order.getIdPedido(),10L);
        assertEquals(StatusPedido.CANCELADO,current().getStatusPedido());
        assertEquals(1,released.size()); assertEquals(0,reserved.size());
        verify(products,times(1)).reserveStock(anyLong(),anyInt(),anyString());
    }
    @Test void legacyPendingOrderCannotGuessStockReversal() {
        PedidoModel order=new PedidoModel();
        order.setIdUsuario(10L); order.setOrderStatus(StatusPedido.AGPAGAMENTO); order.setTotalPedido(BigDecimal.ZERO);
        var stored=orders.saveAndFlush(order);
        expect(409,()->service.deleteById(stored.getIdPedido(),10L));
        assertEquals(StatusPedido.AGPAGAMENTO,orders.findById(stored.getIdPedido()).orElseThrow().getStatusPedido());
        verifyNoInteractions(products);
    }
    @Test void concurrentSameOrderRequestsCreateOnlyOneOrder() throws Exception {
        var pool=Executors.newFixedThreadPool(2);
        var start=new CountDownLatch(1);
        try {
            Callable<Long> task=()->{if(!start.await(5,TimeUnit.SECONDS)) throw new IllegalStateException(); return create().getIdPedido();};
            Future<Long> a=pool.submit(task),b=pool.submit(task); start.countDown();
            assertEquals(a.get(15,TimeUnit.SECONDS),b.get(15,TimeUnit.SECONDS));
            assertEquals(1,orders.count()); assertEquals(1,details.count());
            verify(products,times(1)).reserveStock(anyLong(),anyInt(),anyString());
        } finally {pool.shutdownNow(); assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }
}
