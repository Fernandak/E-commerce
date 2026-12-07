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

    // The unique ledger insert, conditional decrement and final result share one local transaction.
    public int reserve(UUID operationId, long productId, int quantity) {
        if (operationId == null || productId <= 0 || quantity <= 0) return 400;
        String key = operationId.toString();
        try {
            return transaction.execute(status -> {
                var existing = find(key);
                if (!existing.isEmpty()) return result(existing.get(0), productId, quantity);
                jdbc.update("INSERT INTO stock_movement (operation_id, product_id, quantity, result_status) VALUES (?, ?, ?, 0)",
                        key, productId, quantity);
                int changed = products.reserveStock(productId, quantity);
                int outcome = changed == 1 ? 204 : 409;
                if (changed != 0 && changed != 1) throw new IllegalStateException("Unexpected stock update count");
                if (jdbc.update("UPDATE stock_movement SET result_status = ? WHERE operation_id = ?", outcome, key) != 1)
                    throw new IllegalStateException("Unexpected movement update count");
                return outcome;
            });
        } catch (DuplicateKeyException conflict) {
            // A competing committed insert owns the key. Read after the failed transaction rolled back.
            return transaction.execute(status -> {
                var existing = find(key);
                if (existing.isEmpty()) throw conflict;
                return result(existing.get(0), productId, quantity);
            });
        }
    }

    private List<Movement> find(String key) {
        return jdbc.query("SELECT product_id, quantity, result_status FROM stock_movement WHERE operation_id = ?",
                (rs, row) -> new Movement(rs.getLong(1), rs.getInt(2), rs.getInt(3)), key);
    }

    private int result(Movement movement, long productId, int quantity) {
        if (movement.productId() != productId || movement.quantity() != quantity) return 409;
        if (movement.status() != 204 && movement.status() != 409) throw new IllegalStateException("Invalid movement result");
        return movement.status();
    }

    private record Movement(long productId, int quantity, int status) {}
}
