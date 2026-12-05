package dev.bondengine.calendar;

import java.time.DayOfWeek;
import java.time.LocalDate;

/** Saturday and Sunday are the only non-business days. */
public final class WeekendCalendar implements HolidayCalendar {
    public static final WeekendCalendar INSTANCE = new WeekendCalendar();

    private WeekendCalendar() {}

    @Override
    public boolean isBusinessDay(LocalDate d) {
        DayOfWeek w = d.getDayOfWeek();
        return w != DayOfWeek.SATURDAY && w != DayOfWeek.SUNDAY;
    }
}
