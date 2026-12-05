package dev.bondengine.daycount;

import dev.bondengine.domain.DayCountConvention;

import java.time.LocalDate;

/**
 * Day-count conventions. {@link #dayCount} is the convention's integer day numerator; accrual fractions within a
 * coupon period are computed as exact ratios of day counts, so no floating point enters accrued interest.
 */
public sealed interface DayCounter permits DayCounter.Act365F, DayCounter.Thirty360, DayCounter.ActActIcma {

    long dayCount(LocalDate start, LocalDate end);

    /** Year fraction; refStart/refEnd/frequency are used only by ACT/ACT ICMA. */
    double yearFraction(LocalDate start, LocalDate end, LocalDate refStart, LocalDate refEnd, int frequency);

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
    }
}
