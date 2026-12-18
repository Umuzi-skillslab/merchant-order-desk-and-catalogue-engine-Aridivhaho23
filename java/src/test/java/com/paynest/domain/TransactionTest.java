package com.paynest.domain;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import org.junit.jupiter.api.Test;

class TransactionTest {
    @Test
    void eachTransactionGetsAStableUniqueId() {
        Instant sameTime = Instant.parse("2026-11-27T10:00:00Z");
        Transaction first = new Transaction(new BigDecimal("250.00"), "FNB", sameTime);
        Transaction second = new Transaction(new BigDecimal("250.00"), "FNB", sameTime);

        assertNotNull(first.getTransactionId());
        assertEquals(first.getTransactionId(), first.getTransactionId());
        assertNotEquals(first.getTransactionId(), second.getTransactionId());
    }
}
