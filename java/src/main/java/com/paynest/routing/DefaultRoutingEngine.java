package com.paynest.routing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.paynest.config.RoutingConfig;
import com.paynest.domain.Transaction;
import com.paynest.providers.PaymentProvider;
import com.paynest.rules.BankSupportRule;
import com.paynest.rules.RoutingRule;
import com.paynest.rules.RuleRole;

/**
 * The policy-driven router. It contains NO knowledge of specific banks, amounts or providers: those
 * live in the rules and the configuration. It only runs the rules in a defined order and turns what
 * they say into a decision.
 *
 * <h2>The decision, in three fixed stages (see {@link RuleRole})</h2>
 * <ol>
 *   <li><b>Eligibility</b>: a provider is eligible when every eligibility rule for it matches. If NO
 *       provider is eligible the bank is unsupported: no provider, fallbackUsed false, and the
 *       preference and fallback rules never run.</li>
 *   <li><b>Preference</b>: an eligible provider is a primary candidate when it has at least one
 *       preference rule, all of its preference rules match, and it is available. If several
 *       candidates qualify, the conflict policy below picks one.</li>
 *   <li><b>Fallback</b>: only when the bank is supported but there is no primary candidate. The first
 *       fallback rule (by priority) whose provider can take the transaction and is available wins,
 *       with fallbackUsed true.</li>
 * </ol>
 *
 * <h2>Ordering and conflict policy</h2>
 * Rules inside a stage run in ascending priority number (LOWER RUNS FIRST), ties ordered by rule name.
 * When several primary candidates qualify the winner is chosen by this total order:
 * <ol>
 *   <li>the candidate whose best (lowest) preference-rule priority number is lower;</li>
 *   <li>then the candidate listed earlier in {@link RoutingConfig#getProviderPriority()};</li>
 *   <li>then the lower provider name, alphabetically.</li>
 * </ol>
 * There is no "first in the provider list" default: a provider is never chosen unless a rule says so.
 */
public class DefaultRoutingEngine implements RoutingEngine {

    private final Map<String, PaymentProvider> providers = new LinkedHashMap<>();
    private final Map<RuleRole, List<RoutingRule>> rulesByRole = new EnumMap<>(RuleRole.class);
    private final List<String> providerPriority;

    /**
     * @param rules     the rules to run (any order; the engine sorts them)
     * @param providers the providers rules may select, each with a unique name
     * @param config    supplies the declared provider tie-break order
     */
    public DefaultRoutingEngine(List<RoutingRule> rules, List<PaymentProvider> providers, RoutingConfig config) {
        Objects.requireNonNull(rules, "rules are required");
        Objects.requireNonNull(providers, "providers are required");
        Objects.requireNonNull(config, "config is required");
        if (providers.isEmpty()) {
            throw new IllegalArgumentException("At least one provider is required");
        }
        for (PaymentProvider provider : providers) {
            if (this.providers.putIfAbsent(provider.getName(), provider) != null) {
                throw new IllegalArgumentException("Two providers are named " + provider.getName());
            }
        }

        Comparator<RoutingRule> inRunOrder =
                Comparator.comparingInt(RoutingRule::priority).thenComparing(RoutingRule::name);
        for (RuleRole role : RuleRole.values()) {
            rulesByRole.put(role, new ArrayList<>());
        }
        Set<String> seenNames = new java.util.HashSet<>();
        for (RoutingRule rule : rules) {
            if (!this.providers.containsKey(rule.providerName())) {
                throw new IllegalArgumentException("Rule " + rule.name() + " speaks for unknown provider "
                        + rule.providerName());
            }
            if (!seenNames.add(rule.name())) {
                throw new IllegalArgumentException("Two rules are named " + rule.name());
            }
            rulesByRole.get(rule.role()).add(rule);
        }
        rulesByRole.values().forEach(list -> list.sort(inRunOrder));

        // Fail closed: every provider needs an explicit bank allow-list rule.
        // Without this check, allMatch() on an empty list would incorrectly return true.
        for (String providerName : this.providers.keySet()) {
            boolean hasBankSupportRule = rulesByRole.get(RuleRole.ELIGIBILITY).stream()
                    .anyMatch(rule -> rule.providerName().equals(providerName) && rule instanceof BankSupportRule);
            if (!hasBankSupportRule) {
                throw new IllegalArgumentException("Provider " + providerName
                        + " is missing a required bank-support eligibility rule");
            }
        }
        this.providerPriority = List.copyOf(config.getProviderPriority());
    }

    /** What one rule said about one transaction. */
    private record Verdict(RoutingRule rule, boolean matched, String explanation) { }

    /** A provider that passed the preference stage, with the numbers the conflict policy compares. */
    private record Candidate(String provider, int bestPriority, int configRank, List<String> evidence) { }

    @Override
    public RouteDecision route(Transaction transaction) {
        Objects.requireNonNull(transaction, "transaction is required");
        List<String> applied = new ArrayList<>();

        // Stage 1: can anyone serve this bank?
        Map<String, List<Verdict>> eligibility = runStage(RuleRole.ELIGIBILITY, transaction, providers.keySet(), applied);
        Set<String> eligible = eligibleProviders(eligibility);
        if (eligible.isEmpty()) {
            return unsupportedBank(transaction, eligibility, applied);
        }

        // Stage 2: who is the right primary provider?
        Map<String, List<Verdict>> preference = runStage(RuleRole.PREFERENCE, transaction, eligible, applied);
        List<Candidate> qualified = qualifiedCandidates(eligible, eligibility, preference);
        if (!qualified.isEmpty()) {
            return primaryDecision(qualified, applied);
        }

        // Stage 3: bank supported, nobody qualified: engage the fallback.
        return fallbackDecision(transaction, eligible, preference, applied);
    }

    // ------------------------------------------------------------------ stage 1

    private Set<String> eligibleProviders(Map<String, List<Verdict>> eligibility) {
        Set<String> eligible = new java.util.LinkedHashSet<>();
        for (String name : providers.keySet()) {
            List<Verdict> verdicts = eligibility.getOrDefault(name, List.of());
            // Defensive fail-closed guard, even if construction validation changes later.
            if (!verdicts.isEmpty() && verdicts.stream().allMatch(Verdict::matched)) {
                eligible.add(name);
            }
        }
        return eligible;
    }

    private RouteDecision unsupportedBank(Transaction transaction, Map<String, List<Verdict>> eligibility,
                                          List<String> applied) {
        List<String> missing = new ArrayList<>();
        eligibility.values().forEach(list -> list.stream()
                .filter(v -> !v.matched())
                .forEach(v -> missing.add(v.explanation())));
        String reason = "Unsupported bank " + transaction.getBank() + ": no provider supports it ("
                + String.join("; ", missing) + ")";
        return new RouteDecision(null, reason, applied, false);
    }

    // ------------------------------------------------------------------ stage 2

    private List<Candidate> qualifiedCandidates(Set<String> eligible, Map<String, List<Verdict>> eligibility,
                                                Map<String, List<Verdict>> preference) {
        List<Candidate> candidates = new ArrayList<>();
        for (String name : eligible) {
            List<Verdict> verdicts = preference.getOrDefault(name, List.of());
            boolean fits = !verdicts.isEmpty() && verdicts.stream().allMatch(Verdict::matched);
            if (!fits || !providers.get(name).isAvailable()) {
                continue;
            }
            int bestPriority = verdicts.stream().mapToInt(v -> v.rule().priority()).min().orElseThrow();
            int rank = providerPriority.indexOf(name);
            List<String> evidence = new ArrayList<>();
            eligibility.getOrDefault(name, List.of()).forEach(v -> evidence.add(v.explanation()));
            verdicts.forEach(v -> evidence.add(v.explanation()));
            candidates.add(new Candidate(name, bestPriority, rank < 0 ? Integer.MAX_VALUE : rank, evidence));
        }
        candidates.sort(Comparator.comparingInt(Candidate::bestPriority)
                .thenComparingInt(Candidate::configRank)
                .thenComparing(Candidate::provider));
        return candidates;
    }

    private RouteDecision primaryDecision(List<Candidate> qualified, List<String> applied) {
        Candidate winner = qualified.get(0);
        StringBuilder reason = new StringBuilder(winner.provider())
                .append(" selected as primary provider: ")
                .append(String.join("; ", winner.evidence()));
        if (qualified.size() > 1) {
            List<String> names = qualified.stream().map(Candidate::provider).toList();
            reason.append(". Conflict: ").append(String.join(", ", names)).append(names.size() == 2 ? " both qualified; " : " all qualified; ")
                    .append(tieBreakText(winner, qualified.get(1)));
        }
        return new RouteDecision(providers.get(winner.provider()), reason.toString(), applied, false);
    }

    /** Says which level of the conflict policy separated the winner from the runner-up. */
    private static String tieBreakText(Candidate winner, Candidate runnerUp) {
        if (winner.bestPriority() != runnerUp.bestPriority()) {
            return winner.provider() + "'s rule priority " + winner.bestPriority() + " beats "
                    + runnerUp.provider() + "'s " + runnerUp.bestPriority() + " (lower number wins)";
        }
        if (winner.configRank() != runnerUp.configRank()) {
            return "rule priority is equal (" + winner.bestPriority() + "), so " + winner.provider()
                    + " wins because it is listed before " + runnerUp.provider() + " in providerPriority";
        }
        return "rule priority and providerPriority are both equal, so " + winner.provider()
                + " wins alphabetically";
    }

    // ------------------------------------------------------------------ stage 3

    private RouteDecision fallbackDecision(Transaction transaction, Set<String> eligible,
                                           Map<String, List<Verdict>> preference, List<String> applied) {
        List<String> whyNot = new ArrayList<>();
        for (String name : eligible) {
            whyNot.add(whyNotPrimary(name, preference.getOrDefault(name, List.of())));
        }
        String noPrimary = "Bank " + transaction.getBank() + " is supported by " + String.join(", ", eligible)
                + " but no primary provider qualified (" + String.join("; ", whyNot) + ")";

        List<RoutingRule> fallbackRules = rulesByRole.get(RuleRole.FALLBACK);
        if (fallbackRules.isEmpty()) {
            return new RouteDecision(null, noPrimary + "; no fallback rule is configured", applied, false);
        }

        List<String> refused = new ArrayList<>();
        for (RoutingRule rule : fallbackRules) {
            boolean matched = rule.matches(transaction);
            applied.add(rule.name());
            PaymentProvider provider = providers.get(rule.providerName());
            if (matched && provider.isAvailable()) {
                return new RouteDecision(provider,
                        noPrimary + "; fallback engaged: " + rule.explain(transaction), applied, true);
            }
            refused.add(matched ? rule.providerName() + " is unavailable" : rule.explain(transaction));
        }
        return new RouteDecision(null, noPrimary + "; fallback engaged but no fallback provider could take it ("
                + String.join("; ", refused) + ")", applied, true);
    }

    private String whyNotPrimary(String name, List<Verdict> verdicts) {
        List<String> problems = new ArrayList<>();
        if (verdicts.isEmpty()) {
            problems.add(name + " has no preference rule");
        }
        verdicts.stream().filter(v -> !v.matched()).forEach(v -> problems.add(v.explanation()));
        if (!providers.get(name).isAvailable()) {
            problems.add(name + " is unavailable");
        }
        return String.join(" and ", problems);
    }

    // ------------------------------------------------------------------ shared

    /** Runs the rules of one role, in order, for the given providers only, and records each in the audit list. */
    private Map<String, List<Verdict>> runStage(RuleRole role, Transaction transaction, Set<String> onlyProviders,
                                                List<String> applied) {
        Map<String, List<Verdict>> byProvider = new LinkedHashMap<>();
        for (RoutingRule rule : rulesByRole.get(role)) {
            if (!onlyProviders.contains(rule.providerName())) {
                continue;
            }
            boolean matched = rule.matches(transaction);
            applied.add(rule.name());
            byProvider.computeIfAbsent(rule.providerName(), key -> new ArrayList<>())
                    .add(new Verdict(rule, matched, rule.explain(transaction)));
        }
        return byProvider;
    }
}
