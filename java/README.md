# PayNest: Merchant Order Desk, Catalogue Engine and Payment Rails

## Overview

PayNest is a small Java application developed for an early-stage South African fintech scenario.

- **Capstone 1** covers products, customers, orders with line items, and order totals. It calculates the subtotal, 15% VAT and grand total, then prints an order summary.
- **Capstone 3** builds on that foundation by adding a checkout process that can use interchangeable payment methods. The order code does not need to know which payment method is selected.
- **Capstone 4** adds a policy-driven router that picks the upstream payment processor ("Provider A" or "Provider B") for each bank payment, gives the attempt a first-pass risk label before any funds move, and records an auditable reason for every decision.

## Project Structure

```text
java/
├── pom.xml
└── src/
    ├── main/java/com/paynest/
    │   ├── app/
    │   │   ├── PayNestApplication
    │   │   └── RoutingDemo                 (Capstone 4 demonstration)
    │   ├── checkout/
    │   │   ├── CheckoutService
    │   │   ├── RoutedCheckoutService       (Capstone 4 joined to checkout)
    │   │   ├── RoutedCheckoutOutcome
    │   │   └── RoutedCheckoutResult
    │   ├── config/                         (all routing and risk policy)
    │   │   ├── RoutingConfig
    │   │   ├── ProviderPolicy
    │   │   └── RiskPolicy
    │   ├── domain/
    │   │   ├── Customer
    │   │   ├── InsufficientStockException
    │   │   ├── Order
    │   │   ├── OrderItem
    │   │   ├── PaymentStatus
    │   │   ├── Product
    │   │   └── Transaction
    │   ├── payment/
    │   │   ├── PaymentMethod
    │   │   ├── PaymentProcessing
    │   │   ├── PaymentProcessor
    │   │   └── rails/
    │   │       ├── AbstractPaymentMethod
    │   │       ├── BitcoinExchangeRate
    │   │       ├── BitcoinPayment
    │   │       ├── BuyNowPayLaterPayment
    │   │       ├── CardDetails
    │   │       ├── CardPayment
    │   │       ├── CardScheme
    │   │       ├── EftMode
    │   │       ├── EftPayment
    │   │       ├── Refundable
    │   │       ├── SplitPayment
    │   │       ├── VoucherPayment
    │   │       └── WalletPayment
    │   ├── providers/                      (simulated upstream processors)
    │   │   ├── PaymentProvider
    │   │   ├── BasePaymentProvider
    │   │   ├── ProviderA
    │   │   ├── ProviderB
    │   │   ├── ProcessingResult
    │   │   └── ProviderFailure
    │   ├── risk/
    │   │   ├── RiskEvaluator
    │   │   ├── BasicRiskEvaluator
    │   │   ├── RiskAssessment
    │   │   ├── RiskLevel
    │   │   ├── TransactionHistory
    │   │   └── InMemoryTransactionHistory
    │   ├── routing/
    │   │   ├── RoutingEngine
    │   │   ├── DefaultRoutingEngine
    │   │   ├── RouteDecision
    │   │   └── DecisionLogger
    │   ├── rules/
    │   │   ├── RoutingRule
    │   │   ├── AbstractRoutingRule
    │   │   ├── RuleRole
    │   │   ├── RulePriority
    │   │   ├── BankSupportRule
    │   │   ├── AmountRoutingRule
    │   │   ├── FallbackRule
    │   │   └── RoutingRules
    │   ├── service/
    │   │   ├── OrderService
    │   │   └── OrderSummaryPrinter
    │   └── shared/
    │       ├── BankIds
    │       └── RandFormat
    └── test/java/com/paynest/
        └── mirrors the main source packages
```

## Features

### Capstone 1

- Products have an ID, name, price and stock quantity. Product data is validated, and stock cannot be negative.
- Customers have validated email addresses.
- Orders can contain multiple line items. Stock is checked and reduced when an item is added to an order.
- The order subtotal, 15% VAT and grand total are calculated using `BigDecimal`, with `RoundingMode.HALF_UP` and two decimal places.
- `OrderSummaryPrinter` produces a formatted order summary. Currency formatting uses `Locale.US` to keep the decimal separator consistent across computers.

### Capstone 3

- `PaymentMethod` defines the common payment contract: `boolean processPayment(double amount)` and `String getPaymentType()`.
- `AbstractPaymentMethod` provides shared payment-label handling and amount validation. Individual payment classes implement their own payment rules.
- The application demonstrates seven payment options: `CardPayment`, `EftPayment`, `WalletPayment`, `VoucherPayment`, `BitcoinPayment`, `BuyNowPayLaterPayment` and `SplitPayment`.
- `EftPayment` runs in one of two `EftMode` values, `STANDARD` (the default) or `INSTANT`. The payment label stays `EFT` in both, and the demonstration runs both modes.
- `SplitPayment` is a composite payment method that combines allocations across multiple payment instruments.
- Card details are validated for card number format, Luhn checksum, supported network, expiry date and CVV. Only the last four card-number digits are retained.
- `CheckoutService` coordinates checkout, while `PaymentProcessor` processes the selected `PaymentMethod`. The `Order` class remains responsible for order state and totals.
- Voucher payments check the available voucher balance before redemption.
- Bitcoin payments convert the Rand order total using an injected ZAR-per-BTC quote provider. The demonstration uses a simulated quote, not a live market rate.
- `Refundable` is a separate capability implemented by card, wallet and voucher payments. The simulation tracks successful charges and prevents refunds beyond the remaining refundable amount. Bitcoin, EFT and buy-now-pay-later payments do not implement this interface.
- `CheckoutService` receives the `PaymentProcessing` abstraction through its constructor. This keeps checkout independent of the concrete payment processor.
- Split payment accepts refundable payment instruments and compensates earlier successful allocations in reverse order if a later allocation fails.
- Failure scenarios include insufficient wallet or voucher balances, invalid amounts, a missing payment method, a payment method that throws an exception, an empty order, duplicate payment attempts, split-allocation mismatches, BNPL credit-limit failures and refund-limit violations.
- `PaymentStatus` represents an order's payment state: `UNPAID`, `PAYMENT_FAILED` or `PAID`. `Order.getPaymentStatus()` exposes the state, while `isPaid()` remains available as a convenience method.
- `PayNestApplication` prints the summary for order #1 and passes that same order to the first demonstration checkout. The remaining payment demonstrations use fresh orders so that an order is not charged more than once.

### Capstone 4

- `Transaction` is the unit that is routed and risk-scored: it has a UUID transaction ID, a `BigDecimal` amount (rounded to cents), a bank identifier (case-insensitive) and an `Instant`. The UUID is generated once when the transaction is created and remains unchanged throughout checkout. `double` appears only at one boundary, `Transaction.fromDouble`; checkout passes `Order.calculateTotalInclVat()` straight through as a `BigDecimal`.
- `RoutingConfig` holds every threshold, bank list, tie-break order and risk setting as typed values (`ProviderPolicy`, `RiskPolicy`). No number is hidden inside a rule.
- Three rule types, each tied to one provider and each driven by configuration: `BankSupportRule` (can this provider serve the bank?), `AmountRoutingRule` (is the amount in the provider's preferred range?) and `FallbackRule` (can the designated fallback take it?). `RoutingRules.fromConfig` builds the standard set for every configured provider.
- `DefaultRoutingEngine` runs the rules in three fixed stages (eligibility, preference, fallback). Inside a stage a **lower priority number runs first and wins conflicts**. When several providers qualify, the winner is chosen by a total order: lowest rule priority number, then position in `providerPriority`, then provider name. There is no "first in the list" default.
- `RouteDecision` carries the chosen provider (or none), a readable reason, the names of the rules that actually ran in order, and `fallbackUsed`.
- **Unsupported bank:** no provider, `fallbackUsed` false, and the reason names the missing support. Fallback rules never run. **Fallback:** only when the bank is supported but no primary provider qualifies; `fallbackUsed` is true and the reason says why.
- `ProviderA` and `ProviderB` are honest simulations with an availability switch and typed failures (`PROVIDER_DOWN`, `BANK_NOT_SUPPORTED`, `AMOUNT_ABOVE_LIMIT`). They enforce their own limits, so wrong routing shows up as a decline.
- `BasicRiskEvaluator` derives the label from two stated inputs: the amount tier and how many attempts hit the same bank inside a sliding window. The label is the highest of the two signals, and `RiskAssessment` lists the evidence.
- `DecisionLogger` writes a `[ROUTE]` line for the routing decision and a matching `[CHECKOUT]` outcome line after checkout. Both lines contain the same transaction UUID, so support staff can trace one payment from its routing decision to its final outcome. The checkout line also contains the order ID, timestamp, bank, amount, provider and final result. The sample below shows the routing-decision lines; live routed checkouts also emit their outcome lines.
- `RoutedCheckoutService` joins this to Capstone 3: transaction, risk label, route decision, provider acceptance, the existing `CheckoutService` charge, and a final outcome audit event. If no provider is chosen or the provider refuses, nothing is charged and the order stays available for another attempt. Use it for bank payments such as card and EFT.
- Default policy (all in `RoutingConfig.defaults()`): Provider A is the low-fee domestic rail (up to R50000.00); Provider B is the higher-fee rail with wider coverage (preferred from R1000.00, up to R5000000.00) and is the designated fallback. Risk is MEDIUM from R10000.00 or 3 attempts on one bank in 10 minutes, and HIGH from R50000.00 or 5 attempts.

#### Sample audit lines

The three scenarios the brief requires (low amount, unsupported bank, fallback), exactly as `RoutingDemo` prints them. The unsupported-bank example uses `ZZ_BANK` in both this README and the executable demo:

```text
[ROUTE] transactionId=<UUID-1> at=2026-11-27T10:00:00Z bank=FNB amount=R250.00 risk=LOW [amount=LOW(R250.00 < R10000.00), velocity=LOW(1 attempt(s) on FNB in 10 min < 3)] provider=PROVIDER_A fallback=false rules=[BANK_SUPPORT:PROVIDER_A, BANK_SUPPORT:PROVIDER_B, AMOUNT_RANGE:PROVIDER_A, AMOUNT_RANGE:PROVIDER_B] reason="PROVIDER_A selected as primary provider: PROVIDER_A supports FNB; R250.00 is inside PROVIDER_A's preferred range (R0.01 to R50000.00)"

[ROUTE] transactionId=<UUID-2> at=2026-11-27T11:00:00Z bank=ZZ_BANK amount=R250.00 risk=LOW [amount=LOW(R250.00 < R10000.00), velocity=LOW(1 attempt(s) on ZZ_BANK in 10 min < 3)] provider=NONE fallback=false rules=[BANK_SUPPORT:PROVIDER_A, BANK_SUPPORT:PROVIDER_B] reason="Unsupported bank ZZ_BANK: no provider supports it (PROVIDER_A does not support ZZ_BANK; PROVIDER_B does not support ZZ_BANK)"

[ROUTE] transactionId=<UUID-3> at=2026-11-27T12:00:00Z bank=FNB amount=R250.00 risk=LOW [amount=LOW(R250.00 < R10000.00), velocity=LOW(1 attempt(s) on FNB in 10 min < 3)] provider=PROVIDER_B fallback=true rules=[BANK_SUPPORT:PROVIDER_A, BANK_SUPPORT:PROVIDER_B, AMOUNT_RANGE:PROVIDER_A, AMOUNT_RANGE:PROVIDER_B, FALLBACK:PROVIDER_B] reason="Bank FNB is supported by PROVIDER_A, PROVIDER_B but no primary provider qualified (PROVIDER_A is unavailable; R250.00 is below PROVIDER_B's preferred minimum of R1000.00); fallback engaged: PROVIDER_B is the designated fallback and can take R250.00 for FNB"
```

A live routed checkout also writes a `[CHECKOUT]` line. Its `transactionId` must match the corresponding `[ROUTE]` line. For example, the following two lines represent one payment (the UUID is illustrative):

```text
[ROUTE] transactionId=1d5780f4-012d-4f32-935d-c73adfa8c372 at=2026-11-27T10:00:00Z bank=FNB amount=R250.00 ...
[CHECKOUT] transactionId=1d5780f4-012d-4f32-935d-c73adfa8c372 orderId=22 at=2026-11-27T10:00:00Z bank=FNB amount=R250.00 provider=PROVIDER_A outcome=PAID
```

The three UUID placeholders in the routing examples stand for independently generated IDs; actual UUID values will differ each time the demo runs. This means the transaction identifiers are intentionally not reproducible, while the fixed timestamps, routing decisions and other demo details remain reproducible.

See [`DESIGN_NOTE_CAPSTONE4.md`](DESIGN_NOTE_CAPSTONE4.md) for the rule priority timeline, two worked decision traces, the trade-offs and how a new provider plugs in.

## How to Test

Requires Java 21 and Maven.

After extracting the ZIP file, open a terminal in the directory that contains the
`merchant-order-desk-and-catalogue-engine-Aridivhaho23` folder. Run:

```bash
cd merchant-order-desk-and-catalogue-engine-Aridivhaho23/java
mvn clean test
```

## How to Run

From the `java` directory, run:

```bash
mvn exec:java
```

The application builds order #1, prints its summary and passes that same `Order` object to the first demonstration checkout. The first payment demonstration uses a card, so the completion message should identify order #1 and show the same grand total as the summary. Each subsequent payment demonstration uses a newly created order. The application also demonstrates rejection of invalid card details.

After the payment demonstration it runs the Capstone 4 demonstration (`RoutingDemo`): the routing scenarios, the risk labels, and real orders paid through the router. Every scenario prints its audit line and then `PASS` or `FAIL`. To run only that part: `mvn exec:java -Dexec.mainClass=com.paynest.app.RoutingDemo`.

## Why the Payment Interface Matters

`CheckoutService` works with the `PaymentMethod` interface instead of checking for specific payment classes. Each payment class provides its own implementation of `processPayment()`, and Java selects the correct implementation at runtime through polymorphism.

When a new payment method is introduced, the usual extension is to create a new class that implements `PaymentMethod` and provide that object to checkout. Checkout does not need another `if` or `switch` branch for the new payment type, and the `Order` class does not need to be changed.

## Refund Design and Real-World Behaviour

`Refundable` is a separate capability rather than part of the `PaymentMethod` contract. Card, wallet and voucher payment classes implement it. The simulation tracks successful charges and prevents refunds above the remaining refundable amount.

In a real card-payment system, the processor or acquirer must process a refund against the original transaction. The application would need to retain the transaction reference and follow the relevant card-scheme and provider rules. A wallet refund is credited back to the same wallet, subject to its ledger and applicable terms. This sample restores voucher value to the same simulated voucher balance; real voucher refunds depend on the voucher terms and applicable consumer law.

EFT returns are generally handled through bank or payment-provider processes and are not guaranteed by a generic application-level reversal method. Bitcoin transactions are generally irreversible once confirmed. A Bitcoin refund is a separate outgoing transaction, not a reversal of the original transfer, so `BitcoinPayment` does not implement `Refundable`.

`BitcoinExchangeRate` supplies the ZAR value of one BTC. A production implementation would need a trusted provider quote with a timestamp and expiry, handling for quote changes and network fees, and a policy for the required blockchain confirmations. This project only simulates the payment request; it does not connect to a wallet, exchange, card processor or blockchain.

## Business Rules

- The amount charged at checkout is the order grand total (subtotal plus VAT), calculated by `Order.calculateTotalInclVat()`. The printed summary uses the same total calculation.
- The payment contract accepts a `double`, as specified in the project brief. The Capstone 1 total is calculated as a `BigDecimal` and converted to `double` in one place: `CheckoutService.checkout()`.
- Amounts are formatted with two decimal places and a consistent decimal separator, for example `R18457.50`.
- A failed payment leaves the order unpaid and available for another payment attempt.
- A paid order cannot be charged again, and its items can no longer be changed.
- Routing: a lower rule priority number runs first and wins; a tie is broken by `providerPriority`, then by name. Threshold boundaries are inclusive (exactly R50000.00 still fits Provider A; exactly R1000.00 is inside Provider B's preferred range).
- An unsupported bank gives no provider and `fallbackUsed` false. The fallback stage engages only when the bank is supported but no primary provider qualifies; then `fallbackUsed` is true, even in the rare case where the fallback provider itself cannot take the payment (the reason says so and no provider is chosen).
- Every risk label is derivable from the amount thresholds and the attempt count in the window; the label is advisory and does not block a payment.

## Known Limitations

- Payment rails are simulations. The application does not connect to a bank, card network or payment gateway. Do not use real card details.
- Routing and risk are simulations. Provider outages are switched on and off in code, and the risk history lives in memory only. A `Transaction` has no customer or account id, so attempt frequency is measured per bank, not per customer.
- If a provider accepts a routed payment but the customer's payment method then fails, the order stays unpaid. A real system would also void the provider's authorisation; the simulation holds none.
- Stock is reduced when an item is added to an order and is not automatically restored if the order is abandoned.
- `double` cannot represent all decimal monetary values exactly. It is used for payment processing because the project brief specifies it; a production financial application should use an appropriate decimal-money representation throughout.

## Author

**Name:** Aridivhaho Junior Nemadodzi

**Coursework:** Capstone 1, Capstone 3 and Capstone 4 — Java Programming

## Academic Use

This project was developed for educational purposes as part of a Java programming capstone assessment.
