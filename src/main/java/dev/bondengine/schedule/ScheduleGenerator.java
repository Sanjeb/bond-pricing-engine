package dev.bondengine.schedule;

import dev.bondengine.calendar.BusinessDayAdjuster;
import dev.bondengine.calendar.HolidayCalendar;
import dev.bondengine.daycount.DayCounter;
import dev.bondengine.domain.Bond;
import dev.bondengine.domain.CashFlow;
import dev.bondengine.numeric.MoneyMath;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;

/**
 * Generates coupon periods backward from maturity; any leftover at the front becomes a short stub.
 * Each date is computed as maturity minus k periods (not iteratively) so month-end days do not drift; if maturity is
 * the last day of its month, every coupon date is rolled to month end (end-of-month rule).
 */
public final class ScheduleGenerator {
    private static final int MAX_PERIODS = 12 * 200;

    private ScheduleGenerator() {}

    public static List<CashFlow> generate(Bond bond) {
        int months = bond.frequency().months();
        int f = bond.frequency().compounding();
        LocalDate maturity = bond.maturityDate();
        boolean eom = maturity.equals(maturity.with(TemporalAdjusters.lastDayOfMonth()));

        List<LocalDate> ends = new ArrayList<>(); // descending
        LocalDate d = maturity;
        int k = 0;
        while (d.isAfter(bond.issueDate())) {
            ends.add(d);
            if (++k > MAX_PERIODS) throw new IllegalArgumentException("bond tenor exceeds " + MAX_PERIODS + " periods");
            d = rollBack(maturity, k * months, eom);
        }
        LocalDate refBeforeIssue = d;

        DayCounter dc = DayCounter.of(bond.dayCount());
        HolidayCalendar cal = HolidayCalendar.of(bond.holidays());
        BigDecimal regular = MoneyMath.HUNDRED.multiply(bond.couponRate())
                .divide(BigDecimal.valueOf(f), MathContext.DECIMAL128);

        List<CashFlow> flows = new ArrayList<>(ends.size());
        for (int i = ends.size() - 1; i >= 0; i--) {
            LocalDate end = ends.get(i);
            boolean first = i == ends.size() - 1;
            LocalDate start = first ? bond.issueDate() : ends.get(i + 1);
            LocalDate refStart = first ? refBeforeIssue : start;
            BigDecimal coupon = regular;
            if (!start.equals(refStart)) { // short front stub: convention-specific fraction of the annual coupon
                coupon = MoneyMath.HUNDRED.multiply(bond.couponRate())
                        .multiply(dc.accrualFraction(start, end, refStart, end, f), MathContext.DECIMAL128);
            }
            coupon = coupon.setScale(MoneyMath.CASHFLOW_SCALE, MoneyMath.ROUNDING);
            BigDecimal amount = i == 0 ? coupon.add(MoneyMath.HUNDRED) : coupon;
            LocalDate pay = BusinessDayAdjuster.adjust(end, bond.businessDayConvention(), cal);
            flows.add(new CashFlow(start, end, refStart, pay, coupon, amount));
        }
        return List.copyOf(flows);
    }

    static LocalDate rollBack(LocalDate maturity, int months, boolean eom) {
        LocalDate r = maturity.minusMonths(months);
        return eom ? r.with(TemporalAdjusters.lastDayOfMonth()) : r;
    }
}
