**Problem 1 – High-Precision Bond Pricing Engine** | Name: Sanjeev Selvam R | Roll: 2023103011 | Repo: https://github.com/Sanjeb/bond-pricing-engine | Commit: 8abc2aa

## 1. Problem definition
Price fixed-rate bonds deterministically. From a clean price or yield, return clean and dirty prices, accrued interest, yield and sensitivities. "Price elasticity" means sensitivity: Macaulay duration measured in coupon periods is the elasticity of price with respect to (1+y/f); in years it is that divided by f. Also: modified duration, convexity, DV01.

## 2. Approach and trade-offs
- The engine is pure Java 21 with no framework; Spring Boot is used only in `api`.
- Accrued interest is exact BigDecimal arithmetic on integer day counts. Inputs are decimal strings; outputs are rounded HALF_EVEN (prices 10 dp, yield 12 dp, cash flows 16 dp).
- Discounting uses `double` with `StrictMath.pow`: bit-reproducible on every platform and about 100× faster than BigDecimal powers.
- One `Pricer` serves both directions, so they stay consistent.

## 3. UI
- **CLI:** `batch <file>` and `bench`. `make run` runs both in Docker.
- **REST:** `POST /v1/price`, `POST /v1/batch`, `/actuator/health`. Errors are ProblemDetail: 400 for bad input (names the JSON path), 422 for unpriceable input. Batch errors are per-item.
- **Web UI** at / (static page over the REST API).

## 4. Architecture and math
`domain → calendar/daycount → schedule → pricing/risk → engine → io → cli/api`. The stateless engine batches with an order-preserving parallel stream. Schedules are generated backward from maturity with a short front stub. Accrual uses unadjusted dates; payment uses adjusted dates.

- AI = 100c · τ(start, settle), where τ = days/365 (ACT/365F) or days/(f·refDays) (ICMA; 30/360 on 30/360 days)
- P(y) = Σₖ CFₖ (1+y/f)^−(w+k), with w = DC(settle, next) / DC(refStart, next); Clean = P − AI
- Yield: Newton step y ← y − (P(y)−P*)/P′(y), tolerance 1e-12, with bisection on [−0.99, 10] as fallback
- D_mac = Σ(tₖ/f)PVₖ/P; D_mod = D_mac/(1+y/f); Convexity = P″/P; DV01 = −P′·10⁻⁴

## 5. Invariants and edge cases
jqwik checks ~19k random bonds per run (all conventions, yields −2% to 25%, tenors up to 30 years):
- dirty = clean + AI, exactly
- price→yield→price round trip within 1e-8
- price strictly decreasing in yield
- 0 ≤ AI ≤ current coupon (ACT/365F: ≤ 100c·refDays/365)
- discounted flows sum to the dirty price
- par when yield = coupon on a coupon date
- analytic DV01 matches bump-and-reprice
- repeat runs are identical
- parallel = sequential

Adversarial cases: yields of 1000% and −50%, zero-coupon bonds, coupon-date settlement, forced bisection, unreachable prices, malformed JSON, February 29, the 31st, and maturity on a weekend. 63 tests, all passing.

## 6. Benchmarks
Environment: i7-12650H (16 threads), 15 GB RAM, Fedora Linux 7.1, OpenJDK 25.0.4 (Java 21 target).

| Measurement | Result |
|---|---|
| Built-in bench, price() p50 / p99 (20k mixed bonds, ≤360 flows) | 16.2 / 136 µs |
| Built-in batch, 1/2/4/8 threads (bonds/s) | 37.6k / 71.2k / 125k / 195k |
| JMH singlePrice / yieldSolve | 5.6 / 5.7 µs/op |
| JMH batch10k, 1/2/4/8 threads (bonds/s) | 36k / 70k / 121k / 183k |

Docker (Temurin 21): p50 19.2 µs, 30k–180k bonds/s. Scaling is near-linear to 4 threads, then limited by allocation and hybrid P/E cores.

## 7. Trade-offs and 10× bottlenecks
- **Schedule rebuilt per call:** cache it per bond.
- **BigDecimal and garbage-collection pressure:** keep raw doubles internally and convert only at the boundary.
- **New ForkJoinPool per batch:** use one long-lived pool.
- **Single node:** the engine is stateless, so scale horizontally and shard batches.
- **Not modelled:** callables, floaters, ex-coupon periods, market holiday calendars.

## 8. AI assistance audit log
Built with Claude Code (Claude Opus 5.5) in five phases, each committed only after `mvn test` passed. I set the specification; Claude wrote the code and tests.

Real bugs found and fixed:
1. Found in human review, not by tests: ACT/365F and ACT/ACT ICMA were mathematically identical in production because accrual used period day ratios for both; yearFraction() was only used in tests. Fixed with a convention-specific accrual fraction; added a test that the two differ.
2. **Introduced by AI:** the benchmark generator drew clean prices unreachable for short bonds, so `bench` threw and failures counted as throughput. Fix: quotes derived from a yield; bench fails on any error.
3. Rounding coupons to 10 dp broke par by ~1e-8 over 360 monthly flows. Fix: cash flows kept at 16 dp.
4. Under 30/360, settling on the 30th with the last coupon on the 31st means 0 days to payment, and the solver silently returned −99%. Now rejected as an undefined yield.
5. A yield exactly at the 1000% bound rounded just outside the solver's bracket. Fix: a 1e-9 slack.

Bugs 3–5 were caught by the property and adversarial tests.
