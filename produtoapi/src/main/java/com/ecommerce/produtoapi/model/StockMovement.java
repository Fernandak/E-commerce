package com.ecommerce.produtoapi.model;

import jakarta.persistence.*;

// Schema mapping; the ledger is written with explicit insert-only JDBC operations.
@Entity
@Table(name = "stock_movement")
public class StockMovement {
    @Id @Column(name = "operation_id", length = 36, nullable = false)
    private String operationId;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(name = "quantity", nullable = false)
    private int quantity;
    @Column(name = "result_status", nullable = false)
    private int resultStatus;

    protected StockMovement() {}
}
