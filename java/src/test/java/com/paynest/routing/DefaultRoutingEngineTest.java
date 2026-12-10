package com.paynest.routing;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

import com.paynest.config.ProviderPolicy;
import com.paynest.config.RoutingConfig;
import com.paynest.domain.Transaction;
import com.paynest.providers.BasePaymentProvider;
import com.paynest.providers.PaymentProvider;
import com.paynest.rules.AmountRoutingRule;
import com.paynest.rules.BankSupportRule;
import com.paynest.rules.RoutingRule;
import com.paynest.rules.RoutingRules;

/**
 * Locks in the routing policy. Each test names the rule of the brief it protects: priority order,
 * conflict tie-break, fallback, unsupported bank, provider down, boundaries, and "a regression fails loudly".
 */
class DefaultRoutingEngineTest {

    private static final String A = RoutingConfig.PROVIDER_A;
    private static final String B = RoutingConfig.PROVIDER_B;

    /** A test-only provider, to prove new providers plug in without touching production code. */
    private static final class StubProvider extends BasePaymentProvider {
        StubProvider(ProviderPolicy policy) {
            super(policy);
        }
    }

    private final RoutingFixture fx = new RoutingFixture();

    // ------------------------------------------------------------ the three scenarios in the brief

    @Test
    void lowAmountGoesToTheCheaperProviderWithoutFallback() {
        RouteDecision decision = fx.engine.route(RoutingFixture.tx("250.00", "FNB"));

        assertSame(fx.providerA, decision.getSelectedProvider());
        assertFalse(decision.isFallbackUsed());
        assertEquals(List.of("BANK_SUPPORT:PROVIDER_A", "BANK_SUPPORT:PROVIDER_B",
                "AMOUNT_RANGE:PROVIDER_A", "AMOUNT_RANGE:PROVIDER_B"), decision.getAppliedRules());
    }

    @Test
    void unsupportedBankHasNoProviderNoFallbackAndNamesTheMissingSupport() {
        RouteDecision decision = fx.engine.route(RoutingFixture.tx("250.00", "ZZ_BANK"));

        assertNull(decision.getSelectedProvider());
        assertFalse(decision.hasSelectedProvider());
        assertFalse(decision.isFallbackUsed(), "an unsupported bank is not a fallback");
        assertTrue(decision.getReason().contains("ZZ_BANK"));
        assertTrue(decision.getReason().contains("PROVIDER_A does not support ZZ_BANK"));
        assertTrue(decision.getReason().contains("PROVIDER_B does not support ZZ_BANK"));
    }

    @Test
    void unsupportedBankStopsBeforePreferenceAndFallbackRulesEvenThoughFallbackRulesExist() {
        RouteDecision decision = fx.engine.route(RoutingFixture.tx("250.00", "ZZ_BANK"));

        // Only the eligibility rules ran: no amount rule and no FALLBACK rule was consulted.
        assertEquals(List.of("BANK_SUPPORT:PROVIDER_A", "BANK_SUPPORT:PROVIDER_B"), decision.getAppliedRules());
    }

    @Test
    void fallbackEngagesWhenTheBankIsSupportedButNoPrimaryQualifiesAndSaysWhy() {
        fx.providerA.setAvailable(false);

        RouteDecision decision = fx.engine.route(RoutingFixture.tx("250.00", "FNB"));

        assertSame(fx.providerB, decision.getSelectedProvider());
        assertTrue(decision.isFallbackUsed());
        assertTrue(decision.getReason().contains("no primary provider qualified"));
        assertTrue(decision.getReason().contains("PROVIDER_A is unavailable"));
        assertTrue(decision.getReason().contains("fallback engaged"));
        assertEquals("FALLBACK:PROVIDER_B", decision.getAppliedRules().get(decision.getAppliedRules().size() - 1));
    }

    // ------------------------------------------------------------ fallback honesty

    @Test
    void fallbackIsNotUsedWhileAPrimaryProviderQualifies() {
        RouteDecision decision = fx.engine.route(RoutingFixture.tx("75000.00", "FNB"));

        assertSame(fx.providerB, decision.getSelectedProvider(), "B is a PRIMARY choice for a large amount");
        assertFalse(decision.isFallbackUsed());
        assertFalse(decision.getAppliedRules().contains("FALLBACK:PROVIDER_B"));
    }

    @Test
    void fallbackWithEveryoneDownEngagesButFindsNoProvider() {
        fx.providerA.setAvailable(false);
        fx.providerB.setAvailable(false);

        RouteDecision decision = fx.engine.route(RoutingFixture.tx("250.00", "FNB"));

        assertNull(decision.getSelectedProvider());
        assertTrue(decision.isFallbackUsed(), "the fallback stage engaged, even though nothing could be chosen");
        assertTrue(decision.getReason().contains("no fallback provider could take it"));
        assertTrue(decision.getReason().contains("PROVIDER_B is unavailable"));
    }

    @Test
    void aSupportedBankNobodyCanTakeEngagesFallbackAndExplainsBothRefusals() {
        RouteDecision decision = fx.engine.route(RoutingFixture.tx("75000.00", "CAPITEC"));

        assertNull(decision.getSelectedProvider());
        assertTrue(decision.isFallbackUsed());
        assertTrue(decision.getReason().contains("R75000.00 is above PROVIDER_A's ceiling of R50000.00"));
        assertTrue(decision.getReason().contains("fallback PROVIDER_B does not support CAPITEC"));
    }

    @Test
    void withoutAnyFallbackRuleNothingIsEngagedAndTheReasonSaysSo() {
        List<RoutingRule> noFallback = new ArrayList<>(RoutingRules.fromConfig(fx.config));
        noFallback.removeIf(rule -> rule.name().startsWith("FALLBACK"));
        DefaultRoutingEngine engine = new DefaultRoutingEngine(noFallback, List.of(fx.providerA, fx.providerB), fx.config);
        fx.providerA.setAvailable(false);

        RouteDecision decision = engine.route(RoutingFixture.tx("250.00", "FNB"));

        assertNull(decision.getSelectedProvider());
        assertFalse(decision.isFallbackUsed(), "there was no fallback rule to engage");
        assertTrue(decision.getReason().contains("no fallback rule is configured"));
    }

    // ------------------------------------------------------------ priority and conflict policy

    @Test
    void whenBothQualifyTheDeclaredProviderPriorityBreaksTheTie() {
        RouteDecision decision = fx.engine.route(RoutingFixture.tx("18457.50", "FNB"));

        assertSame(fx.providerA, decision.getSelectedProvider());
        assertFalse(decision.isFallbackUsed());
        assertTrue(decision.getReason().contains("PROVIDER_A, PROVIDER_B both qualified"));
        assertTrue(decision.getReason().contains("listed before PROVIDER_B in providerPriority"));
    }

    @Test
    void reversingProviderPriorityChangesTheWinner() {
        RoutingConfig reversed = RoutingConfig.builder()
                .provider(fx.config.getPolicy(A)).provider(fx.config.getPolicy(B))
                .providerPriority(List.of(B, A)).fallbackProvider(B).riskPolicy(fx.config.getRiskPolicy()).build();
        RoutingFixture other = new RoutingFixture(reversed);

        RouteDecision decision = other.engine.route(RoutingFixture.tx("18457.50", "FNB"));

        assertSame(other.providerB, decision.getSelectedProvider());
    }

    @Test
    void aLowerRulePriorityNumberBeatsTheProviderPriorityList() {
        ProviderPolicy a = fx.config.getPolicy(A);
        ProviderPolicy b = fx.config.getPolicy(B);
        List<RoutingRule> rules = List.of(
                new BankSupportRule(10, a), new BankSupportRule(10, b),
                new AmountRoutingRule(30, a), new AmountRoutingRule(20, b)); // B's rule has the LOWER number
        DefaultRoutingEngine engine = new DefaultRoutingEngine(rules, List.of(fx.providerA, fx.providerB), fx.config);

        RouteDecision decision = engine.route(RoutingFixture.tx("18457.50", "FNB"));

        assertSame(fx.providerB, decision.getSelectedProvider(), "A is listed first, but B's rule runs first and wins");
        assertTrue(decision.getReason().contains("PROVIDER_B's rule priority 20 beats PROVIDER_A's 30 (lower number wins)"));
    }

    @Test
    void ifPriorityAndProviderPriorityAreBothEqualTheNameDecidesNotListOrder() {
        ProviderPolicy alpha = new ProviderPolicy("ALPHA", Set.of("FNB"), new BigDecimal("0.01"), new BigDecimal("1000.00"));
        ProviderPolicy beta = new ProviderPolicy("BETA", Set.of("FNB"), new BigDecimal("0.01"), new BigDecimal("1000.00"));
        List<RoutingRule> rules = List.of(
                new BankSupportRule(10, alpha), new BankSupportRule(10, beta),
                new AmountRoutingRule(20, alpha), new AmountRoutingRule(20, beta));
        // BETA is listed first; neither provider is in config.providerPriority.
        DefaultRoutingEngine engine = new DefaultRoutingEngine(rules,
                List.of(new StubProvider(beta), new StubProvider(alpha)), fx.config);

        RouteDecision decision = engine.route(RoutingFixture.tx("100.00", "FNB"));

        assertEquals("ALPHA", decision.getSelectedProviderName());
        assertTrue(decision.getReason().contains("wins alphabetically"));
    }

    @Test
    void rulesRunInPriorityOrderWhateverOrderTheyWereSuppliedIn() {
        List<RoutingRule> shuffled = new ArrayList<>(RoutingRules.fromConfig(fx.config));
        Collections.reverse(shuffled);
        DefaultRoutingEngine engine = new DefaultRoutingEngine(shuffled, List.of(fx.providerB, fx.providerA), fx.config);

        RouteDecision decision = engine.route(RoutingFixture.tx("250.00", "FNB"));

        assertEquals(List.of("BANK_SUPPORT:PROVIDER_A", "BANK_SUPPORT:PROVIDER_B",
                "AMOUNT_RANGE:PROVIDER_A", "AMOUNT_RANGE:PROVIDER_B"), decision.getAppliedRules());
        assertSame(fx.providerA, decision.getSelectedProvider());
    }

    @Test
    void theSameTransactionAlwaysGetsTheSameDecision() {
        Transaction transaction = RoutingFixture.tx("18457.50", "FNB");

        RouteDecision first = fx.engine.route(transaction);
        RouteDecision second = fx.engine.route(transaction);

        assertEquals(first.getReason(), second.getReason());
        assertEquals(first.getAppliedRules(), second.getAppliedRules());
        assertSame(first.getSelectedProvider(), second.getSelectedProvider());
    }

    @Test
    void aProviderIsNeverChosenWithoutARuleThatSaysWhy() {
        ProviderPolicy a = fx.config.getPolicy(A);
        ProviderPolicy b = fx.config.getPolicy(B);
        // Eligibility rules only: no preference rule and no fallback rule exist for anyone.
        DefaultRoutingEngine engine = new DefaultRoutingEngine(
                List.of(new BankSupportRule(10, a), new BankSupportRule(10, b)),
                List.of(fx.providerA, fx.providerB), fx.config);

        RouteDecision decision = engine.route(RoutingFixture.tx("250.00", "FNB"));

        assertNull(decision.getSelectedProvider(), "no silent first-in-list default");
        assertTrue(decision.getReason().contains("PROVIDER_A has no preference rule"));
    }

    // ------------------------------------------------------------ boundaries and "a threshold change goes red"

    @Test
    void theSmallPaymentThresholdIsInclusiveAtExactlyOneThousandRand() {
        RouteDecision justBelow = fx.engine.route(RoutingFixture.tx("999.99", "FNB"));
        RouteDecision exactly = fx.engine.route(RoutingFixture.tx("1000.00", "FNB"));

        assertFalse(justBelow.getReason().contains("both qualified"), "R999.99 is too small for Provider B's band");
        assertTrue(exactly.getReason().contains("both qualified"), "R1000.00 is inside Provider B's band");
    }

    @Test
    void providerACeilingIsInclusiveAndOneCentMoreMovesToProviderB() {
        assertSame(fx.providerA, fx.engine.route(RoutingFixture.tx("50000.00", "FNB")).getSelectedProvider());
        assertSame(fx.providerB, fx.engine.route(RoutingFixture.tx("50000.01", "FNB")).getSelectedProvider());
    }

    @Test
    void changingAThresholdInConfigurationChangesTheOutcome() {
        ProviderPolicy b = fx.config.getPolicy(B);
        ProviderPolicy cheaperB = new ProviderPolicy(B, b.supportedBanks(), new BigDecimal("200.00"), b.ceiling());
        RoutingConfig lowered = RoutingConfig.builder()
                .provider(fx.config.getPolicy(A)).provider(cheaperB)
                .providerPriority(fx.config.getProviderPriority()).fallbackProvider(B)
                .riskPolicy(fx.config.getRiskPolicy()).build();
        RoutingFixture other = new RoutingFixture(lowered);
        fx.providerA.setAvailable(false);
        other.providerA.setAvailable(false);

        RouteDecision withDefault = fx.engine.route(RoutingFixture.tx("250.00", "FNB"));
        RouteDecision withLowered = other.engine.route(RoutingFixture.tx("250.00", "FNB"));

        assertTrue(withDefault.isFallbackUsed(), "R250 is below B's R1000 minimum, so B is only a fallback");
        assertFalse(withLowered.isFallbackUsed(), "with a R200 minimum B qualifies as a primary provider");
        assertSame(other.providerB, withLowered.getSelectedProvider());
    }

    // ------------------------------------------------------------ extension: Provider C next month

    @Test
    void aNewProviderPlugsInThroughConfigurationAloneAndExistingRoutingIsUnchanged() {
        ProviderPolicy c = new ProviderPolicy("PROVIDER_C", Set.of("DISCOVERY_BANK"),
                new BigDecimal("0.01"), new BigDecimal("10000.00"));
        RoutingConfig withC = RoutingConfig.builder()
                .provider(fx.config.getPolicy(A)).provider(fx.config.getPolicy(B)).provider(c)
                .providerPriority(List.of(A, B, "PROVIDER_C")).fallbackProvider(B)
                .riskPolicy(fx.config.getRiskPolicy()).build();
        StubProvider providerC = new StubProvider(c);
        DefaultRoutingEngine engine = new DefaultRoutingEngine(RoutingRules.fromConfig(withC),
                List.of(fx.providerA, fx.providerB, providerC), withC);

        // The new provider takes its own bank...
        RouteDecision discovery = engine.route(RoutingFixture.tx("500.00", "DISCOVERY_BANK"));
        assertSame(providerC, discovery.getSelectedProvider());
        // ...and nothing that used to route has changed.
        assertSame(fx.providerA, engine.route(RoutingFixture.tx("250.00", "FNB")).getSelectedProvider());
        assertSame(fx.providerB, engine.route(RoutingFixture.tx("75000.00", "FNB")).getSelectedProvider());
        assertTrue(engine.route(RoutingFixture.tx("250.00", "ZZ_BANK")).getAppliedRules()
                .contains("BANK_SUPPORT:PROVIDER_C"), "the new provider's rules are part of the audit trail");
    }

    // ------------------------------------------------------------ construction is strict

    @Test
    void aProviderWithAnAmountRuleButNoBankSupportRuleIsRejectedFailClosed() {
        ProviderPolicy a = fx.config.getPolicy(A);
        List<RoutingRule> incompleteRules = List.of(new AmountRoutingRule(20, a));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> new DefaultRoutingEngine(incompleteRules, List.of(fx.providerA), fx.config));

        assertTrue(error.getMessage().contains("missing a required bank-support eligibility rule"));
    }

    @Test
    void theEngineRefusesMisconfiguration() {
        ProviderPolicy a = fx.config.getPolicy(A);
        List<PaymentProvider> onlyB = List.of(fx.providerB);

        assertThrows(IllegalArgumentException.class,
                () -> new DefaultRoutingEngine(List.of(new BankSupportRule(10, a)), onlyB, fx.config),
                "a rule for a provider the engine does not have");
        assertThrows(IllegalArgumentException.class,
                () -> new DefaultRoutingEngine(List.of(), List.of(), fx.config), "no providers");
        assertThrows(IllegalArgumentException.class,
                () -> new DefaultRoutingEngine(List.of(), List.of(fx.providerA, fx.providerA), fx.config), "duplicate provider");
        assertThrows(IllegalArgumentException.class,
                () -> new DefaultRoutingEngine(List.of(new BankSupportRule(10, a), new BankSupportRule(11, a)),
                        List.of(fx.providerA), fx.config), "two rules with the same name");
        assertThrows(NullPointerException.class, () -> fx.engine.route(null));
    }

    // ------------------------------------------------------------ the traces printed in the design note

    @Test
    void theDocumentedExampleTracesAreReproducedExactly() {
        assertEquals("PROVIDER_A selected as primary provider: PROVIDER_A supports FNB; "
                        + "R250.00 is inside PROVIDER_A's preferred range (R0.01 to R50000.00)",
                fx.engine.route(RoutingFixture.tx("250.00", "FNB")).getReason());

        assertEquals("Unsupported bank ZZ_BANK: no provider supports it "
                        + "(PROVIDER_A does not support ZZ_BANK; PROVIDER_B does not support ZZ_BANK)",
                fx.engine.route(RoutingFixture.tx("250.00", "ZZ_BANK")).getReason());

        fx.providerA.setAvailable(false);
        assertEquals("Bank FNB is supported by PROVIDER_A, PROVIDER_B but no primary provider qualified "
                        + "(PROVIDER_A is unavailable; R250.00 is below PROVIDER_B's preferred minimum of R1000.00); "
                        + "fallback engaged: PROVIDER_B is the designated fallback and can take R250.00 for FNB",
                fx.engine.route(RoutingFixture.tx("250.00", "FNB")).getReason());
    }
}
