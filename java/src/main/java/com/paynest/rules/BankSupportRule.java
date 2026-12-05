package com.paynest.rules;

import com.paynest.config.ProviderPolicy;
import com.paynest.domain.Transaction;

/**
 * ELIGIBILITY rule: matches when the provider can settle with the transaction's bank. The
 * allow-list comes from {@link ProviderPolicy#supportedBanks()}; nothing is hard-coded here.
 */
public class BankSupportRule extends AbstractRoutingRule {

    private final ProviderPolicy policy;

    public BankSupportRule(int priority, ProviderPolicy policy) {
        super("BANK_SUPPORT", RuleRole.ELIGIBILITY, priority, policy.providerName());
        this.policy = policy;
    }

    @Override
    public boolean matches(Transaction transaction) {
        return policy.supportsBank(transaction.getBank());
    }

    @Override
    public String explain(Transaction transaction) {
        return providerName() + (matches(transaction) ? " supports " : " does not support ")
                + transaction.getBank();
    }
}
