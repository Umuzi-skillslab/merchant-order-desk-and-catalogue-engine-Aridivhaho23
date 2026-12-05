package com.paynest.rules;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.paynest.config.ProviderPolicy;
import com.paynest.config.RoutingConfig;

/**
 * Builds the standard rule set from configuration: for EVERY configured provider one bank-support
 * rule and one amount rule, plus one fallback rule for the configured fallback provider.
 *
 * <p>This is the plug-in point for a new provider: add its {@link ProviderPolicy} to the config and
 * its rules appear here automatically. No rule class and no engine code changes.
 */
public final class RoutingRules {

    private RoutingRules() {
    }

    public static List<RoutingRule> fromConfig(RoutingConfig config) {
        List<RoutingRule> rules = new ArrayList<>();
        for (String providerName : config.getProviderPriority()) {
            ProviderPolicy policy = config.getPolicy(providerName);
            rules.add(new BankSupportRule(RulePriority.ELIGIBILITY, policy));
            rules.add(new AmountRoutingRule(RulePriority.PREFERENCE, policy));
        }
        rules.add(new FallbackRule(RulePriority.FALLBACK, config.getPolicy(config.getFallbackProvider())));
        return Collections.unmodifiableList(rules);
    }
}
