package com.paynest.config;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashSet;
import java.util.Set;

import com.paynest.shared.BankIds;

/**
 * Everything the routing policy needs to know about ONE processor, in one immutable place: which
 * banks it supports, which amounts it is preferred for, and the largest amount it will accept.
 *
 * <p>The routing rules and the simulated provider both read this same object, so what the router
 * believes about a provider and what the provider actually enforces cannot drift apart.
 *
 * @param providerName     stable id, e.g. "PROVIDER_A"
 * @param supportedBanks   banks this processor can settle with (normalised, never empty)
 * @param preferredMinimum smallest amount this provider is PREFERRED for. It exists so small
 *                         payments are not sent to an expensive rail; it is not a hard limit
 * @param ceiling          largest single amount the provider accepts (a hard limit)
 */
public record ProviderPolicy(String providerName, Set<String> supportedBanks,
                             BigDecimal preferredMinimum, BigDecimal ceiling) {

    public ProviderPolicy {
        if (providerName == null || providerName.isBlank()) {
            throw new IllegalArgumentException("Provider name must not be blank");
        }
        if (supportedBanks == null || supportedBanks.isEmpty()) {
            throw new IllegalArgumentException(providerName + " must support at least one bank");
        }
        Set<String> normalised = new LinkedHashSet<>();
        for (String bank : supportedBanks) {
            normalised.add(BankIds.normalise(bank));
        }
        supportedBanks = Set.copyOf(normalised);

        if (preferredMinimum == null || ceiling == null) {
            throw new IllegalArgumentException(providerName + " needs a preferred minimum and a ceiling");
        }
        preferredMinimum = preferredMinimum.setScale(2, RoundingMode.HALF_UP);
        ceiling = ceiling.setScale(2, RoundingMode.HALF_UP);
        if (preferredMinimum.signum() < 0) {
            throw new IllegalArgumentException(providerName + " preferred minimum must not be negative");
        }
        if (ceiling.compareTo(preferredMinimum) < 0) {
            throw new IllegalArgumentException(providerName + " ceiling must not be below its preferred minimum");
        }
    }

    public boolean supportsBank(String bank) {
        return supportedBanks.contains(BankIds.normalise(bank));
    }

    /** Inclusive at both ends: exactly the preferred minimum, and exactly the ceiling, are inside. */
    public boolean withinPreferredBand(BigDecimal amount) {
        return amount.compareTo(preferredMinimum) >= 0 && withinCeiling(amount);
    }

    /** Inclusive: an amount equal to the ceiling is accepted. */
    public boolean withinCeiling(BigDecimal amount) {
        return amount.compareTo(ceiling) <= 0;
    }
}
