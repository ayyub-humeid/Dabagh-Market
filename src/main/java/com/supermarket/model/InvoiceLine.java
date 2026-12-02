package com.supermarket.model;

import java.math.BigDecimal;

public record InvoiceLine(
        long id,
        long invoiceId,
        long productId,
        String productName,
        BigDecimal quantity,
        String unit,
        BigDecimal unitPrice,
        BigDecimal lineTotal) {
}
