package com.paynest.rules;

import com.paynest.config.ProviderPolicy;
import com.paynest.domain.Transaction;
import com.paynest.shared.RandFormat;

/**
 * PREFERENCE rule: matches when the amount is inside the provider's preferred band, from its
 * preferred minimum up to its ceiling. Both ends are INCLUSIVE. The numbers come from
 * {@link ProviderPolicy}, so moving a threshold is a configuration change.
 *
 * <p>This is how "small payments on expensive rails" is avoided: the expensive provider's preferred
 * minimum keeps small amounts out of its band.
 */
public class AmountRoutingRule extends AbstractRoutingRule {

    private final ProviderPolicy policy;

    public AmountRoutingRule(int priority, ProviderPolicy policy) {
        super("AMOUNT_RANGE", RuleRole.PREFERENCE, priority, policy.providerName());
        this.policy = policy;
    }

    @Override
    public boolean matches(Transaction transaction) {
        return policy.withinPreferredBand(transaction.getAmount());
    }

    @Override
    public String explain(Transaction transaction) {
        String amount = RandFormat.format(transaction.getAmount());
        String band = RandFormat.format(policy.preferredMinimum()) + " to " + RandFormat.format(policy.ceiling());
        if (matches(transaction)) {
            return amount + " is inside " + providerName() + "'s preferred range (" + band + ")";
        }
        if (!policy.withinCeiling(transaction.getAmount())) {
            return amount + " is above " + providerName() + "'s ceiling of " + RandFormat.format(policy.ceiling());
        }
        return amount + " is below " + providerName() + "'s preferred minimum of "
                + RandFormat.format(policy.preferredMinimum());
    }
}
