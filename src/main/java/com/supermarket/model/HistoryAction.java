package com.supermarket.model;

import java.util.Locale;

public enum HistoryAction {
    EDIT, CANCEL, DELETE, CORRECT;

    public String dbValue() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static HistoryAction fromDb(String value) {
        return valueOf(value.toUpperCase(Locale.ROOT));
    }
}
