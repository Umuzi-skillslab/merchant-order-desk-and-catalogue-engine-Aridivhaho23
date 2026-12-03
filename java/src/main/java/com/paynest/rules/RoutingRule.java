package com.paynest.rules;

import com.paynest.domain.Transaction;

/**
 * A rule speaks for ONE provider: {@link #matches} answers "does this rule support routing this
 * transaction to {@link #providerName()}?".
 *
 * <p>PRIORITY: a LOWER number runs first and wins conflicts. Priority orders rules inside their
 * stage (see {@link RuleRole}); two rules with the same priority are ordered by name, so the order
 * is always total and repeatable.
 */
public interface RoutingRule {

    /** @return true if this rule supports sending the transaction to its provider */
    boolean matches(Transaction transaction);

    /** Lower numbers run first and win conflicts. */
    int priority();

    /** Stable identifier written to the audit trail, e.g. "BANK_SUPPORT:PROVIDER_A". */
    String name();

    /** The provider this rule speaks for. */
    String providerName();

    /** Which stage of the decision this rule belongs to. */
    RuleRole role();

    /** A readable sentence describing how the rule saw THIS transaction (used in decision reasons). */
    String explain(Transaction transaction);
}
