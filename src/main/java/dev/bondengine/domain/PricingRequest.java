package dev.bondengine.domain;

import java.time.LocalDate;
import java.util.Objects;

public record PricingRequest(Bond bond, LocalDate settlementDate, Quote quote) {
    public PricingRequest {
        Objects.requireNonNull(bond, "bond");
        Objects.requireNonNull(settlementDate, "settlementDate");
        Objects.requireNonNull(quote, "quote");
        if (settlementDate.isBefore(bond.issueDate()))
            throw new IllegalArgumentException("settlementDate " + settlementDate + " is before issueDate " + bond.issueDate());
        if (!settlementDate.isBefore(bond.maturityDate()))
            throw new IllegalArgumentException("settlementDate " + settlementDate + " must be before maturityDate " + bond.maturityDate());
    }
}
