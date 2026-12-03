package com.paynest.checkout;

import java.util.Objects;

import com.paynest.risk.RiskAssessment;
import com.paynest.routing.RouteDecision;

/**
 * Everything a caller (or an audit reviewer) needs to know about one routed checkout.
 *
 * @param outcome  how it ended
 * @param risk     the first-pass risk label and its evidence; null when the attempt never reached scoring
 * @param decision the routing decision; null when the attempt never reached routing
 */
public record RoutedCheckoutResult(RoutedCheckoutOutcome outcome, RiskAssessment risk, RouteDecision decision) {

    public RoutedCheckoutResult {
        Objects.requireNonNull(outcome, "outcome is required");
    }

    /** A result for an attempt that stopped before scoring and routing. */
    static RoutedCheckoutResult stoppedEarly(RoutedCheckoutOutcome outcome) {
        return new RoutedCheckoutResult(outcome, null, null);
    }

    public boolean isPaid() {
        return outcome == RoutedCheckoutOutcome.PAID;
    }
}
