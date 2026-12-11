package com.paynest.checkout;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

import com.paynest.config.ProviderPolicy;
import com.paynest.domain.Customer;
import com.paynest.domain.Order;
import com.paynest.domain.PaymentStatus;
import com.paynest.domain.Product;
import com.paynest.domain.Transaction;
import com.paynest.payment.PaymentMethod;
import com.paynest.payment.PaymentProcessor;
import com.paynest.payment.rails.EftPayment;
import com.paynest.providers.BasePaymentProvider;
import com.paynest.risk.BasicRiskEvaluator;
import com.paynest.risk.InMemoryTransactionHistory;
import com.paynest.risk.RiskLevel;
import com.paynest.routing.DecisionLogger;
import com.paynest.routing.DefaultRoutingEngine;
import com.paynest.routing.RoutingEngine;
import com.paynest.routing.RoutingFixture;
import com.paynest.rules.RoutingRules;
import com.paynest.service.OrderService;

/** The Capstone 4 / Capstone 3 join: risk, routing and the existing checkout, including every failure path. */
class RoutedCheckoutServiceTest {

    /** A payment method that records how often it was charged. */
    private static final class CountingMethod implements PaymentMethod {
        private final boolean succeed;
        int charges;

        CountingMethod(boolean succeed) {
            this.succeed = succeed;
        }

        @Override
        public boolean processPayment(double amount) {
            charges++;
            return succeed;
        }

        @Override
        public String getPaymentType() {
            return "COUNTING";
        }
    }

    private static final class StubProvider extends BasePaymentProvider {
        StubProvider(ProviderPolicy policy) {
            super(policy);
        }
    }

    private final RoutingFixture fx = new RoutingFixture();
    private final ByteArrayOutputStream auditBuffer = new ByteArrayOutputStream();
    private final BasicRiskEvaluator evaluator = new BasicRiskEvaluator(fx.config, new InMemoryTransactionHistory());
    private final RoutedCheckoutService service = serviceFor(fx.engine);

    private RoutedCheckoutService serviceFor(RoutingEngine engine) {
        return new RoutedCheckoutService(new CheckoutService(new PaymentProcessor()), engine, evaluator,
                new DecisionLogger(new PrintStream(auditBuffer, true)), Clock.fixed(RoutingFixture.NOW, ZoneOffset.UTC));
    }

    private static Order order(int id, String price) {
        OrderService orders = new OrderService();
        Order order = orders.createOrder(id, new Customer(id, "Test Customer", "test@example.com"));
        orders.addToOrder(order, new Product(id * 10, "Item", new BigDecimal(price), 5), 1);
        return order;
    }

    @Test
    void aRoutedPaymentIsRoutedChargedAndMarksTheOrderPaid() {
        Order order = order(1, "200.00");   // R230.00 including VAT
        CountingMethod method = new CountingMethod(true);

        RoutedCheckoutResult result = service.checkout(order, method, "FNB");

        assertEquals(RoutedCheckoutOutcome.PAID, result.outcome());
        assertTrue(result.isPaid() && order.isPaid());
        assertEquals("PROVIDER_A", result.decision().getSelectedProviderName());
        assertEquals(RiskLevel.LOW, result.risk().level());
        assertEquals(1, method.charges);
        assertEquals(1, fx.providerA.getAcceptedCount());
    }

    @Test
    void theRoutedAmountIsTheOrdersExactGrandTotalWithNoDoubleInTheMiddle() {
        Order order = order(2, "12345.67");
        Transaction[] seen = new Transaction[1];
        RoutedCheckoutService capturing = serviceFor(transaction -> {
            seen[0] = transaction;
            return fx.engine.route(transaction);
        });

        capturing.checkout(order, new CountingMethod(true), "FNB");

        assertEquals(0, order.calculateTotalInclVat().compareTo(seen[0].getAmount()));
        assertEquals(RoutingFixture.NOW, seen[0].getTimestamp());
    }

    @Test
    void anUnsupportedBankChargesNothingFailsTheOrderAndAllowsARetry() {
        Order order = order(3, "200.00");
        CountingMethod method = new CountingMethod(true);

        RoutedCheckoutResult result = service.checkout(order, method, "ZZ_BANK");

        assertEquals(RoutedCheckoutOutcome.NO_PROVIDER, result.outcome());
        assertFalse(order.isPaid());
        assertEquals(PaymentStatus.PAYMENT_FAILED, order.getPaymentStatus());
        assertEquals(0, method.charges, "no provider, so nothing was charged");
        assertTrue(auditBuffer.toString().contains("orderId=3"));
        assertTrue(auditBuffer.toString().contains("outcome=NO_PROVIDER"));

        RoutedCheckoutResult retry = service.checkout(order, method, "FNB");
        assertTrue(retry.isPaid() && order.isPaid(), "the failed order stays available for another attempt");
    }

    @Test
    void aProviderOutageRoutesThroughTheFallbackAndStillPays() {
        fx.providerA.setAvailable(false);
        Order order = order(4, "200.00");

        RoutedCheckoutResult result = service.checkout(order, new EftPayment(), "NEDBANK");

        assertTrue(result.isPaid());
        assertTrue(result.decision().isFallbackUsed());
        assertEquals("PROVIDER_B", result.decision().getSelectedProviderName());
    }

    @Test
    void wrongRoutingShowsUpAsAProviderDeclineAndNothingIsCharged() {
        // The rules believe PROVIDER_A takes up to R50000.00, but the real provider only accepts R100.00.
        ProviderPolicy real = new ProviderPolicy("PROVIDER_A", fx.config.getPolicy("PROVIDER_A").supportedBanks(),
                new BigDecimal("0.01"), new BigDecimal("100.00"));
        RoutingEngine engine = new DefaultRoutingEngine(RoutingRules.fromConfig(fx.config),
                List.of(new StubProvider(real), fx.providerB), fx.config);
        Order order = order(5, "200.00");
        CountingMethod method = new CountingMethod(true);

        RoutedCheckoutResult result = serviceFor(engine).checkout(order, method, "FNB");

        assertEquals(RoutedCheckoutOutcome.PROCESSOR_DECLINED, result.outcome());
        assertEquals(PaymentStatus.PAYMENT_FAILED, order.getPaymentStatus());
        assertEquals(0, method.charges);
        assertTrue(auditBuffer.toString().contains("outcome=PROCESSOR_DECLINED"));
    }

    @Test
    void ifTheProviderAcceptsButThePaymentMethodFailsTheOrderStaysUnpaid() {
        Order order = order(6, "200.00");

        RoutedCheckoutResult result = service.checkout(order, new CountingMethod(false), "FNB");

        assertEquals(RoutedCheckoutOutcome.PAYMENT_METHOD_DECLINED, result.outcome());
        assertFalse(order.isPaid());
        assertEquals(PaymentStatus.PAYMENT_FAILED, order.getPaymentStatus());
        assertTrue(auditBuffer.toString().contains("outcome=PAYMENT_METHOD_DECLINED"));
    }

    @Test
    void aPaidOrderIsNeverRoutedLoggedOrChargedAgain() {
        Order order = order(7, "200.00");
        CountingMethod method = new CountingMethod(true);
        service.checkout(order, method, "FNB");
        int auditBefore = auditBuffer.size();

        RoutedCheckoutResult again = service.checkout(order, method, "FNB");

        assertEquals(RoutedCheckoutOutcome.ALREADY_PAID, again.outcome());
        assertNull(again.decision());
        assertNull(again.risk());
        assertEquals(1, method.charges);
        assertEquals(auditBefore, auditBuffer.size(), "no new audit line was written");
    }

    @Test
    void invalidRequestsAreStoppedBeforeAnyFundsCouldMove() {
        Order empty = new Order(8, new Customer(8, "Test Customer", "test@example.com"));

        assertEquals(RoutedCheckoutOutcome.INVALID_ORDER, service.checkout(empty, new CountingMethod(true), "FNB").outcome());
        assertEquals(PaymentStatus.PAYMENT_FAILED, empty.getPaymentStatus());

        Order order = order(9, "200.00");
        assertEquals(RoutedCheckoutOutcome.PAYMENT_METHOD_DECLINED, service.checkout(order, null, "FNB").outcome());
        assertFalse(order.isPaid());

        assertThrows(IllegalArgumentException.class, () -> service.checkout(order(10, "200.00"), new CountingMethod(true), " "));
        assertThrows(NullPointerException.class, () -> service.checkout(null, new CountingMethod(true), "FNB"));
    }

    @Test
    void everyRoutedAttemptWritesOneAuditLineAndFeedsTheRiskHistory() {
        RoutedCheckoutResult first = service.checkout(order(11, "200.00"), new CountingMethod(true), "FNB");
        service.checkout(order(12, "200.00"), new CountingMethod(true), "FNB");
        RoutedCheckoutResult third = service.checkout(order(13, "200.00"), new CountingMethod(true), "FNB");

        assertEquals(6, auditBuffer.toString().lines().count(),
                "each routed attempt has one route decision line and one final checkout outcome line");
        String[] auditLines = auditBuffer.toString().lines().toArray(String[]::new);
        assertTrue(auditLines[0].startsWith("[ROUTE] transactionId="));
        String transactionId = auditLines[0].substring("[ROUTE] transactionId=".length()).split(" ", 2)[0];
        assertTrue(auditLines[1].startsWith("[CHECKOUT] transactionId=" + transactionId + " orderId=11"),
                "the route and checkout lines must carry the same transaction ID");
        assertTrue(auditLines[1].contains("outcome=PAID"));
        assertEquals(RiskLevel.LOW, first.risk().level());
        assertEquals(RiskLevel.MEDIUM, third.risk().level(), "the third attempt on one bank in the window is MEDIUM");
    }

    @Test
    void failedAttemptsAlsoCountTowardsVelocity() {
        service.checkout(order(14, "200.00"), new CountingMethod(true), "ZZ_BANK");
        service.checkout(order(15, "200.00"), new CountingMethod(true), "ZZ_BANK");
        RoutedCheckoutResult third = service.checkout(order(16, "200.00"), new CountingMethod(true), "ZZ_BANK");

        assertNotNull(third.risk());
        assertEquals(RiskLevel.MEDIUM, third.risk().level());
    }

    @Test
    void theServiceRequiresItsCollaborators() {
        CheckoutService checkout = new CheckoutService(new PaymentProcessor());
        Clock clock = Clock.fixed(RoutingFixture.NOW, ZoneOffset.UTC);
        DecisionLogger logger = new DecisionLogger();

        assertThrows(NullPointerException.class, () -> new RoutedCheckoutService(null, fx.engine, evaluator, logger, clock));
        assertThrows(NullPointerException.class, () -> new RoutedCheckoutService(checkout, null, evaluator, logger, clock));
        assertThrows(NullPointerException.class, () -> new RoutedCheckoutService(checkout, fx.engine, null, logger, clock));
        assertThrows(NullPointerException.class, () -> new RoutedCheckoutService(checkout, fx.engine, evaluator, null, clock));
        assertThrows(NullPointerException.class, () -> new RoutedCheckoutService(checkout, fx.engine, evaluator, logger, null));
    }
}
