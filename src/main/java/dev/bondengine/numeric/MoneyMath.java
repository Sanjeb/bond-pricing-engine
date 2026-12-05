package dev.bondengine.numeric;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Numeric policy. Money-like outputs are BigDecimal with HALF_EVEN at fixed scales; discount factors are double
 * computed with {@link StrictMath#pow}, which is bit-for-bit reproducible across JVMs and platforms.
 */
public final class MoneyMath {
    public static final int PRICE_SCALE = 10;
    /** Cash-flow amounts keep 16 dp so rounding cannot accumulate across hundreds of coupons. */
    public static final int CASHFLOW_SCALE = 16;
    public static final int MONEY_SCALE = 2;
    public static final int YIELD_SCALE = 12;
    public static final int RISK_SCALE = 8;
    public static final RoundingMode ROUNDING = RoundingMode.HALF_EVEN;
    public static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private MoneyMath() {}

    public static BigDecimal price(double v) { return of(v, PRICE_SCALE); }

    public static BigDecimal yield(double v) { return of(v, YIELD_SCALE); }

    public static BigDecimal risk(double v) { return of(v, RISK_SCALE); }

    public static BigDecimal of(double v, int scale) {
        if (!Double.isFinite(v)) throw new ArithmeticException("non-finite numeric result: " + v);
        return BigDecimal.valueOf(v).setScale(scale, ROUNDING);
    }

    /** (1 + y/f)^(-t), deterministic. */
    public static double discountFactor(double y, int f, double t) {
        return StrictMath.pow(1.0 + y / f, -t);
    }
}
