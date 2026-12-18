package com.paynest.routing;

import com.paynest.domain.Transaction;
import com.paynest.risk.RiskAssessment;

/** Writes structured routing, risk and transaction-correlated checkout audit records. */
public final class DecisionLogger {
    /** Compatibility logger retained for existing Capstone 5 callers/tests. */
    public void log(RouteDecision decision){
        System.out.println("[ROUTING] provider="+(decision.getSelectedProvider()==null?"NONE":decision.getSelectedProvider().getName())
                +" fallback="+decision.isFallbackUsed()+" rules="+decision.getAppliedRules()+" reason=\""+decision.getReason()+"\"");
    }

    /** Writes the route decision with the transaction's stable UUID. */
    public void log(Transaction transaction, RouteDecision decision) {
        System.out.println("[ROUTE] transactionId=" + transaction.getTransactionId()
                + " at=" + transaction.getTimestamp()
                + " bank=" + transaction.getBank()
                + " amount=" + transaction.getAmount().toPlainString()
                + " provider=" + (decision.getSelectedProvider()==null?"NONE":decision.getSelectedProvider().getName())
                + " fallback=" + decision.isFallbackUsed()
                + " rules=" + decision.getAppliedRules()
                + " reason=\"" + decision.getReason().replace('\n', ' ') + "\"");
    }

    /** Writes the terminal/business outcome against the same transaction UUID. */
    public void logCheckout(Transaction transaction, long orderId, String outcome) {
        System.out.println("[CHECKOUT] transactionId=" + transaction.getTransactionId()
                + " orderId=" + orderId
                + " at=" + transaction.getTimestamp()
                + " bank=" + transaction.getBank()
                + " amount=" + transaction.getAmount().toPlainString()
                + " outcome=" + outcome);
    }

    public void logRisk(RiskAssessment risk){System.out.println("[RISK] level="+risk.level()+" reasons="+risk.reasons());}
    public void logReplay(com.paynest.persistence.PaymentAttempt attempt) {
        System.out.println("[IDEMPOTENCY_REPLAY] key=" + attempt.idempotencyKey()
                + " status=" + attempt.status() + " originalAttemptReused=true");
    }
}
