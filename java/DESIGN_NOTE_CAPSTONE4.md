# Capstone 4 Design Note: smart rails selection and transaction risk

For each bank payment PayNest answers three questions: **which processor** (Provider A or B), **what risk label**, and **why**. This note shows how the decision is made and how to replay it.

## 1. Rule priority timeline

**A lower priority number runs first and wins conflicts.** Rules are grouped into three fixed stages by their *role*. Priority numbers order rules *inside* a stage (ties are ordered by rule name), so a mistyped number can never make the fallback run before the primary providers.

```text
Transaction (BigDecimal amount, bank, instant)
  |
  |-- risk label (advisory, computed before funds move): amount tier + attempts per bank
  v
STAGE 1  ELIGIBILITY  priority 10   BANK_SUPPORT:<provider>   (one rule per provider)
  |   no provider supports the bank -> STOP
  |   provider = none, fallbackUsed = false, reason "Unsupported bank X ..."
  v
STAGE 2  PREFERENCE   priority 20   AMOUNT_RANGE:<provider>   (eligible providers only)
  |   a provider is a PRIMARY candidate if all its rules match and it is available
  |   one or more candidates -> conflict policy (section 2) picks one -> STOP, fallbackUsed = false
  v
STAGE 3  FALLBACK     priority 90   FALLBACK:<designated provider>
      can take it and is available -> provider = fallback, fallbackUsed = true
      otherwise -> provider = none, fallbackUsed = true, reason says why nothing could be chosen
```

## 2. Conflict policy (always deterministic)

When several providers qualify as primary, the winner is the first by this total order, and the reason text says which step decided:

1. the provider whose best rule has the **lower priority number**;
2. then the provider listed **earlier in `providerPriority`** (cheapest first: A, B);
3. then the **lower provider name**, alphabetically.

A provider is never chosen unless a rule says why. There is no "first in the list" default.

## 3. Risk, derived from stated inputs

The label is the **highest** of two signals (thresholds live in `RoutingConfig.defaults()`; both edges are inclusive):

| Signal | LOW | MEDIUM | HIGH |
|---|---|---|---|
| Amount | below R10000.00 | R10000.00 to R49999.99 | R50000.00 and above |
| Velocity: attempts on the same bank in the last 10 min, counting this one | 1 to 2 | 3 to 4 | 5 or more |

`RiskAssessment` lists each signal with the numbers behind it, so the label can always be explained.

## 4. Two example decision traces

Both use the default policy at `2026-11-27T10:00:00Z`; the rules named are the ones that actually ran, in order.

**Trace 1: low amount.** Input: R250.00, bank FNB, both providers up.

| Rule checked | Result |
|---|---|
| `BANK_SUPPORT:PROVIDER_A` | matches (A supports FNB) |
| `BANK_SUPPORT:PROVIDER_B` | matches (B supports FNB) |
| `AMOUNT_RANGE:PROVIDER_A` | matches (R250.00 is inside R0.01 to R50000.00) |
| `AMOUNT_RANGE:PROVIDER_B` | no match (R250.00 is below B's preferred minimum of R1000.00) |

Decision: **PROVIDER_A**, `fallbackUsed=false`, risk LOW. Reason: *PROVIDER_A selected as primary provider: PROVIDER_A supports FNB; R250.00 is inside PROVIDER_A's preferred range (R0.01 to R50000.00)*. A small payment stays off the expensive rail.

**Trace 2: fallback.** Same input, but Provider A is down.

| Rule checked | Result |
|---|---|
| `BANK_SUPPORT:PROVIDER_A`, `BANK_SUPPORT:PROVIDER_B` | both match |
| `AMOUNT_RANGE:PROVIDER_A` | matches, but A is unavailable, so it does not qualify |
| `AMOUNT_RANGE:PROVIDER_B` | no match (below the R1000.00 preferred minimum) |
| `FALLBACK:PROVIDER_B` | matches (B supports FNB and R250.00 is under its ceiling) |

Decision: **PROVIDER_B**, `fallbackUsed=true`. Reason: *Bank FNB is supported by PROVIDER_A, PROVIDER_B but no primary provider qualified (PROVIDER_A is unavailable; R250.00 is below PROVIDER_B's preferred minimum of R1000.00); fallback engaged: PROVIDER_B is the designated fallback and can take R250.00 for FNB*.

(The third required scenario, an unsupported bank, stops at stage 1: only the two `BANK_SUPPORT` rules run, the provider is `NONE`, `fallbackUsed=false`, and the reason names `ZZ_BANK`. The sample lines are in the README.)

**To replay:** `mvn exec:java -Dexec.mainClass=com.paynest.app.RoutingDemo` prints these and more with `PASS`/`FAIL`. The exact reason strings above are asserted in `DefaultRoutingEngineTest.theDocumentedExampleTracesAreReproducedExactly`.

