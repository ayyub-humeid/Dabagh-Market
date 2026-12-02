package com.supermarket.model;

import java.util.Locale;

public enum RefundSource {
    INVOICE, DEBT;

    public String dbValue() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static RefundSource fromDb(String value) {
        return valueOf(value.toUpperCase(Locale.ROOT));
    }
}
