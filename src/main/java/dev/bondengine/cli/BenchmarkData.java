package dev.bondengine.cli;

import dev.bondengine.domain.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/** Deterministic synthetic portfolio (fixed seed) for benchmarks. Half price-quoted (prices derived from a yield, so always attainable), half yield-quoted. */
public final class BenchmarkData {
    private static final dev.bondengine.engine.BondEngine ENGINE = new dev.bondengine.engine.BondEngine();

    private BenchmarkData() {}

    public static List<PricingRequest> portfolio(int n, long seed) {
        SplittableRandom r = new SplittableRandom(seed);
        Frequency[] fs = {Frequency.ANNUAL, Frequency.SEMI_ANNUAL, Frequency.QUARTERLY};
        DayCountConvention[] dcs = DayCountConvention.values();
        LocalDate settle = LocalDate.of(2026, 12, 7);
        List<PricingRequest> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            LocalDate issue = settle.minusDays(r.nextInt(1, 3650));
            LocalDate maturity = settle.plusDays(r.nextInt(30, 30 * 365));
            BigDecimal coupon = BigDecimal.valueOf(r.nextInt(0, 1500), 4);
            Bond b = new Bond("B" + i, new BigDecimal("1000000"), coupon, issue, maturity, fs[r.nextInt(fs.length)],
                    dcs[r.nextInt(dcs.length)], BusinessDayConvention.MODIFIED_FOLLOWING);
            BigDecimal y = BigDecimal.valueOf(r.nextInt(100, 1500), 4);
            Quote q = new Quote.Yield(y);
            if (i % 2 == 1) { // price quote derived from a yield so it is always attainable
                BigDecimal clean = ENGINE.price(new PricingRequest(b, settle, q)).cleanPrice();
                q = new Quote.CleanPrice(clean.setScale(4, java.math.RoundingMode.HALF_EVEN));
            }
            out.add(new PricingRequest(b, settle, q));
        }
        return out;
    }
}
