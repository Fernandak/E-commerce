package com.ecommerce.pedidoapi.controller;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ecommerce.pedidoapi.model.PedidoModel;
import com.ecommerce.pedidoapi.service.PedidoService;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ControllerLoggingTest {
    @Test
    void orderOperationsDoNotLogPayloadOrExceptionMessage() throws Exception {
        String marker = "SYNTHETIC_PRIVATE_TEST_MARKER";
        PedidoService service = mock(PedidoService.class);
        PedidoController controller = new PedidoController();
        ReflectionTestUtils.setField(controller, "pedidoService", service);
        PedidoModel order = mock(PedidoModel.class);
        when(order.toString()).thenReturn(marker);
        when(service.registerPedido(order)).thenReturn(Optional.of(order));
        when(service.findById(1L)).thenReturn(Optional.of(order));
        when(service.findById(2L)).thenThrow(new IllegalStateException(marker));
        Logger logger = (Logger) LoggerFactory.getLogger(PedidoController.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertEquals(201, controller.registerPedido(order).getStatusCode().value());
            assertEquals(200, controller.getById(1L).getStatusCode().value());
            assertEquals(503, controller.getById(2L).getStatusCode().value());
            assertTrue(appender.list.stream().anyMatch(e -> e.getFormattedMessage().equals("order.register.request")));
            assertTrue(appender.list.stream().anyMatch(e -> e.getFormattedMessage().equals("order.request.failed")));
            assertFalse(appender.list.stream().anyMatch(e -> e.getFormattedMessage().contains(marker) || e.getThrowableProxy() != null));
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }
}
