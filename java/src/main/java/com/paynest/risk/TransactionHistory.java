package com.paynest.risk;

import java.time.Duration;
import java.time.Instant;

import com.paynest.domain.Transaction;

/**
 * What the risk evaluator knows about earlier attempts. A transaction carries no customer or account
 * id (only amount, bank and time), so frequency is measured per BANK.
 */
public interface TransactionHistory {

    /** Remembers an attempt. Call it after the attempt has been scored, not before. */
    void record(Transaction transaction);

    /**
     * @return how many remembered attempts were made against {@code bank} in the window
     *         [{@code at - window}, {@code at}], both ends inclusive
     */
    int countAttempts(String bank, Instant at, Duration window);
}
