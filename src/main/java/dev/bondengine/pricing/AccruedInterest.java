package dev.bondengine.pricing;

import dev.bondengine.daycount.DayCounter;
import dev.bondengine.domain.CashFlow;
import dev.bondengine.numeric.MoneyMath;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Accrued interest per 100 face, computed exactly in BigDecimal:
 * AI = regularCoupon * DC(accrualStart, settle) / DC(referenceStart, accrualEnd).
 * For a regular period this is coupon * fraction-of-period; for a short stub it is bounded by the stub coupon.
 */
public final class AccruedInterest {
    private AccruedInterest() {}

    /** Index of the first flow whose accrual end is strictly after settlement. */
    public static int currentPeriod(List<CashFlow> flows, LocalDate settle) {
        for (int i = 0; i < flows.size(); i++) {
            if (flows.get(i).accrualEnd().isAfter(settle)) return i;
        }
        throw new IllegalArgumentException("settlement " + settle + " is on or after the last accrual date");
    }

    public static BigDecimal compute(List<CashFlow> flows, LocalDate settle, DayCounter dc, BigDecimal regularCoupon) {
        CashFlow cf = flows.get(currentPeriod(flows, settle));
        long num = dc.dayCount(cf.accrualStart(), settle);
        long den = dc.dayCount(cf.referenceStart(), cf.accrualEnd());
        if (num <= 0 || regularCoupon.signum() == 0) return BigDecimal.ZERO.setScale(MoneyMath.PRICE_SCALE);
        return regularCoupon.multiply(BigDecimal.valueOf(num))
                .divide(BigDecimal.valueOf(den), MoneyMath.PRICE_SCALE, MoneyMath.ROUNDING);
    }
}
