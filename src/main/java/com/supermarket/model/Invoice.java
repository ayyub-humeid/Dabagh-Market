package com.supermarket.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record Invoice(
        long id,
        long invoiceNumber,
        LocalDateTime dateTime,
        Long customerId,
        BigDecimal total,
        BigDecimal paid,
        BigDecimal remaining,
        RecordStatus status,
        String notes,
        List<InvoiceLine> lines,
        List<InvoicePayment> payments) {
}
