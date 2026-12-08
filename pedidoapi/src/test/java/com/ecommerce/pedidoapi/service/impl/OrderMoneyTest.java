package com.ecommerce.pedidoapi.service.impl;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class OrderMoneyTest {
    @Test void decimalArithmeticIsExact() {
        var a = OrderMoney.subtotal(new BigDecimal("10.10"), 3);
        var b = OrderMoney.subtotal(new BigDecimal("12.34"), 2);
        assertEquals(new BigDecimal("30.30"), a);
        assertEquals(new BigDecimal("54.98"), OrderMoney.add(a,b));
    }
    @Test void acceptsTrailingZeroesWithoutRounding() {
        assertEquals(new BigDecimal("1.20"),OrderMoney.exact(new BigDecimal("1.2000")));
        assertEquals(new BigDecimal("0.00"),OrderMoney.exact(BigDecimal.ZERO));
    }
    @Test void rejectsFractionalCentAndNegativeOrMissingPrice() {
        assertThrows(ResponseStatusException.class,()->OrderMoney.exact(new BigDecimal("1.001")));
        assertThrows(ResponseStatusException.class,()->OrderMoney.exact(new BigDecimal("-1.00")));
        assertThrows(ResponseStatusException.class,()->OrderMoney.exact(null));
    }
    @Test void rejectsSubtotalAndAggregateOverflow() {
        var max=new BigDecimal("99999999999999999.99");
        assertEquals(max,OrderMoney.exact(max));
        assertThrows(ResponseStatusException.class,()->OrderMoney.subtotal(max,2));
        assertThrows(ResponseStatusException.class,()->OrderMoney.add(max,new BigDecimal("0.01")));
    }
}
