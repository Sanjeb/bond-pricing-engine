package dev.bondengine.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One scheduled flow. Accrual dates are unadjusted; the payment date is business-day adjusted.
 * {@code referenceStart} is the notional start of a regular period (differs from accrualStart only for a front stub).
 *
 * @param amount coupon (+ redemption on the last flow) per 100 face
 */
public record CashFlow(LocalDate accrualStart, LocalDate accrualEnd, LocalDate referenceStart,
                       LocalDate paymentDate, BigDecimal coupon, BigDecimal amount) {}
