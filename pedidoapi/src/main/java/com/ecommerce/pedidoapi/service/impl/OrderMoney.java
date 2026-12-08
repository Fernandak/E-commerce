package com.ecommerce.pedidoapi.service.impl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

// Order amounts use decimal cents. Reject values not representable in DECIMAL(19,2).
final class OrderMoney {
    private static final BigDecimal MAX = new BigDecimal("99999999999999999.99");
    static final BigDecimal ZERO = new BigDecimal("0.00");

    private OrderMoney() {}

    static BigDecimal exact(BigDecimal amount) {
        if (amount == null || amount.signum() < 0 || amount.compareTo(MAX) > 0) {
            throw invalid();
        }
        BigDecimal normalized = amount.stripTrailingZeros();
        if (normalized.scale() > 2) throw invalid();
        return normalized.setScale(2, RoundingMode.UNNECESSARY);
    }

    static BigDecimal subtotal(BigDecimal price, long quantity) {
        if (quantity <= 0) throw invalid();
        return exact(exact(price).multiply(BigDecimal.valueOf(quantity)));
    }

    static BigDecimal add(BigDecimal total, BigDecimal subtotal) {
        return exact(total.add(subtotal));
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order amount");
    }
}
