package com.supermarket.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record Debt(
        long id,
        long customerId,
        Long invoiceId,
        BigDecimal amount,
        LocalDateTime dateTime,
        String description,
        RecordStatus status) {
}
