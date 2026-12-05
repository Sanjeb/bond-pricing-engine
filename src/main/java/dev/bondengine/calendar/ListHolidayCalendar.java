package dev.bondengine.calendar;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Set;

/** Weekends plus an explicit list of holidays. */
public final class ListHolidayCalendar implements HolidayCalendar {
    private final Set<LocalDate> holidays;

    public ListHolidayCalendar(Collection<LocalDate> holidays) {
        this.holidays = Set.copyOf(holidays);
    }

    @Override
    public boolean isBusinessDay(LocalDate d) {
        return WeekendCalendar.INSTANCE.isBusinessDay(d) && !holidays.contains(d);
    }
}
