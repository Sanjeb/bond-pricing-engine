package dev.bondengine;

import dev.bondengine.calendar.BusinessDayAdjuster;
import dev.bondengine.calendar.HolidayCalendar;
import dev.bondengine.calendar.WeekendCalendar;
import dev.bondengine.daycount.DayCounter;
import dev.bondengine.domain.*;
import dev.bondengine.engine.BondEngine;
import dev.bondengine.schedule.ScheduleGenerator;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CoreTest {

    static LocalDate d(String s) { return LocalDate.parse(s); }

    static Bond bond(String coupon, String issue, String maturity, Frequency f, DayCountConvention dc) {
        return new Bond("T", new BigDecimal("1000000"), new BigDecimal(coupon), d(issue), d(maturity), f, dc,
                BusinessDayConvention.MODIFIED_FOLLOWING);
    }

    @Nested
    class DayCounts {
        @Test void act365fLeapYear() {
            var dc = DayCounter.of(DayCountConvention.ACT_365F);
            assertEquals(366, dc.dayCount(d("2024-01-01"), d("2025-01-01")));
            assertEquals(366 / 365.0, dc.yearFraction(d("2024-01-01"), d("2025-01-01"), null, null, 0));
            assertEquals(2, dc.dayCount(d("2024-02-28"), d("2024-03-01")));
            assertEquals(1, dc.dayCount(d("2023-02-28"), d("2023-03-01")));
        }

        @Test void thirty360MonthEndRules() {
            var dc = DayCounter.of(DayCountConvention.THIRTY_360);
            assertEquals(33, dc.dayCount(d("2024-02-28"), d("2024-03-31")));  // D1<30 so D2 stays 31
            assertEquals(60, dc.dayCount(d("2024-01-31"), d("2024-03-31")));  // both 31 -> 30
            assertEquals(182, dc.dayCount(d("2024-02-29"), d("2024-08-31")));
            assertEquals(30, dc.dayCount(d("2024-01-30"), d("2024-02-29")) + 1); // 29 days
            assertEquals(360, dc.dayCount(d("2023-03-15"), d("2024-03-15")));
            assertEquals(0, dc.dayCount(d("2024-01-30"), d("2024-01-31")));
        }

        @Test void actActIcma() {
            var dc = DayCounter.of(DayCountConvention.ACT_ACT_ICMA);
            assertEquals(106, dc.dayCount(d("2024-03-01"), d("2024-06-15")));
            assertEquals(0.5, dc.yearFraction(d("2024-03-01"), d("2024-09-01"), d("2024-03-01"), d("2024-09-01"), 2));
            assertEquals(106 / 368.0,
                    dc.yearFraction(d("2024-03-01"), d("2024-06-15"), d("2024-03-01"), d("2024-09-01"), 2), 1e-15);
        }
    }

    @Nested
    class Calendars {
        @Test void weekendMaturityAdjusted() {
            HolidayCalendar cal = WeekendCalendar.INSTANCE;
            LocalDate sat = d("2028-01-15");
            assertEquals(d("2028-01-17"), BusinessDayAdjuster.adjust(sat, BusinessDayConvention.FOLLOWING, cal));
            assertEquals(d("2028-01-17"), BusinessDayAdjuster.adjust(sat, BusinessDayConvention.MODIFIED_FOLLOWING, cal));
            assertEquals(d("2028-01-14"), BusinessDayAdjuster.adjust(sat, BusinessDayConvention.PRECEDING, cal));
        }

        @Test void modifiedFollowingStaysInMonth() {
            LocalDate sat = d("2026-01-31");
            assertEquals(d("2026-01-30"),
                    BusinessDayAdjuster.adjust(sat, BusinessDayConvention.MODIFIED_FOLLOWING, WeekendCalendar.INSTANCE));
        }

        @Test void holidayList() {
            HolidayCalendar cal = HolidayCalendar.of(List.of(d("2026-01-26")));
            assertEquals(d("2026-01-27"), BusinessDayAdjuster.adjust(d("2026-01-26"), BusinessDayConvention.FOLLOWING, cal));
        }
    }

    @Nested
    class Schedules {
        @Test void regularScheduleNoStub() {
            var flows = ScheduleGenerator.generate(bond("0.05", "2024-01-15", "2027-01-15", Frequency.SEMI_ANNUAL,
                    DayCountConvention.ACT_ACT_ICMA));
            assertEquals(6, flows.size());
            assertEquals(d("2024-07-15"), flows.get(0).accrualEnd());
            flows.forEach(cf -> assertEquals(0, cf.coupon().compareTo(new BigDecimal("2.5"))));
            assertEquals(0, flows.get(5).amount().compareTo(new BigDecimal("102.5")));
        }

        @Test void shortFrontStub() {
            var flows = ScheduleGenerator.generate(bond("0.05", "2024-03-15", "2027-01-15", Frequency.SEMI_ANNUAL,
                    DayCountConvention.ACT_ACT_ICMA));
            CashFlow stub = flows.get(0);
            assertEquals(d("2024-03-15"), stub.accrualStart());
            assertEquals(d("2024-07-15"), stub.accrualEnd());
            assertEquals(d("2024-01-15"), stub.referenceStart());
            // 2.5 * 122 / 182
            assertEquals(new BigDecimal("1.6758241758"), stub.coupon().setScale(10, java.math.RoundingMode.HALF_EVEN));
        }

        @Test void weekendMaturityPaymentAdjustedAccrualNot() {
            var flows = ScheduleGenerator.generate(bond("0.06", "2025-01-15", "2028-01-15", Frequency.ANNUAL,
                    DayCountConvention.THIRTY_360));
            CashFlow last = flows.get(flows.size() - 1);
            assertEquals(d("2028-01-15"), last.accrualEnd());
            assertEquals(d("2028-01-17"), last.paymentDate());
        }

        @Test void endOfMonthRule() {
            var flows = ScheduleGenerator.generate(bond("0.04", "2024-02-29", "2026-08-31", Frequency.SEMI_ANNUAL,
                    DayCountConvention.THIRTY_360));
            assertEquals(List.of(d("2024-08-31"), d("2025-02-28"), d("2025-08-31"), d("2026-02-28"), d("2026-08-31")),
                    flows.stream().map(CashFlow::accrualEnd).toList());
        }
    }

    @Nested
    class Pricing {
        final BondEngine engine = new BondEngine();

        @Test void accruedWorkedExample30360() {
            // 6% semi 30/360; Jan15 -> Apr10 = 85 days of 180 -> 3 * 85/180
            var b = bond("0.06", "2020-01-15", "2030-01-15", Frequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360);
            var r = engine.price(new PricingRequest(b, d("2024-04-10"), new Quote.Yield(new BigDecimal("0.06"))));
            assertEquals(new BigDecimal("1.4166666667"), r.accruedInterest());
            assertEquals(0, r.dirtyPrice().compareTo(r.cleanPrice().add(r.accruedInterest())));
        }

        @Test void accruedWorkedExampleIcma() {
            // 5% semi ACT/ACT ICMA, Mar1 -> Jun15 = 106 of 184 days -> 2.5 * 106/184
            var b = bond("0.05", "2020-03-01", "2030-03-01", Frequency.SEMI_ANNUAL, DayCountConvention.ACT_ACT_ICMA);
            var r = engine.price(new PricingRequest(b, d("2024-06-15"), new Quote.CleanPrice(new BigDecimal("99.5"))));
            assertEquals(new BigDecimal("1.4402173913"), r.accruedInterest());
        }

        @Test void act365fAccrualDiffersFromIcma() {
            // 8% semi; period 2025-01-15 -> 2025-07-15 is 181 actual days; settle 2025-03-29 is 73 days in
            var settle = d("2025-03-29");
            var q = new Quote.Yield(new BigDecimal("0.08"));
            var act365 = engine.price(new PricingRequest(
                    bond("0.08", "2020-01-15", "2030-01-15", Frequency.SEMI_ANNUAL, DayCountConvention.ACT_365F), settle, q));
            var icma = engine.price(new PricingRequest(
                    bond("0.08", "2020-01-15", "2030-01-15", Frequency.SEMI_ANNUAL, DayCountConvention.ACT_ACT_ICMA), settle, q));
            assertEquals(new BigDecimal("1.6000000000"), act365.accruedInterest());   // 100 * 0.08 * 73 / 365
            assertEquals(new BigDecimal("1.6132596685"), icma.accruedInterest());     // 4 * 73 / 181
            assertNotEquals(act365.accruedInterest(), icma.accruedInterest());
        }

        @Test void act365fShortStubCoupon() {
            // stub 2025-03-15 -> 2025-07-15 = 122 days: ACT/365F 100 * 0.08 * 122/365, ICMA would be 4 * 122/181
            var stub = ScheduleGenerator.generate(bond("0.08", "2025-03-15", "2028-01-15", Frequency.SEMI_ANNUAL,
                    DayCountConvention.ACT_365F)).get(0);
            assertEquals(new BigDecimal("2.6739726027"), stub.coupon().setScale(10, java.math.RoundingMode.HALF_EVEN));
        }

        @Test void parOnCouponDate() {
            var b = bond("0.0725", "2020-06-30", "2035-06-30", Frequency.SEMI_ANNUAL, DayCountConvention.ACT_ACT_ICMA);
            var r = engine.price(new PricingRequest(b, d("2025-06-30"), new Quote.Yield(new BigDecimal("0.0725"))));
            assertEquals(0, r.accruedInterest().signum());
            assertEquals(100.0, r.cleanPrice().doubleValue(), 1e-9);
        }

        @Test void cleanPriceToYieldAndBack() {
            var b = bond("0.0675", "2021-04-15", "2031-04-15", Frequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360);
            var r = engine.price(new PricingRequest(b, d("2025-09-03"), new Quote.CleanPrice(new BigDecimal("97.25"))));
            var back = engine.price(new PricingRequest(b, d("2025-09-03"), new Quote.Yield(r.yield())));
            assertEquals(97.25, back.cleanPrice().doubleValue(), 1e-8);
            assertTrue(r.yield().doubleValue() > 0.0675);
            assertTrue(r.risk().modifiedDuration().compareTo(r.risk().macaulayDuration()) < 0);
        }

        @Test void zeroCouponBond() {
            var b = new Bond("Z", new BigDecimal("100"), BigDecimal.ZERO, d("2025-01-01"), d("2030-01-01"),
                    Frequency.ZERO, DayCountConvention.ACT_365F, BusinessDayConvention.FOLLOWING);
            var r = engine.price(new PricingRequest(b, d("2025-01-01"), new Quote.Yield(new BigDecimal("0.05"))));
            assertEquals(100 / Math.pow(1.05, 5), r.dirtyPrice().doubleValue(), 1e-9);
            assertEquals(5.0, r.risk().macaulayDuration().doubleValue(), 1e-8);
        }
    }

    @Nested
    class Validation {
        @Test void rejectsBadBonds() {
            assertThrows(IllegalArgumentException.class,
                    () -> bond("0.05", "2030-01-01", "2025-01-01", Frequency.ANNUAL, DayCountConvention.ACT_365F));
            assertThrows(IllegalArgumentException.class,
                    () -> bond("-0.01", "2020-01-01", "2025-01-01", Frequency.ANNUAL, DayCountConvention.ACT_365F));
            assertThrows(IllegalArgumentException.class,
                    () -> bond("5", "2020-01-01", "2025-01-01", Frequency.ANNUAL, DayCountConvention.ACT_365F));
            assertThrows(IllegalArgumentException.class, () -> new Bond("X", BigDecimal.ZERO, BigDecimal.ZERO,
                    d("2020-01-01"), d("2025-01-01"), Frequency.ANNUAL, DayCountConvention.ACT_365F,
                    BusinessDayConvention.FOLLOWING));
        }

        @Test void rejectsBadRequests() {
            var b = bond("0.05", "2020-01-01", "2025-01-01", Frequency.ANNUAL, DayCountConvention.ACT_365F);
            assertThrows(IllegalArgumentException.class,
                    () -> new PricingRequest(b, d("2025-01-01"), new Quote.Yield(new BigDecimal("0.05"))));
            assertThrows(IllegalArgumentException.class,
                    () -> new PricingRequest(b, d("2019-01-01"), new Quote.Yield(new BigDecimal("0.05"))));
            assertThrows(IllegalArgumentException.class, () -> new Quote.CleanPrice(new BigDecimal("-1")));
            assertThrows(IllegalArgumentException.class, () -> new Quote.Yield(new BigDecimal("-1")));
        }

        @Test void unattainablePriceReported() {
            var b = bond("0.05", "2020-01-01", "2025-01-01", Frequency.ANNUAL, DayCountConvention.ACT_365F);
            var ex = assertThrows(IllegalArgumentException.class, () -> new BondEngine().price(
                    new PricingRequest(b, d("2024-06-01"), new Quote.CleanPrice(new BigDecimal("100000")))));
            assertTrue(ex.getMessage().contains("attainable"), ex.getMessage());
        }
    }
}
