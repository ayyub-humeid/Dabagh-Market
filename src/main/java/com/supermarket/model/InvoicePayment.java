package com.supermarket.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record InvoicePayment(
        long id,
        long invoiceId,
        BigDecimal amount,
        PaymentMethod method,
        Long accountId,
        LocalDateTime dateTime,
        String reference,
        String notes,
        PaymentStatus status) {
}
