package com.ecommerce.pedidoapi.service.impl;

import com.ecommerce.pedidoapi.dto.CreateOrderRequest;
import com.ecommerce.pedidoapi.enums.StatusPedido;
import com.ecommerce.pedidoapi.feignclients.ProdutoFeignClient;
import com.ecommerce.pedidoapi.model.*;
import com.ecommerce.pedidoapi.repository.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

@Service
public class OrderWorkflow {
    private final PedidoRepository orders;
    private final DetalhesPedidoRepository details;
    private final ProdutoFeignClient products;
    private final TransactionTemplate tx;

    public OrderWorkflow(PedidoRepository orders, DetalhesPedidoRepository details,
                         ProdutoFeignClient products, PlatformTransactionManager manager) {
        this.orders = orders;
        this.details = details;
        this.products = products;
        tx = new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    public PedidoModel register(Long owner, UUID requestKey, CreateOrderRequest request) {
        if (owner == null || owner <= 0 || request == null
                || (request.idUsuario() != null && !owner.equals(request.idUsuario()))) throw failure(403);
        if (requestKey == null) throw failure(400);
        List<CreateOrderRequest.Item> items = validated(request);
        String key = requestKey.toString();
        String fingerprint = fingerprint(items);

        // Commit intent and every operation UUID before contacting the remote mutation endpoint.
        PedidoModel intent;
        try {
            intent = tx.execute(s -> orders.findByIdUsuarioAndRequestKey(owner,key)
                    .map(order -> matching(order,fingerprint))
                    .orElseGet(() -> prepare(owner,key,fingerprint,items)));
        } catch (DataIntegrityViolationException race) {
            intent = tx.execute(s -> orders.findByIdUsuarioAndRequestKey(owner,key)
                    .map(order -> matching(order,fingerprint)).orElseThrow(() -> race));
        }
        Long id = Objects.requireNonNull(intent).getIdPedido();
        PedidoModel advanced = tx.execute(s -> reserve(owner,id));
        StatusPedido state = Objects.requireNonNull(advanced).getStatusPedido();
        if (state == StatusPedido.COMPENSANDO || state == StatusPedido.CANCELANDO) {
            advanced = tx.execute(s -> release(owner,id));
            state = Objects.requireNonNull(advanced).getStatusPedido();
        }
        if (state == StatusPedido.COMPENSANDO || state == StatusPedido.CANCELANDO) throw failure(503);
        if (state == StatusPedido.FALHA_RESERVA || state == StatusPedido.CANCELADO) throw failure(409);
        return advanced;
    }

    public void cancel(Long owner, Long id) {
        if (owner == null || owner <= 0 || id == null || id <= 0) throw failure(404);
        StatusPedido state = tx.execute(s -> {
            PedidoModel order = locked(owner,id);
            StatusPedido current = order.getStatusPedido();
            if (current == StatusPedido.CANCELADO && order.getRequestKey() != null) return current;
            if (current != StatusPedido.AGPAGAMENTO && current != StatusPedido.RESERVANDO
                    && current != StatusPedido.CANCELANDO) throw failure(404);
            // Never guess stock history for legacy orders.
            if (order.getRequestKey() == null) throw failure(409);
            operations(order);
            order.setOrderStatus(StatusPedido.CANCELANDO);
            return StatusPedido.CANCELANDO;
        });
        if (state == StatusPedido.CANCELADO) return;
        PedidoModel result = tx.execute(s -> release(owner,id));
        if (Objects.requireNonNull(result).getStatusPedido() != StatusPedido.CANCELADO) throw failure(503);
    }

    public enum RecoveryOutcome { SKIPPED, COMPLETED, PENDING }

    // Internal worker only. No customer-supplied owner or order ID is accepted by an HTTP route.
    public RecoveryOutcome recover(Long owner, Long id, Date now, Date cutoff, Date retryBefore) {
        boolean claimed = Boolean.TRUE.equals(tx.execute(s -> {
            var found = orders.lockOwned(id,owner);
            if (found.isEmpty()) return false;
            var order = found.get();
            var state = order.getStatusPedido();
            if (order.getRequestKey() == null || order.getDataCriacao() == null
                    || order.getDataCriacao().after(cutoff)
                    || (order.getRecoveryAttemptAt() != null && order.getRecoveryAttemptAt().after(retryBefore))
                    || (state != StatusPedido.RESERVANDO && state != StatusPedido.COMPENSANDO
                        && state != StatusPedido.CANCELANDO)) return false;
            // Never create a payable order autonomously from an abandoned reservation.
            // Persist compensation intent and retry timestamp before contacting ProdutoAPI.
            if (state == StatusPedido.RESERVANDO) order.setOrderStatus(StatusPedido.COMPENSANDO);
            order.setRecoveryAttemptAt(now);
            return true;
        }));
        if (!claimed) return RecoveryOutcome.SKIPPED;
        var order = tx.execute(s -> release(owner,id));
        var state = Objects.requireNonNull(order).getStatusPedido();
        return state == StatusPedido.FALHA_RESERVA || state == StatusPedido.CANCELADO
                ? RecoveryOutcome.COMPLETED : RecoveryOutcome.PENDING;
    }

    private PedidoModel matching(PedidoModel order, String fingerprint) {
        if (!fingerprint.equals(order.getRequestFingerprint())) throw failure(409);
        return order;
    }

    private PedidoModel prepare(Long owner,String key,String fingerprint,List<CreateOrderRequest.Item> items) {
        // Read-only catalog calls; all monetary values validated before intent is persisted.
        List<DetalhesPedidoModel> lines = new ArrayList<>();
        BigDecimal total = OrderMoney.ZERO;
        for (var item : items) {
            ResponseEntity<ProdutoModel> response = products.getById(item.idProduto());
            ProdutoModel product = response == null ? null : response.getBody();
            if (product == null || !item.idProduto().equals(product.getIdProduto())) throw failure(400);
            var subtotal = OrderMoney.subtotal(product.getValorUnitario(),item.quantidade());
            total = OrderMoney.add(total,subtotal);
            var line = new DetalhesPedidoModel();
            line.setIdProduto(item.idProduto());
            line.setQuantidade(item.quantidade());
            line.setSubTotal(subtotal);
            line.setStockOperationId(UUID.randomUUID().toString());
            lines.add(line);
        }
        var order = new PedidoModel();
        order.setIdUsuario(owner);
        order.setRequestKey(key);
        order.setRequestFingerprint(fingerprint);
        order.setDataCriacao(new Date());
        order.setOrderStatus(StatusPedido.RESERVANDO);
        order.setTotalPedido(total);
        order = orders.saveAndFlush(order);
        for (var line : lines) line.setIdPedido(order.getIdPedido());
        details.saveAllAndFlush(lines);
        order.setDetalhesPedidoModel(lines);
        return order;
    }

    private PedidoModel reserve(Long owner,Long id) {
        PedidoModel order = locked(owner,id);
        if (order.getStatusPedido() != StatusPedido.RESERVANDO) return order;
        List<DetalhesPedidoModel> lines = operations(order);
        for (var line : lines) {
            boolean accepted;
            try {
                accepted = noContent(products.reserveStock(line.getIdProduto(),line.getQuantidade().intValue(),
                        line.getStockOperationId()));
            } catch (RuntimeException remoteFailure) {
                accepted = false;
            }
            if (!accepted) {
                // Commit compensation intent before attempting reversals. The ambiguous item is included.
                order.setOrderStatus(StatusPedido.COMPENSANDO);
                return order;
            }
        }
        order.setOrderStatus(StatusPedido.AGPAGAMENTO);
        order.setDetalhesPedidoModel(lines);
        return order;
    }

    private PedidoModel release(Long owner,Long id) {
        PedidoModel order = locked(owner,id);
        StatusPedido state = order.getStatusPedido();
        if (state != StatusPedido.COMPENSANDO && state != StatusPedido.CANCELANDO) return order;
        boolean complete = true;
        for (var line : operations(order)) {
            try {
                if (!noContent(products.releaseStock(line.getIdProduto(),line.getQuantidade().intValue(),
                        line.getStockOperationId()))) complete = false;
            } catch (RuntimeException remoteFailure) {
                complete = false;
            }
        }
        if (complete) order.setOrderStatus(state == StatusPedido.CANCELANDO
                ? StatusPedido.CANCELADO : StatusPedido.FALHA_RESERVA);
        return order;
    }

    private PedidoModel locked(Long owner,Long id) {
        return orders.lockOwned(id,owner).orElseThrow(() -> failure(404));
    }

    private List<DetalhesPedidoModel> operations(PedidoModel order) {
        var lines = details.findDetalhesPedidoByPedido(order.getIdPedido());
        if (lines == null || lines.isEmpty() || lines.size() > 100) throw failure(503);
        Set<String> keys = new HashSet<>();
        Set<Long> productIds = new HashSet<>();
        for (var line : lines) {
            if (line.getIdProduto() == null || line.getIdProduto() <= 0 || line.getQuantidade() == null
                    || line.getQuantidade() <= 0 || line.getQuantidade() > Integer.MAX_VALUE
                    || !productIds.add(line.getIdProduto())) throw failure(503);
            String key = line.getStockOperationId();
            try {
                if (key == null || !UUID.fromString(key).toString().equals(key) || !keys.add(key))
                    throw new IllegalArgumentException();
            } catch (IllegalArgumentException ex) { throw failure(503); }
        }
        return lines.stream().sorted(Comparator.comparing(DetalhesPedidoModel::getIdProduto)).toList();
    }

    private List<CreateOrderRequest.Item> validated(CreateOrderRequest request) {
        var items = request.detalhesPedidoModel();
        if (items == null || items.isEmpty() || items.size() > 100) throw failure(400);
        Set<Long> ids = new HashSet<>();
        for (var item : items) {
            if (item == null || item.idProduto() == null || item.idProduto() <= 0
                    || item.quantidade() == null || item.quantidade() <= 0
                    || item.quantidade() > Integer.MAX_VALUE || !ids.add(item.idProduto())) throw failure(400);
        }
        return items.stream().sorted(Comparator.comparing(CreateOrderRequest.Item::idProduto)).toList();
    }

    private String fingerprint(List<CreateOrderRequest.Item> items) {
        var canonical = new StringBuilder();
        for (var item : items) canonical.append(item.idProduto()).append(':').append(item.quantidade()).append(';');
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) { throw new IllegalStateException("SHA-256 unavailable",ex); }
    }

    private static boolean noContent(ResponseEntity<Void> response) {
        return response != null && response.getStatusCode().value() == 204;
    }

    private static ResponseStatusException failure(int code) {
        return new ResponseStatusException(HttpStatus.valueOf(code),"Order operation unavailable");
    }
}
