package com.supermarket.model;

import java.math.BigDecimal;

/** A recurring monthly expense, paid by the owner on dayOfMonth each month. */
public record MonthlyExpense(
        long id,
        String category,
        BigDecimal amount,
        int dayOfMonth,
        boolean active,
        String notes) {
}
