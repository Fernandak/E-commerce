package com.ecommerce.pedidoapi.controller;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ecommerce.pedidoapi.config.OrderIdentity;
import com.ecommerce.pedidoapi.dto.CreateOrderRequest;
import com.ecommerce.pedidoapi.model.PedidoModel;
import com.ecommerce.pedidoapi.service.PedidoService;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ControllerLoggingTest {
    @Test
    void orderOperationsDoNotLogPayloadIdentityKeyOrExceptionMessage() {
        String marker = "SYNTHETIC_PRIVATE_TEST_MARKER";
        long owner = 987654321L;
        UUID key = UUID.randomUUID();
        OrderIdentity identity = new OrderIdentity(owner);
        CreateOrderRequest request = new CreateOrderRequest(owner, List.of(new CreateOrderRequest.Item(1L, 1L)));
        PedidoService service = mock(PedidoService.class);
        PedidoController controller = new PedidoController();
        ReflectionTestUtils.setField(controller, "pedidoService", service);
        PedidoModel order = mock(PedidoModel.class);
        when(order.toString()).thenReturn(marker);
        when(service.registerPedido(owner,key,request)).thenReturn(Optional.of(order));
        when(service.findById(1L,owner)).thenReturn(Optional.of(order));
        when(service.findById(2L,owner)).thenThrow(new IllegalStateException(marker));
        Logger logger = (Logger) LoggerFactory.getLogger(PedidoController.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertEquals(201, controller.registerPedido(request,key.toString(),identity).getStatusCode().value());
            assertEquals(200, controller.getById(1L,identity).getStatusCode().value());
            assertThrows(IllegalStateException.class, () -> controller.getById(2L,identity));
            assertTrue(appender.list.stream().anyMatch(e -> e.getFormattedMessage().equals("order.register.request")));
            assertTrue(appender.list.stream().anyMatch(e -> e.getFormattedMessage().equals("order.request.failed")));
            assertFalse(appender.list.stream().anyMatch(e -> e.getFormattedMessage().contains(marker)
                || e.getFormattedMessage().contains(Long.toString(owner)) || e.getFormattedMessage().contains(key.toString())
                || e.getThrowableProxy() != null));
            verify(service).registerPedido(owner,key,request);
            verify(service).findById(1L,owner);
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }
}
