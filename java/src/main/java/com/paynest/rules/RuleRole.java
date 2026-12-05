package com.paynest.rules;

/**
 * What a rule is FOR. The engine runs the roles as three fixed stages, in this order, and applies
 * rule priority within each stage:
 * <ol>
 *   <li>{@link #ELIGIBILITY}: can this provider serve this bank at all? If no provider can, the
 *       transaction stops here ("unsupported bank"); no preference or fallback rule ever runs.</li>
 *   <li>{@link #PREFERENCE}: among eligible providers, which are the right fit (for example by
 *       amount)? A provider that fits and is available is a PRIMARY candidate.</li>
 *   <li>{@link #FALLBACK}: only runs when the bank is supported but no primary candidate qualified.</li>
 * </ol>
 * Stage order is fixed by role (not by priority numbers) so a mistyped priority can never make the
 * fallback run before the primaries, or let an unsupported bank reach a provider.
 */
public enum RuleRole {
    ELIGIBILITY,
    PREFERENCE,
    FALLBACK
}
