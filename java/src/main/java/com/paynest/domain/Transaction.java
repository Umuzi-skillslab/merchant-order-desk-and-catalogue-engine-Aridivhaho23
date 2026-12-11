package com.paynest.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.paynest.shared.BankIds;
import com.paynest.shared.RandFormat;

/**
 * One routable payment attempt: how much, against which bank, and when. This is the unit that is
 * risk-scored and routed.
 *
 * <p>The amount is a {@link BigDecimal} rounded to cents (HALF_UP, the same rule {@code Order}
 * uses), so thresholds are compared exactly. {@code double} appears only at a boundary, in
 * {@link #fromDouble(double, String, Instant)}.
 *
 * <p>The bank identifier is normalised (trimmed, upper-case) on the way in, see {@link BankIds}.
 */
public final class Transaction {

    // Created once when this transaction enters the system; shared by every audit event.
    private final UUID transactionId;
    private final BigDecimal amount;
    private final String bank;
    private final Instant timestamp;

    /**
     * @param amount    the Rand amount, at least R0.01 once rounded to cents
     * @param bank      the bank identifier (must not be blank)
     * @param timestamp when the attempt was made
     */
    public Transaction(BigDecimal amount, String bank, Instant timestamp) {
        Objects.requireNonNull(amount, "amount is required");
        Objects.requireNonNull(timestamp, "timestamp is required");
        BigDecimal cents = amount.setScale(2, RoundingMode.HALF_UP);
        if (cents.signum() <= 0) {
            throw new IllegalArgumentException("amount must be at least R0.01 but was " + amount.toPlainString());
        }
        this.transactionId = UUID.randomUUID();
        this.amount = cents;
        this.bank = BankIds.normalise(bank);
        this.timestamp = timestamp;
    }

    /**
     * BOUNDARY ONLY: for callers that still hold a {@code double} (the Capstone 3 payment contract
     * works in double). Everything after this call uses the exact BigDecimal.
     */
    public static Transaction fromDouble(double amount, String bank, Instant timestamp) {
        // Every comparison with NaN is false, and MAX_VALUE is the largest ordinary double,
        // so this single test refuses zero, negatives, NaN and infinity.
        if (!(amount > 0 && amount <= Double.MAX_VALUE)) {
            throw new IllegalArgumentException("amount must be a positive number but was " + amount);
        }
        return new Transaction(BigDecimal.valueOf(amount), bank, timestamp);
    }

    /** Stable unique identifier used to correlate routing and checkout audit lines. */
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

    @Override
    public String toString() {
        return "Transaction[" + RandFormat.format(amount) + " " + bank + " @ " + timestamp + "]";
    }
}
