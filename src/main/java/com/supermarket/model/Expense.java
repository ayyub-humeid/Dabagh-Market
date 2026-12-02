package com.supermarket.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record Expense(
        long id,
        BigDecimal amount,
        String category,
        LocalDateTime dateTime,
        String notes) {
}
