package com.paynest.risk;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import com.paynest.domain.Transaction;
import com.paynest.shared.BankIds;

/** A simple in-memory history. It forgets everything when the program ends. */
public class InMemoryTransactionHistory implements TransactionHistory {

    private final List<Transaction> attempts = new ArrayList<>();

    @Override
    public synchronized void record(Transaction transaction) {
        attempts.add(transaction);
    }

    @Override
    public synchronized int countAttempts(String bank, Instant at, Duration window) {
        String wanted = BankIds.normalise(bank);
        Instant windowStart = at.minus(window);
        int count = 0;
        for (Transaction attempt : attempts) {
            Instant when = attempt.getTimestamp();
            // Inclusive at both ends; attempts "after" the scored moment never count.
            boolean inWindow = !when.isBefore(windowStart) && !when.isAfter(at);
            if (inWindow && attempt.getBank().equals(wanted)) {
                count++;
            }
        }
        return count;
    }
}
