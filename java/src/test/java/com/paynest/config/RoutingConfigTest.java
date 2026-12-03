package com.paynest.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class RoutingConfigTest {

    private static ProviderPolicy policy(String name, String min, String ceiling, String... banks) {
        return new ProviderPolicy(name, Set.of(banks), new BigDecimal(min), new BigDecimal(ceiling));
    }

    private static RiskPolicy risk() {
        return new RiskPolicy(new BigDecimal("100.00"), new BigDecimal("200.00"), Duration.ofMinutes(5), 2, 3);
    }

    /** Pins the documented default policy: change a default threshold and this test goes red. */
    @Test
    void defaultsMatchTheDocumentedPolicy() {
        RoutingConfig config = RoutingConfig.defaults();

        ProviderPolicy a = config.getPolicy(RoutingConfig.PROVIDER_A);
        ProviderPolicy b = config.getPolicy(RoutingConfig.PROVIDER_B);
        assertEquals(new BigDecimal("0.01"), a.preferredMinimum());
        assertEquals(new BigDecimal("50000.00"), a.ceiling());
        assertEquals(new BigDecimal("1000.00"), b.preferredMinimum());
        assertEquals(new BigDecimal("5000000.00"), b.ceiling());
        assertTrue(a.supportsBank("CAPITEC") && !b.supportsBank("CAPITEC"));
        assertTrue(b.supportsBank("HSBC") && !a.supportsBank("HSBC"));
        assertEquals(List.of("PROVIDER_A", "PROVIDER_B"), config.getProviderPriority());
        assertEquals("PROVIDER_B", config.getFallbackProvider());

        RiskPolicy risk = config.getRiskPolicy();
        assertEquals(new BigDecimal("10000.00"), risk.mediumAmount());
        assertEquals(new BigDecimal("50000.00"), risk.highAmount());
        assertEquals(Duration.ofMinutes(10), risk.velocityWindow());
        assertEquals(3, risk.velocityMediumAttempts());
        assertEquals(5, risk.velocityHighAttempts());
    }

    @Test
    void unknownProviderLookupFailsLoudly() {
        assertThrows(IllegalArgumentException.class, () -> RoutingConfig.defaults().getPolicy("PROVIDER_Z"));
    }

    @Test
    void providerPriorityMustListEveryProviderExactlyOnce() {
        RoutingConfig.Builder missing = RoutingConfig.builder()
                .provider(policy("A", "1", "10", "FNB")).provider(policy("B", "1", "10", "FNB"))
                .providerPriority(List.of("A")).fallbackProvider("A").riskPolicy(risk());
        assertThrows(IllegalArgumentException.class, missing::build);

        RoutingConfig.Builder unknown = RoutingConfig.builder()
                .provider(policy("A", "1", "10", "FNB"))
                .providerPriority(List.of("A", "Z")).fallbackProvider("A").riskPolicy(risk());
        assertThrows(IllegalArgumentException.class, unknown::build);

        RoutingConfig.Builder duplicated = RoutingConfig.builder()
                .provider(policy("A", "1", "10", "FNB"))
                .providerPriority(List.of("A", "A")).fallbackProvider("A").riskPolicy(risk());
        assertThrows(IllegalArgumentException.class, duplicated::build);
    }

    @Test
    void theBuilderRefusesAnIncompleteOrInconsistentConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> RoutingConfig.builder().build());

        assertThrows(IllegalArgumentException.class, () -> RoutingConfig.builder()
                .provider(policy("A", "1", "10", "FNB")).providerPriority(List.of("A"))
                .fallbackProvider("NOPE").riskPolicy(risk()).build());
        assertThrows(IllegalArgumentException.class, () -> RoutingConfig.builder()
                .provider(policy("A", "1", "10", "FNB")).providerPriority(List.of("A"))
                .fallbackProvider("A").build());
        assertThrows(IllegalArgumentException.class, () -> RoutingConfig.builder()
                .provider(policy("A", "1", "10", "FNB")).provider(policy("A", "1", "10", "FNB")));
    }

    @Test
    void policyBoundsAreInclusiveAtBothEnds() {
        ProviderPolicy p = policy("A", "1000.00", "5000.00", "FNB");

        assertFalse(p.withinPreferredBand(new BigDecimal("999.99")));
        assertTrue(p.withinPreferredBand(new BigDecimal("1000.00")));
        assertTrue(p.withinPreferredBand(new BigDecimal("5000.00")));
        assertFalse(p.withinPreferredBand(new BigDecimal("5000.01")));
        assertTrue(p.withinCeiling(new BigDecimal("5000.00")));
        assertFalse(p.withinCeiling(new BigDecimal("5000.01")));
    }

    @Test
    void policyNormalisesAndValidatesItsInputs() {
        ProviderPolicy p = new ProviderPolicy("A", Set.of("fnb", " Absa "), BigDecimal.ONE, BigDecimal.TEN);
        assertTrue(p.supportsBank("FNB") && p.supportsBank("absa"));

        assertThrows(IllegalArgumentException.class, () -> new ProviderPolicy(" ", Set.of("FNB"), BigDecimal.ONE, BigDecimal.TEN));
        assertThrows(IllegalArgumentException.class, () -> new ProviderPolicy("A", Set.of(), BigDecimal.ONE, BigDecimal.TEN));
        assertThrows(IllegalArgumentException.class, () -> new ProviderPolicy("A", Set.of("FNB"), new BigDecimal("-1"), BigDecimal.TEN));
        assertThrows(IllegalArgumentException.class, () -> new ProviderPolicy("A", Set.of("FNB"), BigDecimal.TEN, BigDecimal.ONE));
    }

    @Test
    void riskPolicyValidatesItsOrdering() {
        BigDecimal medium = new BigDecimal("100.00");
        assertThrows(IllegalArgumentException.class,
                () -> new RiskPolicy(medium, medium, Duration.ofMinutes(1), 2, 3));
        assertThrows(IllegalArgumentException.class,
                () -> new RiskPolicy(medium, new BigDecimal("200.00"), Duration.ZERO, 2, 3));
        assertThrows(IllegalArgumentException.class,
                () -> new RiskPolicy(medium, new BigDecimal("200.00"), Duration.ofMinutes(1), 1, 3));
        assertThrows(IllegalArgumentException.class,
                () -> new RiskPolicy(medium, new BigDecimal("200.00"), Duration.ofMinutes(1), 3, 3));
    }
}
