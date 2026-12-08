package com.ecommerce.produtoapi.service;

import com.ecommerce.produtoapi.repository.ProdutoRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.List;
import java.util.UUID;

@Service
public class StockMovementService {
    private static final int RESERVED = 204;
    private static final int REJECTED = 409;
    private static final int RELEASED = 410;
    private final JdbcTemplate jdbc;
    private final ProdutoRepository products;
    private final TransactionTemplate transaction;

    public StockMovementService(JdbcTemplate jdbc, ProdutoRepository products, PlatformTransactionManager manager) {
        this.jdbc = jdbc;
        this.products = products;
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    public int reserve(UUID operationId, long productId, int quantity) {
        return move(operationId, productId, quantity, false);
    }

    // Release uses the ORIGINAL reservation key, not a separate credit operation.
    public int release(UUID operationId, long productId, int quantity) {
        return move(operationId, productId, quantity, true);
    }

    private int move(UUID operationId, long productId, int quantity, boolean release) {
        if (operationId == null || productId <= 0 || quantity <= 0) return 400;
        String key = operationId.toString();
        try {
            return transaction.execute(status -> {
                var existing = findLocked(key);
                if (!existing.isEmpty()) return transition(key, existing.get(0), productId, quantity, release);
                // A release arriving before a reservation creates a tombstone, blocking late delivery.
                if (release) {
                    insert(key, productId, quantity, RELEASED);
                    return 204;
                }
                insert(key, productId, quantity, 0);
                int changed = products.reserveStock(productId, quantity);
                if (changed != 0 && changed != 1) throw new IllegalStateException("Unexpected stock update count");
                int outcome = changed == 1 ? RESERVED : REJECTED;
                finish(key, outcome);
                return outcome;
            });
        } catch (DuplicateKeyException conflict) {
            // Competing first insertion: only examine/transition after rollback.
            return transaction.execute(status -> {
                var existing = findLocked(key);
                if (existing.isEmpty()) throw conflict;
                return transition(key, existing.get(0), productId, quantity, release);
            });
        }
    }

    private int transition(String key, Movement movement, long productId, int quantity, boolean release) {
        if (movement.productId() != productId || movement.quantity() != quantity) return 409;
        if (movement.status() != RESERVED && movement.status() != REJECTED && movement.status() != RELEASED)
            throw new IllegalStateException("Invalid movement state");
        if (!release) return movement.status() == RELEASED ? 409 : movement.status();
        if (movement.status() == RELEASED) return 204;
        if (movement.status() == RESERVED && products.restoreStock(productId, quantity) != 1) {
            // Missing product/overflow requires reconciliation. Preserve original reservation.
            return 409;
        }
        finish(key, RELEASED);
        return 204;
    }

    private void insert(String key, long productId, int quantity, int outcome) {
        jdbc.update("INSERT INTO stock_movement (operation_id, product_id, quantity, result_status) VALUES (?, ?, ?, ?)",
                key, productId, quantity, outcome);
    }

    private void finish(String key, int outcome) {
        if (jdbc.update("UPDATE stock_movement SET result_status = ? WHERE operation_id = ?", outcome, key) != 1)
            throw new IllegalStateException("Unexpected movement update count");
    }

    private List<Movement> findLocked(String key) {
        return jdbc.query("SELECT product_id, quantity, result_status FROM stock_movement WHERE operation_id = ? FOR UPDATE",
                (rs, row) -> new Movement(rs.getLong(1), rs.getInt(2), rs.getInt(3)), key);
    }

    private record Movement(long productId, int quantity, int status) {}
}
