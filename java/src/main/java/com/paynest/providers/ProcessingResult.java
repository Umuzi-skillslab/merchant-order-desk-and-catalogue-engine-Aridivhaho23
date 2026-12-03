package com.paynest.providers;

import java.util.Objects;

/**
 * The outcome of {@link PaymentProvider#process}. Success carries no failure; a failure always
 * carries its {@link ProviderFailure}.
 */
public record ProcessingResult(boolean successful, ProviderFailure failure) {

    public ProcessingResult {
        if (successful == (failure != null)) {
            throw new IllegalArgumentException("A result is either successful or has a failure, never both or neither");
        }
    }

    public static ProcessingResult success() {
        return new ProcessingResult(true, null);
    }

    public static ProcessingResult failure(ProviderFailure failure) {
        return new ProcessingResult(false, Objects.requireNonNull(failure, "failure is required"));
    }

    /** A short human-readable form for messages. */
    public String describe() {
        return successful ? "accepted" : failure.getDescription();
    }
}
