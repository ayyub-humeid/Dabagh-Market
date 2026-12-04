package com.supermarket.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record Expense(
        long id,
        BigDecimal amount,
        String category,
        LocalDateTime dateTime,
        String notes,
        /** null when this expense was entered directly; the template id if it came from a monthly recurrence. */
        Long monthlyTemplateId) {
}
