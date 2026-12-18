package com.paynest.risk;
import java.time.Instant;

import com.paynest.domain.Transaction;
/** History boundary kept separate so in-memory storage can later be replaced by a durable store. */
public interface TransactionHistory {
    long countForBankBetween(String bank, Instant since, Instant through);
    void record(Transaction transaction);
}
