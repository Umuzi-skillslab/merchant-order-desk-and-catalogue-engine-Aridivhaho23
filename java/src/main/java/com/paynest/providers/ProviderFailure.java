package com.paynest.providers;

/** Why a processor refused an attempt. Typed, so callers and logs never parse message text. */
public enum ProviderFailure {

    /** The provider is switched off (an outage). */
    PROVIDER_DOWN("provider is unavailable"),

    /** The provider cannot settle with this bank: the "wrong routing" decline. */
    BANK_NOT_SUPPORTED("bank is not supported by this provider"),

    /** The amount is above the largest single amount the provider accepts. */
    AMOUNT_ABOVE_LIMIT("amount is above the provider's ceiling");

    private final String description;

    ProviderFailure(String description) {
        this.description = description;
    }

    public String getDescription() {
        return description;
    }
}
