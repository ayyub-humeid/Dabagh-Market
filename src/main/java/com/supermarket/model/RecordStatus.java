package com.supermarket.model;

import java.util.Locale;

public enum RecordStatus {
    ACTIVE, CANCELLED, DELETED;

    public String dbValue() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static RecordStatus fromDb(String value) {
        return valueOf(value.toUpperCase(Locale.ROOT));
    }
}
