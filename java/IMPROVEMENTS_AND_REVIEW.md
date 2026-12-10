# Capstone 4 – assessment improvements

## Changes made

1. **Fail-closed bank eligibility**
   - `DefaultRoutingEngine` now rejects a provider configuration unless that provider has an explicit `BankSupportRule` in the eligibility stage.
   - `eligibleProviders` also requires a non-empty eligibility verdict list before a provider can qualify. This protects against the empty-list `allMatch()` behaviour.
   - Added `aProviderWithAnAmountRuleButNoBankSupportRuleIsRejectedFailClosed` to `DefaultRoutingEngineTest`.

2. **Final checkout outcome audit**
   - The existing `[ROUTE]` line remains the record of the routing decision.
   - `RoutedCheckoutService` now writes a linked `[CHECKOUT]` line after the final result is known. It includes order ID, transaction timestamp, bank, amount, selected provider and final outcome.
   - The final event is written for `PAID`, `NO_PROVIDER`, `PROCESSOR_DECLINED` and `PAYMENT_METHOD_DECLINED` outcomes.
   - Added/updated checkout assertions to verify the paired audit events and failure outcomes.

3. **README/demo consistency**
   - Inspected both the supplied README sample and `RoutingDemo`. Both already use `ZZ_BANK` for the unsupported-bank example in this ZIP, so no scenario value needed changing.
   - Clarified the README that routed checkouts produce a `[ROUTE]` decision line followed by a `[CHECKOUT]` outcome line.

## Verification performed

- All production Java sources compiled successfully with Java 21 using `javac --release 21`.
- `com.paynest.app.RoutingDemo` ran successfully and printed `PASS` for the displayed routing scenarios, including unsupported-bank rejection.
- `com.paynest.app.PayNestApplication` ran successfully and emitted matching `[ROUTE]` and `[CHECKOUT]` records for successful and unsuccessful routed checkout attempts.
- **JUnit/Maven tests were not run:** Maven is not installed in the execution environment. Run `mvn test` locally before submission.