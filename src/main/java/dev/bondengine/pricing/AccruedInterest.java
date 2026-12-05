package dev.bondengine.pricing;

import dev.bondengine.daycount.DayCounter;
import dev.bondengine.domain.CashFlow;
import dev.bondengine.numeric.MoneyMath;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Accrued interest per 100 face, computed in BigDecimal:
 * AI = 100 * couponRate * accrualFraction(accrualStart, settle, referenceStart, accrualEnd), where the fraction is
 * convention-specific: ACT/365F days/365; ACT/ACT ICMA days/(f * period days); 30/360 30/360-days/(f * period days).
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

    public static BigDecimal compute(List<CashFlow> flows, LocalDate settle, DayCounter dc, BigDecimal couponRate,
                                     int frequency) {
        CashFlow cf = flows.get(currentPeriod(flows, settle));
        if (dc.dayCount(cf.accrualStart(), settle) <= 0 || couponRate.signum() == 0)
            return BigDecimal.ZERO.setScale(MoneyMath.PRICE_SCALE);
        BigDecimal fraction = dc.accrualFraction(cf.accrualStart(), settle, cf.referenceStart(), cf.accrualEnd(), frequency);
        return MoneyMath.HUNDRED.multiply(couponRate).multiply(fraction)
                .setScale(MoneyMath.PRICE_SCALE, MoneyMath.ROUNDING);
    }
}
