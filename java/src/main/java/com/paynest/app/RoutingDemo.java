package com.paynest.app;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;

import com.paynest.checkout.CheckoutService;
import com.paynest.checkout.RoutedCheckoutOutcome;
import com.paynest.checkout.RoutedCheckoutResult;
import com.paynest.checkout.RoutedCheckoutService;
import com.paynest.config.RoutingConfig;
import com.paynest.domain.Customer;
import com.paynest.domain.Order;
import com.paynest.domain.Product;
import com.paynest.domain.Transaction;
import com.paynest.payment.PaymentProcessor;
import com.paynest.payment.rails.CardDetails;
import com.paynest.payment.rails.CardPayment;
import com.paynest.payment.rails.EftMode;
import com.paynest.payment.rails.EftPayment;
import com.paynest.providers.ProviderA;
import com.paynest.providers.ProviderB;
import com.paynest.risk.BasicRiskEvaluator;
import com.paynest.risk.InMemoryTransactionHistory;
import com.paynest.risk.RiskAssessment;
import com.paynest.risk.RiskLevel;
import com.paynest.routing.DecisionLogger;
import com.paynest.routing.DefaultRoutingEngine;
import com.paynest.routing.RouteDecision;
import com.paynest.routing.RoutingEngine;
import com.paynest.rules.RoutingRules;
import com.paynest.service.OrderService;

/**
 * Capstone 4 demonstration: wires the rules and providers from configuration, then shows
 * (1) the routing scenarios the brief asks for (low amount, unsupported bank, fallback) plus
 * conflict and boundary cases, (2) how risk labels follow the amount and the attempt frequency, and
 * (3) real Capstone 3 orders paid through the router.
 *
 * <p>Every scenario prints its audit line and then PASS or FAIL against the outcome the policy
 * promises, so the program doubles as a quick regression check. The clock is fixed so the output is
 * identical on every run. Run on its own with {@code mvn exec:java -Dexec.mainClass=com.paynest.app.RoutingDemo}.
 */
public final class RoutingDemo {

    private static final Instant DEMO_START = Instant.parse("2026-11-27T10:00:00Z");

    private int passed;
    private int failed;

    private RoutingDemo() { }

    public static void main(String[] args) {
        System.exit(run() ? 0 : 1);
    }

    /** Runs the whole demonstration; returns true when every check behaved as expected. */
    public static boolean run() {
        
        RoutingDemo demo = new RoutingDemo();
        RoutingConfig config = RoutingConfig.defaults();
        ProviderA providerA = new ProviderA(config);
        ProviderB providerB = new ProviderB(config);
        RoutingEngine engine = new DefaultRoutingEngine(RoutingRules.fromConfig(config), List.of(providerA, providerB), config);
        DecisionLogger logger = new DecisionLogger();

        demo.routingScenarios(config, engine, providerA, logger);
        demo.riskScenarios(config);
        demo.routedOrders(config, engine, providerA, logger);

        System.out.println();
        System.out.println("=== Routing demo: " + demo.passed + " checks passed, " + demo.failed + " failed ===");
        return demo.failed == 0;
    }

    // ------------------------------ 1. routing policy--------------------------------------------------

    private record Scenario(String title, String amount, String bank, boolean providerADown,
                            String expectedProvider, boolean expectedFallback) { }

    private void routingScenarios(RoutingConfig config, RoutingEngine engine, ProviderA providerA, DecisionLogger logger) {
        System.out.println();
        System.out.println("=== Capstone 4: smart rails selection and transaction risk ===");
        System.out.println("Rule priority: a LOWER number runs first and wins conflicts. Stages: eligibility, preference, fallback.");

        List<Scenario> scenarios = List.of(
                new Scenario("Low amount goes to the cheaper provider", "250.00", "FNB", false, "PROVIDER_A", false),
                new Scenario("Unsupported bank: no provider, no fallback", "250.00", "ZZ_BANK", false, "NONE", false),
                new Scenario("Fallback: the cheaper provider is down", "250.00", "FNB", true, "PROVIDER_B", true),
                new Scenario("Conflict: both qualify, providerPriority breaks the tie", "18457.50", "FNB", false, "PROVIDER_A", false),
                new Scenario("Large amount: only Provider B can take it (primary, not fallback)", "75000.00", "FNB", false, "PROVIDER_B", false),
                new Scenario("Supported bank that nobody can take", "75000.00", "CAPITEC", false, "NONE", true),
                new Scenario("Boundary: exactly Provider A's ceiling", "50000.00", "FNB", false, "PROVIDER_A", false),
                new Scenario("Boundary: one cent above Provider A's ceiling", "50000.01", "FNB", false, "PROVIDER_B", false));

        BasicRiskEvaluator risk = new BasicRiskEvaluator(config, new InMemoryTransactionHistory());
        int minute = 0;
        for (Scenario scenario : scenarios) {
            System.out.println();
            System.out.println("--- " + scenario.title() + " ---");
            providerA.setAvailable(!scenario.providerADown());
            Transaction transaction = new Transaction(new BigDecimal(scenario.amount()), scenario.bank(),
                    DEMO_START.plusSeconds(3600L * minute++));
            RiskAssessment assessment = risk.assess(transaction);
            RouteDecision decision = engine.route(transaction);
            logger.log(transaction, assessment, decision);

            check(scenario.title() + ": provider " + decision.getSelectedProviderName()
                            + ", fallbackUsed " + decision.isFallbackUsed(),
                    decision.getSelectedProviderName().equals(scenario.expectedProvider())
                            && decision.isFallbackUsed() == scenario.expectedFallback());
        }
        providerA.setAvailable(true);
    }

    // --------------------------- 2. risk --------------------------------------------------

    private void riskScenarios(RoutingConfig config) {
        System.out.println();
        System.out.println("--- Risk: the label follows the amount and how often the bank is hit ---");
        BasicRiskEvaluator risk = new BasicRiskEvaluator(config, new InMemoryTransactionHistory());

        // Five R100 attempts on one bank, one minute apart: 1, 2 -> LOW, 3, 4 -> MEDIUM, 5 -> HIGH.
        RiskLevel[] expected = {RiskLevel.LOW, RiskLevel.LOW, RiskLevel.MEDIUM, RiskLevel.MEDIUM, RiskLevel.HIGH};
        for (int i = 0; i < expected.length; i++) {
            Transaction attempt = new Transaction(new BigDecimal("100.00"), "FNB", DEMO_START.plusSeconds(60L * i));
            RiskAssessment assessment = risk.assess(attempt);
            risk.recordAttempt(attempt);
            System.out.println("  attempt " + (i + 1) + ": " + assessment.summary());
            check("attempt " + (i + 1) + " of 5 on the same bank is " + expected[i], assessment.level() == expected[i]);
        }

        Transaction later = new Transaction(new BigDecimal("100.00"), "FNB", DEMO_START.plusSeconds(3600));
        RiskAssessment afterWindow = risk.assess(later);
        System.out.println("  one hour later: " + afterWindow.summary());
        check("an hour later the earlier attempts have left the window (LOW)", afterWindow.level() == RiskLevel.LOW);
    }

    // --------------- 3. real orders ------------------------------------------------------------

    private void routedOrders(RoutingConfig config, RoutingEngine engine, ProviderA providerA, DecisionLogger logger) {
        System.out.println();
        System.out.println("--- Capstone 3 orders paid through the router ---");
        CheckoutService checkoutService = new CheckoutService(new PaymentProcessor());
        RoutedCheckoutService routed = new RoutedCheckoutService(checkoutService, engine,
                new BasicRiskEvaluator(config, new InMemoryTransactionHistory()),
                logger, Clock.fixed(DEMO_START, ZoneOffset.UTC));

        CardPayment card = new CardPayment(new CardDetails("4111 1111 1111 1111", YearMonth.now().plusYears(2), "123"));

        Order smallOrder = buildOrder(21, "USB Cable", "200.00");
        RoutedCheckoutResult first = routed.checkout(smallOrder, card, "FNB");
        check("Order #21 (R230.00) by card at FNB is paid via PROVIDER_A",
                first.isPaid() && first.decision().getSelectedProviderName().equals("PROVIDER_A"));

        Order retryOrder = buildOrder(22, "USB Cable", "200.00");
        RoutedCheckoutResult unsupported = routed.checkout(retryOrder, new EftPayment(), "ZZ_BANK");
        check("Order #22 at an unsupported bank is not paid and stays available",
                unsupported.outcome() == RoutedCheckoutOutcome.NO_PROVIDER && !retryOrder.isPaid());
        RoutedCheckoutResult retried = routed.checkout(retryOrder, new EftPayment(), "FNB");
        check("Order #22 retried at FNB is then paid", retried.isPaid() && retryOrder.isPaid());

        providerA.setAvailable(false);
        Order outageOrder = buildOrder(23, "USB Cable", "200.00");
        RoutedCheckoutResult outage = routed.checkout(outageOrder, new EftPayment(EftMode.INSTANT), "NEDBANK");
        providerA.setAvailable(true);
        check("Order #23 during a Provider A outage is paid through the fallback",
                outage.isPaid() && outage.decision().isFallbackUsed()
                        && outage.decision().getSelectedProviderName().equals("PROVIDER_B"));

        RoutedCheckoutResult again = routed.checkout(smallOrder, card, "FNB");
        check("Order #21 cannot be routed and paid twice", again.outcome() == RoutedCheckoutOutcome.ALREADY_PAID);

        Order standardOrder = buildStandardOrder(24);
        RoutedCheckoutResult standard = routed.checkout(standardOrder, card, "FNB");
        check("The standard R18457.50 order is paid via PROVIDER_A with a MEDIUM risk label",
                standard.isPaid() && standard.decision().getSelectedProviderName().equals("PROVIDER_A")
                        && standard.risk().level() == RiskLevel.MEDIUM);
    }

    private static Order buildOrder(int orderId, String productName, String price) {
        OrderService service = new OrderService();
        Order order = service.createOrder(orderId, new Customer(orderId, "Ari Nemadodzi", "ari@example.com"));
        service.addToOrder(order, new Product(orderId * 10 + 1, productName, new BigDecimal(price), 5), 1);
        return order;
    }

    /** The same laptop, mouse and keyboard order that Capstone 1 and 3 use: R18457.50 including VAT. */
    private static Order buildStandardOrder(int orderId) {
        OrderService service = new OrderService();
        Order order = service.createOrder(orderId, new Customer(orderId, "Ari Nemadodzi", "ari@example.com"));
        service.addToOrder(order, new Product(orderId * 10 + 1, "Laptop", new BigDecimal("12000.00"), 5), 1);
        service.addToOrder(order, new Product(orderId * 10 + 2, "Wireless Mouse", new BigDecimal("350.00"), 20), 3);
        service.addToOrder(order, new Product(orderId * 10 + 3, "Mechanical Keyboard", new BigDecimal("1500.00"), 10), 2);
        return order;
    }

    private void check(String what, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("  PASS  " + what);
        } else {
            failed++;
            System.out.println("  FAIL  " + what);
        }
    }
}
