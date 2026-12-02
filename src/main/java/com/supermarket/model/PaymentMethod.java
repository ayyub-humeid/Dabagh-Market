package com.supermarket.model;

import java.util.Locale;

public enum PaymentMethod {
    CASH, ELECTRONIC;

    public String dbValue() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static PaymentMethod fromDb(String value) {
        return valueOf(value.toUpperCase(Locale.ROOT));
    }
}
