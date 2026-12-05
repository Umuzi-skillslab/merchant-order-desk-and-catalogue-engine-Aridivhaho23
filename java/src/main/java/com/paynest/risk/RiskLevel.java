package com.paynest.risk;

/**
 * Coarse risk label for a transaction, so downstream teams can prioritise reviews. The order of the
 * constants matters: LOW &lt; MEDIUM &lt; HIGH, so the highest of several signals is the label.
 */
public enum RiskLevel {
    LOW,
    MEDIUM,
    HIGH;

    /** The more severe of two levels. */
    public static RiskLevel max(RiskLevel a, RiskLevel b) {
        return a.compareTo(b) >= 0 ? a : b;
    }
}
