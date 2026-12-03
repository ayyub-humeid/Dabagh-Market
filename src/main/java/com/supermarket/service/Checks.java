package com.supermarket.service;

import java.math.BigDecimal;

/** Rules shared by the services. */
final class Checks {

    private static final BigDecimal MAX_MONEY = new BigDecimal("1000000");

    private Checks() {
    }

    /** An amount of money: positive (or zero when allowed), within limits, whole agorot. */
    static void money(BigDecimal amount, boolean zeroAllowed, String message) {
        if (amount == null || amount.signum() < 0 || amount.signum() == 0 && !zeroAllowed
                || amount.compareTo(MAX_MONEY) > 0 || amount.stripTrailingZeros().scale() > 2) {
            throw new BusinessException(message);
        }
    }

    static String optional(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}
