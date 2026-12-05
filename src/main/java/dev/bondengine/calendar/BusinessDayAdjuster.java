package dev.bondengine.calendar;

import dev.bondengine.domain.BusinessDayConvention;

import java.time.LocalDate;

public final class BusinessDayAdjuster {
    private BusinessDayAdjuster() {}

    public static LocalDate adjust(LocalDate date, BusinessDayConvention convention, HolidayCalendar cal) {
        return switch (convention) {
            case UNADJUSTED -> date;
            case FOLLOWING -> following(date, cal);
            case PRECEDING -> preceding(date, cal);
            case MODIFIED_FOLLOWING -> {
                LocalDate f = following(date, cal);
                yield f.getMonth() == date.getMonth() ? f : preceding(date, cal);
            }
        };
    }

    private static LocalDate following(LocalDate d, HolidayCalendar cal) {
        while (!cal.isBusinessDay(d)) d = d.plusDays(1);
        return d;
    }

    private static LocalDate preceding(LocalDate d, HolidayCalendar cal) {
        while (!cal.isBusinessDay(d)) d = d.minusDays(1);
        return d;
    }
}
