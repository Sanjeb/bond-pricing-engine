package dev.bondengine.engine;

import dev.bondengine.daycount.DayCounter;
import dev.bondengine.domain.Bond;
import dev.bondengine.domain.CashFlow;
import dev.bondengine.domain.PricingRequest;
import dev.bondengine.domain.PricingResult;
import dev.bondengine.domain.Quote;
import dev.bondengine.domain.RiskMetrics;
import dev.bondengine.numeric.MoneyMath;
import dev.bondengine.pricing.AccruedInterest;
import dev.bondengine.pricing.Pricer;
import dev.bondengine.pricing.YieldSolver;
import dev.bondengine.risk.RiskCalculator;
import dev.bondengine.schedule.ScheduleGenerator;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ForkJoinPool;

/** Stateless, thread-safe facade. */
public final class BondEngine {

    /** Per-item batch outcome: exactly one of result / error is non-null. */
    public record Outcome(PricingResult result, String error) {}

    public PricingResult price(PricingRequest req) {
        Bond bond = req.bond();
        int f = bond.frequency().compounding();
        DayCounter dc = DayCounter.of(bond.dayCount());
        List<CashFlow> flows = ScheduleGenerator.generate(bond);
        BigDecimal regular = MoneyMath.HUNDRED.multiply(bond.couponRate())
                .divide(BigDecimal.valueOf(f), MathContext.DECIMAL128);
        BigDecimal accrued = AccruedInterest.compute(flows, req.settlementDate(), dc, regular);
        Pricer pricer = new Pricer(flows, req.settlementDate(), dc, f);

        double y;
        BigDecimal dirty, clean, yieldOut;
        int iterations = 0;
        switch (req.quote()) {
            case Quote.Yield q -> {
                y = q.value().doubleValue();
                dirty = MoneyMath.price(pricer.dirtyPrice(y));
                clean = dirty.subtract(accrued);
                yieldOut = q.value().setScale(MoneyMath.YIELD_SCALE, MoneyMath.ROUNDING);
            }
            case Quote.CleanPrice q -> {
                clean = q.value().setScale(MoneyMath.PRICE_SCALE, MoneyMath.ROUNDING);
                dirty = clean.add(accrued);
                double guess = bond.couponRate().signum() > 0 ? bond.couponRate().doubleValue() : 0.05;
                YieldSolver.Solution s = YieldSolver.solve(pricer, dirty.doubleValue(), guess);
                y = s.yield();
                iterations = s.iterations();
                yieldOut = MoneyMath.yield(y);
            }
        }
        RiskMetrics risk = RiskCalculator.compute(pricer, y);
        BigDecimal amount = dirty.multiply(bond.faceValue())
                .divide(MoneyMath.HUNDRED, MoneyMath.MONEY_SCALE, MoneyMath.ROUNDING);
        int first = AccruedInterest.currentPeriod(flows, req.settlementDate());
        return new PricingResult(bond.id(), req.settlementDate(), clean, dirty, accrued, yieldOut, amount, risk,
                flows.subList(first, flows.size()), iterations);
    }

    /** Prices in parallel on the common pool; output order equals input order. Fails fast on the first error. */
    public List<PricingResult> priceAll(List<PricingRequest> reqs) {
        return reqs.parallelStream().map(this::price).toList();
    }

    /** Parallel batch on a dedicated pool of the given size; never throws per item. Order preserved. */
    public List<Outcome> priceAll(List<PricingRequest> reqs, int parallelism) {
        ForkJoinPool pool = new ForkJoinPool(parallelism);
        try {
            return pool.submit(() -> reqs.parallelStream().map(this::safePrice).toList()).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        } finally {
            pool.shutdown();
        }
    }

    public Outcome safePrice(PricingRequest r) {
        try {
            return new Outcome(price(r), null);
        } catch (RuntimeException e) {
            return new Outcome(null, r.bond().id() + ": " + e.getMessage());
        }
    }
}
