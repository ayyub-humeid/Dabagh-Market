package com.supermarket.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record DebtPayment(
        long id,
        long customerId,
        Long debtId,
        BigDecimal amount,
        PaymentMethod method,
        Long accountId,
        LocalDateTime dateTime,
        String reference,
        String notes,
        PaymentStatus status) {
}
