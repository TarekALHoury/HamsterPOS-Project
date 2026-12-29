package edu.csc320.pos;

import static org.junit.jupiter.api.Assertions.*;

import edu.csc320.pos.common.CashPayout;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

class CashPayoutTest {
    private static final BigDecimal RATE = BigDecimal.valueOf(90000);
    // $2 + 500,000 LBP paid for $5, as stored with 12 decimals.
    private static final BigDecimal CHANGE = new BigDecimal("2.555555555556");

    @Test
    void acceptsEitherCurrencyOrBothWithSmallRounding() {
        assertTrue(CashPayout.parse("", "230,000").matches(CHANGE, RATE));
        assertTrue(CashPayout.parse("2.56", "").matches(CHANGE, RATE));
        assertTrue(CashPayout.parse("2", "50000").matches(CHANGE, RATE));
        assertEquals("$0.00 + 230,000 LBP", CashPayout.allLbp(CHANGE, RATE).describe());
        assertEquals("$2.56 + 0 LBP", CashPayout.allUsd(CHANGE).describe());
    }

    @Test
    void rejectsWrongOrImpossibleAmounts() {
        assertFalse(CashPayout.parse("", "229000").matches(CHANGE, RATE));
        assertFalse(CashPayout.parse("2.55", "").matches(CHANGE, RATE));
        assertThrows(
                IllegalArgumentException.class,
                () -> CashPayout.parse("3", "").validate(CHANGE, RATE));
        assertThrows(IllegalArgumentException.class, () -> CashPayout.parse("-1", "320000"));
        assertThrows(IllegalArgumentException.class, () -> CashPayout.parse("1.005", ""));
        assertThrows(IllegalArgumentException.class, () -> CashPayout.parse("", "0.5"));
        assertThrows(IllegalArgumentException.class, () -> CashPayout.parse("abc", ""));
    }

    @Test
    void nothingIsNeededForATinyRemainder() {
        assertFalse(CashPayout.needed(new BigDecimal("0.000000000004"), RATE));
        assertTrue(CashPayout.needed(new BigDecimal("0.01"), RATE));
    }
}
