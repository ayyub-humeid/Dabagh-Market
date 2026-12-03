package com.supermarket.util;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Conversions between Java values and their SQLite form. Extra decimals are rejected, never rounded. */
public final class DbValues {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private DbValues() {
    }

    public static long toAgorot(BigDecimal amount) {
        return amount.movePointRight(2).longValueExact();
    }

    public static BigDecimal fromAgorot(long agorot) {
        return BigDecimal.valueOf(agorot, 2);
    }

    public static long toMilli(BigDecimal quantity) {
        return quantity.movePointRight(3).longValueExact();
    }

    public static BigDecimal fromMilli(long milli) {
        return BigDecimal.valueOf(milli, 3);
    }

    public static String toText(LocalDateTime dateTime) {
        return dateTime.format(DATE_TIME);
    }

    public static LocalDateTime toDateTime(String text) {
        return LocalDateTime.parse(text, DATE_TIME);
    }

    public static String formatPrice(BigDecimal price) {
        return price == null ? "0" : price.setScale(2).toPlainString();
    }

    public static String formatQuantity(BigDecimal quantity) {
        if (quantity == null || quantity.signum() == 0) {
            return "—";
        }
        return quantity.stripTrailingZeros().toPlainString();
    }
}
