package com.paynest.risk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import com.paynest.config.RoutingConfig;
import com.paynest.domain.Transaction;

/** Every label must be derivable from the stated inputs, so each threshold is tested on both sides. */
class BasicRiskEvaluatorTest {

    private static final Instant T0 = Instant.parse("2026-11-27T10:00:00Z");

    private final InMemoryTransactionHistory history = new InMemoryTransactionHistory();
    private final BasicRiskEvaluator evaluator = new BasicRiskEvaluator(RoutingConfig.defaults(), history);

    private static Transaction at(String amount, String bank, Instant when) {
        return new Transaction(new BigDecimal(amount), bank, when);
    }

    /** Scores the attempt, then records it, exactly as the checkout does. */
    private RiskLevel scoreAndRecord(String amount, String bank, Instant when) {
        Transaction transaction = at(amount, bank, when);
        RiskLevel level = evaluator.evaluate(transaction);
        evaluator.recordAttempt(transaction);
        return level;
    }

    @Test
    void amountTiersChangeAtExactlyTheConfiguredThresholds() {
        assertEquals(RiskLevel.LOW, evaluator.evaluate(at("9999.99", "FNB", T0)));
        assertEquals(RiskLevel.MEDIUM, evaluator.evaluate(at("10000.00", "FNB", T0)));
        assertEquals(RiskLevel.MEDIUM, evaluator.evaluate(at("49999.99", "FNB", T0)));
        assertEquals(RiskLevel.HIGH, evaluator.evaluate(at("50000.00", "FNB", T0)));
        assertEquals(RiskLevel.HIGH, evaluator.evaluate(at("1000000.00", "FNB", T0)));
    }

    @Test
    void velocityEscalatesWithRepeatedAttemptsAgainstTheSameBank() {
        assertEquals(RiskLevel.LOW, scoreAndRecord("100.00", "FNB", T0));
        assertEquals(RiskLevel.LOW, scoreAndRecord("100.00", "FNB", T0.plusSeconds(60)));
        assertEquals(RiskLevel.MEDIUM, scoreAndRecord("100.00", "FNB", T0.plusSeconds(120)), "3rd attempt");
        assertEquals(RiskLevel.MEDIUM, scoreAndRecord("100.00", "FNB", T0.plusSeconds(180)), "4th attempt");
        assertEquals(RiskLevel.HIGH, scoreAndRecord("100.00", "FNB", T0.plusSeconds(240)), "5th attempt");
    }

    @Test
    void anAttemptExactlyOneWindowOldStillCountsButOneSecondOlderDoesNot() {
        history.record(at("100.00", "FNB", T0));
        history.record(at("100.00", "FNB", T0.plusSeconds(1)));

        // Window is 10 minutes. At T0+600s the T0 attempt is exactly on the edge (counts): 2 prior + this = 3.
        assertEquals(RiskLevel.MEDIUM, evaluator.evaluate(at("100.00", "FNB", T0.plus(Duration.ofMinutes(10)))));
        // One second later the T0 attempt has left the window: 1 prior + this = 2.
        assertEquals(RiskLevel.LOW, evaluator.evaluate(at("100.00", "FNB", T0.plus(Duration.ofMinutes(10)).plusSeconds(1))));
    }

    @Test
    void otherBanksAndFutureAttemptsDoNotCount() {
        history.record(at("100.00", "ABSA", T0));
        history.record(at("100.00", "ABSA", T0.plusSeconds(10)));
        history.record(at("100.00", "FNB", T0.plusSeconds(500)));
        history.record(at("100.00", "FNB", T0.plusSeconds(501)));

        assertEquals(RiskLevel.LOW, evaluator.evaluate(at("100.00", "FNB", T0.plusSeconds(60))),
                "the other bank and the attempts that happen later are ignored");
    }

    @Test
    void bankMatchingIsCaseInsensitive() {
        scoreAndRecord("100.00", "fnb", T0);
        scoreAndRecord("100.00", " FNB ", T0.plusSeconds(1));

        assertEquals(RiskLevel.MEDIUM, evaluator.evaluate(at("100.00", "Fnb", T0.plusSeconds(2))));
    }

    @Test
    void theLabelIsTheHighestOfTheSignals() {
        // HIGH amount, calm velocity.
        assertEquals(RiskLevel.HIGH, evaluator.evaluate(at("60000.00", "FNB", T0)));
        // LOW amount, HIGH velocity.
        for (int i = 0; i < 4; i++) {
            evaluator.recordAttempt(at("100.00", "NEDBANK", T0.plusSeconds(i)));
        }
        assertEquals(RiskLevel.HIGH, evaluator.evaluate(at("100.00", "NEDBANK", T0.plusSeconds(10))));
    }

    @Test
    void assessingDoesNotChangeTheHistoryAndRecordingDoes() {
        Transaction transaction = at("100.00", "FNB", T0);

        evaluator.assess(transaction);
        evaluator.assess(transaction);
        assertEquals(0, history.countAttempts("FNB", T0, Duration.ofMinutes(10)));

        evaluator.recordAttempt(transaction);
        assertEquals(1, history.countAttempts("FNB", T0, Duration.ofMinutes(10)));
    }

    @Test
    void theAssessmentShowsTheEvidenceBehindTheLabel() {
        RiskAssessment assessment = evaluator.assess(at("18457.50", "FNB", T0));

        assertEquals(RiskLevel.MEDIUM, assessment.level());
        assertEquals(2, assessment.signals().size());
        assertEquals("amount=MEDIUM(R18457.50 >= R10000.00)", assessment.signals().get(0));
        assertEquals("velocity=LOW(1 attempt(s) on FNB in 10 min < 3)", assessment.signals().get(1));
        assertTrue(assessment.summary().startsWith("MEDIUM ["));
    }
}
