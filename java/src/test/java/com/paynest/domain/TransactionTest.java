package com.paynest.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;

class TransactionTest {

    private static final Instant WHEN = Instant.parse("2026-11-27T10:00:00Z");

    @Test
    void keepsTheAmountAsBigDecimalRoundedToCents() {
        assertEquals(new BigDecimal("10.01"), new Transaction(new BigDecimal("10.005"), "FNB", WHEN).getAmount());
        assertEquals(new BigDecimal("10.00"), new Transaction(new BigDecimal("10.004"), "FNB", WHEN).getAmount());
        assertEquals(new BigDecimal("250.00"), new Transaction(new BigDecimal("250"), "FNB", WHEN).getAmount());
    }

    @Test
    void createsAStableUniqueIdForEachTransaction() {
        Transaction first = new Transaction(new BigDecimal("250.00"), "FNB", WHEN);
        Transaction second = new Transaction(new BigDecimal("250.00"), "FNB", WHEN);

        UUID firstId = first.getTransactionId();
        assertEquals(firstId, first.getTransactionId(), "the ID stays the same for this transaction");
        org.junit.jupiter.api.Assertions.assertNotEquals(firstId, second.getTransactionId(),
                "separate transactions receive different IDs");
    }

    @Test
    void normalisesTheBankIdentifier() {
        assertEquals("FNB", new Transaction(BigDecimal.TEN, " fnb ", WHEN).getBank());
        assertEquals("STANDARD_BANK", new Transaction(BigDecimal.TEN, "standard_bank", WHEN).getBank());
    }

    @Test
    void refusesAmountsBelowOneCent() {
        assertThrows(IllegalArgumentException.class, () -> new Transaction(BigDecimal.ZERO, "FNB", WHEN));
        assertThrows(IllegalArgumentException.class, () -> new Transaction(new BigDecimal("-5.00"), "FNB", WHEN));
        // 0.004 rounds to 0.00, so it is not a payable amount.
        assertThrows(IllegalArgumentException.class, () -> new Transaction(new BigDecimal("0.004"), "FNB", WHEN));
        assertEquals(new BigDecimal("0.01"), new Transaction(new BigDecimal("0.005"), "FNB", WHEN).getAmount());
    }

    @Test
    void refusesMissingParts() {
        assertThrows(NullPointerException.class, () -> new Transaction(null, "FNB", WHEN));
        assertThrows(NullPointerException.class, () -> new Transaction(BigDecimal.TEN, "FNB", null));
        assertThrows(IllegalArgumentException.class, () -> new Transaction(BigDecimal.TEN, null, WHEN));
        assertThrows(IllegalArgumentException.class, () -> new Transaction(BigDecimal.TEN, "  ", WHEN));
    }

    @Test
    void fromDoubleIsTheBoundaryAndConvertsExactly() {
        assertEquals(new BigDecimal("250.00"), Transaction.fromDouble(250.0, "FNB", WHEN).getAmount());
        // 0.1 must become exactly 0.10, not 0.1000000000000000055...
        assertEquals(new BigDecimal("0.10"), Transaction.fromDouble(0.1, "FNB", WHEN).getAmount());
    }

    @Test
    void fromDoubleRefusesZeroNegativeNaNAndInfinity() {
        for (double bad : new double[] {0, -1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> Transaction.fromDouble(bad, "FNB", WHEN), "double " + bad);
        }
    }
}
