package dev.bondengine;

import dev.bondengine.daycount.DayCounter;
import dev.bondengine.domain.*;
import dev.bondengine.engine.BondEngine;
import dev.bondengine.pricing.AccruedInterest;
import dev.bondengine.pricing.Pricer;
import dev.bondengine.schedule.ScheduleGenerator;
import net.jqwik.api.*;
import net.jqwik.api.constraints.IntRange;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Property-based invariants over thousands of random valid bonds. */
class InvariantPropertiesTest {
    static final BondEngine ENGINE = new BondEngine();
    static final LocalDate EPOCH = LocalDate.of(2000, 1, 1);

    record Case(Bond bond, LocalDate settle, double yield) {
        PricingRequest yieldRequest() { return new PricingRequest(bond, settle, new Quote.Yield(BigDecimal.valueOf(yield))); }

        Pricer pricer() {
            return new Pricer(ScheduleGenerator.generate(bond), settle, DayCounter.of(bond.dayCount()),
                    bond.frequency().compounding());
        }
    }

    @Provide
    Arbitrary<Case> cases() {
        return Combinators.combine(
                Arbitraries.integers().between(0, 11_000),          // issue offset (days from 2000-01-01)
                Arbitraries.integers().between(31, 30 * 365),       // tenor in days
                Arbitraries.of(Frequency.class),
                Arbitraries.of(DayCountConvention.class),
                Arbitraries.integers().between(0, 1500),            // coupon bps
                Arbitraries.doubles().between(0, 1),                // settlement position in life
                Arbitraries.integers().between(-200, 2500),         // yield bps
                Arbitraries.of(BusinessDayConvention.class)
        ).as((iss, tenor, f, dc, cpn, pos, ybps, bdc) -> {
            LocalDate issue = EPOCH.plusDays(iss);
            LocalDate maturity = issue.plusDays(tenor);
            BigDecimal coupon = f == Frequency.ZERO ? BigDecimal.ZERO : BigDecimal.valueOf(cpn, 4);
            Bond b = new Bond("P", new BigDecimal("1000000"), coupon, issue, maturity, f, dc, bdc);
            LocalDate settle = issue.plusDays(Math.min(tenor - 1, (long) (pos * tenor)));
            return new Case(b, settle, ybps / 10_000.0);
        });
    }

    @Property(tries = 3000)
    void dirtyEqualsCleanPlusAccruedExactly(@ForAll("cases") Case c) {
        Assume.that(c.pricer().dPdy(c.yield) < 0); // yield undefined when no time remains (see AdversarialTest)
        PricingResult r = ENGINE.price(c.yieldRequest());
        assertEquals(0, r.dirtyPrice().compareTo(r.cleanPrice().add(r.accruedInterest())));
        PricingResult p = ENGINE.price(new PricingRequest(c.bond, c.settle, new Quote.CleanPrice(r.cleanPrice())));
        assertEquals(0, p.dirtyPrice().compareTo(p.cleanPrice().add(p.accruedInterest())));
    }

    @Property(tries = 3000)
    void priceYieldPriceRoundTrip(@ForAll("cases") Case c) {
        Assume.that(c.pricer().dPdy(c.yield) < 0);
        PricingResult fromYield = ENGINE.price(c.yieldRequest());
        PricingResult fromPrice = ENGINE.price(new PricingRequest(c.bond, c.settle, new Quote.CleanPrice(fromYield.cleanPrice())));
        PricingResult again = ENGINE.price(new PricingRequest(c.bond, c.settle, new Quote.Yield(fromPrice.yield())));
        assertEquals(fromYield.cleanPrice().doubleValue(), again.cleanPrice().doubleValue(), 1e-8);
    }

    @Property(tries = 2000)
    void priceStrictlyDecreasingInYield(@ForAll("cases") Case c, @ForAll @IntRange(min = 1, max = 500) int bumpBps) {
        Pricer p = c.pricer();
        assertTrue(p.dirtyPrice(c.yield) > p.dirtyPrice(c.yield + bumpBps / 10_000.0));
    }

    @Property(tries = 3000)
    void accruedBetweenZeroAndOneCoupon(@ForAll("cases") Case c) {
        List<CashFlow> flows = ScheduleGenerator.generate(c.bond);
        CashFlow cur = flows.get(AccruedInterest.currentPeriod(flows, c.settle));
        BigDecimal ai = ENGINE.price(c.yieldRequest()).accruedInterest();
        assertTrue(ai.signum() >= 0, "accrued < 0: " + ai);
        BigDecimal bound = cur.coupon();
        if (c.bond.dayCount() == DayCountConvention.ACT_365F) {
            // ACT/365F accrues days/365 against a fixed c/f coupon, so in a 184-day period AI can slightly exceed
            // the regular coupon; the true bound is 100 * c * DC(refStart, end) / 365.
            long refDays = DayCounter.of(DayCountConvention.ACT_365F).dayCount(cur.referenceStart(), cur.accrualEnd());
            bound = BigDecimal.valueOf(100).multiply(c.bond.couponRate()).multiply(BigDecimal.valueOf(refDays))
                    .divide(BigDecimal.valueOf(365), java.math.MathContext.DECIMAL128);
        }
        assertTrue(ai.compareTo(bound) <= 0, "accrued " + ai + " > bound " + bound);
    }

    @Property(tries = 2000)
    void sumOfDiscountedFlowsEqualsDirty(@ForAll("cases") Case c) {
        PricingResult r = ENGINE.price(c.yieldRequest());
        double sum = 0;
        for (double pv : c.pricer().presentValues(c.yield)) sum += pv;
        assertEquals(r.dirtyPrice().doubleValue(), sum, 1e-9 * Math.max(1, sum));
    }

    @Property(tries = 2000)
    void yieldEqualsCouponOnCouponDateGivesPar(@ForAll("cases") Case c, @ForAll @IntRange(min = 0, max = 1000) int pick) {
        List<CashFlow> flows = ScheduleGenerator.generate(c.bond);
        Assume.that(flows.size() > 1);
        LocalDate couponDate = flows.get(pick % (flows.size() - 1)).accrualEnd();
        PricingResult r = ENGINE.price(new PricingRequest(c.bond, couponDate, new Quote.Yield(c.bond.couponRate())));
        assertEquals(0, r.accruedInterest().signum());
        assertEquals(100.0, r.cleanPrice().doubleValue(), 1e-8);
    }

    @Property(tries = 2000)
    void analyticDv01MatchesBumpAndReprice(@ForAll("cases") Case c) {
        Pricer p = c.pricer();
        double h = 1e-4;
        double bump = (p.dirtyPrice(c.yield - h) - p.dirtyPrice(c.yield + h)) / 2;
        double dv01 = ENGINE.price(c.yieldRequest()).risk().dv01().doubleValue();
        assertEquals(bump, dv01, 1e-9 + 1e-5 * Math.abs(bump));
        // modified duration is the elasticity identity: ModD = MacD / (1 + y/f)
        RiskMetrics rm = ENGINE.price(c.yieldRequest()).risk();
        double expected = rm.macaulayDuration().doubleValue() / (1 + c.yield / c.bond.frequency().compounding());
        assertEquals(expected, rm.modifiedDuration().doubleValue(), 1e-7);
    }

    @Property(tries = 1000)
    void deterministicRepeatRuns(@ForAll("cases") Case c) {
        assertEquals(ENGINE.price(c.yieldRequest()), ENGINE.price(c.yieldRequest()));
        assertEquals(new BondEngine().price(c.yieldRequest()), ENGINE.price(c.yieldRequest()));
    }

    @Property(tries = 20)
    void parallelBatchEqualsSequential(@ForAll("caseLists") List<Case> cs) {
        List<PricingRequest> reqs = new ArrayList<>();
        for (Case c : cs) {
            reqs.add(c.yieldRequest());
            if (c.pricer().dPdy(c.yield) < 0)
                reqs.add(new PricingRequest(c.bond, c.settle, new Quote.CleanPrice(ENGINE.price(c.yieldRequest()).cleanPrice())));
        }
        List<PricingResult> seq = reqs.stream().map(ENGINE::price).toList();
        assertEquals(seq, ENGINE.priceAll(reqs));
        assertEquals(seq, ENGINE.priceAll(reqs, 8).stream().map(BondEngine.Outcome::result).toList());
    }

    @Provide
    Arbitrary<List<Case>> caseLists() {
        return cases().list().ofMinSize(50).ofMaxSize(300);
    }
}
