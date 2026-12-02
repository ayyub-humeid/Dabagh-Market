package com.supermarket.model;

import java.util.Locale;

public enum PaymentStatus {
    ACTIVE, CORRECTED;

    public String dbValue() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static PaymentStatus fromDb(String value) {
        return valueOf(value.toUpperCase(Locale.ROOT));
    }
}
