package com.paynest.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/** One bank-scoped payment attempt. Money stays decimal throughout the routing domain. */
public final class Transaction {
    // Created once at intake and reused in every audit record for this transaction.
    private final UUID transactionId = UUID.randomUUID();
    private final BigDecimal amount;
    private final String bank;
    private final Instant timestamp;

    public Transaction(BigDecimal amount, String bank, Instant timestamp) {

        this.amount = Objects.requireNonNull(amount, "amount is required");
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("amount must be positive");
        }
        if (bank == null || bank.isBlank()) {
            throw new IllegalArgumentException("bank is required");
        }
        this.bank = bank.trim().toUpperCase(Locale.ROOT);
        this.timestamp = Objects.requireNonNull(timestamp, "timestamp is required");
    }
    /** Stable identifier used to correlate routing and final checkout audit records. */
    public UUID getTransactionId() {
        return transactionId;
    }
    public BigDecimal getAmount() {
        return amount;
    }
    public String getBank() {
        return bank;
    }
    public Instant getTimestamp() {
        return timestamp;
    }
}
