package com.ecommerce.pedidoapi.service.impl;

import com.ecommerce.pedidoapi.dto.CreateOrderRequest;
import com.ecommerce.pedidoapi.enums.StatusPedido;
import com.ecommerce.pedidoapi.feignclients.ProdutoFeignClient;
import com.ecommerce.pedidoapi.model.*;
import com.ecommerce.pedidoapi.repository.*;
import org.junit.jupiter.api.*;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OrderOwnershipTest {
    PedidoRepository orders = mock(PedidoRepository.class);
    DetalhesPedidoRepository details = mock(DetalhesPedidoRepository.class);
    ProdutoFeignClient products = mock(ProdutoFeignClient.class);
    PedidoServiceImpl service = new PedidoServiceImpl();
    @BeforeEach void setup() {
        ReflectionTestUtils.setField(service,"pedidoRepository",orders);
        ReflectionTestUtils.setField(service,"detalhesPedidoRepository",details);
        ReflectionTestUtils.setField(service,"produtoFeignClient",products);
    }
    @Test void foreignOrMissingOrderNeverLoadsDetails() {
        when(orders.findByIdPedidoAndIdUsuario(50L,10L)).thenReturn(Optional.empty());
        assertTrue(service.findById(50L,10L).isEmpty());
        verify(orders).findByIdPedidoAndIdUsuario(50L,10L);
        verifyNoInteractions(details,products);
    }
    @Test void cancelIsOneOwnerAndStateScopedMutation() {
        when(orders.cancelOwnedPending(50L,10L)).thenReturn(1);
        service.deleteById(50L,10L);
        verify(orders).cancelOwnedPending(50L,10L);
        verifyNoMoreInteractions(orders);
    }
    @Test void absentForeignOrNonPendingCancelSame404() {
        assertEquals(404,assertThrows(ResponseStatusException.class,()->service.deleteById(50L,10L)).getStatusCode().value());
        verify(orders).cancelOwnedPending(50L,10L);
    }
    @Test void conflictingOwnerAndDuplicateItemsNeverMutate() {
        var item = new CreateOrderRequest.Item(1L,2L);
        assertEquals(403,assertThrows(ResponseStatusException.class,()->service.registerPedido(10L,new CreateOrderRequest(20L,List.of(item)))).getStatusCode().value());
        assertEquals(400,assertThrows(ResponseStatusException.class,()->service.registerPedido(10L,new CreateOrderRequest(null,List.of(item,item)))).getStatusCode().value());
        verifyNoInteractions(orders,details,products);
    }
    @Test void invalidLaterItemCannotCauseEarlierMutation() {
        ProdutoModel product = new ProdutoModel();
        product.setIdProduto(1L); product.setEstoque(10); product.setValorUnitario(new BigDecimal("12.50"));
        when(products.getById(1L)).thenReturn(ResponseEntity.ok(product));
        when(products.getById(2L)).thenReturn(ResponseEntity.ok().build());
        var request = new CreateOrderRequest(null,List.of(new CreateOrderRequest.Item(1L,2L),new CreateOrderRequest.Item(2L,1L)));
        assertThrows(ResponseStatusException.class,()->service.registerPedido(10L,request));
        verify(products,never()).reserveStock(anyLong(),anyInt(),anyString());
        verifyNoInteractions(orders,details);
    }
    @Test void createsOnlyServerOwnedPendingOrderAndDetails() {
        ProdutoModel product = new ProdutoModel();
        product.setIdProduto(1L); product.setEstoque(10); product.setValorUnitario(new BigDecimal("12.50"));
        when(products.getById(1L)).thenReturn(ResponseEntity.ok(product));
        when(products.reserveStock(eq(1L),eq(2),anyString())).thenReturn(ResponseEntity.ok().build());
        when(orders.save(any(PedidoModel.class))).thenAnswer(call -> {
            PedidoModel order = call.getArgument(0);
            assertNull(order.getIdPedido()); assertEquals(10L,order.getIdUsuario());
            assertEquals(StatusPedido.AGPAGAMENTO,order.getStatusPedido());
            order.setIdPedido(50L); return order;
        });
        when(details.save(any(DetalhesPedidoModel.class))).thenAnswer(call -> {
            DetalhesPedidoModel detail=call.getArgument(0);
            assertNull(detail.getIdDetalhesPedido()); assertEquals(50L,detail.getIdPedido());
            return detail;
        });
        var saved=service.registerPedido(10L,new CreateOrderRequest(null,List.of(new CreateOrderRequest.Item(1L,2L)))).orElseThrow();
        var key = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(products).reserveStock(eq(1L),eq(2),key.capture());
        assertEquals(key.getValue(),UUID.fromString(key.getValue()).toString());
        assertEquals(new BigDecimal("25.00"),saved.getTotalPedido());
        assertEquals(new BigDecimal("25.00"),saved.getDetalhesPedidoModel().get(0).getSubTotal());
    }
}
