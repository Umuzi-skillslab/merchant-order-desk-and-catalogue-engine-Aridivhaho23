package com.paynest.routing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.paynest.config.RoutingConfig;
import com.paynest.domain.Transaction;
import com.paynest.providers.ProviderA;
import com.paynest.providers.ProviderB;
import com.paynest.providers.ProviderDeclinedException;
import com.paynest.rules.AmountRoutingRule;
import com.paynest.rules.BankSupportRule;
import com.paynest.rules.FallbackRule;
import com.paynest.rules.RoutingRule;

class RoutingPolicyTest {
    private RoutingConfig config; private ProviderA providerA; private ProviderB providerB; private DefaultRoutingEngine engine;
    @BeforeEach void setUp(){
        config=RoutingConfig.demoDefaults(); providerA=new ProviderA(); providerB=new ProviderB();
        engine=new DefaultRoutingEngine(List.of(
                new BankSupportRule(10,"ProviderA",config),new BankSupportRule(10,"ProviderB",config),
                new AmountRoutingRule(20,"ProviderA",config),new AmountRoutingRule(20,"ProviderB",config),
                new FallbackRule(100,config)),List.of(providerA,providerB),config);
    }
    private Transaction tx(String amount,String bank){return new Transaction(new BigDecimal(amount),bank,Instant.parse("2026-11-27T10:00:00Z"));}
    @Test void lowAmountUsesProviderA(){
        RouteDecision d=engine.route(tx("250.00","ABSA"));
        assertSame(providerA,d.getSelectedProvider()); assertFalse(d.isFallbackUsed());
        assertTrue(d.getAppliedRules().stream().anyMatch(s->s.startsWith("AMOUNT_PROVIDERA=MATCH")));
    }
    @Test void highAmountUsesProviderB(){
        assertSame(providerB,engine.route(tx("2500.00","FNB")).getSelectedProvider());
    }
    @Test void exactAmountBoundariesAreDeterministic(){
        assertSame(providerA,engine.route(tx("1000.00","ABSA")).getSelectedProvider());
        assertSame(providerB,engine.route(tx("1000.01","ABSA")).getSelectedProvider());
    }
    @Test void unsupportedBankNeverUsesFallback(){
        RouteDecision d=engine.route(tx("250.00","UNSUPPORTED_BANK"));
        assertNull(d.getSelectedProvider()); assertFalse(d.isFallbackUsed());
        assertTrue(d.getReason().contains("UNSUPPORTED_BANK"));
    }
    @Test void supportedBankWithNoPrimaryAmountMatchUsesFallback(){
        RouteDecision d=engine.route(tx("2500.00","NEDBANK"));
        assertSame(providerA,d.getSelectedProvider()); assertTrue(d.isFallbackUsed());
        assertTrue(d.getReason().contains("Fallback engaged"));
    }
    @Test void unavailablePrimaryFallsBackWhenFallbackProviderAvailable(){
        providerB.setAvailable(false);
        // Standard Bank's high-value primary is Provider B, so fallback Provider A is selected.
        RouteDecision d=engine.route(tx("2500.00","STANDARD_BANK"));
        assertSame(providerA,d.getSelectedProvider()); assertTrue(d.isFallbackUsed());
    }
    @Test void providerDeclineIsTypedAndObservable(){
        providerA.setDeclineTransactions(true);
        assertThrows(ProviderDeclinedException.class,()->providerA.process(tx("100.00","ABSA")));
    }
    @Test void engineRejectsConfiguredProviderWithAmountRuleButNoBankSupportRule() {
        List<RoutingRule> incompleteRules = List.of(
                // ProviderA has an amount rule but deliberately has no bank-support rule.
                new AmountRoutingRule(20, "ProviderA", config),
                new BankSupportRule(10, "ProviderB", config),
                new AmountRoutingRule(20, "ProviderB", config),
                new FallbackRule(100, config));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> new DefaultRoutingEngine(incompleteRules, List.of(providerA, providerB), config));

        assertTrue(error.getMessage().contains("PROVIDERA"));
        // An incomplete rule set cannot be constructed, so it cannot route an unsupported bank.
    }
}
