package com.ecommerce.pedidoapi.service.impl;

import com.ecommerce.pedidoapi.repository.PedidoRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.concurrent.atomic.AtomicBoolean;

public class OrderRecoveryWorker {
    private static final Logger log = LoggerFactory.getLogger(OrderRecoveryWorker.class);
    private final PedidoRepository orders;
    private final OrderWorkflow workflow;
    private final Clock clock;
    private final int batchSize;
    private final long staleSeconds;
    private final long retrySeconds;
    private final Counter completedCounter, pendingCounter, skippedCounter, errorCounter, scanFailureCounter;
    private final AtomicBoolean running = new AtomicBoolean();

    public OrderRecoveryWorker(PedidoRepository orders, OrderWorkflow workflow, Clock clock,
                               int batchSize, long staleSeconds, long retrySeconds, MeterRegistry registry) {
        if (batchSize < 1 || batchSize > 100 || staleSeconds < 120 || staleSeconds > 86400
                || retrySeconds < 60 || retrySeconds > 86400)
            throw new IllegalArgumentException("Invalid order recovery limits");
        this.orders = orders;
        this.workflow = workflow;
        this.clock = clock;
        this.batchSize = batchSize;
        this.staleSeconds = staleSeconds;
        this.retrySeconds = retrySeconds;
        this.completedCounter = registry.counter("order.recovery.outcomes", "outcome", "completed");
        this.pendingCounter = registry.counter("order.recovery.outcomes", "outcome", "pending");
        this.skippedCounter = registry.counter("order.recovery.outcomes", "outcome", "skipped");
        this.errorCounter = registry.counter("order.recovery.outcomes", "outcome", "error");
        this.scanFailureCounter = registry.counter("order.recovery.scan.failures");
    }

    @Scheduled(fixedDelayString = "${ecommerce.order-recovery.delay-ms:60000}",
            initialDelayString = "${ecommerce.order-recovery.delay-ms:60000}")
    public void runBatch() {
        if (!running.compareAndSet(false,true)) return;
        int completed = 0, pending = 0, skipped = 0, errors = 0;
        try {
            Instant instant = clock.instant();
            Date now = Date.from(instant);
            Date cutoff = Date.from(instant.minusSeconds(staleSeconds));
            Date retryBefore = Date.from(instant.minusSeconds(retrySeconds));
            var candidates = orders.recoveryCandidates(cutoff,retryBefore,PageRequest.of(0,batchSize));
            for (var candidate : candidates) {
                try {
                    switch (workflow.recover(candidate.getIdUsuario(),candidate.getIdPedido(),now,cutoff,retryBefore)) {
                        case COMPLETED -> completed++;
                        case PENDING -> pending++;
                        case SKIPPED -> skipped++;
                    }
                } catch (RuntimeException ex) {
                    // No identifiers, tokens, SQL or response bodies in operational logs.
                    errors++;
                }
            }
            if (!candidates.isEmpty()) log.info("order_recovery_batch completed={} pending={} skipped={} errors={}",
                    completed,pending,skipped,errors);
            if (pending > 0 || errors > 0) log.warn("order_recovery_attention pending={} errors={}",pending,errors);
        } catch (RuntimeException ex) {
            scanFailureCounter.increment();
            log.warn("order_recovery_scan_failed");
        } finally {
            try {
                completedCounter.increment(completed);
                pendingCounter.increment(pending);
                skippedCounter.increment(skipped);
                errorCounter.increment(errors);
            } finally {
                running.set(false);
            }
        }
    }
}
