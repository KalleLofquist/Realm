# AGENTS.md — working in the Realm

Realm is a medieval-themed Java 25 backend framework with chaos engineering built in.
M0 ("The Proclamation") is a deliberately thin walking skeleton; later milestones replace
the internals.

## Read first

- `README.md` — public API, rules of the road, diagnostics table, current limits.
- `docs/ROADMAP.md` — current milestone, planned goals and explicit **non-goals**.
  Do not build later-milestone features (or anything on the "will not do" list) early.
- `docs/adr/0001-interception-seam.md` — why and how the ByteBuddy proxy seam works,
  and every shape of Guild that cannot be proxied.

## Build and test (PowerShell / Windows)

```powershell
.\gradlew.bat --offline build                    # compile + all tests
.\gradlew.bat --offline :realm-core:test         # framework tests only
.\gradlew.bat --offline :realm-core:test --tests "dev.realmframework.core.http.*"
```

- `--offline` assumes a warm Gradle dependency cache. On a fresh clone run
  `.\gradlew.bat build` once without `--offline` so Gradle can download dependencies.

- **JDK 25 is required.** Gradle's toolchain resolves it (Foojay resolver in
  `settings.gradle.kts`). Never add machine-specific paths such as
  `org.gradle.java.installations.paths` to the project `gradle.properties`; keep local
  overrides in `~/.gradle/gradle.properties`. `GradlePropertiesSanityTest` enforces this.
- `sun.misc.Unsafe` proprietary-API compiler warnings from `ProxyFactory` are expected.
- Tests run with `maxParallelForks = 1`. Do not parallelise forks: tests mutate JVM-wide
  system properties (`realm.calamities.dragon-attack.probability`, `realm.banner`,
  `realm.profiles.active`) and capture `System.out`. Save/restore properties in `@AfterEach`.
- Do not disable tests (`@Disabled`). Fix the behavior or the test.
  `AgentsInvariantTest` enforces this automatically — it scans all `src/test/` Java files
  and fails the build if any contain `@Disabled`.
- A clean exercise of the full suite should end with 0 failures and 0 skipped.
- **Module boundary tests:** `ArchitectureBoundaryTest` exists in both `realm-core` and
  `realm-guilds` (using ArchUnit). These fail the build if a module imports types from a
  module it must not depend on. If you add a new module with a strict boundary, add a
  corresponding `ArchitectureBoundaryTest` in that module.
- **Kingdom fixture isolation:** `AgentsInvariantTest.noTestKingdomPackageCollisions`
  scans all test-source `@Kingdom` classes and fails if any two share a package prefix.
  Every new test fixture `@Kingdom` must be in its own unique leaf package.

## Project shape (M5 complete)

- M5 ("The Royal Guard") is complete; later milestones replace or extend the internals.
  The active modules are `realm-core`, `realm-calamities`, `realm-guilds`, `realm-guard`,
  `realm-court`, `realm-test` and `examples/kingdom-treasury`.
- Public API annotations/types: `@Kingdom`, `@Guild`, `@RoyalDecree`, `@UnderSiege`,
  `@Qualifier`, `Scope`, `@OnCoronation`, `@OnAbdication`, `Calamity`, `Banner`,
  `HttpMethod`, `Realm`, `RealmHandle`, `RealmDispute`, `DragonAttackException`,
  `PeasantRebellionException`, `FamineException`, `BanditRaidException`,
  `Interception`, `Invocation`, `Edicts`, `TownCrier`, `@OnProclamation`, `RoyalCalendar`,
  `@CalendarJob`, `RoyalArchive`, `InMemoryArchive`, `CalamityLedger`,
  `@RoyalGuard`, `GuardContext`, `GuardRequest`, `GuardResponse`, `GuardRegistry`,
  `RoyalGuardRegistrar`, `GuardSettings`, `RealmMetrics`, `ValidationPlan`,
  `@Required`, `@NotBlank`, `@Min`, `@Max`, `@Size`.
- Keep the medieval vocabulary in names, diagnostics and messages; technical names in
  `technical()` fields and cause lines.

## Invariants and conventions

### Diagnostics

- Diagnostic codes live in `DiagnosticCodes` as stable, greppable `REALM-XXX-NNN` values.
  Never rename or renumber an existing code; add new ones there.
- Every `RealmDiagnostic` has a code, severity, technical cause, medieval rendering and an
  actionable remedy. Failures throw `RealmDispute` carrying the diagnostic.
- HTTP error bodies are `{"code":"...","message":"..."}`. Never leak stack traces or
  internal exception details to clients.
- Every HTTP response carries `X-Realm-Seed`. A dragon strike is HTTP 503 with
  `X-Realm-Calamity: DRAGON_ATTACK` and code `REALM-CAL-002`.

### DI and scanning

- Constructor injection only, exactly one constructor per `@Guild`.
  Guilds are concrete, non-abstract, non-enum classes with `@Guild`.
- `@Guild(name = "...", scope = ...)`: default bean name is the simple class name with
  its first character lowercased; explicit names are trimmed and case-sensitive; blank
  means default; duplicate names fail boot with `REALM-DI-006`. Default scope is
  `SINGLETON` (eager at initialize, cached, abdicated at close); `PROTOTYPE` is created
  fresh per lookup or constructor injection, excluded from `beans()`, included in
  `definitions()` and the banner subject count, not automatically destroyed, and may not
  declare `@OnAbdication` (`REALM-DI-007`) or a public `@RoyalDecree` method
  (`REALM-HTTP-005`).
- `@Qualifier` is allowed on a Guild class and constructor parameters; values are
  trimmed and blank means absent. A class-level qualifier is matched before the bean name
  and never renames the bean.
- Lifecycle hooks (`@OnCoronation`, `@OnAbdication`) must be non-static, zero-arg, `void`
  methods; at most one hook of each kind per class; a method may not carry both
  annotations. Superclass coronations run first, subclass abdications first; overridden
  same-kind hooks run once using the most-derived annotated declaration (an unannotated
  override still receives the superclass hook's virtual dispatch), and an override that
  changes hook kind fails with `REALM-DI-007`; hooks run on the real unproxied instance.
  Invalid hooks fail boot with `REALM-DI-007`; a throwing coronation
  fails boot with `REALM-DI-008` and cleans up already-created singletons; a throwing
  abdication emits WARN `REALM-DI-009` and remaining hooks still run; `close()` is
  idempotent.
- Missing dependency (`REALM-DI-001`), ambiguous candidate (`REALM-DI-002`), cycles
  (`REALM-DI-003`, rendered `A -> B -> C -> A`), unsupported constructor
  (`REALM-DI-004`) and construction failure (`REALM-DI-005`) fail fast with readable
  diagnostics.
- `Container.initialize()` must run before `get`/`get(String)`; lookups after `close()`
  throw `IllegalStateException` while `diagnostics()` stays readable. Container mutable
  state is synchronized so concurrent prototype lookups are safe.
- Scanned packages: the `@Kingdom` package by default, or `@Kingdom(scan = ...)`.
- Test fixtures: put each `@Kingdom` and its Guilds in their own package (sibling
  subpackages, e.g. `fixtures/privatehelper/helper` vs `fixtures/privatehelper/besieged`)
  so one scan never picks up another fixture's Guilds.

### Configuration (Royal Edicts)

- Loading happens before scanning/container creation: classpath `realm.yml` (optional) →
  active `realm-{profile}.yml` in order (a missing profile resource fails boot) → `REALM_*`
  environment overrides highest (strip `REALM_`, lowercase `Locale.ROOT`, `_` → `.`; skip
  blank/leading-dot/trailing-dot/double-dot keys; `REALM_PROFILES_ACTIVE` is reserved).
  Profile selection: explicit `Realm.Builder.profiles(...)` (empty list = none) > non-blank
  `realm.profiles.active` system property > non-blank `REALM_PROFILES_ACTIVE`; names are
  trimmed, deduped, validated against `[A-Za-z0-9_-]+` (property/env values are
  comma-separated).
- YAML uses SnakeYAML `SafeConstructor` with duplicate-key rejection; root must be a
  mapping (empty/null allowed); nested mappings flatten to dotted keys; leaf values are
  strings or lists of scalars; numbers/booleans normalize via `toString()`. Reject with
  `REALM-CFG-003`: non-string-like/blank keys, nested lists/maps or null list elements,
  cyclic anchor mappings, flatten collisions, same-resource null-vs-`key.*` conflicts,
  unquoted timestamp scalars, unsupported scalar types, malformed YAML, non-mapping roots.
  A `null` value in a layer removes that key and its `key.*` subtree from earlier layers.
  Env overrides add/replace string keys (they cannot remove or create lists).
- `Edicts` is immutable/thread-safe and injected as a framework-provided bean via
  `Container`'s 4-arg constructor (exact requested type only, qualifiers ignored, provided
  wins over an exact-type Guild candidate; excluded from definitions/beanTypes/beans/banner/
  lifecycle/interception). Keys are exact, case-sensitive and not trimmed. Every getter
  overload rejects blank keys with `REALM-CFG-004` (and missing required keys);
  `has(blank)` returns false. Wrong shape or failed conversion is `REALM-CFG-005`. Guild
  constructor `RealmDispute` is rethrown unchanged so config codes survive; all other
  constructor failures remain `REALM-DI-005`.
- Test classpath has a root `realm.yml` plus `realm-{profile}.yml` resources (including
  malformed profiles for boot-failure tests); keep it valid because every realm-booting
  test loads it. Save/restore `realm.profiles.active` in `@AfterEach`. Loader unit tests
  use the package-private seam with injected resource/env maps (env cannot be mutated in
  the JVM), and root `REALM_*` variables in a developer shell can affect boot tests.

### Clock

- A per-realm `java.time.Clock` is provided as a framework bean, defaulting to
  `Clock.systemUTC()` and overridable via `Realm.builder().clock(Clock)` (null rejected
  with `Objects.requireNonNull`). It is constructor-injected into singleton and prototype
  Guilds and returned identically by `handle.bean(Clock.class)`/`container.get(Clock.class)`.
- Provided-bean rules apply: exact requested type only, excluded from
  definitions/beanTypes/beans/banner/lifecycle/interception; no global/static clock state.

### JUnit 5 Harness (`realm-test`)

- Module `realm-test` (depends on `realm-core` + JUnit 5) owns `@RealmTest`,
  `RealmTestExtension` and `MutableClock`. Do NOT put JUnit in `realm-core` main deps.
- `@RealmTest(kingdom = ...)` boots a fresh realm before each test method and closes it
  after. Method-level annotation overrides class-level. Missing annotation → `ExtensionConfigurationException`.
- Profiles are ALWAYS passed explicitly via the annotation (`profiles` default `{}`), so
  ambient `realm.profiles.active` / `REALM_PROFILES_ACTIVE` does not affect harness tests.
- `startInstant` (ISO-8601, default epoch UTC) seeds the `MutableClock`; invalid value →
  `ExtensionConfigurationException` with the bad value. `Banner.OFF` default.
- `MutableClock` is a final `java.time.Clock` subclass; `withZone` returns a view sharing
  the same `AtomicReference<Instant>` — mutations on either side are immediately visible.
- Test parameters: `RealmHandle`, `Clock`/`MutableClock` (same instance), `Edicts`,
  `CalamityLedger`, `TownCrier`, `RoyalCalendar`.
- Keep tests in `dev.realmframework.test`; fixture kingdoms in isolated sibling packages.

### Interception seam

- Only Guilds covered by `@UnderSiege` (on the class or a method) are proxied, via a
  ByteBuddy subclass that delegates to the real instance (`ProxyFactory` →
  `InterceptorBridge` → `BeanProxyState` → chain → `TerminalInterception`).
- `Object` contract methods (`equals`, `hashCode`, `toString`) always bypass the chain,
  even when overridden by the Guild.
- A Guild is left unwrapped with warning `REALM-CAL-001` (startup continues; emitted
  once per bean type) when it cannot be proxied safely: final or non-public class, no
  public constructor, `public final` / package-private / `protected` instance method, or
  a `private` method annotated `@UnderSiege`. Unannotated `private` helper methods ARE
  allowed (they only run on the real target when reached through an intercepted public
  entry point). Static methods are ignored. Lifecycle hooks on a besieged Guild should be
  `private` or `public` non-final: a package-private or protected hook makes the Guild
  unproxyable and yields `REALM-CAL-001`. Keep this rule and its tests intact.
- Generated proxy types are stateless and cached statically per bean class; per-instance
  state (real target + chain) lives in a `volatile` field on the proxy.
- Self-invocation inside a Guild bypasses interception (documented, accepted).

### HTTP

- `Router` splits the raw path on `/` first, then percent-decodes each segment as UTF-8:
  `%2F` stays inside a single variable, `+` is a literal plus, malformed escapes are 400.
- Request body limit is `HttpDispatcher.MAX_BODY` (1 MiB); the transport reads
  `MAX_BODY + 1` bytes. Keep one source of truth. Over the limit → 413 with
  `REALM-HTTP-007`.
- Statuses: 200/204 (void), 400, 404, 405 (with `Allow`), 413, 500, 503.
- `@RoyalDecree` routes are registered from public methods only (excluding `Object`
  methods); a prototype Guild that declares a public `@RoyalDecree` method is rejected at
  boot with `REALM-HTTP-005` (private/non-public decree methods are ignored).
- `JdkHttpTransport(int port, long seed)`; port 0 binds an ephemeral port. `close()` is
  idempotent, stops the `HttpServer` and shuts down the virtual-thread executor (no leaked
  non-daemon threads). The transport-level fallback 500 still carries `X-Realm-Seed`.

### Royal Guard and validation

- `@RoyalGuard(order = N)` on singleton `@Guild` methods (non-static, exactly one
  `GuardContext` param, `void`, any visibility). Prototype guard fails boot
  `REALM-GUARD-001`. Guards stored in deterministic order (ascending `order`, class name,
  method signature); invoked on the real unproxied bean instance (`bean.real()`). Matched
  routes only — 404/405/413/bad encoding bypass guards. `@RoyalGuardRegistrar` registers
  guards and is called after `container.initialize()`.
- `GuardContext`: `request()`, `proceed()` (once only), `response()`, `setResponse()` /
  `addHeader()` (post-processing after `proceed()`), `abort(status, code, message)` (throws
  `HttpRoyalDispute`; `message` must not be `null`). Calamity response is captured at
  `proceed()` time; `setResponse`/`addHeader` cannot erase it. When a guard already
  obtained a calamity response and then fails (any failure type, including
  `HttpRoyalDispute`), the calamity response wins and the failure is reported to the
  diagnostics sink (`REALM-HTTP-004`). A misconfigured guard (no proceed/abort) or
  unexpected exception → `REALM-HTTP-004` HTTP 500.
- Validation constraints `@Required`, `@NotBlank`, `@Min`, `@Max`, `@Size` are compiled
  at boot in `Route.create`; mis-typed constraint fails boot `REALM-GUARD-003`. Violations
  at request time → HTTP 400 `REALM-GUARD-002`. Null semantics: `@Required` rejects null;
  others accept null. Nested objects traversed depth-first (max 16 levels,
  `ValidationPlan.MAX_DEPTH`, cycle-safe); interface/abstract fields silently skipped.
  POJO fields: field annotation wins over same-kind getter annotation (both are unioned).
- `HttpDispatcher` 4-arg and 5-arg constructors remain backwards-compatible (guards empty,
  health/metrics disabled). The 8-arg constructor (used by `Realm`) wires the full pipeline.
- Built-in `GET /realm/health` and `GET /realm/metrics` are matched using Router
  percent-decoding rules (so `/realm/%68ealth` selects health); bypass guards/validation/
  calamities; use canonical route labels in metrics. Non-GET on enabled endpoint → 405 +
  `Allow: GET`. `realm.guard.health.enabled` / `realm.guard.metrics.enabled` (default
  `true`); invalid value fails boot `REALM-CFG-005`. `RealmMetrics` counters use a single
  lock per instance so every `snapshot()` is internally consistent.
- `GuardSettings` reads `realm.guard.*` Edicts at boot; `RealmMetrics` is created by
  `Realm` and wired into `HttpDispatcher`; records all handled requests even when the
  metrics endpoint is disabled.

### Events (Town Crier)

- `TownCrier` is a framework-provided bean: excluded from definitions/beanTypes/beans/
  banner/lifecycle/interception; exact type only; created by Realm before the container.
- `@OnProclamation` on singleton methods only; non-static, one non-primitive parameter,
  void; any visibility; prototype listener fails boot `REALM-EVT-001`; hierarchy scanned
  with correct Java override rules (private/cross-package-pkg-private kept as separate entries).
- Sync propagates first failure, stops delivery. Async attempts all listeners; each failure
  emits WARN `REALM-EVT-002` and completes the future exceptionally with the first failure.
- After `close()` both `proclaim`/`proclaimAsync` throw `IllegalStateException`.
- `TownCrierRegistrar.register(container, crier)` registers listeners and calls `freeze()`;
  registrar is called after `container.initialize()` in Realm.boot.

### Calendar (Royal Calendar)

- `RoyalCalendar` is a framework-provided bean; same exclusions as TownCrier.
- `@CalendarJob`: exactly one of fixedRateMillis/fixedDelayMillis > 0; initialDelayMillis >= 0;
  non-static, zero params, void; any visibility; prototype job fails boot `REALM-JOB-001`.
- Job throw → WARN `REALM-JOB-002`; schedule continues. `close()` idempotent, never throws.
- `RoyalCalendarRegistrar.register(container, calendar)` adds pending jobs; `calendar.start()`
  is called by Realm after the banner.
- `addJob` after `start()` throws `IllegalStateException`.
- Realm boot/close order: transport → calendar → townCrier → container.

### Archives (Royal Archives)

- `RoyalArchive<T, ID>` and `InMemoryArchive<T, ID>` are in `realm-guilds` and have no
  associated diagnostic codes. No special registration — just a `@Guild` subclass.
- `InMemoryArchive` is thread-safe; `idOf` returning null throws `IllegalArgumentException`.

### Determinism and calamities

- `DragonAttack.fires(seed, signature, callIndex, probability)` is a pure function
  (FNV + SplitMix64). Sequential calls under one seed are sequence-deterministic;
  concurrent calls consume indices 0..N-1 exactly once (the multiset/count of decisions
  is deterministic, assignment to requests follows scheduling). The math is unchanged in M4.
- Each proxied bean instance has its own interceptor per calamity with independent call
  counters keyed by `(calamity, method signature)`. Dragon hit indices are unaffected by
  other calamities being declared on the same Guild.
- Each proxied prototype lookup wraps a fresh instance with fresh counters starting at
  call #0.
- `realm.calamities.dragon-attack.probability` defaults to 0.05 and is read once at boot,
  captured into the interceptor. It is global per JVM (multiple realms capture at boot).
- King's Madness delegates to the selected calamity's own interceptor with a Terminal
  continuation; that interceptor uses its own independent call counters and ledger entries.
- Flooding a test/example is done via that system property; restore it afterwards.

### Documentation sync

- When behavior, status codes, diagnostics, the proxy rule or examples change, update
  `README.md`, `docs/ROADMAP.md` (milestone status), the ADR if the seam changes, and the
  relevant Javadoc. Exact README examples (banner text, diagnostic remedy strings) must
  match the code literally.

## Scope reminders

- Check `docs/ROADMAP.md` "What the Realm will not do": field injection, JPMS, reactive
  types, an ORM, transaction management, hot reload, an annotation processor, HTTP/2, its
  own TLS stack, a Spring-compatible API. Spring integration is not a current roadmap
  goal; do not add it (or re-open that non-goal) unless the roadmap is explicitly changed.
- Module dependency direction: `realm-court → realm-calamities → realm-core`,
  `realm-court → realm-guard → realm-core` and `realm-court → realm-guilds → realm-core`.
  `realm-test` and `examples` depend on `realm-court` (guilds, guard and calamities transitive).
- **Module boundary tests:** `ArchitectureBoundaryTest` exists in `realm-core`,
  `realm-guilds` and `realm-guard`. `realm-core` must not import `realm-guilds`,
  `realm-court`, `realm-guard` or `realm-test`; `realm-guilds` must not import
  `realm-court`, `realm-guard` or `realm-test`; `realm-guard` must not import
  `realm-court`, `realm-guilds`, `realm-calamities` or `realm-test`.
- Diagnostic codes include: `REALM-DI-001`–`009`, `REALM-CAL-001`–`006`,
  `REALM-CFG-001`–`006`, `REALM-HTTP-001`–`007`, `REALM-EVT-001`–`002`,
  `REALM-JOB-001`–`002`, `REALM-GUARD-001`–`003`. All codes live in `DiagnosticCodes`;
  never rename or renumber.
- Keep changes small and in the existing style; do not build M6+ features early.

## Workflow

- Make granular commits, one logical change per commit (conventional-style subjects such
  as `fix(http): ...`, `test: ...`, `docs: ...`). Run the build/tests before committing.
- Keep the working tree clean; do not commit `.gradle/`, `build/`, or machine-specific
  settings. Do not push unless asked.
