# Realm

> A framework for kingdoms under siege.

Realm is a small, medieval-themed Java backend framework with **chaos engineering built
in**. Applications are `@Kingdom` classes, services are `@Guild` classes, HTTP routes are
`@RoyalDecree` methods — and disasters are first-class, not an afterthought.

The medieval vocabulary is the personality. Underneath it is a plain Java 25 framework:
constructor injection, ClassGraph scanning, ByteBuddy proxy interception, the JDK's
`HttpServer` on virtual threads, and Jackson.

**Status:** M0 "The Proclamation" — a deliberately thin walking skeleton. The public API
is the real one; the internals are intentionally minimal and will be replaced milestone
by milestone. See [`docs/ROADMAP.md`](docs/ROADMAP.md).

---

## Quickstart (under five minutes)

Requirements: **JDK 25** (Gradle picks it up through the Java toolchain). The Gradle wrapper is included —
do not use a system Gradle. Set `org.gradle.java.installations.paths` in your personal
`~/.gradle/gradle.properties` if Gradle cannot locate JDK 25 automatically.

```powershell
.\gradlew.bat build
.\gradlew.bat :examples:kingdom-treasury:run
```

The demo boots the `kingdom-treasury` kingdom on an ephemeral port (port 0 by default)
and prints the banner:

```
========================================
       THE REALM AWAKENS
========================================

[REALM] The King has entered the throne room.
[REALM] 2 subjects have been registered.
[REALM] The Guilds have assembled.
[REALM] The Royal Court is open on port 8080.
[REALM] The seed of fate is 42.

[CALAMITIES] A dragon has been spotted!
[CALAMITIES] Treasury Guild is under attack.
[CALAMITIES] 5% chance of dragon-related disruption.

========================================
       LONG LIVE THE KING!
========================================
```

(The demo prints the real ephemeral port it bound; `8080` above is illustrative.)

Open the treasury in another terminal (replace the port with the one printed):

```powershell
curl.exe http://localhost:<port>/treasury/king
# {"holder":"king","amount":1000}

curl.exe -X POST http://localhost:<port>/treasury/transfer `
  -H "Content-Type: application/json" `
  -d '{\"holder\":\"king\",\"amount\":500}'
# {"holder":"king","amount":1500}
```

Every response carries `X-Realm-Seed: 42`.

### The dragon

`TreasuryGuild` is annotated `@UnderSiege(calamities = Calamity.DRAGON_ATTACK)`. On each
call to a besieged method the realm rolls against the dragon probability (5% by
default). If the dragon strikes, the Guild call throws `DragonAttackException`; the HTTP
layer answers:

```
HTTP/1.1 503 Service Unavailable
X-Realm-Seed: 42
X-Realm-Calamity: DRAGON_ATTACK

{"code":"REALM-CAL-002","message":"A dragon has descended upon Treasury Guild and reduced the request to ash."}
```

```
                 \   /
              .-'"-.-'"-.
             /  o       o  \      ~ the dragon does not negotiate ~
            |       ^       |
             \    \___/    /
              '-.._____..-'
```

Rolls are **deterministic**: the decision is a hash of the seed, the method signature,
the per-method call index and the probability. For sequential calls, the same seed and call
sequence always produce the same dragon attacks. Call indices are handed out atomically per
method signature, so with N concurrent calls the indices 0..N-1 are each used exactly once and
the count of decisions for those N calls is deterministic — which concurrent request receives
which index follows thread scheduling.

Force a dragon (or banish it) with the probability property:

```powershell
$env:JAVA_TOOL_OPTIONS = "-Drealm.calamities.dragon-attack.probability=1.0"  # always strikes
```

## Configuration (M0)

| Property / builder | Default | Meaning |
|---|---|---|
| `Realm.builder().seed(long)` | `42` | Seed of fate for calamities; echoed in `X-Realm-Seed`. |
| `Realm.builder().port(int)` | `0` | Listen port. `0` binds an ephemeral port (use `handle.port()`). |
| `Realm.builder().banner(Banner)` | `realm.banner` property, else console-dependent | `VERBOSE`, `QUIET` (log lines only) or `OFF`. |
| `-Drealm.banner=VERBOSE\|QUIET\|OFF` | `VERBOSE` with a console, `QUIET` without; invalid values fall back to `VERBOSE` | Banner mode when the builder does not set one. |
| `-Drealm.calamities.dragon-attack.probability=0.05` | `0.05` | Per-call dragon probability, `0.0`–`1.0`. |

```java
try (RealmHandle realm = Realm.builder()
        .seed(42)
        .port(0)
        .banner(Banner.VERBOSE)
        .establish(MyKingdom.class)) {
    System.out.println("Listening on " + realm.port());
}
```

`RealmHandle.close()` stops the HTTP server and its virtual-thread executor; no
non-daemon threads are left behind.

## Writing a kingdom

```java
@Kingdom
public class MyKingdom {
    public static void main(String[] args) {
        try (RealmHandle realm = Realm.establish(MyKingdom.class)) {
            // ...
        }
    }
}

@Guild
@UnderSiege(calamities = Calamity.DRAGON_ATTACK)
public class TreasuryGuild {          // plain concrete class — no interface needed
    public Gold lookup(String id) { return new Gold(id, 100); }
}

@Guild
public class TreasuryDecree {         // a Guild whose methods are routes
    private final TreasuryGuild treasury;

    public TreasuryDecree(TreasuryGuild treasury) { this.treasury = treasury; }

    @RoyalDecree(path = "/treasury/{id}")                    // GET by default
    public Gold getTreasury(String id) { return treasury.lookup(id); }

    @RoyalDecree(path = "/treasury/transfer", method = HttpMethod.POST)
    public Gold transfer(Gold gold) { return treasury.transfer(gold); }
}

public record Gold(String holder, long amount) {}
```

M0 rules of the road:

- **DI:** constructor injection only, singletons only. A `@Guild` class must have exactly
  one constructor. Missing dependencies, ambiguous candidates, circular dependencies,
  an unsupported constructor count and constructor failures all fail fast with a diagnostic
  code (`REALM-DI-001` … `REALM-DI-005`) and a readable message.
- **Routes:** `@RoyalDecree` methods live on `@Guild` beans. `{var}` segments bind to
  parameters in order (`String`, `int`/`Integer`, `long`/`Long`, `double`/`Double`,
  `boolean`/`Boolean`, `UUID`). For `POST`/`PUT`, one extra parameter is bound from the
  JSON body with Jackson. Return values are serialized to JSON; `void` returns `204`.
- **Status codes:** `200`/`204` success, `400` malformed JSON or bad path parameter,
  `404` unknown path, `405` wrong method (with `Allow`), `413` request body over 1 MiB
  (`REALM-HTTP-007`), `500` unhandled exception, `503` + `X-Realm-Calamity` when a dragon strikes.
- **Besieged Guilds:** an unannotated `private` helper method on a besieged Guild is allowed
  (it runs on the real target through the intercepted public entry point). `private @UnderSiege`,
  package-private/protected, and `public final` methods cannot be intercepted and yield `REALM-CAL-001`.
- **Unknown methods / statuses:** exact paths and `{var}` segments only. No query
  binding, validation, filters, auth, etc. yet — those are later milestones.

### What the Realm will not do

Field injection · JPMS · reactive types · an ORM · transaction management · hot reload ·
an annotation processor · HTTP/2 · its own TLS stack · a Spring-compatible API.

## Diagnostics

Failures carry a greppable code, a technical cause, a medieval rendering and a remedy,
delivered by the Royal Advisor. Examples from M0:

| Code | Meaning |
|---|---|
| `REALM-DI-001` | No `@Guild` bean for a dependency type |
| `REALM-DI-002` | Multiple `@Guild` candidates for a dependency type |
| `REALM-DI-003` | Circular dependency (rendered as `A -> B -> C -> A`) |
| `REALM-DI-004` | `@Guild` class does not declare exactly one constructor |
| `REALM-DI-005` | `@Guild` constructor threw or could not be invoked |
| `REALM-CAL-001` | Unproxyable Guild (final/non-public class, no public constructor, or a non-overridable method) — emitted as a warning, startup continues unwrapped |
| `REALM-CAL-002` | Dragon attack (HTTP 503) |
| `REALM-CAL-003` | Unexpected proxy-generation failure — emitted as a warning, startup continues unwrapped |
| `REALM-CFG-001` / `002` | Invalid `@Kingdom` setup / invalid dragon probability property |
| `REALM-HTTP-001` … `006` | Bad request, not found, method not allowed, internal error, route config, bind failure |
| `REALM-HTTP-007` | Request body exceeds the 1 MiB limit (HTTP 413) |

Example (`REALM-CAL-001`):

```
[REALM-CAL-001] [WARN] The Royal Advisor speaks: "This Guild is sealed by royal decree and cannot be observed by the King's spies... The realm stands, but no calamity will reach its methods."
    Cause: Guild class com.example.SealedGuild is final and cannot be subclassed by the King's spies.
    Remedy: Make the Guild class public and non-final with a public constructor, make externally reachable instance methods public and non-final (unannotated private helpers are allowed), or remove @UnderSiege from it. Startup continues without interception for this Guild.
```

## Build and test

```powershell
.\gradlew.bat build            # compile + all tests
.\gradlew.bat :realm-core:test # framework tests only
```

The tests cover:

- deterministic dragon decisions (same seed → same sequence; different seeds differ; identical
  across separate JVM processes),
- ByteBuddy proxy transparency, assignability and type caching,
- DI wiring, cycle, missing-bean and ambiguity failures,
- `final` Guild / `public final`, package-private, protected or `private @UnderSiege` method → `REALM-CAL-001` with startup still succeeding,
- HTTP integration on port 0 (`java.net.http.HttpClient`): 200 JSON + `X-Realm-Seed`,
  400/404/405, dragon 503 + `X-Realm-Calamity: DRAGON_ATTACK`,
- `close()` releasing the port and leaving no non-daemon threads,
- banner shape and `realm.banner` modes,
- unannotated private helpers on besieged Guilds are allowed; `private @UnderSiege` → `REALM-CAL-001`,
- concurrent dragon calls (each per-method index used exactly once) and the diagnostic record cap,
- percent-decoded path segments and the 413 `REALM-HTTP-007` boundary.

## Project layout

```
settings.gradle.kts
gradle/libs.versions.toml
AGENTS.md                      guide for agents working in this repo
LICENSE                        Apache License 2.0
CONTRIBUTING.md                how to build, test and contribute
realm-core/                    the framework (M0: everything lives here for now)
examples/kingdom-treasury/     the demo kingdom
docs/ROADMAP.md                the road from M0 to 0.1.0
docs/adr/0001-interception-seam.md  why ByteBuddy delegate-to-instance, and its limits
.github/                       CI workflow and issue templates
```

Key packages in `realm-core`:

```
dev.realmframework.core            public API: annotations, Realm, RealmHandle, Interception, ...
dev.realmframework.core.banner     BannerPrinter (startup proclamation)
dev.realmframework.core.diagnostics  RealmDiagnostic, Advisor, Diagnostics
dev.realmframework.core.scan       ClassGraph-backed ClassScanner
dev.realmframework.core.di         Container, constructor injection
dev.realmframework.core.proxy      ProxyFactory, BeanProxyState, InterceptorBridge
dev.realmframework.core.calamity   DragonAttack, UnderSiegeInspector, interceptor
dev.realmframework.core.http       JdkHttpTransport, Router, Route, HttpDispatcher
dev.realmframework.core.spi        ClassScanner, HttpTransport, request/response records
dev.realmframework.core.internal   RealmRuntime (handle implementation)
```

Read [`docs/adr/0001-interception-seam.md`](docs/adr/0001-interception-seam.md) for the
interception design and its limitations (final/non-public classes and methods,
self-invocation, private `@UnderSiege` methods).

The Realm is licensed under the [Apache License 2.0](LICENSE). Contributions are welcome —
see [`CONTRIBUTING.md`](CONTRIBUTING.md).
