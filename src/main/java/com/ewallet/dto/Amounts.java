package com.ewallet.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** How amounts of dong cross the API: whole numbers, never floating point. */
public final class Amounts {

    // Digits only, so 1.5, 1.0 and 1e3 are all refused. 17 digits is what the columns hold
    public static final String INPUT_PATTERN = "^[1-9][0-9]{0,16}$";
    public static final String INPUT_MESSAGE = "Amount must be a positive whole number of dong";

    private Amounts() {
    }

    public static String format(BigDecimal amount) {
        // VND has no minor unit. A stored fraction is a bug: fail rather than round money
        return amount.setScale(0, RoundingMode.UNNECESSARY).toPlainString();
    }
}
