package com.ecommerce.pedidoapi.config;

import com.ecommerce.pedidoapi.repository.PedidoRepository;
import com.ecommerce.pedidoapi.service.impl.OrderRecoveryWorker;
import com.ecommerce.pedidoapi.service.impl.OrderWorkflow;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class OrderRecoveryConfigTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(OrderRecoveryConfig.class)
            .withBean(PedidoRepository.class,()->mock(PedidoRepository.class))
            .withBean(OrderWorkflow.class,()->mock(OrderWorkflow.class));

    @Test void disabledByDefault() {
        runner.run(context -> assertThat(context).doesNotHaveBean(OrderRecoveryWorker.class));
    }
    @Test void optInCreatesWorker() {
        runner.withPropertyValues("ecommerce.order-recovery.enabled=true")
                .run(context -> assertThat(context).hasSingleBean(OrderRecoveryWorker.class));
    }
    @Test void unsafeLimitsFailStartup() {
        runner.withPropertyValues("ecommerce.order-recovery.enabled=true","ecommerce.order-recovery.batch-size=101")
                .run(context -> assertThat(context).hasFailed());
    }
}
