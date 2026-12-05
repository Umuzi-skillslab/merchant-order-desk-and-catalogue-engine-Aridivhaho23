package com.paynest.shared;

import java.util.Locale;

/**
 * Bank identifiers are compared case-insensitively and without surrounding spaces, so "fnb",
 * " FNB " and "FNB" are the same bank. This is the one place that rule is written down.
 */
public final class BankIds {

    private BankIds() {
    }

    /** @return the identifier trimmed and upper-cased (never null) */
    public static String normalise(String bank) {
        if (bank == null || bank.isBlank()) {
            throw new IllegalArgumentException("Bank identifier must not be blank");
        }
        return bank.trim().toUpperCase(Locale.ROOT);
    }
}
