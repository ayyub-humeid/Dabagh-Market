package com.supermarket.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * A tab on the sales screen: a basket being filled for a buyer, persisted between runs.
 * targetInvoiceId points at the pending invoice this tab continues, or is null for a new basket.
 */
public record SalesDraft(
        long id,
        Long customerId,
        BigDecimal cash,
        BigDecimal electronic,
        Long accountId,
        String paymentMethod,
        boolean creditMode,
        Long targetInvoiceId,
        int tabOrder,
        LocalDateTime createdAt,
        List<InvoiceLine> lines) {
}
