package com.paynest.risk;

import java.util.List;
import java.util.Objects;

/**
 * A risk label together with the evidence it was derived from, so the label can always be explained:
 * every signal that was considered is listed, each with its own level and the numbers behind it.
 */
public record RiskAssessment(RiskLevel level, List<String> signals) {

    public RiskAssessment {
        Objects.requireNonNull(level, "level is required");
        signals = List.copyOf(signals);
    }

    /** One readable fragment, e.g. {@code MEDIUM [amount=MEDIUM(R18457.50 >= R10000.00), ...]}. */
    public String summary() {
        return level + " [" + String.join(", ", signals) + "]";
    }
}
