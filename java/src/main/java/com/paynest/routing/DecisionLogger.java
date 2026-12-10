package com.paynest.routing;

import java.io.PrintStream;

import com.paynest.checkout.RoutedCheckoutOutcome;
import com.paynest.domain.Transaction;
import com.paynest.risk.RiskAssessment;
import com.paynest.shared.RandFormat;

/**
 * Writes a readable routing-decision line and a linked final-checkout outcome line, for audit review. Example:
 * <pre>
 * [ROUTE] at=2026-11-27T10:00:00Z bank=FNB amount=R250.00 risk=LOW [...] provider=PROVIDER_A fallback=false rules=[...] reason="..."
 * </pre>
 * The line is built by {@link #format}, which has no side effects, so it can be tested and stored.
 */
public class DecisionLogger {

    private final PrintStream out;

    /** Logs to whatever {@code System.out} is at the moment of logging. */
    public DecisionLogger() {
        this.out = null;
    }

    public DecisionLogger(PrintStream out) {
        this.out = out;
    }

    /** Skeleton-compatible form: only what the decision itself knows. */
    public void log(RouteDecision decision) {
        target().println(format(decision));
    }

    /** The full audit line: transaction, risk label with evidence, and the decision. */
    public void log(Transaction transaction, RiskAssessment risk, RouteDecision decision) {
        target().println(format(transaction, risk, decision));
    }

    public String format(RouteDecision decision) {
        return "[ROUTE] provider=" + decision.getSelectedProviderName()
                + " fallback=" + decision.isFallbackUsed()
                + " rules=" + decision.getAppliedRules()
                + " reason=\"" + oneLine(decision.getReason()) + "\"";
    }

    public String format(Transaction transaction, RiskAssessment risk, RouteDecision decision) {
        return "[ROUTE] at=" + transaction.getTimestamp()
                + " bank=" + transaction.getBank()
                + " amount=" + RandFormat.format(transaction.getAmount())
                + " risk=" + risk.summary()
                + " provider=" + decision.getSelectedProviderName()
                + " fallback=" + decision.isFallbackUsed()
                + " rules=" + decision.getAppliedRules()
                + " reason=\"" + oneLine(decision.getReason()) + "\"";
    }

    /** Records the final checkout result against the same transaction and order as its route line. */
    public void logOutcome(int orderId, Transaction transaction, RouteDecision decision,
                           RoutedCheckoutOutcome outcome) {
        String provider = decision.hasSelectedProvider() ? decision.getSelectedProviderName() : "NONE";
        target().println("[CHECKOUT] orderId=" + orderId
                + " at=" + transaction.getTimestamp()
                + " bank=" + transaction.getBank()
                + " amount=" + RandFormat.format(transaction.getAmount())
                + " provider=" + provider
                + " outcome=" + outcome);
    }

    private PrintStream target() {
        return out != null ? out : System.out;
    }

    private static String oneLine(String text) {
        return text.replace('\r', ' ').replace('\n', ' ');
    }
}
