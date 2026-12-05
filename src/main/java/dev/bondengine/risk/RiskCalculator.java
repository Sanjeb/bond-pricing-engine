package dev.bondengine.risk;

import dev.bondengine.domain.RiskMetrics;
import dev.bondengine.numeric.MoneyMath;
import dev.bondengine.pricing.Pricer;

/**
 * Analytic risk from the closed-form derivatives of P(y) = sum CF_k (1+y/f)^-t_k:
 * Macaulay D = sum (t_k/f) PV_k / P in years  (f * D, the duration in coupon periods, is the elasticity of P
 * w.r.t. (1+y/f) with sign flipped),
 * Modified D = D / (1 + y/f) = -P'(y)/P, Convexity = P''(y)/P, DV01 = -P'(y) * 1e-4 (per 100 face).
 */
public final class RiskCalculator {
    private RiskCalculator() {}

    public static RiskMetrics compute(Pricer p, double y) {
        int f = p.compounding();
        double[] pv = p.presentValues(y);
        double[] t = p.periodTimes();
        double price = 0, weighted = 0;
        for (int k = 0; k < pv.length; k++) {
            price += pv[k];
            weighted += (t[k] / f) * pv[k];
        }
        double mac = weighted / price;
        double mod = mac / (1.0 + y / f);
        double conv = p.d2Pdy2(y) / price;
        double dv01 = -p.dPdy(y) * 1e-4;
        return new RiskMetrics(MoneyMath.risk(mac), MoneyMath.risk(mod), MoneyMath.risk(conv),
                MoneyMath.of(dv01, MoneyMath.PRICE_SCALE));
    }
}
