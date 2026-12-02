package com.supermarket.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PurchasePayment(
        long id,
        long purchaseInvoiceId,
        BigDecimal amount,
        PaymentMethod method,
        Long accountId,
        LocalDateTime dateTime,
        String reference,
        String notes) {
}
