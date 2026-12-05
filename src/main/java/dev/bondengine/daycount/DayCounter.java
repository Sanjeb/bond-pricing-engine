package dev.bondengine.daycount;

import dev.bondengine.domain.DayCountConvention;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;

/**
 * Day-count conventions. {@link #dayCount} is the convention's integer day numerator. {@link #accrualFraction} is
 * computed from integer day counts in BigDecimal, so no binary floating point enters accrued interest or stub coupons.
 */
public sealed interface DayCounter permits DayCounter.Act365F, DayCounter.Thirty360, DayCounter.ActActIcma {

    long dayCount(LocalDate start, LocalDate end);

    /** Year fraction; refStart/refEnd/frequency are used only by ACT/ACT ICMA. */
    double yearFraction(LocalDate start, LocalDate end, LocalDate refStart, LocalDate refEnd, int frequency);

    /**
     * Fraction of the ANNUAL coupon accrued from start to end, within the coupon period [refStart, refEnd]
     * (refStart is the notional start for a front stub). Accrued interest = 100 * couponRate * accrualFraction.
     */
    BigDecimal accrualFraction(LocalDate start, LocalDate end, LocalDate refStart, LocalDate refEnd, int frequency);

    /** num / (frequency * den), exact to 34 significant digits. */
    private static BigDecimal periodRatio(long num, long den, int frequency) {
        if (den <= 0 || frequency <= 0) throw new IllegalArgumentException("accrual needs a positive reference period");
        return BigDecimal.valueOf(num).divide(BigDecimal.valueOf(frequency * den), MathContext.DECIMAL128);
    }

    static DayCounter of(DayCountConvention c) {
        return switch (c) {
            case ACT_365F -> Act365F.INSTANCE;
            case THIRTY_360 -> Thirty360.INSTANCE;
            case ACT_ACT_ICMA -> ActActIcma.INSTANCE;
        };
    }

    final class Act365F implements DayCounter {
        public static final Act365F INSTANCE = new Act365F();
        private Act365F() {}

        public long dayCount(LocalDate s, LocalDate e) { return e.toEpochDay() - s.toEpochDay(); }

        public double yearFraction(LocalDate s, LocalDate e, LocalDate rs, LocalDate re, int f) {
            return dayCount(s, e) / 365.0;
        }

        /** days / 365, independent of the coupon period (so it can differ slightly from c/f per period). */
        public BigDecimal accrualFraction(LocalDate s, LocalDate e, LocalDate rs, LocalDate re, int f) {
            return BigDecimal.valueOf(dayCount(s, e)).divide(BigDecimal.valueOf(365), MathContext.DECIMAL128);
        }
    }

    /** 30/360 Bond Basis (ISDA 2006 4.16(f)): D1=31 -> 30; D2=31 -> 30 only if D1 >= 30. No February rule. */
    final class Thirty360 implements DayCounter {
        public static final Thirty360 INSTANCE = new Thirty360();
        private Thirty360() {}

        public long dayCount(LocalDate s, LocalDate e) {
            int d1 = s.getDayOfMonth(), d2 = e.getDayOfMonth();
            if (d1 == 31) d1 = 30;
            if (d2 == 31 && d1 >= 30) d2 = 30;
            return 360L * (e.getYear() - s.getYear()) + 30L * (e.getMonthValue() - s.getMonthValue()) + (d2 - d1);
        }

        public double yearFraction(LocalDate s, LocalDate e, LocalDate rs, LocalDate re, int f) {
            return dayCount(s, e) / 360.0;
        }

        /**
         * 30/360 days / (f * 30/360 days in the period). Equals days/360 whenever the period has its nominal 360/f
         * days; for end-of-month periods (e.g. Feb 28 -> Aug 31 = 183 days) it keeps accrual bounded by the coupon.
         */
        public BigDecimal accrualFraction(LocalDate s, LocalDate e, LocalDate rs, LocalDate re, int f) {
            return DayCounter.periodRatio(dayCount(s, e), dayCount(rs, re), f);
        }
    }

    /** ACT/ACT ICMA: actual days / (frequency * actual days in reference period). */
    final class ActActIcma implements DayCounter {
        public static final ActActIcma INSTANCE = new ActActIcma();
        private ActActIcma() {}

        public long dayCount(LocalDate s, LocalDate e) { return e.toEpochDay() - s.toEpochDay(); }

        public double yearFraction(LocalDate s, LocalDate e, LocalDate rs, LocalDate re, int f) {
            long ref = dayCount(rs, re);
            if (ref <= 0 || f <= 0) throw new IllegalArgumentException("ACT/ACT ICMA needs a positive reference period");
            return (double) dayCount(s, e) / (f * (double) ref);
        }

        public BigDecimal accrualFraction(LocalDate s, LocalDate e, LocalDate rs, LocalDate re, int f) {
            return DayCounter.periodRatio(dayCount(s, e), dayCount(rs, re), f);
        }
    }
}
