package com.paynest.config;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * ALL routing and risk policy lives here, as typed, immutable values. Rules, providers and the
 * risk evaluator read from this object, so changing a threshold is a one-line change in
 * {@link #defaults()} and no number is hidden inside a rule.
 *
 * <p>The skeleton's mutable {@code Map<String, Double>} of thresholds was replaced by named
 * {@code BigDecimal} fields so every threshold has a meaning and exact comparisons.
 *
 * <p>Adding a provider next month means adding one {@link ProviderPolicy} (and listing it in
 * {@link Builder#providerPriority}); the engine and the rule classes do not change.
 */
public final class RoutingConfig {

    public static final String PROVIDER_A = "PROVIDER_A";
    public static final String PROVIDER_B = "PROVIDER_B";

    private final Map<String, ProviderPolicy> policies;
    private final List<String> providerPriority;
    private final String fallbackProvider;
    private final RiskPolicy riskPolicy;

    private RoutingConfig(Map<String, ProviderPolicy> policies, List<String> providerPriority,
                          String fallbackProvider, RiskPolicy riskPolicy) {
        this.policies = Collections.unmodifiableMap(new LinkedHashMap<>(policies));
        this.providerPriority = List.copyOf(providerPriority);
        this.fallbackProvider = fallbackProvider;
        this.riskPolicy = riskPolicy;
    }

    /** All provider policies, in the order they were added. */
    public Collection<ProviderPolicy> getPolicies() {
        return policies.values();
    }

    public ProviderPolicy getPolicy(String providerName) {
        ProviderPolicy policy = policies.get(providerName);
        if (policy == null) {
            throw new IllegalArgumentException("No policy configured for provider " + providerName);
        }
        return policy;
    }

    /**
     * Cheapest first. This is the declared tie-break: when two providers qualify equally, the one
     * listed earlier wins. Every provider appears exactly once.
     */
    public List<String> getProviderPriority() {
        return providerPriority;
    }

    /** The provider used when no primary provider qualifies. */
    public String getFallbackProvider() {
        return fallbackProvider;
    }

    public RiskPolicy getRiskPolicy() {
        return riskPolicy;
    }

    public static Builder builder() {
        return new Builder();
    }

    /**
     * The demonstration policy. Pricing and coverage are assumptions for the simulation:
     * <ul>
     *   <li>PROVIDER_A: low-fee domestic rail. Covers FNB, ABSA, STANDARD_BANK, NEDBANK and CAPITEC.
     *       Takes anything up to R50000.00.</li>
     *   <li>PROVIDER_B: higher-fee rail with wider coverage (adds INVESTEC and HSBC, but not
     *       CAPITEC). Takes up to R5000000.00 and is preferred from R1000.00 upwards, so small
     *       payments do not pay its fees unless the cheaper rail is unavailable.</li>
     * </ul>
     */
    public static RoutingConfig defaults() {
        return builder()
                .provider(new ProviderPolicy(PROVIDER_A,
                        Set.of("FNB", "ABSA", "STANDARD_BANK", "NEDBANK", "CAPITEC"),
                        new BigDecimal("0.01"), new BigDecimal("50000.00")))
                .provider(new ProviderPolicy(PROVIDER_B,
                        Set.of("FNB", "ABSA", "STANDARD_BANK", "NEDBANK", "INVESTEC", "HSBC"),
                        new BigDecimal("1000.00"), new BigDecimal("5000000.00")))
                .providerPriority(List.of(PROVIDER_A, PROVIDER_B))
                .fallbackProvider(PROVIDER_B)
                // MEDIUM from R10000.00, HIGH from R50000.00; 3 attempts in 10 minutes is MEDIUM, 5 is HIGH.
                .riskPolicy(new RiskPolicy(new BigDecimal("10000.00"), new BigDecimal("50000.00"),
                        Duration.ofMinutes(10), 3, 5))
                .build();
    }

    /** Collects the values and refuses to build an inconsistent configuration. */
    public static final class Builder {
        private final Map<String, ProviderPolicy> policies = new LinkedHashMap<>();
        private List<String> providerPriority;
        private String fallbackProvider;
        private RiskPolicy riskPolicy;

        public Builder provider(ProviderPolicy policy) {
            if (policy == null) {
                throw new IllegalArgumentException("Provider policy is required");
            }
            if (policies.putIfAbsent(policy.providerName(), policy) != null) {
                throw new IllegalArgumentException("Provider configured twice: " + policy.providerName());
            }
            return this;
        }

        public Builder providerPriority(List<String> providerPriority) {
            this.providerPriority = providerPriority == null ? null : new ArrayList<>(providerPriority);
            return this;
        }

        public Builder fallbackProvider(String fallbackProvider) {
            this.fallbackProvider = fallbackProvider;
            return this;
        }

        public Builder riskPolicy(RiskPolicy riskPolicy) {
            this.riskPolicy = riskPolicy;
            return this;
        }

        public RoutingConfig build() {
            if (policies.isEmpty()) {
                throw new IllegalArgumentException("At least one provider must be configured");
            }
            if (providerPriority == null) {
                throw new IllegalArgumentException("providerPriority is required (it is the declared tie-break)");
            }
            Set<String> listed = new LinkedHashSet<>(providerPriority);
            if (listed.size() != providerPriority.size()) {
                throw new IllegalArgumentException("providerPriority lists a provider more than once");
            }
            if (!listed.equals(policies.keySet())) {
                Set<String> missing = new LinkedHashSet<>(policies.keySet());
                missing.removeAll(listed);
                Set<String> unknown = new LinkedHashSet<>(listed);
                unknown.removeAll(policies.keySet());
                throw new IllegalArgumentException("providerPriority must list every provider exactly once"
                        + " (missing: " + missing + ", unknown: " + unknown + ")");
            }
            if (fallbackProvider == null || !policies.containsKey(fallbackProvider)) {
                throw new IllegalArgumentException("fallbackProvider must be one of the configured providers");
            }
            if (riskPolicy == null) {
                throw new IllegalArgumentException("riskPolicy is required");
            }
            return new RoutingConfig(policies, providerPriority, fallbackProvider, riskPolicy);
        }
    }
}
