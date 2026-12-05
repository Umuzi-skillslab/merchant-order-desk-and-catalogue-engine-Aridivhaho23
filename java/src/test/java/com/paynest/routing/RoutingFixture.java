package com.paynest.routing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.paynest.config.RoutingConfig;
import com.paynest.domain.Transaction;
import com.paynest.providers.ProviderA;
import com.paynest.providers.ProviderB;
import com.paynest.rules.RoutingRules;

/** Shared test wiring: the default policy, both providers, and an engine built from configuration. */
public final class RoutingFixture {

    public static final Instant NOW = Instant.parse("2026-11-27T10:00:00Z");

    public final RoutingConfig config;
    public final ProviderA providerA;
    public final ProviderB providerB;
    public final DefaultRoutingEngine engine;

    public RoutingFixture() {
        this(RoutingConfig.defaults());
    }

    public RoutingFixture(RoutingConfig config) {
        this.config = config;
        this.providerA = new ProviderA(config);
        this.providerB = new ProviderB(config);
        this.engine = new DefaultRoutingEngine(RoutingRules.fromConfig(config), List.of(providerA, providerB), config);
    }

    public static Transaction tx(String amount, String bank) {
        return new Transaction(new BigDecimal(amount), bank, NOW);
    }
}
