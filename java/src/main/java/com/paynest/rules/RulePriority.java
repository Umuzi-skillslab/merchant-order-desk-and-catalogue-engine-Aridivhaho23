package com.paynest.rules;

/**
 * The priority numbers used when rules are built from configuration. Lower runs first and wins.
 * They are spaced out so a new kind of rule can be slotted between existing ones without renumbering.
 */
public final class RulePriority {

    /** Eligibility (bank support) rules. */
    public static final int ELIGIBILITY = 10;

    /** Preference (amount) rules. */
    public static final int PREFERENCE = 20;

    /** Fallback rules run last. */
    public static final int FALLBACK = 90;

    private RulePriority() {
    }
}
