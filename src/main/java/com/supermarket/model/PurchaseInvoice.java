package com.supermarket.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record PurchaseInvoice(
        long id,
        long invoiceNumber,
        long supplierId,
        LocalDateTime dateTime,
        BigDecimal total,
        BigDecimal paid,
        BigDecimal remaining,
        String notes,
        List<PurchaseLine> lines,
        List<PurchasePayment> payments) {
}
