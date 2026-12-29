package edu.csc320.pos.common;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * The cash actually handed to a customer (change or a refund): US dollars, Lebanese pounds or both.
 */
public record CashPayout(BigDecimal usd, BigDecimal lbp) {
    /** How far a payout may be from the amount due, because of small change. */
    private static final BigDecimal TOLERANCE_LBP = BigDecimal.valueOf(500);

    /** Dollars are limited to cents and pounds to whole pounds; neither can be negative. */
    public CashPayout {
        if (usd.signum() < 0 || lbp.signum() < 0)
            throw new IllegalArgumentException("Amounts cannot be negative.");
        if (usd.stripTrailingZeros().scale() > 2)
            throw new IllegalArgumentException("US dollars can have at most 2 decimals.");
        if (lbp.stripTrailingZeros().scale() > 0)
            throw new IllegalArgumentException("Lebanese pounds must be a whole number.");
    }

    /** Reads the two text boxes; an empty box means zero. */
    public static CashPayout parse(String usd, String lbp) {
        return new CashPayout(number(usd), number(lbp));
    }

    private static BigDecimal number(String text) {
        String value = text.replace(",", "").trim();
        if (value.isEmpty()) return BigDecimal.ZERO;
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Enter numbers only.");
        }
    }

    /** 500 LBP, or half a US cent if the rate makes that bigger. */
    public static BigDecimal tolerance(BigDecimal rate) {
        return TOLERANCE_LBP.max(rate.multiply(new BigDecimal("0.005")));
    }

    /** Whether an amount is large enough that something has to be handed out. */
    public static boolean needed(BigDecimal dueUsd, BigDecimal rate) {
        return dueUsd.multiply(rate).compareTo(tolerance(rate)) > 0;
    }

    /** The whole amount in dollars, rounded to cents. */
    public static CashPayout allUsd(BigDecimal dueUsd) {
        return new CashPayout(dueUsd.setScale(2, RoundingMode.HALF_UP), BigDecimal.ZERO);
    }

    /** The whole amount in pounds, rounded to the nearest 1,000. */
    public static CashPayout allLbp(BigDecimal dueUsd, BigDecimal rate) {
        BigDecimal thousands =
                dueUsd.multiply(rate).divide(BigDecimal.valueOf(1000), 0, RoundingMode.HALF_UP);
        return new CashPayout(BigDecimal.ZERO, thousands.multiply(BigDecimal.valueOf(1000)));
    }

    /** Pounds handed out above (positive) or below (negative) the amount due, at this rate. */
    public BigDecimal differenceLbp(BigDecimal dueUsd, BigDecimal rate) {
        return usd.multiply(rate).add(lbp).subtract(dueUsd.multiply(rate));
    }

    /** Whether dollars plus pounds add up to the amount due. */
    public boolean matches(BigDecimal dueUsd, BigDecimal rate) {
        return differenceLbp(dueUsd, rate).abs().compareTo(tolerance(rate)) <= 0;
    }

    /** Rejects a payout that does not add up. */
    public void validate(BigDecimal dueUsd, BigDecimal rate) {
        if (!matches(dueUsd, rate))
            throw new IllegalArgumentException(
                    String.format(
                            Locale.US,
                            "USD and LBP handed out must add up to $%,.2f at 1 USD = %,.0f LBP"
                                    + " (within %,.0f LBP).",
                            dueUsd,
                            rate,
                            tolerance(rate)));
    }

    /** Text such as "$2.00 + 270,000 LBP". */
    public String describe() {
        return String.format(Locale.US, "$%,.2f + %,.0f LBP", usd, lbp);
    }
}
