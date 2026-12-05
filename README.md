# High-Precision Bond Pricing Engine

A deterministic engine for fixed-rate bullet bonds. Given a bond, a settlement date and either a clean price or a yield, it returns clean and dirty prices, accrued interest, yield, Macaulay and modified duration, convexity, DV01 and the remaining cash flows.

Built with Java 21 and Maven (wrapper included). The engine core uses no framework. Spring Boot is used only in `dev.bondengine.api`.

## Run

| Command | What it does |
|---|---|
| `make run` | Docker build, then batch-price `data/sample/bonds.json` and run the built-in benchmark |
| `make test` | Unit, property (jqwik), adversarial and MockMvc tests (`./mvnw test`) |
| `make bench` | JMH: single-price latency, yield-solve latency, batch throughput at 1/2/4/8 threads |
| `make serve` | REST API on `:8080` (in Docker) |
| `java -jar target/bond-pricing-engine-1.0.0.jar batch <file>` | Batch CLI: JSON on stdout, summary table on stderr. Exit code 0 = all priced, 2 = some items failed, 1 = bad input |
| `java -jar target/bond-pricing-engine-1.0.0.jar bench [n]` | Built-in benchmark |
| `java -jar target/bond-pricing-engine-1.0.0.jar serve` | REST API |

Web UI: `make serve`, then open http://localhost:8080. It's a single static page (`src/main/resources/static/index.html`, no external resources) that posts the form to `POST /v1/price` and shows the prices, risk metrics and remaining cash flows. Errors (400/422) appear in red.

REST endpoints: `POST /v1/price` (one request), `POST /v1/batch` (array or `{"requests": [...]}`), `GET /actuator/health`. Errors are RFC 9457 `application/problem+json`: **400** for invalid input (the detail names the JSON path, e.g. `$.bond.couponRate`) and **422** for valid input that cannot be priced. In a batch, a bad item gets its own `error` and the other items still price.

## Architecture

```
api (Spring Boot)  ─┐
cli (BatchRunner)  ─┼─> io (Jackson, strict validation) ─> engine (BondEngine facade, stateless)
                    │                                          │
                    └──────────────────────────────────────────┼─> schedule ─> calendar, daycount
                                                               ├─> pricing (AccruedInterest, Pricer, YieldSolver)
                                                               ├─> risk (analytic duration/convexity/DV01)
                                                               └─> numeric (MoneyMath), domain (records, sealed Quote)
```

- `domain`: immutable records whose constructors reject invalid state. `Quote` is a sealed type: `CleanPrice | Yield`.
- `schedule`: periods are generated backward from maturity; any leftover at the front becomes a short stub. Accrual uses unadjusted dates and payment uses business-day-adjusted dates (FOLLOWING, MODIFIED_FOLLOWING, PRECEDING, UNADJUSTED). If maturity falls on a month end, the end-of-month rule applies.
- `pricing`: accrued interest is BigDecimal arithmetic on integer day counts, using the convention-specific accrual fraction (see Assumptions 3–4). Discounting is done in `double` with `StrictMath.pow`, which gives bit-identical results on every platform. The yield solver is Newton-Raphson (tolerance 1e-12) with a bisection fallback on [-99%, 1000%].
- `engine`: `price()`; `priceAll()` runs in parallel and preserves input order. `priceAll(reqs, n)` uses its own pool of `n` threads and returns a per-item outcome.

## Input schema

Every number is a **JSON string** so that no value passes through binary floating point on the way in. A JSON number is rejected with a clear message.

```json
{"bond": {"id": "UST-4.25-2034", "faceValue": "1000000", "couponRate": "0.0425",
          "issueDate": "2024-11-15", "maturityDate": "2034-11-15",
          "frequency": "ANNUAL|SEMI_ANNUAL|QUARTERLY|MONTHLY|ZERO",
          "dayCount": "ACT_365F|THIRTY_360|ACT_ACT_ICMA",
          "businessDayConvention": "MODIFIED_FOLLOWING (default)|FOLLOWING|PRECEDING|UNADJUSTED",
          "holidays": ["2027-01-26"]},
 "settlementDate": "2026-12-07",
 "quote": {"type": "CLEAN_PRICE|YIELD", "value": "98.796875"}}
```

## Output schema

`bondId`, `settlementDate`, `cleanPrice`, `dirtyPrice`, `accruedInterest` (per 100 face, 10 dp), `yield` (decimal, 12 dp), `settlementAmount` (dirty × face / 100, 2 dp), `risk {macaulayDuration, modifiedDuration, convexity, dv01}`, `cashFlows[] {accrualStart, accrualEnd, referenceStart, paymentDate, coupon, amount}` and `solverIterations`. All decimals are strings, rounded HALF_EVEN.

## Assumptions

1. Bonds are fixed-rate bullets with no call or put features and no ex-coupon period. Settlement on a coupon date excludes that coupon and accrued interest is 0.
2. Yields compound at the coupon frequency. Zero-coupon bonds compound annually and are discounted over notional annual periods backward from maturity.
3. Street convention: time is measured in coupon periods, `t_k = w + k`, with `w = DC(settle, nextCoupon) / DC(refStart, nextCoupon)`. Discounting uses unadjusted accrual dates, not payment dates. `DC` is the bond's own day count, so the day count affects three things: accrued interest, stub coupons **and** the discounting fraction `w`. ACT/365F and ACT/ACT ICMA both count actual days, so they share the same actual-day `w` (they differ only in accrued interest and stub coupons). Under 30/360, `w` is measured in 30/360 days.
4. A regular coupon is `100·c/f`. Accrued interest is `100·c·τ(accrualStart, settle)` and a front-stub coupon is `100·c·τ(issue, end)`, where `τ` is the convention's accrual fraction of the annual coupon (`DayCounter.accrualFraction`):
   - ACT/365F: `days / 365`
   - ACT/ACT ICMA: `days / (f · days in the reference period)`
   - 30/360: `days30 / (f · days30 of the period)`. This equals ISDA `days30 / 360` in a regular 180-day (360/f) period. It differs in end-of-month periods (Feb 28 → Aug 31 counts 183 days), where normalising by the period's own length keeps accrued interest within the coupon.

   Under ICMA and 30/360, accrued interest never exceeds the current coupon. Under ACT/365F it is bounded by `100·c·refDays/365`, so in a 184-day period it can slightly exceed the fixed `100·c/f` coupon. That is a known property of ACT/365F with fixed coupons.
5. 30/360 day counting uses the Bond Basis rules (D1 = 31 → 30; D2 = 31 → 30 only if D1 ≥ 30; no special February rule). Accrual is the period-normalised fraction in Assumption 4, not plain `days30 / 360`, so it is not fully ISDA 30/360 in end-of-month periods.
6. The holiday calendar is weekends plus an optional list of dates per bond.
7. Accepted yields are in (-99%, 1000%]. A price outside the range these yields can reach is rejected (422). If the only remaining flow is due "now" under the day count (e.g. 30/360 from the 30th to the 31st), the yield is undefined and the request is rejected.
8. DV01 is the price change per 100 face for a 1 bp move in yield.
