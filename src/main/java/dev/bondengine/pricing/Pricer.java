package dev.bondengine.pricing;

import dev.bondengine.daycount.DayCounter;
import dev.bondengine.domain.CashFlow;
import dev.bondengine.numeric.MoneyMath;

import java.time.LocalDate;
import java.util.List;

/**
 * Street-convention pricing of the remaining flows:
 * P_dirty(y) = sum_k CF_k * (1 + y/f)^-(w + k), k = 0..n-1,
 * where w = DC(settle, nextCouponEnd) / DC(referenceStart, nextCouponEnd) is the fraction of the current period left.
 * Instances are immutable views of one bond's remaining flows at one settlement date.
 */
public final class Pricer {
    private final double[] amounts;
    private final double[] times; // in coupon periods
    private final int f;

    public Pricer(List<CashFlow> flows, LocalDate settle, DayCounter dc, int compounding) {
        int first = AccruedInterest.currentPeriod(flows, settle);
        CashFlow cur = flows.get(first);
        double w = (double) dc.dayCount(settle, cur.accrualEnd()) / dc.dayCount(cur.referenceStart(), cur.accrualEnd());
        int n = flows.size() - first;
        this.amounts = new double[n];
        this.times = new double[n];
        for (int k = 0; k < n; k++) {
            amounts[k] = flows.get(first + k).amount().doubleValue();
            times[k] = w + k;
        }
        this.f = compounding;
    }

    public int compounding() { return f; }

    public double[] amounts() { return amounts.clone(); }

    public double[] periodTimes() { return times.clone(); }

    public double dirtyPrice(double y) {
        double base = 1.0 + y / f;
        double p = 0.0;
        for (int k = 0; k < amounts.length; k++) p += amounts[k] * StrictMath.pow(base, -times[k]);
        return p;
    }

    /** dP/dy = -sum CF_k * (t_k/f) * (1+y/f)^-(t_k+1). */
    public double dPdy(double y) {
        double base = 1.0 + y / f;
        double d = 0.0;
        for (int k = 0; k < amounts.length; k++) d -= amounts[k] * (times[k] / f) * StrictMath.pow(base, -times[k] - 1);
        return d;
    }

    /** d2P/dy2 = sum CF_k * (t_k/f) * ((t_k+1)/f) * (1+y/f)^-(t_k+2). */
    public double d2Pdy2(double y) {
        double base = 1.0 + y / f;
        double d = 0.0;
        for (int k = 0; k < amounts.length; k++)
            d += amounts[k] * (times[k] / f) * ((times[k] + 1) / f) * StrictMath.pow(base, -times[k] - 2);
        return d;
    }

    /** Present values of each remaining flow (sums to {@link #dirtyPrice}). */
    public double[] presentValues(double y) {
        double[] pv = new double[amounts.length];
        for (int k = 0; k < amounts.length; k++) pv[k] = amounts[k] * MoneyMath.discountFactor(y, f, times[k]);
        return pv;
    }
}
