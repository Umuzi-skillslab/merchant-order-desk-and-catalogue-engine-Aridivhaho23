package com.paynest.payment;
import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

import com.paynest.checkout.CheckoutService;
import com.paynest.config.RoutingConfig;
import com.paynest.domain.Customer;
import com.paynest.domain.Order;
import com.paynest.domain.Product;
import com.paynest.providers.ProviderA;
import com.paynest.providers.ProviderB;
import com.paynest.risk.BasicRiskEvaluator;
import com.paynest.risk.InMemoryTransactionHistory;
import com.paynest.risk.RiskConfig;
import com.paynest.routing.DecisionLogger;
import com.paynest.routing.DefaultRoutingEngine;
import com.paynest.rules.AmountRoutingRule;
import com.paynest.rules.BankSupportRule;
import com.paynest.rules.FallbackRule;
import com.paynest.rules.RoutingRule;
class RoutedPaymentProcessingTest {
    @Test void routedCheckoutUsesConfiguredProcessorAndExistingPaymentMethod(){
        RoutingConfig config=RoutingConfig.demoDefaults(); ProviderA a=new ProviderA(); ProviderB b=new ProviderB();
        var rules=List.<RoutingRule>of(new BankSupportRule(10,"ProviderA",config),new BankSupportRule(10,"ProviderB",config),
                new AmountRoutingRule(20,"ProviderA",config),new AmountRoutingRule(20,"ProviderB",config),new FallbackRule(100,config));
        InMemoryTransactionHistory history=new InMemoryTransactionHistory();
        BasicRiskEvaluator risk=new BasicRiskEvaluator(RiskConfig.defaults(),history);
        var routing=new DefaultRoutingEngine(rules,List.of(a,b),config);
        var processing=new RoutedPaymentProcessing(routing,risk,history,new PaymentProcessor(),new DecisionLogger());
        CheckoutService checkout=new CheckoutService(processing);
        Order order=new Order(900,new Customer(900,"Test Customer","test@example.com"));
        order.addItem(new Product(900,"Test item",new BigDecimal("100.00"),5),1);
        assertTrue(checkout.checkout(order,new com.paynest.payment.rails.EftPayment(),"ABSA"));
        assertTrue(order.isPaid());
    }
    @Test void highRiskAttemptIsHeldBeforePaymentMethodRuns(){
        RoutingConfig config=RoutingConfig.demoDefaults(); ProviderA a=new ProviderA(); ProviderB b=new ProviderB();
        var rules=List.<RoutingRule>of(new BankSupportRule(10,"ProviderA",config),new BankSupportRule(10,"ProviderB",config),
                new AmountRoutingRule(20,"ProviderA",config),new AmountRoutingRule(20,"ProviderB",config),new FallbackRule(100,config));
        var history=new InMemoryTransactionHistory();
        var processing=new RoutedPaymentProcessing(new DefaultRoutingEngine(rules,List.of(a,b),config),
                new BasicRiskEvaluator(RiskConfig.defaults(),history),history,new PaymentProcessor(),new DecisionLogger());
        final boolean[] invoked={false};
        PaymentMethod spy=new PaymentMethod(){public boolean processPayment(double amount){invoked[0]=true;return true;} public String getPaymentType(){return "TEST";}};
        assertFalse(processing.processPayment(spy,25000.00,"ABSA"));
        assertFalse(invoked[0]);
    }
}
