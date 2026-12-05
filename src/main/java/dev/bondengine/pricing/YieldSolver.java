package dev.bondengine.pricing;

/**
 * Solves P_dirty(y) = target. Newton-Raphson from an initial guess; if a step is non-finite, leaves the admissible
 * range, or Newton fails to converge within its budget, falls back to bisection on [-0.99, 10], which always
 * converges because price is strictly decreasing in yield for positive flows.
 */
public final class YieldSolver {
    public static final double TOLERANCE = 1e-12;
    public static final int MAX_NEWTON = 50;
    public static final int MAX_BISECTION = 200;
    public static final double LO = -0.99;
    public static final double HI = 10.0;

    public record Solution(double yield, int iterations, boolean usedBisection) {}

    private YieldSolver() {}

    public static Solution solve(Pricer p, double targetDirty, double guess) {
        return solve(p, targetDirty, guess, MAX_NEWTON);
    }

    public static Solution solve(Pricer p, double targetDirty, double guess, int maxNewton) {
        if (!(targetDirty > 0) || !Double.isFinite(targetDirty))
            throw new IllegalArgumentException("target dirty price must be positive and finite, got " + targetDirty);
        if (p.dPdy(guess) == 0.0)
            throw new IllegalArgumentException("yield is undefined: the only remaining cash flow falls at settlement "
                    + "under the day-count convention (zero time to payment), so price does not depend on yield");
        double y = guess;
        int it = 0;
        while (it < maxNewton) {
            it++;
            double fx = p.dirtyPrice(y) - targetDirty;
            double d = p.dPdy(y);
            if (!Double.isFinite(fx) || !Double.isFinite(d) || d == 0.0) break;
            double next = y - fx / d;
            if (!Double.isFinite(next) || next <= LO || next > HI) break;
            if (Math.abs(next - y) < TOLERANCE) return new Solution(next, it, false);
            y = next;
        }
        return bisect(p, targetDirty, it);
    }

    private static Solution bisect(Pricer p, double target, int it) {
        double lo = LO, hi = HI;
        double pLo = p.dirtyPrice(lo), pHi = p.dirtyPrice(hi);
        // prices are rounded to 1e-10, so a quote generated exactly at a bound can sit a hair outside it
        double slack = 1e-9 * Math.max(1.0, target);
        if (target < pHi && target >= pHi - slack) return new Solution(HI, it, true);
        if (target > pLo && target <= pLo + slack) return new Solution(LO, it, true);
        if (target > pLo || target < pHi)
            throw new IllegalArgumentException(String.format(
                    "dirty price %.10f is outside the attainable range [%.6f, %.6f] for yields in [%s, %s]",
                    target, pHi, pLo, LO, HI));
        for (int i = 0; i < MAX_BISECTION; i++) {
            it++;
            double mid = 0.5 * (lo + hi);
            if (p.dirtyPrice(mid) > target) lo = mid; else hi = mid;
            if (hi - lo < TOLERANCE) break;
        }
        return new Solution(0.5 * (lo + hi), it, true);
    }
}
