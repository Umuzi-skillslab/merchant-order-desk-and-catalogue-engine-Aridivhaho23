package com.paynest.risk;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

import com.paynest.config.RiskPolicy;
import com.paynest.config.RoutingConfig;
import com.paynest.domain.Transaction;
import com.paynest.shared.RandFormat;

/**
 * Risk labels derived from two stated inputs, nothing else:
 * <ol>
 *   <li><b>Amount tier</b>: at or above the medium threshold is MEDIUM, at or above the high
 *       threshold is HIGH, otherwise LOW.</li>
 *   <li><b>Velocity</b>: how many attempts were made against the same bank in the sliding window,
 *       counting the attempt being scored. At or above the medium count is MEDIUM, at or above the
 *       high count is HIGH, otherwise LOW.</li>
 * </ol>
 * The label is the HIGHEST of the two. All thresholds come from {@link RiskPolicy}.
 *
 * <p>Call {@link #assess} BEFORE {@link #recordAttempt} (the attempt being scored is counted by
 * adding one). {@code assess} itself does not change the history, so assessing twice gives the same
 * answer.
 */
public class BasicRiskEvaluator implements RiskEvaluator {

    private final RiskPolicy policy;
    private final TransactionHistory history;

    public BasicRiskEvaluator(RiskPolicy policy, TransactionHistory history) {
        this.policy = Objects.requireNonNull(policy, "risk policy is required");
        this.history = Objects.requireNonNull(history, "history is required");
    }

    public BasicRiskEvaluator(RoutingConfig config, TransactionHistory history) {
        this(config.getRiskPolicy(), history);
    }

    @Override
    public RiskAssessment assess(Transaction transaction) {
        Objects.requireNonNull(transaction, "transaction is required");

        RiskLevel amountLevel = amountLevel(transaction);
        int attempts = history.countAttempts(transaction.getBank(), transaction.getTimestamp(),
                policy.velocityWindow()) + 1;
        RiskLevel velocityLevel = velocityLevel(attempts);

        return new RiskAssessment(RiskLevel.max(amountLevel, velocityLevel),
                List.of(amountSignal(transaction, amountLevel), velocitySignal(transaction, attempts, velocityLevel)));
    }

    @Override
    public void recordAttempt(Transaction transaction) {
        history.record(transaction);
    }

    private RiskLevel amountLevel(Transaction transaction) {
        if (transaction.getAmount().compareTo(policy.highAmount()) >= 0) {
            return RiskLevel.HIGH;
        }
        if (transaction.getAmount().compareTo(policy.mediumAmount()) >= 0) {
            return RiskLevel.MEDIUM;
        }
        return RiskLevel.LOW;
    }

    private RiskLevel velocityLevel(int attempts) {
        if (attempts >= policy.velocityHighAttempts()) {
            return RiskLevel.HIGH;
        }
        if (attempts >= policy.velocityMediumAttempts()) {
            return RiskLevel.MEDIUM;
        }
        return RiskLevel.LOW;
    }

    private String amountSignal(Transaction transaction, RiskLevel level) {
        String amount = RandFormat.format(transaction.getAmount());
        return switch (level) {
            case HIGH -> "amount=HIGH(" + amount + " >= " + RandFormat.format(policy.highAmount()) + ")";
            case MEDIUM -> "amount=MEDIUM(" + amount + " >= " + RandFormat.format(policy.mediumAmount()) + ")";
            case LOW -> "amount=LOW(" + amount + " < " + RandFormat.format(policy.mediumAmount()) + ")";
        };
    }

    private String velocitySignal(Transaction transaction, int attempts, RiskLevel level) {
        String what = attempts + " attempt(s) on " + transaction.getBank() + " in " + describe(policy.velocityWindow());
        return switch (level) {
            case HIGH -> "velocity=HIGH(" + what + " >= " + policy.velocityHighAttempts() + ")";
            case MEDIUM -> "velocity=MEDIUM(" + what + " >= " + policy.velocityMediumAttempts() + ")";
            case LOW -> "velocity=LOW(" + what + " < " + policy.velocityMediumAttempts() + ")";
        };
    }

    private static String describe(Duration window) {
        long seconds = window.getSeconds();
        return seconds % 60 == 0 ? (seconds / 60) + " min" : seconds + " s";
    }
}
