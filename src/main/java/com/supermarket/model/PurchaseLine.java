package com.supermarket.model;

import java.math.BigDecimal;

public record PurchaseLine(
        long id,
        long purchaseInvoiceId,
        long productId,
        String productName,
        BigDecimal quantity,
        String unit,
        BigDecimal unitPrice,
        BigDecimal lineTotal) {
}
