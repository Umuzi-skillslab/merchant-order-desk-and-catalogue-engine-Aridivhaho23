package com.paynest.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.paynest.config.ProviderPolicy;
import com.paynest.config.RoutingConfig;
import com.paynest.routing.RoutingFixture;

class RoutingRulesTest {

    private final RoutingConfig config = RoutingConfig.defaults();
    private final ProviderPolicy a = config.getPolicy(RoutingConfig.PROVIDER_A);
    private final ProviderPolicy b = config.getPolicy(RoutingConfig.PROVIDER_B);

    @Test
    void bankSupportMatchesOnlyBanksInTheProvidersAllowList() {
        BankSupportRule rule = new BankSupportRule(RulePriority.ELIGIBILITY, a);

        assertTrue(rule.matches(RoutingFixture.tx("100.00", "FNB")));
        assertTrue(rule.matches(RoutingFixture.tx("100.00", "fnb")), "bank ids are case-insensitive");
        assertTrue(rule.matches(RoutingFixture.tx("100.00", "CAPITEC")));
        assertFalse(rule.matches(RoutingFixture.tx("100.00", "HSBC")));
        assertFalse(rule.matches(RoutingFixture.tx("100.00", "ZZ_BANK")));
    }

    @Test
    void bankSupportExplainsTheMissingSupportByName() {
        BankSupportRule rule = new BankSupportRule(RulePriority.ELIGIBILITY, a);

        assertEquals("PROVIDER_A supports FNB", rule.explain(RoutingFixture.tx("100.00", "FNB")));
        assertEquals("PROVIDER_A does not support HSBC", rule.explain(RoutingFixture.tx("100.00", "HSBC")));
    }

    @Test
    void amountRuleBoundariesAreInclusiveAtTheEdgesOfTheBand() {
        AmountRoutingRule ruleA = new AmountRoutingRule(RulePriority.PREFERENCE, a);
        AmountRoutingRule ruleB = new AmountRoutingRule(RulePriority.PREFERENCE, b);

        // Provider A: R0.01 up to and including R50000.00.
        assertTrue(ruleA.matches(RoutingFixture.tx("0.01", "FNB")));
        assertTrue(ruleA.matches(RoutingFixture.tx("50000.00", "FNB")));
        assertFalse(ruleA.matches(RoutingFixture.tx("50000.01", "FNB")));

        // Provider B: from exactly R1000.00 upwards, so small payments stay off the expensive rail.
        assertFalse(ruleB.matches(RoutingFixture.tx("999.99", "FNB")));
        assertTrue(ruleB.matches(RoutingFixture.tx("1000.00", "FNB")));
        assertTrue(ruleB.matches(RoutingFixture.tx("5000000.00", "FNB")));
        assertFalse(ruleB.matches(RoutingFixture.tx("5000000.01", "FNB")));
    }

    @Test
    void amountRuleSaysWhyItDidNotMatch() {
        AmountRoutingRule ruleA = new AmountRoutingRule(RulePriority.PREFERENCE, a);
        AmountRoutingRule ruleB = new AmountRoutingRule(RulePriority.PREFERENCE, b);

        assertEquals("R75000.00 is above PROVIDER_A's ceiling of R50000.00", ruleA.explain(RoutingFixture.tx("75000.00", "FNB")));
        assertEquals("R250.00 is below PROVIDER_B's preferred minimum of R1000.00", ruleB.explain(RoutingFixture.tx("250.00", "FNB")));
        assertEquals("R250.00 is inside PROVIDER_A's preferred range (R0.01 to R50000.00)", ruleA.explain(RoutingFixture.tx("250.00", "FNB")));
    }

    @Test
    void fallbackRuleNeedsBankSupportAndRoomUnderTheCeilingButIgnoresThePreferredMinimum() {
        FallbackRule rule = new FallbackRule(RulePriority.FALLBACK, b);

        assertTrue(rule.matches(RoutingFixture.tx("250.00", "FNB")), "a fallback may take small amounts");
        assertFalse(rule.matches(RoutingFixture.tx("250.00", "CAPITEC")), "B does not support Capitec");
        assertTrue(rule.matches(RoutingFixture.tx("5000000.00", "FNB")));
        assertFalse(rule.matches(RoutingFixture.tx("5000000.01", "FNB")));
        assertEquals("fallback PROVIDER_B does not support CAPITEC", rule.explain(RoutingFixture.tx("250.00", "CAPITEC")));
    }

    @Test
    void rulesCarryTheirIdentityPriorityAndRole() {
        BankSupportRule bank = new BankSupportRule(7, a);

        assertEquals("BANK_SUPPORT:PROVIDER_A", bank.name());
        assertEquals("PROVIDER_A", bank.providerName());
        assertEquals(7, bank.priority());
        assertEquals(RuleRole.ELIGIBILITY, bank.role());
        assertEquals(RuleRole.PREFERENCE, new AmountRoutingRule(1, a).role());
        assertEquals(RuleRole.FALLBACK, new FallbackRule(1, b).role());
    }

    @Test
    void theStandardRuleSetIsBuiltFromConfigurationForEveryProvider() {
        List<RoutingRule> rules = RoutingRules.fromConfig(config);

        List<String> names = rules.stream().map(RoutingRule::name).toList();
        assertEquals(List.of("BANK_SUPPORT:PROVIDER_A", "AMOUNT_RANGE:PROVIDER_A",
                "BANK_SUPPORT:PROVIDER_B", "AMOUNT_RANGE:PROVIDER_B", "FALLBACK:PROVIDER_B"), names);
        // Stage priorities: eligibility first, then preference, then fallback (lower runs first).
        assertTrue(RulePriority.ELIGIBILITY < RulePriority.PREFERENCE && RulePriority.PREFERENCE < RulePriority.FALLBACK);
    }
}
