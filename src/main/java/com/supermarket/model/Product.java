package com.supermarket.model;

import java.math.BigDecimal;

public record Product(
        long id,
        String barcode,
        String name,
        Long categoryId,
        BigDecimal purchasePrice,
        BigDecimal salePrice,
        BigDecimal quantity,
        String unit) {
}
