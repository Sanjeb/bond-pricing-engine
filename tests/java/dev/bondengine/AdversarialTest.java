package dev.bondengine;

import dev.bondengine.daycount.DayCounter;
import dev.bondengine.domain.*;
import dev.bondengine.engine.BondEngine;
import dev.bondengine.io.RequestParser;
import dev.bondengine.io.ValidationException;
import dev.bondengine.pricing.Pricer;
import dev.bondengine.pricing.YieldSolver;
import dev.bondengine.schedule.ScheduleGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class AdversarialTest {
    final BondEngine engine = new BondEngine();
    final Bond longBond = new Bond("L", new BigDecimal("100"), new BigDecimal("0.05"), LocalDate.parse("2020-05-15"),
            LocalDate.parse("2070-05-15"), Frequency.SEMI_ANNUAL, DayCountConvention.ACT_ACT_ICMA, BusinessDayConvention.FOLLOWING);
    final LocalDate settle = LocalDate.parse("2026-12-07");

    @ParameterizedTest
    @ValueSource(strings = {"10", "5", "-0.5", "-0.05", "0", "0.0000001"})
    void extremeAndNegativeYieldsAreFiniteAndRoundTrip(String y) {
        PricingResult r = engine.price(new PricingRequest(longBond, settle, new Quote.Yield(new BigDecimal(y))));
        assertTrue(r.dirtyPrice().signum() > 0);
        PricingResult back = engine.price(new PricingRequest(longBond, settle, new Quote.CleanPrice(r.cleanPrice())));
        assertEquals(Double.parseDouble(y), back.yield().doubleValue(), 1e-6);
    }

    @Test void zeroCouponAtZeroYieldIsPar() {
        Bond z = new Bond("Z", new BigDecimal("100"), BigDecimal.ZERO, LocalDate.parse("2024-01-10"),
                LocalDate.parse("2034-01-10"), Frequency.ZERO, DayCountConvention.THIRTY_360, BusinessDayConvention.FOLLOWING);
        PricingResult r = engine.price(new PricingRequest(z, settle, new Quote.Yield(BigDecimal.ZERO)));
        assertEquals(100.0, r.dirtyPrice().doubleValue(), 1e-12);
        assertEquals(0, r.accruedInterest().signum());
    }

    @Test void settlementOnCouponDateHasZeroAccruedAndExcludesThatCoupon() {
        LocalDate couponDate = LocalDate.parse("2026-11-15");
        PricingResult r = engine.price(new PricingRequest(longBond, couponDate, new Quote.Yield(new BigDecimal("0.05"))));
        assertEquals(0, r.accruedInterest().signum());
        assertEquals(LocalDate.parse("2027-05-15"), r.cashFlows().get(0).accrualEnd());
        assertEquals(100.0, r.cleanPrice().doubleValue(), 1e-9);
    }

    @Test void solverFallbackAgreesWithNewton() {
        Pricer p = new Pricer(ScheduleGenerator.generate(longBond), settle, DayCounter.of(longBond.dayCount()), 2);
        double target = p.dirtyPrice(0.0731);
        var newton = YieldSolver.solve(p, target, 0.05);
        var forced = YieldSolver.solve(p, target, 0.05, 0);      // no Newton steps: pure bisection
        var badGuess = YieldSolver.solve(p, target, 9.99);        // Newton overshoots out of range
        assertFalse(newton.usedBisection());
        assertTrue(forced.usedBisection());
        assertEquals(0.0731, newton.yield(), 1e-12);
        assertEquals(0.0731, forced.yield(), 1e-11);
        assertEquals(0.0731, badGuess.yield(), 1e-11);
    }

    @Test void deepDiscountUsesSolverAndConverges() {
        PricingResult r = engine.price(new PricingRequest(longBond, settle, new Quote.CleanPrice(new BigDecimal("1.5"))));
        assertTrue(r.yield().doubleValue() > 1.0);
        assertTrue(r.solverIterations() > 0);
    }

    @Test void yieldUndefinedWhenNoTimeToLastFlow() {
        // 30/360: Jan 30 -> Jan 31 is 0 days, so the final flow is "due now" and price ignores yield
        Bond b = new Bond("E", new BigDecimal("100"), new BigDecimal("0.05"), LocalDate.parse("2024-01-31"),
                LocalDate.parse("2026-01-31"), Frequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360, BusinessDayConvention.FOLLOWING);
        LocalDate s = LocalDate.parse("2026-01-30");
        PricingResult r = engine.price(new PricingRequest(b, s, new Quote.Yield(new BigDecimal("0.05"))));
        assertEquals(102.5, r.dirtyPrice().doubleValue(), 1e-12);
        var ex = assertThrows(IllegalArgumentException.class,
                () -> engine.price(new PricingRequest(b, s, new Quote.CleanPrice(r.cleanPrice()))));
        assertTrue(ex.getMessage().contains("undefined"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "{", "[1,2", "{\"requests\": 5}", "nul", "{\"bond\": []}", "\"text\""})
    void malformedJsonRejectedCleanly(String json) {
        assertThrows(ValidationException.class, () -> {
            if (json.contains("requests")) RequestParser.parseBatch(json);
            else RequestParser.parseOne(json);
        });
    }
}
