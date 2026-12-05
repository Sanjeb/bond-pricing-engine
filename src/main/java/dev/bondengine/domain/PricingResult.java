package dev.bondengine.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** All prices are per 100 face; {@code settlementAmount} is in currency for the bond's face value. */
public record PricingResult(String bondId, LocalDate settlementDate, BigDecimal cleanPrice, BigDecimal dirtyPrice,
                            BigDecimal accruedInterest, BigDecimal yield, BigDecimal settlementAmount,
                            RiskMetrics risk, List<CashFlow> cashFlows, int solverIterations) {
    public PricingResult {
        cashFlows = List.copyOf(cashFlows);
    }
}
