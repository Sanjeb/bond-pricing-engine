package dev.bondengine.bench;

import dev.bondengine.cli.BenchmarkData;
import dev.bondengine.domain.PricingRequest;
import dev.bondengine.domain.PricingResult;
import dev.bondengine.domain.Quote;
import dev.bondengine.engine.BondEngine;
import org.openjdk.jmh.annotations.*;

import java.util.List;
import java.util.concurrent.TimeUnit;

/** JMH benchmarks. Run with {@code make bench}. Excluded from surefire. */
@State(Scope.Benchmark)
@Fork(1)
public class EngineBenchmark {
    final BondEngine engine = new BondEngine();
    List<PricingRequest> portfolio;
    PricingRequest yieldQuoted;
    PricingRequest priceQuoted;

    @Param({"1", "2", "4", "8"})
    int threads;

    @Setup
    public void setup() {
        portfolio = BenchmarkData.portfolio(10_000, 42);
        yieldQuoted = portfolio.stream().filter(r -> r.quote() instanceof Quote.Yield).findFirst().orElseThrow();
        priceQuoted = portfolio.stream().filter(r -> r.quote() instanceof Quote.CleanPrice).findFirst().orElseThrow();
    }

    /** Yield -> price + accrued + risk for one bond. */
    @Benchmark
    @BenchmarkMode(Mode.AverageTime)
    @OutputTimeUnit(TimeUnit.MICROSECONDS)
    public PricingResult singlePrice() { return engine.price(yieldQuoted); }

    /** Clean price -> yield (Newton) + risk for one bond. */
    @Benchmark
    @BenchmarkMode(Mode.AverageTime)
    @OutputTimeUnit(TimeUnit.MICROSECONDS)
    public PricingResult yieldSolve() { return engine.price(priceQuoted); }

    /** One 10,000-bond batch; bonds/s = ops/s * 10,000. */
    @Benchmark
    @BenchmarkMode(Mode.Throughput)
    @OutputTimeUnit(TimeUnit.SECONDS)
    public List<BondEngine.Outcome> batch10k() { return engine.priceAll(portfolio, threads); }
}
