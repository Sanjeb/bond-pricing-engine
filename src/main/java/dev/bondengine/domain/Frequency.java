package dev.bondengine.domain;

/** Coupon frequency. {@code perYear == 0} denotes a zero-coupon bond (single redemption flow). */
public enum Frequency {
    ZERO(0), ANNUAL(1), SEMI_ANNUAL(2), QUARTERLY(4), MONTHLY(12);

    private final int perYear;

    Frequency(int perYear) { this.perYear = perYear; }

    public int perYear() { return perYear; }

    /** Months in one regular coupon period (12 for ZERO, used only as a notional period). */
    public int months() { return perYear == 0 ? 12 : 12 / perYear; }

    /** Compounding frequency used for yield quotation (annual for zero-coupon bonds). */
    public int compounding() { return perYear == 0 ? 1 : perYear; }
}
