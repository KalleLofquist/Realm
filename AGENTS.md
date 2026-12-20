# AGENTS.md — working in the Realm

Realm is a medieval-themed Java 25 backend framework with chaos engineering built in.
M0 ("The Proclamation") is a deliberately thin walking skeleton; later milestones replace
the internals.

## Read first

- `README.md` — public API, M0 rules of the road, diagnostics table, current limits.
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
  system properties (`realm.calamities.dragon-attack.probability`, `realm.banner`) and
  capture `System.out`. Save/restore properties in `@AfterEach`.
- Do not disable tests (`@Disabled`). Fix the behavior or the test.
- A clean exercise of the full suite should end with 0 failures and 0 skipped.

## Project shape (M0)

- Everything lives in `realm-core` under `dev.realmframework.core...`; the demo is
  `examples/kingdom-treasury`. The module split (`realm-court`, `realm-calamities`, ...)
  lands with the milestones that own those pieces.
- Public API annotations/types: `@Kingdom`, `@Guild`, `@RoyalDecree`, `@UnderSiege`,
  `Calamity`, `Banner`, `HttpMethod`, `Realm`, `RealmHandle`, `RealmDispute`,
  `DragonAttackException`, `Interception`, `Invocation`.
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

- Constructor injection only, singletons only, exactly one constructor per `@Guild`.
  Guilds are concrete, non-abstract, non-enum classes with `@Guild`.
- Missing dependency (`REALM-DI-001`), ambiguous candidate (`REALM-DI-002`) and cycles
  (`REALM-DI-003`, rendered `A -> B -> C -> A`) fail fast with readable diagnostics.
- Scanned packages: the `@Kingdom` package by default, or `@Kingdom(scan = ...)`.
- Test fixtures: put each `@Kingdom` and its Guilds in their own package (sibling
  subpackages, e.g. `fixtures/privatehelper/helper` vs `fixtures/privatehelper/besieged`)
  so one scan never picks up another fixture's Guilds.

### Interception seam

- Only Guilds covered by `@UnderSiege` (on the class or a method) are proxied, via a
  ByteBuddy subclass that delegates to the real instance (`ProxyFactory` →
  `InterceptorBridge` → `BeanProxyState` → chain → `TerminalInterception`).
- `Object` contract methods (`equals`, `hashCode`, `toString`) always bypass the chain,
  even when overridden by the Guild.
- A Guild is left unwrapped with warning `REALM-CAL-001` (startup continues) when it
  cannot be proxied safely: final or non-public class, no public constructor,
  `public final` / package-private / `protected` instance method, or a `private` method
  annotated `@UnderSiege`. Unannotated `private` helper methods ARE allowed (they only
  run on the real target when reached through an intercepted public entry point). Static
  methods are ignored. Keep this rule and its tests intact.
- Generated proxy types are stateless and cached statically per bean class; per-instance
  state (real target + chain) lives in a `volatile` field on the proxy.
- Self-invocation inside a Guild bypasses interception (documented, accepted).

### HTTP

- `Router` splits the raw path on `/` first, then percent-decodes each segment as UTF-8:
  `%2F` stays inside a single variable, `+` is a literal plus, malformed escapes are 400.
- Request body limit is `HttpDispatcher.MAX_BODY` (1 MiB); the transport reads
  `MAX_BODY + 1` bytes. Keep one source of truth. Over the limit → 413 with
  `REALM-HTTP-007`.
- Statuses: 200/204 (void), 400, 404, 405 (with `Allow`), 413, 500, 503. Do not add
  query binding, validation, filters or auth until a milestone owns them.
- `JdkHttpTransport(int port, long seed)`; port 0 binds an ephemeral port. `close()` is
  idempotent, stops the `HttpServer` and shuts down the virtual-thread executor (no leaked
  non-daemon threads). The transport-level fallback 500 still carries `X-Realm-Seed`.

### Determinism and calamities

- `DragonAttack.fires(seed, signature, callIndex, probability)` is a pure function
  (FNV + SplitMix64). Sequential calls under one seed are sequence-deterministic;
  concurrent calls consume indices 0..N-1 exactly once (the multiset/count of decisions
  is deterministic, assignment to requests follows scheduling).
- `realm.calamities.dragon-attack.probability` defaults to 0.05 and is read once at boot,
  captured into the interceptor. It is global per JVM (multiple realms capture at boot).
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
- M0 is intentionally thin; keep changes small and in the existing style.

## Workflow

- Make granular commits, one logical change per commit (conventional-style subjects such
  as `fix(http): ...`, `test: ...`, `docs: ...`). Run the build/tests before committing.
- Keep the working tree clean; do not commit `.gradle/`, `build/`, or machine-specific
  settings. Do not push unless asked.
