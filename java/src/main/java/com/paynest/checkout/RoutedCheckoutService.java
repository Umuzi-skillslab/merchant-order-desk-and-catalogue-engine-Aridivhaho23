package com.paynest.checkout;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Objects;

import com.paynest.domain.Order;
import com.paynest.domain.Transaction;
import com.paynest.payment.PaymentMethod;
import com.paynest.providers.PaymentProvider;
import com.paynest.providers.ProcessingResult;
import com.paynest.risk.RiskAssessment;
import com.paynest.risk.RiskEvaluator;
import com.paynest.routing.DecisionLogger;
import com.paynest.routing.RouteDecision;
import com.paynest.routing.RoutingEngine;
import com.paynest.shared.RandFormat;

/**
 * Capstone 4 joined to Capstone 3. For a bank-scoped payment (card, EFT) it adds the steps that must
 * happen BEFORE funds move, then hands over to the existing {@link CheckoutService}:
 *
 * <ol>
 *   <li>turn the order's grand total into a {@link Transaction} (BigDecimal all the way, no double);</li>
 *   <li>score its risk and remember the attempt (the label is advisory: it is logged for review
 *       teams and does not block the payment, because blocking is a separate business decision);</li>
 *   <li>route it and write the audit line;</li>
 *   <li>ask the chosen provider to accept the attempt;</li>
 *   <li>only then let {@code CheckoutService} charge the payment method and mark the order paid.</li>
 * </ol>
 *
 * <p>FAILURE BEHAVIOUR (documented and tested): if no provider is chosen, or the chosen provider
 * refuses, nothing is charged and the order is marked PAYMENT_FAILED, so the customer can try again,
 * exactly as with any other failed payment. If the provider accepts but the payment method then
 * fails, the order also stays unpaid. In a real system that last case would also void the provider's
 * authorisation; this simulation holds no authorisation, so there is nothing to void.
 *
 * <p>Wallets, vouchers, Bitcoin and buy-now-pay-later are not bank payments; pay those with the plain
 * {@link CheckoutService}.
 */
public class RoutedCheckoutService {

    private final CheckoutService checkoutService;
    private final RoutingEngine routingEngine;
    private final RiskEvaluator riskEvaluator;
    private final DecisionLogger logger;
    private final Clock clock;

    public RoutedCheckoutService(CheckoutService checkoutService, RoutingEngine routingEngine,
                                 RiskEvaluator riskEvaluator, DecisionLogger logger, Clock clock) {
        this.checkoutService = Objects.requireNonNull(checkoutService, "checkout service is required");
        this.routingEngine = Objects.requireNonNull(routingEngine, "routing engine is required");
        this.riskEvaluator = Objects.requireNonNull(riskEvaluator, "risk evaluator is required");
        this.logger = Objects.requireNonNull(logger, "logger is required");
        this.clock = Objects.requireNonNull(clock, "clock is required");
    }

    /**
     * @param bank the bank the payment is made against (must not be blank)
     * @throws IllegalArgumentException if the bank identifier is blank
     */
    public RoutedCheckoutResult checkout(Order order, PaymentMethod paymentMethod, String bank) {
        Objects.requireNonNull(order, "order cannot be null");
        int id = order.getId();

        if (order.isPaid()) {
            System.out.println("Order #" + id + " is already paid; nothing routed.");
            return RoutedCheckoutResult.stoppedEarly(RoutedCheckoutOutcome.ALREADY_PAID);
        }
        if (paymentMethod == null) {
            checkoutService.checkout(order, null); // prints the reason and marks the order failed
            return RoutedCheckoutResult.stoppedEarly(RoutedCheckoutOutcome.PAYMENT_METHOD_DECLINED);
        }
        BigDecimal total = order.calculateTotalInclVat();
        if (total.signum() <= 0) {
            order.markPaymentFailed();
            System.out.println("Order #" + id + " was not paid: order total must be positive.");
            return RoutedCheckoutResult.stoppedEarly(RoutedCheckoutOutcome.INVALID_ORDER);
        }

        // 1-3: transaction, risk label (before funds move), routing decision, one audit line.
        Transaction transaction = new Transaction(total, bank, clock.instant());
        RiskAssessment risk = riskEvaluator.assess(transaction);
        riskEvaluator.recordAttempt(transaction);
        RouteDecision decision = routingEngine.route(transaction);
        logger.log(transaction, risk, decision);

        if (!decision.hasSelectedProvider()) {
            order.markPaymentFailed();
            System.out.println("Order #" + id + " was not paid: no payment provider could be selected"
                    + " (reason is in the routing line above).");
            logger.logOutcome(id, transaction, decision, RoutedCheckoutOutcome.NO_PROVIDER);
            return new RoutedCheckoutResult(RoutedCheckoutOutcome.NO_PROVIDER, risk, decision);
        }

        // 4: the chosen provider must accept the attempt.
        PaymentProvider provider = decision.getSelectedProvider();
        ProcessingResult processed = provider.process(transaction);
        if (!processed.successful()) {
            order.markPaymentFailed();
            System.out.println("Order #" + id + " was not paid: " + provider.getName() + " refused the attempt ("
                    + processed.describe() + ").");
            logger.logOutcome(id, transaction, decision, RoutedCheckoutOutcome.PROCESSOR_DECLINED);
            return new RoutedCheckoutResult(RoutedCheckoutOutcome.PROCESSOR_DECLINED, risk, decision);
        }
        System.out.println("Routing: " + provider.getName() + " accepted " + RandFormat.format(total)
                + " for " + transaction.getBank() + " (risk " + risk.level() + ").");

        // 5: the existing Capstone 3 checkout charges the payment method and marks the order paid.
        boolean paid = checkoutService.checkout(order, paymentMethod);
        RoutedCheckoutOutcome outcome = paid
                ? RoutedCheckoutOutcome.PAID : RoutedCheckoutOutcome.PAYMENT_METHOD_DECLINED;
        logger.logOutcome(id, transaction, decision, outcome);
        return new RoutedCheckoutResult(outcome, risk, decision);
    }
}
