package com.paynest.risk;

import com.paynest.domain.Transaction;

/** Gives a transaction its first-pass risk label before any funds move. */
public interface RiskEvaluator {

    /** @return the label and the evidence it was derived from */
    RiskAssessment assess(Transaction transaction);

    /**
     * Remembers that this attempt happened, so later assessments can count it. Call it AFTER
     * {@link #assess}. The evaluator owns its history, so there is never a second history to keep in
     * step. The default does nothing, for evaluators that keep no history.
     */
    default void recordAttempt(Transaction transaction) {
    }

    /** @return just the label */
    default RiskLevel evaluate(Transaction transaction) {
        return assess(transaction).level();
    }
}
