package com.supermarket.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record Refund(
        long id,
        RefundSource sourceType,
        long sourceId,
        Long customerId,
        BigDecimal amount,
        PaymentMethod method,
        Long accountId,
        LocalDateTime dateTime,
        String reference,
        String notes) {
}
