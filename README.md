# Realm

> A framework for kingdoms under siege.

Realm is a small, medieval-themed Java backend framework with **chaos engineering built
in**. Applications are `@Kingdom` classes, services are `@Guild` classes, HTTP routes are
`@RoyalDecree` methods — and disasters are first-class, not an afterthought.

The medieval vocabulary is the personality. Underneath it is a plain Java 25 framework:
constructor injection, ClassGraph scanning, ByteBuddy proxy interception, the JDK's
`HttpServer` on virtual threads, Jackson and SnakeYAML.

**Status:** M0 "The Proclamation", M1 "The Founding", M2 "The Royal Court", M3 "The
Guilds" and M4 "The Calamities" are complete. **M5 "The Royal Guard" is complete**:
`realm-guard` ships request validation constraints (`@Required`, `@NotBlank`, `@Min`,
`@Max`, `@Size`), the `@RoyalGuard` middleware chain, and the built-in `GET /realm/health`
and `GET /realm/metrics` endpoints. The framework ships as `realm-core` (DI, config, scan,
diagnostics, calamity contracts), `realm-calamities` (engine, ledger, calamity behaviours),
`realm-court` (HTTP transport, routing, codec, error mapping, guard/validation wiring),
`realm-guilds` (Royal Archives, Town Crier, Royal Calendar), `realm-guard` (validation,
guard chain, health, metrics) and `realm-test` (JUnit 5 harness). M4 added
`InMemoryArchive`, `TownCrier`, `RoyalCalendar` and all seven calamities. M2 added
`@QueryParam` and `HttpRoyalDispute`. The full container, YAML configuration, testable
clock and JUnit 5 harness remain from M1.
See [`docs/ROADMAP.md`](docs/ROADMAP.md).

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

### The plague, the peasant rebellion and the famine

Each calamity runs as its own link in the fixed interception chain
**Bandit incoming edge guard → King's Madness → Winter Is Coming → Famine → Plague → Dragon Attack → Peasant Rebellion → Bandit outgoing → the real Guild method**. A link only makes a
decision when its calamity is declared by the resolved `@UnderSiege` annotation (a method-level
`@UnderSiege` replaces the class-level one for that method); otherwise it passes straight
through without touching counters or the ledger. Every covered decision — hit or miss —
appends a ledger entry, and each calamity keeps independent call counters keyed by
`(calamity, method signature)` so the dragon's call indices are unchanged even when other
calamities are also declared. Non-dragon calamities mix the calamity name into the seeded
FNV-1a + SplitMix64 roll, giving each calamity an independent deterministic sequence.

**Plague** (`Calamity.PLAGUE`) rolls against its effective probability
(`probability × severity`, clamped to `[0.0, 1.0]`). On a hit the call sleeps for the effective
delay `min(max-delay-millis, round(delay-millis × severity))` before continuing; an effective
delay of `0` never sleeps. The ledger records `DELAYED` on a hit (detail includes the delay)
and `NOT_TRIGGERED` on a miss. If the sleep is interrupted the interrupt flag is restored and
the call continues — the plague never wedges a thread.

**Peasant Rebellion** (`Calamity.PEASANT_REBELLION`) rolls against its effective probability.
On a hit the ledger records `TRIGGERED` and the call throws `PeasantRebellionException`
(diagnostic `REALM-CAL-004`); over HTTP the Royal Court answers `503` with
`X-Realm-Calamity: PEASANT_REBELLION`:

```
HTTP/1.1 503 Service Unavailable
X-Realm-Seed: 42
X-Realm-Calamity: PEASANT_REBELLION

{"code":"REALM-CAL-004","message":"The peasants have risen against Peasant Decree Guild and cast the request into the mud."}
```

**Famine** (`Calamity.FAMINE`) is bounded admission control and sits at the very front of the
chain. Each proxied Guild instance owns a fair gate (no extra threads — a fair `ReentrantLock`
and `Condition`) with a bounded number of concurrent slots
(`realm.calamities.famine.capacity`), a bounded wait queue (`realm.calamities.famine.queue`) and
a wait budget (`realm.calamities.famine.wait-millis`, measured in real elapsed time via
`System.nanoTime`, not the realm clock). A covered call that finds a free slot is `ADMITTED`
immediately; when every slot is busy it is `QUEUED` (if the queue has room and wait-millis is
greater than `0`) and admitted when a slot frees within the wait; if the queue is full, the wait
times out, wait-millis is `0` with no free slot, or the wait is interrupted, the call is `REFUSED`
with `FamineException` (diagnostic `REALM-CAL-005`). An interrupted wait restores the interrupt
flag and refuses. Every claimed slot is released in a `finally` block after the inner chain
completes — whether the Guild method returns, throws, or an inner calamity strikes — and every
queue entry is decremented on admission, timeout or interruption. Each covered Famine call
records a ledger entry with probability `1.0`, roll `1.0`, the configured severity, outcome
`ADMITTED`, `QUEUED` or `REFUSED`, and detail with capacity, active slots, queued callers and
wait time.

Severity shrinks the base capacity: severity `0.0` disables Famine entirely (no admission
control, no call counters, no ledger entries); otherwise the effective capacity is
`max(1, round(baseCapacity - severity * (baseCapacity - 1)))`. Severity `1.0` shrinks the base
capacity to `1`; lower severity shrinks it less. Over HTTP a refusal answers `503` with
`X-Realm-Calamity: FAMINE`:

```
HTTP/1.1 503 Service Unavailable
X-Realm-Seed: 42
X-Realm-Calamity: FAMINE

{"code":"REALM-CAL-005","message":"The granaries of Famine Decree Guild are empty; the Guild can take no more petitioners."}
```

Because the dragon sits before the peasant rebellion in the chain, a dragon strike always wins
if both calamities trigger on the same call. Famine is outermost (after the Winter link), so a
refused call never reaches the inner links (no plague delay, dragon roll or peasant roll), and a
slot is released even if an inner calamity throws. `realm.calamities.enabled=false` suppresses
every calamity, including Famine, Plague, Peasant Rebellion and Winter Is Coming.

**Winter Is Coming** (`Calamity.WINTER_IS_COMING`) is a gradual ramp-based degradation that adds
latency to covered calls and scales downstream calamity probabilities/delays proportionally to
how long the realm has been running. It sits immediately after the Bandit incoming edge guard and
before all other calamity links.

On every covered call, Winter computes a *ramp factor* `clamp(elapsed / rampMillis, 0.0, 1.0)`
where `elapsed = max(0, clock.millis() - bootInstant)` (clock backwards yields `elapsed = 0`). The
*winter effect factor* is `clamp(severity × rampFactor, 0.0, 1.0)`. The effective delay is
`min(max-delay-millis, round(delay-millis × winterEffectFactor))`; if `> 0` the call sleeps
(interrupt restores the flag and continues). A `RAMPED` ledger entry is always recorded, including
the ramp factor and effective delay; even when the effect factor is `0` the entry is still written.

Downstream calamities (Dragon, Plague, Peasant Rebellion, Bandit outgoing) on the **same bean**
check whether a Winter context is active on the calling thread and, if so, scale their effective
probability/delay by `winterEffectFactor`:
- **Dragon / Peasant Rebellion / Bandit outgoing:** `effectiveProbability = baseProbability × calamitySeverity × winterEffectFactor` (clamped).
- **Plague:** probability scaled as above; effective delay also scaled by `winterEffectFactor` (before severity and max-delay cap).
- **Famine:** `effectiveSeverity = famineSeverity × winterEffectFactor`; `0` disables admission control for that call.

The Winter context is thread-local and bean-scoped: it applies only within the same bean's
chain, and cross-bean calls (a Guild invoking a dependency) each have their own independent chain.
Self-invocation bypasses interception as always. Downstream ledger entries include
`winterRamp=<factor>` in their detail for auditability.

Winter never throws an exception and has no HTTP status mapping.

```java
// Winter Is Coming declared alongside Dragon Attack:
@Guild
@UnderSiege(calamities = {Calamity.WINTER_IS_COMING, Calamity.DRAGON_ATTACK})
public class WinterGuild {
    public String work(String value) { return "work:" + value; }
}
```

**Bandit Raid** (`Calamity.BANDIT_RAID`) fails a dependency edge between two Guilds. The
container computes its direct constructor-injection dependency graph at boot
(`Container.dependencyGraph()`), skipping provided beans and unresolved/ambiguous edges. When
a Guild declares `BANDIT_RAID`, every chosen covered call rolls against the effective
probability (`realm.calamities.bandit-raid.probability × severity`, clamped to `[0.0, 1.0]`).
On a hit the raid deterministically selects one direct dependency edge (sorted by class name)
and records `EDGE_CUT` in the ledger; on a miss it records `NOT_TRIGGERED`. While the cut edge
is active on the calling thread, any intercepted call to the dependency fails with
`BanditRaidException` (diagnostic `REALM-CAL-006`), regardless of the dependency's own
`@UnderSiege` annotations. The cut context is thread-local, stack-safe for nested calls, and
always cleared in a `finally` block, so direct calls to the dependency succeed and a failed
call never leaks to later calls. A dependency Guild targeted by a bandit edge is proxied even
when it has no `@UnderSiege`; an unproxyable dependency emits `REALM-CAL-001` and the edge cut
is still recorded but cannot fail the call. The fixed chain is **Bandit incoming guard (edge
targets only) → King's Madness (declaring Guilds only) → Winter Is Coming → Famine → Plague → Dragon Attack → Peasant Rebellion → Bandit outgoing
(consumers only) → the real Guild method**. Over HTTP a cut edge answers `503` with
`X-Realm-Calamity: BANDIT_RAID`:

```
HTTP/1.1 503 Service Unavailable
X-Realm-Seed: 42
X-Realm-Calamity: BANDIT_RAID

{"code":"REALM-CAL-006","message":"Bandits have cut the road between Bandit Consumer Guild and Bandit Dependency Guild; the request could not pass."}
```

**King's Madness** (`Calamity.KINGS_MADNESS`) is a seeded meta-calamity. On each covered
call it rolls against `realm.calamities.kings-madness.probability × severity` (default
`1.0`); on a hit it deterministically selects one of the other six calamities (all of
`DRAGON_ATTACK`, `PLAGUE`, `PEASANT_REBELLION`, `FAMINE`, `BANDIT_RAID`,
`WINTER_IS_COMING`, sorted by name, index = `roll mod 6`) and delegates to that
calamity's own interceptor with a Terminal continuation. The selected calamity then makes
its own decision using its own probability and settings, records its own ledger entry and
throws its own exception if it fires. King's Madness itself records `SELECTED` when it
triggers or `NOT_TRIGGERED` when the probability roll misses; both entries appear in the
ledger. When `BANDIT_RAID` is selected on a Guild with no dependency edges it records
`NOT_TRIGGERED` (nothing to cut) and the call proceeds. The selection function is a pure
deterministic FNV+SplitMix64 roll using the constant prefix `KINGS_MADNESS_SELECT` so it
is independent of each calamity's own trigger rolls. King's Madness inserts itself in the
chain **after the Bandit incoming edge guard and before Winter Is Coming**; when it misses
the full normal chain runs.

```java
@Guild
@UnderSiege(calamities = {Calamity.KINGS_MADNESS, Calamity.DRAGON_ATTACK, Calamity.PLAGUE})
public class MadGuild {
    public String work(String value) { return "work:" + value; }
}
```

## Configuration

| Property / builder | Default | Meaning |
|---|---|---|
| `Realm.builder().seed(long)` | `42` | Seed of fate for calamities; echoed in `X-Realm-Seed`. |
| `Realm.builder().port(int)` | `0` | Listen port. `0` binds an ephemeral port (use `handle.port()`). |
| `Realm.builder().banner(Banner)` | `realm.banner` property, else console-dependent | `VERBOSE`, `QUIET` (log lines only) or `OFF`. |
| `Realm.builder().clock(Clock)` | `Clock.systemUTC()` | Clock injected into Guilds as a framework bean; use `Clock.fixed(...)` for deterministic time. |
| `-Drealm.banner=VERBOSE\|QUIET\|OFF` | `VERBOSE` with a console, `QUIET` without; invalid values fall back to `VERBOSE` | Banner mode when the builder does not set one. |
| `-Drealm.calamities.dragon-attack.probability=0.05` | `0.05` | Per-call dragon probability, `0.0`–`1.0` (may also be set as the matching Edict key when the system property is absent). |
| `realm.calamities.plague.probability` | `0.05` | Per-call plague probability, `0.0`–`1.0`. |
| `realm.calamities.plague.delay-millis` | `250` | Base plague delay in milliseconds, `>= 0`; scaled by plague severity and capped by `realm.calamities.max-delay-millis`. |
| `realm.calamities.peasant-rebellion.probability` | `0.05` | Per-call peasant-rebellion probability, `0.0`–`1.0`. |
| `realm.calamities.famine.capacity` | `4` | Base Famine concurrent capacity, `>= 1`; shrunk by `realm.calamities.famine.severity`. |
| `realm.calamities.famine.queue` | `8` | Maximum number of callers waiting for a Famine slot, `>= 0` (`0` refuses immediately when all slots are busy). |
| `realm.calamities.famine.wait-millis` | `1000` | Maximum real wait for a Famine slot in milliseconds, `>= 0` (`0` disables waiting). |
| `realm.calamities.bandit-raid.probability` | `0.05` | Per-call bandit-raid probability, `0.0`–`1.0`; scaled by `realm.calamities.bandit-raid.severity`. |
| `realm.calamities.kings-madness.probability` | `1.0` | Per-call King's Madness probability, `0.0`–`1.0`; scaled by `realm.calamities.kings-madness.severity`. When `0.0` madness is never triggered. |
| `realm.calamities.winter-is-coming.ramp-millis` | `60000` | Ramp duration in milliseconds; the winter effect reaches full severity at this age of the realm. Must be `> 0`. |
| `realm.calamities.winter-is-coming.delay-millis` | `250` | Base delay per covered call at full winter severity (before ramp and max-delay-millis cap), `>= 0`. |
| `realm.calamities.enabled` | `true` | Global calamity kill switch; `false` leaves besieged Guilds proxied but makes no calamity decisions. |
| `realm.calamities.max-delay-millis` | `5000` | Upper bound for calamity delays, `>= 0`. |
| `realm.calamities.ledger.capacity` | `10000` | Maximum calamity ledger entries retained before the oldest are dropped, `>= 1`. |
| `realm.calamities.<calamity-kebab>.severity` | `1.0` | Per-calamity severity in `[0.0, 1.0]` (for example `realm.calamities.dragon-attack.severity`); scales the effective probability, for Plague also the delay, and for Famine shrinks the effective capacity (`0.0` disables Famine). |
| `realm.guard.health.enabled` | `true` | Enable the built-in `GET /realm/health` endpoint. Set to `false` to disable it and let a user route claim that path. Invalid value fails boot with `REALM-CFG-005`. |
| `realm.guard.metrics.enabled` | `true` | Enable the built-in `GET /realm/metrics` endpoint. Same validation as health. |
| `Realm.builder().profiles(String...)` | `realm.profiles.active` property, else `REALM_PROFILES_ACTIVE` env, else none | Active profiles (comma-separated in property/env). Calling with no arguments selects no profiles and overrides the property/env. |
| `-Drealm.profiles.active=dev,prod` | none | Comma-separated active profiles when the builder does not set any. |
| `REALM_<UPPER_SNAKE>` env | none | Edict overrides at the highest precedence: strip `REALM_`, lowercase, replace `_` with `.` (`REALM_TREASURY_TAX_RATE` → `treasury.tax.rate`). `REALM_PROFILES_ACTIVE` is reserved. |

```java
try (RealmHandle realm = Realm.builder()
        .seed(42)
        .port(0)
        .banner(Banner.VERBOSE)
        .establish(MyKingdom.class)) {
    System.out.println("Listening on " + realm.port());
}
```

`RealmHandle.close()` stops the HTTP server and its virtual-thread executor, closes the
container (running `@OnAbdication` hooks on already-created singletons in reverse creation
order) and is idempotent; no non-daemon threads are left behind. After `close()`, bean
lookups throw `IllegalStateException` while `diagnostics()` and the bounded `ledger()`
remain readable.

### Royal Edicts (YAML configuration)

Configuration lives on the classpath as `realm.yml`, optionally overridden by
`realm-{profile}.yml` files for active profiles. Later profiles override earlier ones and
`REALM_*` environment variables override everything. Profiles are selected by
`Realm.builder().profiles(...)` (an empty call selects none), otherwise the
`realm.profiles.active` system property, otherwise `REALM_PROFILES_ACTIVE`. Builder
arguments and property/env values are trimmed and deduplicated (property/env values are
comma-separated), and names must match `[A-Za-z0-9_-]+`. A missing `realm.yml` is fine
(empty edicts); a selected profile without its `realm-{profile}.yml` resource fails boot
with `REALM-CFG-003`.

```yaml
# realm.yml
treasury:
  tax:
    rate: 0.1
  coins:
    - gold
    - silver
```

```yaml
# realm-prod.yml
treasury:
  tax:
    rate: 0.2
  coins: null   # removes treasury.coins inherited from realm.yml
```

Nested mappings flatten to dot-separated keys. Values are strings, numbers, booleans or
lists of scalars (numbers and booleans are read as text; quote timestamps such as
`"2026-01-01"` to keep them as strings). Keys are exact, case-sensitive and never
trimmed. Lists are read with `getList`; scalars with `get` and the typed getters. In a
later layer, `null` removes that key and any inherited keys beneath `key.`. Duplicate
keys, non-mapping roots, cyclic anchors, unsupported/nested list values, timestamps left
unquoted, flatten collisions and null-vs-child conflicts in one resource all fail boot
with `REALM-CFG-003`. Environment override names are mapped by stripping `REALM_`,
lowercasing and turning `_` into `.` (`REALM_TREASURY_TAX_RATE` overrides
`treasury.tax.rate`); their values are strings.

Inject `Edicts` into any Guild:

```java
@Guild
public class TreasuryGuild {
    private final Edicts edicts;

    public TreasuryGuild(Edicts edicts) { this.edicts = edicts; }

    double taxRate() { return edicts.getDouble("treasury.tax.rate", 0.05); }
}
```

`Edicts` is immutable and thread-safe: `has`, `get` and typed getters (`getInt`, `getLong`,
`getDouble`, `getBoolean`) plus `getList`, each with a default overload; `profiles()` and
`keys()` inspect the active profiles and sorted configured keys. Missing required keys and
blank keys on getters throw `REALM-CFG-004`; wrong shapes (a list passed to `get`, a
scalar passed to `getList`) and unconvertible numbers/booleans throw `REALM-CFG-005`.
`Edicts` is a framework-provided bean: it is not listed in `definitions()`, `beanTypes()`
or `beans()`, is never proxied or given lifecycle hooks, and is available to singleton and
prototype Guilds alike. A `RealmDispute` thrown from a Guild constructor keeps its code
(for example a missing edict's `REALM-CFG-004`) instead of becoming `REALM-DI-005`.

### Royal Clock (testable time)

A `java.time.Clock` is provided as a framework bean and can be constructor-injected into any
Guild (singleton or prototype). It defaults to `Clock.systemUTC()` and can be replaced:

```java
try (RealmHandle realm = Realm.builder()
        .clock(Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC))
        .establish(MyKingdom.class)) {
    Clock clock = realm.bean(Clock.class); // same instance Guilds receive
}
```

```java
@Guild
public class LedgerGuild {
    private final Clock clock;

    public LedgerGuild(Clock clock) { this.clock = clock; }

    Instant recordedAt() { return Instant.now(clock); }
}
```

Like `Edicts`, the provided clock is not a definition: it does not appear in
`definitions()`, `beanTypes()` or `beans()`, is never proxied or given lifecycle hooks, and
does not count as a banner subject. Use `Clock.fixed(...)` for deterministic times in tests;
each realm takes the clock configured on its own builder, so realms never share custom
clocks.

### `realm-test` — JUnit 5 harness

Add `realm-test` to your test classpath, then annotate a test class with `@RealmTest`:

```java
@RealmTest(kingdom = TreasuryKingdom.class, seed = 7)
class TreasuryTest {

    @Test
    void depositIncreasesBalance(RealmHandle handle, MutableClock clock) {
        TreasuryGuild treasury = handle.bean(TreasuryGuild.class);
        clock.advance(Duration.ofDays(1));            // move time forward
        // ... assertions
    }

    @Test
    @RealmTest(kingdom = TreasuryKingdom.class, seed = 7,
               startInstant = "2026-06-01T12:00:00Z",
               profiles = {"prod"})
    void productionProfileApplied(RealmHandle handle, Edicts edicts) {
        assertEquals("prod", edicts.get("environment"));
    }
}
```

The harness boots a **fresh realm per test method** (banner off by default) and closes it
after. Test parameters resolved automatically:

| Parameter type | Resolved value |
|---|---|
| `RealmHandle` | The running realm for this test |
| `MutableClock` / `Clock` | The controllable clock passed to the realm |
| `Edicts` | The loaded configuration |
| `CalamityLedger` | The realm's bounded calamity ledger |
| `TownCrier` | The realm's event bus for this test |
| `RoyalCalendar` | The realm's job scheduler for this test |

**`MutableClock`** is a thread-safe `java.time.Clock` subclass with `setInstant`,
`advance(Duration)` (negative durations move time backwards), and `withZone(ZoneId)` which
returns a view sharing the same underlying instant — mutations on either side are
immediately visible.

**Profile hermeticity:** `@RealmTest` always passes its `profiles` explicitly to the builder,
so ambient `realm.profiles.active` / `REALM_PROFILES_ACTIVE` settings do not affect harness
tests. Use `profiles = {"dev"}` on the annotation to select a profile.

**Method-level `@RealmTest` overrides class-level** for that test method only.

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

    @RoyalDecree(path = "/treasury/search")
    public Gold search(@QueryParam("holder") String holder) { return treasury.lookup(holder); }
}

public record Gold(String holder, long amount) {}
```

### Royal Archives

Extend `InMemoryArchive` as a `@Guild` to get a thread-safe, insertion-ordered
in-memory repository:

```java
public record Gold(String holder, long amount) {}

@Guild
public class GoldArchive extends InMemoryArchive<Gold, String> {
    @Override
    protected String idOf(Gold gold) { return gold.holder(); }
}

@Guild
public class TreasuryDecree {
    private final GoldArchive archive;
    public TreasuryDecree(GoldArchive archive) { this.archive = archive; }

    @RoyalDecree(path = "/treasury/{id}")
    public Gold getTreasury(String id) {
        return archive.findById(id).orElseThrow(
            () -> new HttpRoyalDispute(404, "REALM-HTTP-002", "No treasury for '" + id + "'."));
    }
}
```

### Town Crier

Inject `TownCrier` to broadcast events, and annotate listener methods with `@OnProclamation`:

```java
@Guild
public class AuditGuild {
    private final TownCrier crier;
    public AuditGuild(TownCrier crier) { this.crier = crier; }

    @RoyalDecree(path = "/treasury/transfer", method = HttpMethod.POST)
    public Gold transfer(Gold gold) {
        Gold result = treasury.transfer(gold);
        crier.proclaim(result);
        return result;
    }
}

@Guild
public class LedgerGuild {
    @OnProclamation
    void recordTransfer(Gold gold) {
        // record gold transfer in ledger
    }
}
```

### Royal Calendar

Annotate singleton Guild methods with `@CalendarJob` to run them on a schedule:

```java
@Guild
public class TaxCollectorGuild {
    @CalendarJob(fixedRateMillis = 60_000, initialDelayMillis = 5_000)
    void collectTaxes() {
        // collect taxes every minute, starting 5 seconds after boot
    }
}
```

Rules of the road:

- **DI:** constructor injection only, exactly one constructor per `@Guild`. Missing
  dependencies, ambiguous candidates, circular dependencies, an unsupported constructor count
  and constructor failures fail fast with a readable diagnostic (`REALM-DI-001` …
  `REALM-DI-005`).
- **Scopes and names:** `Scope.SINGLETON` is the default — created eagerly at boot, cached,
  and abdicated at close. `@Guild(scope = Scope.PROTOTYPE)` creates a fresh instance on every
  lookup or constructor injection and is never auto-destroyed. Default bean names are the
  simple class name with its first character lowercased; `@Guild(name = "...")` overrides
  that (trimmed, case-sensitive, blank means default). Duplicate names fail boot with
  `REALM-DI-006`.
- **Qualifier:** `@Qualifier` on a Guild class or constructor parameter selects between
  candidates. Values are trimmed and a blank value means absent. A class-level qualifier
  takes precedence over the bean name for matching, but never renames the bean. Missing
  matches fail with `REALM-DI-001`; multiple matches with `REALM-DI-002`.
- **Lifecycle:** `@OnCoronation` runs on the real unproxied instance after construction and
  injection; `@OnAbdication` runs on singleton real instances in reverse creation order when
  the realm closes. Hooks must be non-static, zero-argument `void` methods, at most one of
  each kind per class, never both annotations on one method; superclass coronations run
  first, subclass abdications first. Invalid hooks fail boot with `REALM-DI-007` (including
  `@OnAbdication` on a prototype). Overridden hooks run once using the most-derived
  annotated declaration; an unannotated override still receives the superclass hook's
  virtual dispatch, and changing hook kind on an override fails with `REALM-DI-007`. A
  throwing coronation fails boot with `REALM-DI-008` and cleans up already-created
  singletons; a throwing abdication emits WARN `REALM-DI-009` and the remaining hooks still
  run (`close()` never throws).
- **Prototypes:** excluded from `Container.beans()` and the banner's dragon-target list but
  included in `Container.definitions()` and the banner subject count; not created eagerly at
  boot (though a singleton's constructor may inject one). Besieged prototypes are wrapped
  fresh per lookup, and each proxied instance has its own dragon call counters. Prototypes
  may not declare `@OnAbdication` (`REALM-DI-007`) or a public `@RoyalDecree` method
  (`REALM-HTTP-005`).
- **Routes:** `@RoyalDecree` methods live on singleton `@Guild` beans (public methods only,
  excluding `Object` methods). `{var}` segments bind to
  parameters in order (`String`, `int`/`Integer`, `long`/`Long`, `double`/`Double`,
  `boolean`/`Boolean`, `UUID`). `@QueryParam("name")` binds a query-string parameter
  by name (same supported types; missing required parameter → 400; malformed
  percent-encoding → 400; duplicate names on one method fail boot). For `POST`/`PUT`,
  one extra parameter is bound from the JSON body with Jackson. Return values are
  serialized to JSON; `void` returns `204`.
- **Request validation:** annotate `@RoyalDecree` method parameters and JSON body fields
  with `@Required` (null rejected), `@NotBlank` (blank `CharSequence` rejected; null
  accepted unless `@Required` is also present), `@Min(value)` / `@Max(value)` (numeric
  bounds; null accepted), or `@Size(min, max)` (`CharSequence`, `Collection`, `Map`,
  array; null accepted). Constraint annotations may also be placed on record components
  or POJO fields (field wins over same-kind getter annotation). Constraints are compiled
  at boot; a mis-typed constraint (e.g. `@NotBlank` on an `int`) fails boot with
  `REALM-GUARD-003`. At request time a violation returns HTTP 400:
  `{"code":"REALM-GUARD-002","message":"By order of the Royal Guard, the petition was
  refused: <violations>."}`. Nested bodies are traversed recursively (max 16 levels,
  cycle-safe; interface/abstract fields are skipped; map keys are rendered in brackets).
  Violations are reported in deterministic order: parameters left to right, each in
  constraint declaration order, then nested fields by depth-first traversal.
- **Royal Guard middleware (`@RoyalGuard`):** annotate a singleton `@Guild` method with
  `@RoyalGuard(order = N)` (default `0`) to register it as a request guard. The guard
  receives a `GuardContext` and must either call `context.proceed()` exactly once
  (optionally post-processing the returned `GuardResponse` with `setResponse()` or
  `addHeader()`) or short-circuit with `context.abort(status, code, message)` (throws
  `HttpRoyalDispute`). Guards run in deterministic order (ascending `order`, then class
  name, then method signature) on matched routes only (404/405/413/bad encoding bypass).
  Validation runs inside `proceed()`, downstream of all guards. A guard that returns
  without proceeding or aborting, or throws unexpectedly, maps to HTTP 500
  (`REALM-HTTP-004`). A calamity response (one carrying `X-Realm-Calamity`) produced
  by `proceed()` always wins over any guard failure or short-circuit attempt thrown
  after `proceed()`. Guards run on the real, unproxied bean instance; self-invocation
  inside a guard's own Guild bypasses interception. Prototype Guilds may not declare
  `@RoyalGuard` methods (`REALM-GUARD-001`).

  ```java
  @Guild
  public class AuthGuard {
      @RoyalGuard(order = 10)
      void checkToken(GuardContext ctx) {
          String token = ctx.request().header("X-Token");
          if (token == null) {
              ctx.abort(401, "REALM-GATE-001", "No token presented to the Royal Guard.");
          }
          GuardResponse response = ctx.proceed();
          ctx.addHeader("X-Processed-By", "AuthGuard");
      }
  }
  ```
- **Status codes:** `200`/`204` success, `400` malformed JSON, bad path/query parameter,
  or validation violation (`REALM-GUARD-002`), `404` unknown path, `405` wrong method
  (with `Allow`), `413` request body over 1 MiB (`REALM-HTTP-007`), `500` unhandled
  exception or guard misconfiguration (`REALM-HTTP-004`), `503` + `X-Realm-Calamity` when
  a dragon strikes (`DRAGON_ATTACK`, `REALM-CAL-002`), the peasants rebel
  (`PEASANT_REBELLION`, `REALM-CAL-004`), Famine refuses a call (`FAMINE`,
  `REALM-CAL-005`) or a bandit raid cuts a dependency edge (`BANDIT_RAID`,
  `REALM-CAL-006`).
- **Custom HTTP errors:** throw `HttpRoyalDispute(statusCode, code, message)` from a Guild
  method to signal a specific 4xx–5xx HTTP status. The body will be
  `{"code":"...","message":"..."}` with the given code and message. Calamities take
  precedence: if a dragon strikes on the same call the response is `503` +
  `X-Realm-Calamity: DRAGON_ATTACK` regardless of any `HttpRoyalDispute`, a peasant
  rebellion maps to `503` + `X-Realm-Calamity: PEASANT_REBELLION` with `REALM-CAL-004`, a
  Famine refusal (which happens before the method runs) maps to `503` +
  `X-Realm-Calamity: FAMINE` with `REALM-CAL-005`, and a bandit edge cut maps to `503` +
  `X-Realm-Calamity: BANDIT_RAID` with `REALM-CAL-006`.
- **Besieged Guilds:** an unannotated `private` helper method on a besieged Guild is allowed
  (it runs on the real target through the intercepted public entry point). `private @UnderSiege`,
  package-private/protected, and `public final` methods cannot be intercepted and yield `REALM-CAL-001`.
  Lifecycle hooks on a besieged Guild should therefore be `private` or `public` non-final; a
  package-private or protected hook seals the Guild with `REALM-CAL-001`. A Guild that is a
  target of a `BANDIT_RAID` edge is also proxied (incoming edge guard) even without
  `@UnderSiege`; an unproxyable target emits `REALM-CAL-001` and cannot fail cut calls.
- **Lookups:** `RealmHandle.bean(...)` and `Container.get(...)` return cached singletons and
  fresh prototypes; an unknown name or type throws `REALM-DI-001`. After `close()` lookups
  throw `IllegalStateException`; `diagnostics()` stays readable.
- **Configuration:** classpath `realm.yml` (optional) and ordered `realm-{profile}.yml`
  overlays merge, then `REALM_*` environment variables override everything (`REALM_` is
  stripped, names are lowercased and `_` becomes `.`; `REALM_PROFILES_ACTIVE` is reserved).
  Active profiles come from `Realm.builder().profiles(...)` (empty selects none), else
  `-Drealm.profiles.active`, else `REALM_PROFILES_ACTIVE`; names match `[A-Za-z0-9_-]+`
  and a missing profile resource fails boot. Nested maps flatten to dotted keys; values
  are strings or scalar lists; `null` removes a key and its `key.*` subtree from earlier
  layers; malformed, duplicate-key, non-mapping, cyclic-anchor, timestamp and conflicting
  YAML fails with `REALM-CFG-003`. `Edicts` is injectable into any Guild (a provided bean
  excluded from definitions/beans/banner/lifecycle); missing or blank keys fail
  `REALM-CFG-004`, wrong shapes or failed conversions fail `REALM-CFG-005`.
- **Clock:** a `java.time.Clock` framework bean defaults to `Clock.systemUTC()` and is
  replaced via `Realm.builder().clock(Clock)`; inject it into any Guild (singleton or
  prototype). Like other provided beans it is excluded from definitions/beans/banner/
  lifecycle, and each realm takes its clock from its own builder.
- **Archives:** `InMemoryArchive<T, ID>` — extend as a `@Guild`, implement
  `protected abstract ID idOf(T entity)`. Thread-safe, insertion-ordered. `save` returns
  the entity; `findById` returns `Optional<T>`. No special framework registration needed.
- **Events (Town Crier):** `@OnProclamation` on singleton `@Guild` methods; one parameter
  (matched by assignability), non-static, `void`, any visibility. `crier.proclaim(event)`
  delivers synchronously (stops on first failure); `crier.proclaimAsync(event)` returns
  `CompletableFuture<Void>` (all listeners attempted). Prototype Guilds may not declare
  `@OnProclamation` (`REALM-EVT-001`).
- **Calendar:** `@CalendarJob(fixedRateMillis=…)` or `fixedDelayMillis=…` on singleton
  methods; non-static, zero parameters, `void`, any visibility. Prototype Guilds may not
  declare `@CalendarJob` (`REALM-JOB-001`). Throwing jobs emit `REALM-JOB-002` and keep
  their schedule.
- **Unknown methods / statuses:** exact paths and `{var}` segments only. No auth,
  query validation, or field injection — those are later milestones.

### Built-in endpoints (health and metrics)

Two built-in `GET` endpoints are enabled by default and bypass guards, validation and
calamity interception:

**`GET /realm/health`** — returns `{"status":"UP","kingdom":"<simple class name>","seed":<N>}`
with HTTP 200, `Content-Type: application/json; charset=utf-8` and `X-Realm-Seed`. Disable
with `realm.guard.health.enabled=false` in `realm.yml`; when disabled a user route on the
same path is served normally.

**`GET /realm/metrics`** — returns a snapshot of request counters and the calamity ledger:

```json
{
  "requests": {
    "total": 42,
    "byMethod": {"GET": 30, "POST": 12},
    "byStatus": {"200": 35, "404": 5, "503": 2},
    "byRoute": {"GET /treasury/{id}": 30, "POST /treasury/transfer": 10, "UNMATCHED": 5}
  },
  "calamities": {
    "entries": 3,
    "overflow": 0,
    "byCalamity": {"DRAGON_ATTACK": 3},
    "byOutcome": {"TRIGGERED": 3}
  }
}
```

Route labels are `METHOD /pattern` for matched routes (e.g. `GET /treasury/{id}`) and
`UNMATCHED` for 404/405/413/bad-encoding/unexpected-error responses. The metrics request
itself is not counted in its own snapshot. Disable with `realm.guard.metrics.enabled=false`.

A non-`GET` request to an enabled endpoint returns `405` + `Allow: GET`. Paths are
percent-decoded before matching, so `/realm/%68ealth` selects the health endpoint. When
both endpoints are disabled and a user `@RoyalDecree` claims the same path, the user route
serves it normally.

### What the Realm will not do

Field injection · JPMS · reactive types · an ORM · transaction management · hot reload ·
an annotation processor · HTTP/2 · its own TLS stack · a Spring-compatible API.

## Diagnostics

Failures carry a greppable code, a technical cause, a medieval rendering and a remedy,
delivered by the Royal Advisor. Examples:

| Code | Meaning |
|---|---|
| `REALM-DI-001` | No `@Guild` bean for a dependency type |
| `REALM-DI-002` | Multiple `@Guild` candidates for a dependency type |
| `REALM-DI-003` | Circular dependency (rendered as `A -> B -> C -> A`) |
| `REALM-DI-004` | `@Guild` class does not declare exactly one constructor |
| `REALM-DI-005` | `@Guild` constructor threw or could not be invoked |
| `REALM-DI-006` | Duplicate `@Guild` bean name |
| `REALM-DI-007` | Invalid lifecycle hook (bad signature, both annotations, more than one per class, changing hook kind on an override, or `@OnAbdication` on a prototype) |
| `REALM-DI-008` | `@OnCoronation` hook threw during boot (already-created singletons are abdicated) |
| `REALM-DI-009` | `@OnAbdication` hook threw during close (WARN; remaining hooks still run) |
| `REALM-CAL-001` | Unproxyable Guild (final/non-public class, no public constructor, or a non-overridable method) — emitted as a warning once per bean type, startup continues unwrapped |
| `REALM-CAL-002` | Dragon attack (HTTP 503 + `X-Realm-Calamity: DRAGON_ATTACK`) |
| `REALM-CAL-003` | Unexpected proxy-generation failure — emitted as a warning, startup continues unwrapped |
| `REALM-CAL-004` | Peasant rebellion (HTTP 503 + `X-Realm-Calamity: PEASANT_REBELLION`) |
| `REALM-CAL-005` | Famine refusal — capacity and queue exhausted or wait timed out (HTTP 503 + `X-Realm-Calamity: FAMINE`) |
| `REALM-CAL-006` | Bandit raid — a dependency edge was cut (WARN; HTTP 503 + `X-Realm-Calamity: BANDIT_RAID`) |
| `REALM-CFG-001` / `002` | Invalid `@Kingdom` setup / invalid dragon probability property |
| `REALM-CFG-003` | Invalid configuration source, profile or YAML (`realm.yml` / `realm-{profile}.yml`) |
| `REALM-CFG-004` | Required edict key missing or blank |
| `REALM-CFG-005` | Edict value has the wrong shape or cannot be converted to the requested type |
| `REALM-CFG-006` | Invalid calamity setting (severity, plague/peasant/bandit probabilities, plague delay, famine capacity/queue/wait, ledger capacity, max delay or enabled flag) |
| `REALM-HTTP-001` … `006` | Bad request, not found, method not allowed, internal error (`REALM-HTTP-004` also covers guard misconfiguration), route config (including a public `@RoyalDecree` on a prototype Guild), bind failure |
| `REALM-HTTP-007` | Request body exceeds the 1 MiB limit (HTTP 413) |
| `REALM-EVT-001` | Invalid `@OnProclamation` declaration or prototype listener |
| `REALM-EVT-002` | Async listener failure (WARN; remaining listeners still delivered) |
| `REALM-JOB-001` | Invalid `@CalendarJob` declaration or prototype job |
| `REALM-JOB-002` | Calendar job threw during execution (WARN; schedule continues) |
| `REALM-GUARD-001` | Invalid `@RoyalGuard` declaration (prototype Guild, bad method signature, static method, non-void return) |
| `REALM-GUARD-002` | Request validation violation (HTTP 400) |
| `REALM-GUARD-003` | Invalid validation constraint declaration (boot failure — e.g. `@NotBlank` on an `int`) |

Example (`REALM-CAL-001`):

```
[REALM-CAL-001] [WARN] The Royal Advisor speaks: "This Guild is sealed by royal decree and cannot be observed by the King's spies... The realm stands, but no calamity will reach its methods."
    Cause: Guild class com.example.SealedGuild is final and cannot be subclassed by the King's spies.
    Remedy: Make the Guild class public and non-final with a public constructor, make externally reachable instance methods public and non-final (unannotated private helpers are allowed), or remove @UnderSiege from it. Startup continues without interception for this Guild.
```

## Build and test

```powershell
.\gradlew.bat build                   # compile + all tests
.\gradlew.bat :realm-core:test        # framework contracts and invariants
.\gradlew.bat :realm-calamities:test  # calamity engine, settings, ledger and behaviour tests
.\gradlew.bat :realm-court:test       # HTTP/routing and realm integration tests
.\gradlew.bat :realm-guilds:test      # archives, events, calendar tests
.\gradlew.bat :realm-guard:test       # validation, guard chain, health, metrics tests
```

The tests cover:

- deterministic dragon decisions (same seed → same sequence; different seeds differ; identical
  across separate JVM processes),
- ByteBuddy proxy transparency, assignability and type caching,
- DI wiring, cycle, missing-bean and ambiguity failures,
- bean names: decapitalized defaults, trimmed explicit names, blank fallback, untrimmed /
  case-sensitive lookup failures and duplicate-name `REALM-DI-006`,
- scopes: eager cached singletons, lazy fresh prototypes per lookup and injection, excluded
  from `beans()` but counted in `definitions()` and the banner, besieged prototypes wrapped
  fresh per lookup, and concurrent prototype lookups free of bogus cycle diagnostics,
- qualifiers: class-level and parameter selection, class qualifier precedence over bean name,
  trimming, blank-as-absent, missing/ambiguous diagnostics and prototype injection,
- lifecycle hooks: hierarchy and reverse-creation ordering, overridden hooks running once, both
  annotations rejected (`REALM-DI-007`), cross-kind hook overrides rejected, prototype
  `@OnAbdication` rejected, throwing
  coronation (`REALM-DI-008`) with cleanup, throwing abdication (WARN `REALM-DI-009`) and
  idempotent `close()`, hooks on real instances, and package-private hooks on besieged Guilds
  emitting `REALM-CAL-001`,
- YAML configuration: base/profile merges and override order, null removal and subtree
  removal, environment overrides and degenerate names, profile selection precedence and
  validation, YAML edge cases (malformed, duplicate keys, non-mapping root, cyclic anchors,
  flatten collisions, null/child conflicts, timestamps, non-scalar lists), typed lookups and
  `REALM-CFG-003`/`004`/`005`, `Edicts` injection into singleton and prototype Guilds,
  provided-bean container rules and preserved `RealmDispute` codes,
- testable clock: fixed and custom-zone injection, default `Clock.systemUTC()`, per-realm
  clock isolation, prototype injection, `handle.bean(Clock.class)` identity, banner-count
  exclusion and null rejection,
- JUnit 5 harness (`realm-test`): `MutableClock` (set/advance/withZone shared state,
  thread-safety, null validation), `@RealmTest` parameter injection (`RealmHandle`,
  `MutableClock`/`Clock`, `Edicts`), method/class-level annotation precedence, profile
  hermeticity (ambient system property ignored), `startInstant` parsing and custom profiles,
  per-test realm boot/close lifecycle,
- public `@RoyalDecree` on a prototype rejected with `REALM-HTTP-005` (private decree methods ignored),
  and post-close lookups throwing `IllegalStateException` while diagnostics stay readable,
- `final` Guild / `public final`, package-private, protected or `private @UnderSiege` method → `REALM-CAL-001` with startup still succeeding,
- HTTP integration on port 0 (`java.net.http.HttpClient`): 200 JSON + `X-Realm-Seed`,
  400/404/405, dragon 503 + `X-Realm-Calamity: DRAGON_ATTACK`, peasant rebellion 503 +
  `X-Realm-Calamity: PEASANT_REBELLION` (`REALM-CAL-004`),
- `close()` releasing the port and leaving no non-daemon threads,
- banner shape and `realm.banner` modes,
- unannotated private helpers on besieged Guilds are allowed; `private @UnderSiege` → `REALM-CAL-001`,
- concurrent dragon calls (each per-method index used exactly once) and the diagnostic record cap,
- bounded calamity ledger (FIFO drop, overflow count, immutable snapshots, clear, thread safety)
  and calamity settings resolution (defaults, system-property-over-Edicts precedence,
  `REALM-CFG-002`/`REALM-CFG-006` validation, read once at boot, kill switch and severity scaling),
- Plague and Peasant Rebellion pure decisions (deterministic per seed/calamity/signature/index,
  independent calamity sequences, dragon roll math unchanged, delay severity scaling and cap),
  plague/peasant settings validation (`REALM-CFG-006`, dragon property keeps `REALM-CFG-002`),
- Plague realm integration: delays on hit, ledger `DELAYED`/`NOT_TRIGGERED`, severity 0 disables,
  severity 0.5 scales probability and delay, `max-delay-millis` cap, interrupted sleep restores
  the interrupt flag and continues,
- Peasant Rebellion realm integration: `PeasantRebellionException` with `REALM-CAL-004`, HTTP 503
  with `X-Realm-Calamity: PEASANT_REBELLION`, dragon precedence when both trigger, kill switch
  suppresses both calamities,
- Famine settings validation (`REALM-CFG-006`), severity capacity formula and severity 0 disable;
  gate unit tests for immediate admission, bounded queue and queue-full refusal, timeout refusal,
  interrupted wait restoring the flag and refusing without leaking queue entries or slots, slot
  release on inner exception,
- Famine realm integration: concurrency (capacity 1, queue 1) with `ADMITTED`/`QUEUED`/`REFUSED`
  ledger outcomes, `FamineException` with `REALM-CAL-005` and HTTP 503 + `X-Realm-Calamity: FAMINE`
  with JSON code and no stack trace, slot release on throwing Guild methods and inner dragon
  strikes, global kill switch, severity shrink/disable, and Famine outermost in a multi-calamity
  chain (a refused call never reaches the dragon),
- Bandit Raid settings validation (`REALM-CFG-006`), severity-scaled effective probability,
  deterministic edge selection, outgoing/incoming edge interception with thread-local stack
  cleanup, direct calls unaffected, unproxyable dependency `REALM-CAL-001`, prototype fresh
  chains, HTTP 503 `BANDIT_RAID` + `REALM-CAL-006`, and container dependency graph resolution
  (provided/ambiguous/qualified/interface edges, immutable sorted sets),
- multi-calamity chain composition (Bandit incoming/outgoing → Winter Is Coming → Famine → Plague →
  Dragon Attack → Peasant Rebellion), method-level `@UnderSiege` overriding class-level, and
  independent per-calamity call counters leaving dragon hit indices unchanged,
- Winter Is Coming: ramp math (`clamp(elapsed/rampMillis, 0, 1)`, clock-backwards → 0, severity
  scaling), `RAMPED` ledger entry at boot (ramp 0, delay 0), effective delay at half and full ramp,
  winter scaling of Dragon/Plague/Peasant/Bandit downstream probabilities, `winterRamp` detail in
  downstream entries, cross-guild context isolation, method-level override excluding Winter, global
  kill switch, severity 0 and `delay-millis`/`ramp-millis` validation (`REALM-CFG-006`),
- percent-decoded path segments and the 413 `REALM-HTTP-007` boundary.
- Royal Guard: `@RoyalGuard` validation (prototype, static, non-void, wrong arity
  `REALM-GUARD-001`), deterministic chain order, pre/post processing, `GuardContext` API
  (proceed once, setResponse, addHeader, abort), calamity precedence over guard
  dispute/failure after proceed (calamity captured at proceed time, survives response
  replacement), suppressed failures emitted to diagnostics, guard running on real unproxied
  instance inside a besieged Guild.
- Request validation: `@Required`/`@NotBlank`/`@Min`/`@Max`/`@Size` on parameters, record
  components and POJO fields (field wins over same-kind getter); boot failure
  `REALM-GUARD-003` for mis-typed constraints; deterministic violation ordering; HTTP 400
  `REALM-GUARD-002`; null/blank semantics; nested traversal with cycle protection and depth
  limit; interface/abstract fields skipped; map key rendering.
- Built-in health/metrics: `GET /realm/health` (JSON `status`/`kingdom`/`seed`), `GET
  /realm/metrics` (request counters by method/status/route, calamity ledger summary),
  self-exclusion of metrics request from its own snapshot, percent-decoded path matching,
  canonical route labels (e.g. `GET /realm/health`), guard/calamity bypass, 405 +
  `Allow: GET` for non-GET on enabled endpoint, 413 before built-in dispatch,
  `realm.guard.health.enabled` / `realm.guard.metrics.enabled` kill switches
  (`REALM-CFG-005` on invalid value), disabled built-in falls through to user routes.
- Royal Archives: `InMemoryArchive` thread-safety, insertion order, `save`/`findById`/
  `findAll`/`deleteById`/`existsById`/`count`/`clear`, null-id rejection.
- Town Crier: `@OnProclamation` validation (prototype, static, wrong arity, non-void,
  primitive param `REALM-EVT-001`), sync delivery order and first-failure propagation,
  async delivery attempting all listeners with `REALM-EVT-002` WARN per failure,
  post-close `IllegalStateException`.
- Royal Calendar: `@CalendarJob` validation (prototype, bad config, static, params,
  non-void `REALM-JOB-001`), fixed-rate and fixed-delay scheduling, throwing job emits
  `REALM-JOB-002` and continues, `close()` idempotent, post-close `addJob` rejection.
- `@RealmTest` parameter injection for `TownCrier` and `RoyalCalendar`.
- **Module boundary enforcement** (`ArchitectureBoundaryTest` in `realm-core`, `realm-guilds`
  and `realm-guard`): `realm-core` must not import `realm-guilds`, `realm-court`,
  `realm-guard` or `realm-test` types; `realm-guilds` must not import `realm-court`,
  `realm-guard` or `realm-test` types; `realm-guard` must not import `realm-court`,
  `realm-guilds`, `realm-calamities` or `realm-test` types. These rules use ArchUnit and
  fail the build the moment an import violates the dependency direction.
- **AGENTS.md invariant meta-tests** (`AgentsInvariantTest` in `realm-core`): no `@Disabled`
  anywhere in test sources; no machine-specific `org.gradle.java.installations.paths` in
  production sources; no two `@Kingdom` test fixtures share a package prefix (prevents
  ClassGraph scan cross-contamination).

## Project layout

```
settings.gradle.kts
gradle/libs.versions.toml
AGENTS.md                      guide for agents working in this repo
LICENSE                        Apache License 2.0
CONTRIBUTING.md                how to build, test and contribute
realm-core/                    DI · config · scan · diagnostics · calamity contracts
realm-calamities/              calamity engine · ledger · all seven calamities (dragon, plague, peasant rebellion, famine, bandit raid, winter is coming, king's madness)
realm-guilds/                  Royal Archives · Town Crier · Royal Calendar
realm-guard/                   validation constraints · @RoyalGuard middleware · health/metrics endpoints
realm-court/                   HTTP transport · routing · codec · error mapping · guard/validation wiring
realm-test/                    JUnit 5 harness (@RealmTest, MutableClock)
examples/kingdom-treasury/     the demo kingdom
docs/ROADMAP.md                the road from M0 to 0.1.0
docs/adr/0001-interception-seam.md  why ByteBuddy delegate-to-instance, and its limits
.github/                       CI workflow and issue templates
```

Dependency direction: `realm-court → realm-calamities → realm-core`,
`realm-court → realm-guard → realm-core` and `realm-court → realm-guilds → realm-core`.
`examples` and `realm-test` depend on `realm-court` and receive `realm-guilds`,
`realm-calamities` and `realm-guard` transitively.

Key packages in `realm-core`:

```
dev.realmframework.core            public API: annotations, Interception, Edicts, ...
dev.realmframework.core.banner     BannerPrinter (startup proclamation)
dev.realmframework.core.diagnostics  RealmDiagnostic, Advisor, Diagnostics
dev.realmframework.core.scan       ClassGraph-backed ClassScanner
dev.realmframework.core.di         Container, constructor injection
dev.realmframework.core.config     Edicts, EdictsLoader (YAML, profiles, env overrides)
dev.realmframework.core.proxy      ProxyFactory, BeanProxyState, InterceptorBridge
dev.realmframework.core.calamity   DragonAttack, UnderSiegeInspector, interceptor
dev.realmframework.core.spi        ClassScanner, HttpTransport, request/response records
```

Key packages in `realm-court`:

```
dev.realmframework.core            Realm (entry point), RealmHandle
dev.realmframework.core.http       JdkHttpTransport, Router, Route, HttpDispatcher
dev.realmframework.core.spi        HttpTransport, HttpRequest/Response/Handler
dev.realmframework.core.internal   RealmRuntime
```

Key packages in `realm-guard`:

```
dev.realmframework.guard           @RoyalGuard, GuardContext, GuardRequest, GuardResponse,
                                   GuardRegistry, RoyalGuardRegistrar, GuardSettings,
                                   RealmMetrics, ValidationPlan,
                                   @Required, @NotBlank, @Min, @Max, @Size
```

Key packages in `realm-guilds`:

```
dev.realmframework.guilds          RoyalArchive, InMemoryArchive, TownCrier, @OnProclamation,
                                   RoyalCalendar, @CalendarJob, registrars
```

Key package in `realm-calamities`:

```
dev.realmframework.calamities      CalamityEngine, CalamitySettings, BoundedCalamityLedger,
                                  DragonAttack, Plague, PeasantRebellion, Famine, FamineGate,
                                  BanditRaid, BanditEdgeContext, interceptors
```

Key package in `realm-test`:

```
dev.realmframework.test            @RealmTest, RealmTestExtension, MutableClock
```

Read [`docs/adr/0001-interception-seam.md`](docs/adr/0001-interception-seam.md) for the
interception design and its limitations (final/non-public classes and methods,
self-invocation, private `@UnderSiege` methods).

The Realm is licensed under the [Apache License 2.0](LICENSE). Contributions are welcome —
see [`CONTRIBUTING.md`](CONTRIBUTING.md).
