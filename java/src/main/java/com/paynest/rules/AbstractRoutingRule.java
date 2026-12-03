package com.paynest.rules;

import java.util.Objects;

/**
 * Shared wiring for rules: the identity (name, provider, role) and the priority. Subclasses write
 * only their own predicate ({@code matches}) and its explanation.
 */
public abstract class AbstractRoutingRule implements RoutingRule {

    private final String name;
    private final RuleRole role;
    private final int priority;
    private final String providerName;

    /**
     * @param ruleType     short label such as "BANK_SUPPORT"; the full name is {@code ruleType:provider}
     * @param role         the stage this rule belongs to
     * @param priority     lower runs first and wins conflicts
     * @param providerName the provider this rule speaks for
     */
    protected AbstractRoutingRule(String ruleType, RuleRole role, int priority, String providerName) {
        if (providerName == null || providerName.isBlank()) {
            throw new IllegalArgumentException("A rule must name its provider");
        }
        this.name = ruleType + ":" + providerName;
        this.role = Objects.requireNonNull(role, "role is required");
        this.priority = priority;
        this.providerName = providerName;
    }

    @Override
    public int priority() {
        return priority;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public String providerName() {
        return providerName;
    }

    @Override
    public RuleRole role() {
        return role;
    }
}
