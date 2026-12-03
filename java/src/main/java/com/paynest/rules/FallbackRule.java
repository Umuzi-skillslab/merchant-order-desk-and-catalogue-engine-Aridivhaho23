package com.paynest.rules;

import com.paynest.config.ProviderPolicy;
import com.paynest.domain.Transaction;
import com.paynest.shared.RandFormat;

/**
 * FALLBACK rule: matches when this provider, as the designated last resort, CAN take the
 * transaction: it supports the bank and the amount is within its ceiling. It ignores the preferred
 * minimum on purpose: a fallback is allowed to be the more expensive rail.
 *
 * <p>The engine only asks this rule after the bank was found to be supported and no primary provider
 * qualified. The rule itself only answers "can this provider take it?".
 */
public class FallbackRule extends AbstractRoutingRule {

    private final ProviderPolicy policy;

    public FallbackRule(int priority, ProviderPolicy policy) {
        super("FALLBACK", RuleRole.FALLBACK, priority, policy.providerName());
        this.policy = policy;
    }

    @Override
    public boolean matches(Transaction transaction) {
        return policy.supportsBank(transaction.getBank()) && policy.withinCeiling(transaction.getAmount());
    }

    @Override
    public String explain(Transaction transaction) {
        if (matches(transaction)) {
            return providerName() + " is the designated fallback and can take "
                    + RandFormat.format(transaction.getAmount()) + " for " + transaction.getBank();
        }
        if (!policy.supportsBank(transaction.getBank())) {
            return "fallback " + providerName() + " does not support " + transaction.getBank();
        }
        return "fallback " + providerName() + " cannot take " + RandFormat.format(transaction.getAmount())
                + " (ceiling " + RandFormat.format(policy.ceiling()) + ")";
    }
}
