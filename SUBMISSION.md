**Problem 1 – High-Precision Bond Pricing Engine** | Name: Sanjeev Selvam R | Roll: 2023103011 | Repo: TBD | Commit: TBD

## 1. Problem definition
Price fixed-rate bonds deterministically. Given a bond, a settlement date and a clean price or a yield, return clean and dirty prices, accrued interest, yield and sensitivities. "Price elasticity" is read as sensitivity: Macaulay duration is exactly the elasticity of price with respect to (1+y/f). The engine reports it along with modified duration, convexity and DV01.

## 2. Approach and trade-offs
- The engine is pure Java 21 with no framework; Spring Boot is used only in `api`.
- Accrued interest is exact BigDecimal arithmetic on integer day counts. Inputs are decimal strings; outputs are rounded HALF_EVEN (prices 10 dp, yield 12 dp, cash flows 16 dp).
- Discounting uses `double` with `StrictMath.pow`: bit-reproducible on every platform and about 100× faster than BigDecimal powers. Its ~1e-15 error is far below the output scale.
- One `Pricer` serves both price→yield and yield→price, so the two directions are consistent.

## 3. UI
- **CLI:** `batch <file>` (JSON on stdout, table on stderr) and `bench`. `make run` runs both in Docker.
- **REST:** `POST /v1/price`, `POST /v1/batch`, `/actuator/health`. Errors are ProblemDetail: 400 for bad input (names the JSON path), 422 for unpriceable input. Batch errors are reported per item.

## 4. Architecture and math
`domain → calendar/daycount → schedule → pricing/risk → engine → io → cli/api`. The engine is stateless, so `priceAll` runs as a parallel stream and keeps input order. Schedules are generated backward from maturity with a short front stub. Accrual uses unadjusted dates; payment uses adjusted dates.

- AI = (100c/f) · DC(start, settle) / DC(refStart, end)
- P(y) = Σₖ CFₖ (1+y/f)^−(w+k), with w = DC(settle, next) / DC(refStart, next); Clean = P − AI
- Yield: Newton step y ← y − (P(y)−P*)/P′(y), tolerance 1e-12, with bisection on [−0.99, 10] as fallback
- D_mac = Σ(tₖ/f)PVₖ/P; D_mod = D_mac/(1+y/f); Convexity = P″/P; DV01 = −P′·10⁻⁴

## 5. Invariants and edge cases
jqwik checks ~19k random bonds per run (all conventions, yields −2% to 25%, tenors up to 30 years):
- dirty = clean + AI, exactly
- price→yield→price round trip within 1e-8
- price strictly decreasing in yield
- 0 ≤ AI ≤ current coupon
- discounted flows sum to the dirty price
- par when yield = coupon on a coupon date
- analytic DV01 matches bump-and-reprice
- repeat runs are identical
- parallel = sequential

Adversarial cases: yields of 1000% and −50%, zero-coupon bonds, coupon-date settlement, forced bisection, unreachable prices, malformed JSON, February 29, the 31st, and maturity on a weekend. 60 tests, all passing.

## 6. Benchmarks
Environment: i7-12650H (16 threads), 15 GB RAM, Fedora Linux 7.1, OpenJDK 25.0.4 (Java 21 target).

| Measurement | Result |
|---|---|
| Built-in bench, price() p50 / p99 (20k mixed bonds, ≤360 flows) | 16.2 / 136 µs |
| Built-in batch, 1/2/4/8 threads (bonds/s) | 37.6k / 71.2k / 125k / 195k |
| JMH singlePrice / yieldSolve | 5.6 / 5.7 µs/op |
| JMH batch10k, 1/2/4/8 threads (bonds/s) | 36k / 70k / 121k / 183k |

In Docker (Temurin 21): p50 19.2 µs and 30k / 57k / 108k / 180k bonds/s. Scaling is near-linear up to 4 threads; beyond that it is limited by allocation and hybrid P/E cores.

## 7. Trade-offs and 10× bottlenecks
- **Schedule rebuilt per call:** cache it per bond.
- **BigDecimal and garbage-collection pressure:** keep raw doubles internally and convert only at the boundary.
- **New ForkJoinPool per batch:** use one long-lived pool, and stream JSON for huge batches.
- **Single node:** the engine is stateless, so scale horizontally and shard batches.
- **Not modelled:** callables, floaters, ex-coupon periods and market holiday calendars. Each extends `schedule`/`pricing` without changing the facade.

## 8. AI assistance audit log
Built with Claude Code (Claude Opus 5.5) in five phases, each committed only after `mvn test` passed. I set the specification and acceptance criteria. Claude wrote the code and tests, and I reviewed the outputs.

Real bugs found and fixed:
1. **Introduced by AI:** the benchmark generator drew clean prices independently of maturity. For short bonds, those prices are unreachable at any yield, so `bench` threw and failed items were counted as throughput. Fix: price quotes are now derived from a yield, and the bench fails loudly on any error.
2. Rounding coupons to 10 dp broke par by ~1e-8 over 360 monthly flows. Fix: cash flows are kept at 16 dp.
3. Under 30/360, settling on the 30th with the last coupon on the 31st means 0 days to payment, and the solver silently returned −99%. This is now rejected as an undefined yield.
4. A yield exactly at the 1000% bound rounded just outside the solver's bracket. Fix: a 1e-9 slack.

Bugs 2–4 were caught by the property and adversarial tests.
