package dev.bondengine.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Immutable fixed-rate bullet bond definition.
 *
 * @param couponRate annual coupon as a decimal (0.0725 = 7.25%)
 * @param holidays   extra non-business days on top of Saturday/Sunday
 */
public record Bond(
        String id,
        BigDecimal faceValue,
        BigDecimal couponRate,
        LocalDate issueDate,
        LocalDate maturityDate,
        Frequency frequency,
        DayCountConvention dayCount,
        BusinessDayConvention businessDayConvention,
        List<LocalDate> holidays) {

    public Bond {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(faceValue, "faceValue");
        Objects.requireNonNull(couponRate, "couponRate");
        Objects.requireNonNull(issueDate, "issueDate");
        Objects.requireNonNull(maturityDate, "maturityDate");
        Objects.requireNonNull(frequency, "frequency");
        Objects.requireNonNull(dayCount, "dayCount");
        Objects.requireNonNull(businessDayConvention, "businessDayConvention");
        holidays = holidays == null ? List.of() : List.copyOf(holidays);
        if (id.isBlank()) throw new IllegalArgumentException("id must not be blank");
        if (faceValue.signum() <= 0) throw new IllegalArgumentException("faceValue must be > 0, got " + faceValue);
        if (couponRate.signum() < 0) throw new IllegalArgumentException("couponRate must be >= 0, got " + couponRate);
        if (couponRate.compareTo(BigDecimal.ONE) > 0)
            throw new IllegalArgumentException("couponRate is a decimal (0.07 = 7%); must be <= 1, got " + couponRate);
        if (!maturityDate.isAfter(issueDate))
            throw new IllegalArgumentException("maturityDate " + maturityDate + " must be after issueDate " + issueDate);
        if (frequency == Frequency.ZERO && couponRate.signum() != 0)
            throw new IllegalArgumentException("frequency ZERO requires couponRate 0");
    }

    public Bond(String id, BigDecimal faceValue, BigDecimal couponRate, LocalDate issueDate, LocalDate maturityDate,
                Frequency frequency, DayCountConvention dayCount, BusinessDayConvention bdc) {
        this(id, faceValue, couponRate, issueDate, maturityDate, frequency, dayCount, bdc, List.of());
    }
}
