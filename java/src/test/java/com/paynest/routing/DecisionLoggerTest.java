package com.paynest.routing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.paynest.domain.Transaction;
import com.paynest.risk.BasicRiskEvaluator;
import com.paynest.risk.InMemoryTransactionHistory;
import com.paynest.risk.RiskAssessment;

class DecisionLoggerTest {

    private final RoutingFixture fx = new RoutingFixture();
    private final BasicRiskEvaluator evaluator = new BasicRiskEvaluator(fx.config, new InMemoryTransactionHistory());

    @Test
    void oneDecisionIsOneReadableLineWithEveryAuditField() {
        Transaction transaction = RoutingFixture.tx("250.00", "FNB");
        RiskAssessment risk = evaluator.assess(transaction);
        RouteDecision decision = fx.engine.route(transaction);

        String line = new DecisionLogger().format(transaction, risk, decision);

        assertFalse(line.contains("\n"), "exactly one line");
        assertTrue(line.startsWith("[ROUTE] at=2026-11-27T10:00:00Z bank=FNB amount=R250.00 risk=LOW ["));
        assertTrue(line.contains(" provider=PROVIDER_A fallback=false "));
        assertTrue(line.contains("rules=[BANK_SUPPORT:PROVIDER_A, BANK_SUPPORT:PROVIDER_B, AMOUNT_RANGE:PROVIDER_A, AMOUNT_RANGE:PROVIDER_B]"));
        assertTrue(line.endsWith("\""), "the reason is last and quoted");
        assertTrue(line.contains("reason=\"PROVIDER_A selected as primary provider"));
    }

    @Test
    void anUnroutedDecisionIsLoggedAsProviderNone() {
        Transaction transaction = RoutingFixture.tx("250.00", "ZZ_BANK");
        String line = new DecisionLogger().format(transaction, evaluator.assess(transaction), fx.engine.route(transaction));

        assertTrue(line.contains(" provider=NONE fallback=false "));
        assertTrue(line.contains("Unsupported bank ZZ_BANK"));
    }

    @Test
    void logWritesExactlyOneLineToTheGivenStream() {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        DecisionLogger logger = new DecisionLogger(new PrintStream(buffer, true));
        Transaction transaction = RoutingFixture.tx("250.00", "FNB");

        logger.log(transaction, evaluator.assess(transaction), fx.engine.route(transaction));

        String written = buffer.toString();
        assertEquals(1, written.lines().count());
        assertTrue(written.startsWith("[ROUTE] "));
    }

    @Test
    void theDefaultLoggerWritesToWhateverSystemOutIsAtLogTime() {
        PrintStream original = System.out;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        System.setOut(new PrintStream(captured, true));
        try {
            DecisionLogger logger = new DecisionLogger();   // created BEFORE the swap would matter
            logger.log(fx.engine.route(RoutingFixture.tx("250.00", "FNB")));
        } finally {
            System.setOut(original);
        }
        assertTrue(captured.toString().startsWith("[ROUTE] provider=PROVIDER_A fallback=false"));
    }

    @Test
    void newlinesInAReasonAreFlattenedSoTheLineStaysOneLine() {
        RouteDecision decision = new RouteDecision(null, "line one\nline two\r\nline three", List.of("R1"), false);

        String line = new DecisionLogger().format(decision);

        assertFalse(line.contains("\n") || line.contains("\r"));
        assertTrue(line.contains("line one line two  line three"));
    }
}
