package com.paynest.shared;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class SharedHelpersTest {

    @Test
    void bankIdsAreTrimmedAndUpperCased() {
        assertEquals("FNB", BankIds.normalise(" fnb "));
        assertEquals("STANDARD_BANK", BankIds.normalise("Standard_Bank"));
    }

    @Test
    void blankBankIdsAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> BankIds.normalise(null));
        assertThrows(IllegalArgumentException.class, () -> BankIds.normalise(""));
        assertThrows(IllegalArgumentException.class, () -> BankIds.normalise("   "));
    }

    @Test
    void randFormatHandlesBigDecimalWithTwoDecimals() {
        assertEquals("R250.00", RandFormat.format(new BigDecimal("250")));
        assertEquals("R18457.50", RandFormat.format(new BigDecimal("18457.5")));
        assertEquals("R0.01", RandFormat.format(new BigDecimal("0.005")));
    }

    @Test
    void bigDecimalAndDoubleFormatsAgree() {
        assertEquals(RandFormat.format(18457.50), RandFormat.format(new BigDecimal("18457.50")));
    }
}
