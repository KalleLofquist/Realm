# The Road of the Realm

> A framework for kingdoms under siege.

Realm is a small Java framework for building backend applications as kingdoms — where
services are guilds, controllers are royal decrees, and disasters are always possible.

It is a legitimate technical foundation with a medieval personality. The theme is not a
gadget: it is how the framework explains itself, and how it makes failure injection
something you design with rather than fear.

---

## What it aims to be

- **A backend framework you can learn in an afternoon.** Applications are `@Kingdom`
  classes; services are `@Guild` classes; routes are `@RoyalDecree` methods.
- **Chaos-first.** A separate Calamities module can put any guild under siege — with
  seeded, reproducible failures, configurable severity and a full ledger of every
  decision.
- **Honest about failure.** Problems come with a diagnostic code, a technical cause and
  a remedy, rendered by **The Royal Advisor** in the voice of the component that
  reported them.
- **Small on purpose.** Not a Spring clone. It does a few things well.

### The institutions

| Technical concept | In the Realm |
|---|---|
| Application | Kingdom |
| Controller | Royal Decree |
| Service | Guild |
| Repository | Royal Archives |
| Dependency injection | Royal Appointment |
| Middleware | Royal Guard |
| Event bus | Town Crier |
| Scheduled jobs | Royal Calendar |
| Configuration | Royal Edicts |
| Exception | Royal Dispute |
| Diagnostics | The Royal Advisor |

### The Calamities

| Calamity | What it does |
|---|---|
| Dragon Attack | The guild goes dark for a window, then recovers (M0: deterministic per-call disruption mapped to HTTP 503) |
| Plague | Adds latency |
| Peasant Rebellion | Random per-call failures |
| Famine | Bounded capacity — queue, then refuse |
| Bandit Raid | A dependency edge fails (the road between two guilds) |
| Winter Is Coming | Gradual degradation the longer the kingdom stands |
| The King's Madness | A seeded meta-calamity that picks unpredictably |

---

## The road

Status: **M0 — The Proclamation is complete. M1 — The Founding is complete. M2 — The Royal Court is complete. M3 — The Guilds is complete. M4 — The Calamities is complete. M5 — The Royal Guard is complete.**

### M0 — The Proclamation ✅
A walking skeleton: scan, wire two beans, serve one route, let one dragon loose, print
the banner. Purpose: prove the annotation API and the interception seam early.

Shipped:
- Gradle 9 multi-module build with version catalog and Java 25 toolchain.
- `Realm.establish(Kingdom.class)` returning an `AutoCloseable` `RealmHandle`.
- ClassGraph-backed `ClassScanner` (package of `@Kingdom`, or `@Kingdom(scan = ...)`).
- Constructor-only singleton DI for `@Guild` beans, with fail-fast diagnostics for
  missing beans, ambiguous candidates and dependency cycles.
- ByteBuddy delegate-to-instance subclass proxies at the chaos seam
  (`Interception` / `Invocation`), with `REALM-CAL-001` for Guilds that cannot be proxied
  safely (final/non-public class, no public constructor, or non-overridable method) and
  `Object` contract methods bypassing the chain.
- JDK `HttpServer` behind an `HttpTransport` seam on virtual threads; `@RoyalDecree`
  routing with `{var}` segments and per-segment percent-decoding, JSON bodies for POST/PUT,
  JSON responses, 400/404/405/413/500.
- Dragon Attack (the first calamity): seeded, reproducible decisions; `X-Realm-Seed` and
  `X-Realm-Calamity: DRAGON_ATTACK` headers; 503 when it strikes.
- Startup banner with `realm.banner=VERBOSE|QUIET|OFF`, and the example kingdom
  `examples/kingdom-treasury`.
- Unit + integration tests, including clean shutdown with no leaked threads.

Exit criteria met:
- Same seed → same calamity decisions, proven by a test.
- A `@Guild` with no interface is intercepted successfully.
- `handle.close()` terminates every thread.
- A `final` guild yields `REALM-CAL-001` with a remedy, not a `VerifyError`.
- Someone else can clone and run it in under five minutes.

### M1 — The Founding ✅
The real container: constructor injection, singleton and prototype scopes, bean names,
one qualifier, fail-fast circular dependency detection, lifecycle hooks, YAML
configuration with env overrides and profiles, a testable clock, diagnostics, and a
JUnit 5 test harness.

Shipped:
- Container increment: singleton and prototype scopes; bean names with default
  decapitalization, trimming, case-sensitive lookup and `REALM-DI-006` for duplicates;
  one `@Qualifier` on class/parameter with class precedence over bean name and trimmed
  blank-as-absent values; `@OnCoronation`/`@OnAbdication` hooks with hierarchy and
  reverse-creation ordering, overridden hooks run once, cross-kind override rejection,
  prototype restrictions, `REALM-DI-007`/`008`/`009`,
  idempotent close and cleanup on boot failure; thread-safe container lookups including
  concurrent prototype lookups; `REALM-HTTP-005` for public `@RoyalDecree` methods on
  prototypes;
  post-close lookups throw `IllegalStateException`.
- Configuration increment: classpath `realm.yml` plus ordered `realm-{profile}.yml`
  overlays and `REALM_*` environment overrides; profile selection via
  `Realm.builder().profiles(...)`, `realm.profiles.active` or `REALM_PROFILES_ACTIVE`,
  validated names and fail-fast missing profile resources; immutable injectable `Edicts`
  service with typed/default lookups and `keys()`/`profiles()`; SnakeYAML `SafeConstructor`
  with duplicate-key rejection, dotted flattening, null removal/subtree semantics,
  same-resource conflict and cyclic-anchor detection; `REALM-CFG-003`/`004`/`005`;
  provided-bean container support preserving `RealmDispute` codes from Guild constructors.
- Clock increment: per-realm `java.time.Clock` provided bean defaulting to
  `Clock.systemUTC()`, overridable with `Realm.builder().clock(Clock)` (null rejected) and
  injectable into singleton and prototype Guilds; `handle.bean(Clock.class)` returns the
  same instance; excluded from definitions/beans/banner/lifecycle.
- JUnit 5 harness increment: `realm-test` module with `@RealmTest` (boots a fresh realm
  per test method, `Banner.OFF` default, explicit profiles for hermeticity, configurable
  `startInstant`), `MutableClock` (thread-safe `java.time.Clock` subclass with `setInstant`,
  `advance(Duration)`, `withZone` view sharing instant state), and `RealmTestExtension`
  (parameter resolution for `RealmHandle`, `MutableClock`/`Clock`, `Edicts`;
  method-level annotation overrides class-level).

### M2 — The Royal Court ✅
HTTP: an abstracted embedded server (JDK `HttpServer` first), routing with path
variables and query parameters, JSON bodies, correct status codes, and exception
mapping that carries diagnostic codes.

Shipped:
- `realm-court` module extracted from `realm-core`; `realm-court` depends on
  `realm-core` and owns `Realm.java`, transport, routing, codec and error mapping.
- `@QueryParam` annotation for binding query string parameters on `@RoyalDecree`
  methods. Supported types: `String`, `int`/`Integer`, `long`/`Long`,
  `double`/`Double`, `boolean`/`Boolean`, `UUID`. Missing required parameter → 400
  (`REALM-HTTP-001`). Malformed percent-encoding → 400. Duplicate names → boot error.
- `HttpRoyalDispute(statusCode, code, message)` — Guild methods throw this to signal
  a specific 4xx–5xx HTTP status code with a diagnostic code and message. Dragon attack
  always takes precedence (503 + `X-Realm-Calamity`).

### M3 — The Guilds ✅
The Town Crier (sync and async events), the Royal Calendar (fixed-rate and fixed-delay
jobs), and Royal Archives (repository abstractions with an in-memory implementation).

Shipped:
- `realm-guilds` module (`dev.realmframework.guilds`) depending on `realm-core`;
  consumed transitively via `realm-court`.
- Royal Archives: `RoyalArchive<T, ID>` interface and `InMemoryArchive<T, ID>` abstract
  base class; users subclass as a `@Guild` and implement `protected abstract ID idOf(T entity)`.
  Thread-safe, insertion-ordered; `save` / `findById` / `findAll` / `deleteById` /
  `existsById` / `count` / `clear`.
- Town Crier: `TownCrier` framework-provided bean (injectable like `Edicts`/`Clock`);
  `proclaim(Object)` delivers synchronously (stops at first failure) and
  `proclaimAsync(Object)` delivers asynchronously via a virtual-thread executor (all
  listeners attempted; failures emit `REALM-EVT-002`). `@OnProclamation` marks singleton
  Guild listener methods; matched by event assignability; deterministic delivery order.
- Royal Calendar: `RoyalCalendar` framework-provided bean backed by a single daemon
  scheduler thread; `@CalendarJob(fixedRateMillis/fixedDelayMillis/initialDelayMillis)`
  on singleton Guild methods; throwing jobs emit `REALM-JOB-002` and keep their schedule;
  started after boot, stopped at close.
- `@RealmTest` now resolves `TownCrier` and `RoyalCalendar` as test parameters.
- Diagnostics: `REALM-EVT-001/002` (listener validation/failure) and
  `REALM-JOB-001/002` (job validation/failure).

### M4 — The Calamities ✅
The chaos engine: all seven calamities, per-guild and per-method targeting via
`@UnderSiege`, severity scaling, seeded reproducibility, safety rails, and the calamity
ledger.

Shipped:
- `realm-calamities` module with the calamity engine, boot-time settings resolution
  (`REALM-CFG-006`, dragon probability property keeps `REALM-CFG-002`), global kill switch,
  severity scaling and the bounded thread-safe ledger (`RealmHandle.ledger()`).
- Fixed interception chain (Bandit incoming → King's Madness → Winter Is Coming → Famine → Plague → Dragon Attack → Peasant Rebellion → Bandit outgoing → terminal), per-calamity independent call counters keyed by
  `(calamity, method signature)`, and method-level `@UnderSiege` overriding class-level.
- Dragon Attack (deterministic rolls, HTTP 503 + `X-Realm-Calamity: DRAGON_ATTACK`, `REALM-CAL-002`,
  precedence over `HttpRoyalDispute`).
- Plague (seeded probability roll, severity-scaled and capped delay, interrupt-safe sleep,
  ledger `DELAYED`/`NOT_TRIGGERED`).
- Peasant Rebellion (seeded probability roll, `PeasantRebellionException` with `REALM-CAL-004`,
  HTTP 503 + `X-Realm-Calamity: PEASANT_REBELLION`, dragon precedence preserved).
- Famine (bounded admission control per proxied instance with a fair lock/condition wait queue,
  severity-shrunk capacity `max(1, round(baseCapacity - severity * (baseCapacity - 1)))`, severity
  `0.0` disables Famine, slot release on inner failure, ledger `ADMITTED`/`QUEUED`/`REFUSED`,
  `FamineException` with `REALM-CAL-005`, HTTP 503 + `X-Realm-Calamity: FAMINE`).
- Bandit Raid (dependency edge failure between Guilds: container dependency graph, deterministic
  edge selection, severity-scaled probability, thread-local edge-cut context cleared in `finally`,
  incoming guard on dependency targets and outgoing link on consumers, `BanditRaidException` with
  `REALM-CAL-006`, HTTP 503 + `X-Realm-Calamity: BANDIT_RAID`).
- Winter Is Coming (gradual ramp-based degradation: ramp factor `clamp(elapsed/rampMillis, 0, 1)`,
  winter effect factor `severity × rampFactor`, effective delay `min(maxDelay, round(delayMillis × effectFactor))`,
  thread-local WinterContext scales downstream Dragon/Plague/Peasant/Bandit probabilities/delays,
  `RAMPED` ledger entry every covered call, cross-guild context isolation, `ramp-millis`/`delay-millis`
  settings with `REALM-CFG-006` validation, no exception/HTTP mapping).
- King's Madness (seeded meta-calamity: rolls against `probability × severity` per covered call;
  on a hit deterministically selects one of the other six calamities using `KINGS_MADNESS_SELECT`
  key and delegates to that calamity's terminal-linked interceptor; records `SELECTED` + downstream
  calamity entry in ledger; `NOT_TRIGGERED` on a miss; BANDIT_RAID with no edges records
  `NOT_TRIGGERED`; inserted after Bandit incoming guard and before Winter in the chain;
  `realm.calamities.kings-madness.probability` default `1.0` with `REALM-CFG-006` validation;
  global kill switch suppresses it).

**M4 — The Calamities is complete.**

### M5 — The Royal Guard ✅
Request validation, `@RoyalGuard` middleware, built-in health and metrics endpoints.

Shipped:
- `realm-guard` module (`dev.realmframework.guard`) depending on `realm-core` only;
  `realm-court` gains `api(project(":realm-guard"))`.
- **Request validation:** `@Required`, `@NotBlank`, `@Min`, `@Max`, `@Size` constraint
  annotations (runtime, `PARAMETER`/`FIELD`/`RECORD_COMPONENT`/`METHOD`). Plans compiled
  at boot in `Route.create`; mis-typed constraint fails boot `REALM-GUARD-003`. At request
  time violations return HTTP 400 `REALM-GUARD-002` with a message listing every violation
  in deterministic order. Null semantics: `@NotBlank`/`@Min`/`@Max`/`@Size` accept null;
  `@Required` rejects it. Nested bodies traversed depth-first up to 16 levels, cycle-safe;
  interface/abstract fields silently skipped; map keys rendered in brackets.
- **`@RoyalGuard` middleware chain:** `@RoyalGuard(order = N)` on singleton `@Guild`
  methods (non-static, exactly one `GuardContext` parameter, `void`, any visibility).
  Prototype guard method fails boot `REALM-GUARD-001`. Guards stored in deterministic order
  (ascending `order`, class name, method signature) and invoked on `bean.real()` (real
  unproxied instance). Matched routes only (404/405/413/bad encoding bypass guards).
  Validation runs inside `proceed()`, downstream of all guards. Guard misconfiguration or
  unexpected exception → `REALM-HTTP-004`. Calamity response (produced by `proceed()`)
  always wins over any guard failure after proceed; calamity captured at `proceed()` time so
  later `setResponse`/`addHeader` cannot erase it. Every suppressed failure (including
  `HttpRoyalDispute`) emitted to diagnostics sink.
- **Built-in `GET /realm/health`:** returns `{"status":"UP","kingdom":"…","seed":N}`;
  bypasses guards/validation/calamities; disabled by `realm.guard.health.enabled=false`.
- **Built-in `GET /realm/metrics`:** returns snapshot of request counters by method/status/
  route and calamity ledger summary; self-excluded from its own snapshot; disabled by
  `realm.guard.metrics.enabled=false`. Route labels: `METHOD /pattern`, `UNMATCHED`.
- Paths matched with Router percent-decoding rules (e.g. `/realm/%68ealth` selects health).
  Non-`GET` on an enabled endpoint → 405 + `Allow: GET`. Kill-switch invalid → `REALM-CFG-005`.
- `DiagnosticCodes`: `REALM-GUARD-001`, `REALM-GUARD-002`, `REALM-GUARD-003`.
- `ArchitectureBoundaryTest` in `realm-guard` enforces no imports from
  court/guilds/calamities/test; `realm-core` and `realm-guilds` boundary tests updated to
  forbid `realm-guard`.
- 677 tests (realm-core 84, realm-calamities 128, realm-guilds 43, realm-guard 77,
  realm-court 307, realm-test 38), 0 failures, 0 errors, 0 skipped.

**M5 — The Royal Guard is complete.**

### M6 — The Coronation
Documentation, architecture decision records, a 15-minute quickstart and the sample
kingdom. Tag `0.1.0`: *a stranger can clone the repo and have a themed API with chaos
running in under 15 minutes.*

Later, beyond 0.1.0: authentication and authorization, cron scheduling, a SQL archives
implementation, and alternative HTTP transports.

---

## What the Realm will not do

Field injection · JPMS · reactive types · an ORM · transaction management · hot reload ·
an annotation processor · HTTP/2 · its own TLS stack · a Spring-compatible API.

---

## The modules

```
realm-core          bootstrap · scanning · DI · config · clock · diagnostics
realm-court         transport · routing · codec · error mapping · guard/validation wiring
realm-guilds        services · town crier · calendar · archives
realm-guard         validation constraints · @RoyalGuard middleware · health/metrics endpoints
realm-calamities    engine · behaviours · ledger
realm-test          JUnit 5 harness · fake clock · seed control
examples/           kingdom-treasury · kingdom-siege-demo
```

M0 keeps everything in `realm-core` with a deliberately thin walking-skeleton
implementation; the module split arrives as the milestones that own those pieces land.
`realm-calamities` will depend on `realm-core` only. Modules meet at a small set of
interfaces, and the boundaries are enforced in tests.
