package com.paynest.config;

import java.math.BigDecimal;
import java.time.Duration;

/**
 * The inputs that every risk label is derived from. Nothing else influences a {@code RiskLevel}.
 *
 * <p>Amount tiers are inclusive (an amount exactly equal to a threshold is in the higher tier).
 * Velocity counts attempts against the SAME bank inside a sliding window, including the attempt
 * being scored; counts at or above a threshold are in the higher tier.
 *
 * @param mediumAmount          amounts at or above this are at least MEDIUM
 * @param highAmount            amounts at or above this are HIGH
 * @param velocityWindow        how far back earlier attempts still count
 * @param velocityMediumAttempts attempts (including this one) at or above this are at least MEDIUM
 * @param velocityHighAttempts   attempts (including this one) at or above this are HIGH
 */
public record RiskPolicy(BigDecimal mediumAmount, BigDecimal highAmount, Duration velocityWindow,
                         int velocityMediumAttempts, int velocityHighAttempts) {

    public RiskPolicy {
        if (mediumAmount == null || highAmount == null || velocityWindow == null) {
            throw new IllegalArgumentException("Risk policy values are required");
        }
        if (mediumAmount.signum() <= 0 || highAmount.compareTo(mediumAmount) <= 0) {
            throw new IllegalArgumentException("Risk amounts must satisfy 0 < medium < high");
        }
        if (velocityWindow.isZero() || velocityWindow.isNegative()) {
            throw new IllegalArgumentException("Velocity window must be positive");
        }
        if (velocityMediumAttempts < 2 || velocityHighAttempts <= velocityMediumAttempts) {
            throw new IllegalArgumentException("Velocity counts must satisfy 2 <= medium < high");
        }
    }
}
