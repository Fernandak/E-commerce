package com.ecommerce.userapi.controller;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ecommerce.userapi.model.EnderecoModel;
import com.ecommerce.userapi.model.UserModel;
import com.ecommerce.userapi.service.EnderecoService;
import com.ecommerce.userapi.service.UserService;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ControllerLoggingTest {
    private static final String MARKER = "SYNTHETIC_PRIVATE_TEST_MARKER";

    @Test
    void userOperationsDoNotLogPayloadOrExceptionMessage() throws Exception {
        UserService service = mock(UserService.class);
        UserController controller = new UserController();
        ReflectionTestUtils.setField(controller, "userService", service);
        UserModel user = mock(UserModel.class);
        when(user.toString()).thenReturn(MARKER);
        when(service.registerUser2(user)).thenReturn(Optional.of(user));
        when(service.updateUser(1L, user)).thenReturn(Optional.of(user));
        when(service.buscaPorCpf(MARKER)).thenThrow(new IllegalStateException(MARKER));
        Logger logger = (Logger) LoggerFactory.getLogger(UserController.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertEquals(201, controller.register2(user).getStatusCode().value());
            assertEquals(200, controller.updateUser(1L, user).getStatusCode().value());
            assertEquals(400, controller.getByCpf(MARKER).getStatusCode().value());
            assertTrue(appender.list.stream().anyMatch(e -> e.getFormattedMessage().equals("user.register.request")));
            assertTrue(appender.list.stream().anyMatch(e -> e.getFormattedMessage().equals("user.request.failed")));
            assertFalse(appender.list.stream().anyMatch(e -> e.getFormattedMessage().contains(MARKER) || e.getThrowableProxy() != null));
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void addressOperationsDoNotLogPayload() {
        EnderecoService service = mock(EnderecoService.class);
        EnderecoController controller = new EnderecoController();
        ReflectionTestUtils.setField(controller, "enderecoService", service);
        EnderecoModel address = mock(EnderecoModel.class);
        when(address.toString()).thenReturn(MARKER);
        when(service.registerEndereco(1L, address)).thenReturn(Optional.of(address));
        when(service.updateEndereco(2L, 1L, address)).thenReturn(Optional.of(address));
        Logger logger = (Logger) LoggerFactory.getLogger(EnderecoController.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertEquals(201, controller.register(1L, address).getStatusCode().value());
            assertEquals(200, controller.updateEndereco(2L, 1L, address).getStatusCode().value());
            assertTrue(appender.list.stream().anyMatch(e -> e.getFormattedMessage().equals("address.update.request")));
            assertFalse(appender.list.stream().anyMatch(e -> e.getFormattedMessage().contains(MARKER)));
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }
}
