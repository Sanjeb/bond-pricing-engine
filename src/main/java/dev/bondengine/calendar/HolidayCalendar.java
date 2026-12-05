package dev.bondengine.calendar;

import java.time.LocalDate;
import java.util.Collection;

public interface HolidayCalendar {
    boolean isBusinessDay(LocalDate date);

    static HolidayCalendar of(Collection<LocalDate> holidays) {
        return holidays == null || holidays.isEmpty() ? WeekendCalendar.INSTANCE : new ListHolidayCalendar(holidays);
    }
}
