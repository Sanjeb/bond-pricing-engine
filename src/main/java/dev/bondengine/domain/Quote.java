package dev.bondengine.domain;

import java.math.BigDecimal;
import java.util.Objects;

/** Market input: either a clean price (per 100 face) or a yield (annual decimal, bond compounding frequency). */
public sealed interface Quote {

    record CleanPrice(BigDecimal value) implements Quote {
        public CleanPrice {
            Objects.requireNonNull(value, "clean price");
            if (value.signum() <= 0) throw new IllegalArgumentException("clean price must be > 0, got " + value);
        }
    }

    record Yield(BigDecimal value) implements Quote {
        public Yield {
            Objects.requireNonNull(value, "yield");
            if (value.compareTo(new BigDecimal("-0.99")) <= 0 || value.compareTo(new BigDecimal("10")) > 0)
                throw new IllegalArgumentException("yield must be in (-0.99, 10], got " + value);
        }
    }
}
