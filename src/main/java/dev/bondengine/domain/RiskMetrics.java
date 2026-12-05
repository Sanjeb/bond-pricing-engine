package dev.bondengine.domain;

import java.math.BigDecimal;

/**
 * @param macaulayDuration years; f times this (duration in coupon periods) equals minus the elasticity
 *                         (dP/P) / (d(1+y/f)/(1+y/f))
 * @param modifiedDuration years; -dP/dy / P
 * @param convexity        years^2; d2P/dy2 / P
 * @param dv01             price change per 100 face for a 1bp fall in yield
 */
public record RiskMetrics(BigDecimal macaulayDuration, BigDecimal modifiedDuration,
                          BigDecimal convexity, BigDecimal dv01) {}
