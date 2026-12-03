package com.paynest.routing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.paynest.providers.PaymentProvider;

/**
 * The outcome of routing one transaction, written to be audited:
 * <ul>
 *   <li>{@code selectedProvider}: the chosen provider, or null when none could be chosen;</li>
 *   <li>{@code reason}: a readable explanation (which rules matched, how a conflict was settled,
 *       why fallback engaged, or which support is missing);</li>
 *   <li>{@code appliedRules}: the names of the rules that actually ran, in the order they ran;</li>
 *   <li>{@code fallbackUsed}: true when the fallback stage engaged, that is, the bank is supported
 *       but no primary provider qualified. False for an unsupported bank.</li>
 * </ul>
 */
public class RouteDecision {

    private final PaymentProvider selectedProvider;
    private final String reason;
    private final List<String> appliedRules;
    private final boolean fallbackUsed;

    public RouteDecision(
            PaymentProvider selectedProvider,
            String reason,
            List<String> appliedRules,
            boolean fallbackUsed) {
        this.selectedProvider = selectedProvider;
        this.reason = reason;
        this.appliedRules = appliedRules != null
                ? new ArrayList<>(appliedRules)
                : new ArrayList<>();
        this.fallbackUsed = fallbackUsed;
    }

    /** @return the chosen provider, or null when no provider could be chosen */
    public PaymentProvider getSelectedProvider() {
        return selectedProvider;
    }

    public boolean hasSelectedProvider() {
        return selectedProvider != null;
    }

    /** @return the chosen provider's name, or "NONE" */
    public String getSelectedProviderName() {
        return selectedProvider == null ? "NONE" : selectedProvider.getName();
    }

    public String getReason() {
        return reason;
    }

    public List<String> getAppliedRules() {
        return Collections.unmodifiableList(appliedRules);
    }

    public boolean isFallbackUsed() {
        return fallbackUsed;
    }

    @Override
    public String toString() {
        return "RouteDecision[provider=" + getSelectedProviderName() + ", fallback=" + fallbackUsed
                + ", rules=" + appliedRules + ", reason=" + reason + "]";
    }
}
