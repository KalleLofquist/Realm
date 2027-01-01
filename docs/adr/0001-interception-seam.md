# ADR 0001 — Interception seam: ByteBuddy delegate-to-instance subclass proxies

- **Status:** Accepted
- **Date:** 2026-12-18
- **Milestone:** M0 (The Proclamation)

## Context

Realm needs to intercept calls on Guild beans so that calamities (starting with the
Dragon Attack) can refuse, delay or corrupt method invocations without the Guild author
writing any chaos-aware code.

The framework's ergonomics require that a Guild is a plain **concrete class** with no
interface and no special annotations beyond `@Guild` / `@UnderSiege`:

```java
@Guild
@UnderSiege(calamities = Calamity.DRAGON_ATTACK)
public class TreasuryGuild {
    public Gold transfer(Gold gold) { ... }
}
```

Constructor injection must keep working normally, the public annotation API must not
leak proxy plumbing, and the mechanism has to run on Java 25 without module opens or
annotation processors.

Options considered:

1. **JDK dynamic proxies** — require every Guild to implement an interface. Rejected:
   breaks concrete-class ergonomics and forces interface ceremony the framework exists
   to avoid.
2. **Compile-time instrumentation / annotation processor** — rejected: non-goal, adds a
   build-step dependency and cannot see user bytecode without a processor.
3. **Java agent / load-time weaving** — rejected for M0: heavyweight, needs `-javaagent`,
   replaces the class rather than wrapping a normal instance, and makes "lifecycle on
   the target before wrapping" harder.
4. **ByteBuddy subclass proxy with delegate-to-instance** — chosen.

## Decision

Guilds that are subject to at least one calamity (`@UnderSiege` on the class or a
method) are wrapped in a **ByteBuddy-generated subclass** created with
`MethodDelegation`. From M4, Guilds that are the target of a Bandit Raid dependency edge
(consumers declare `Calamity.BANDIT_RAID` and inject the dependency) are also wrapped so
the incoming edge guard can sit outermost on the dependency, even when the dependency has
no `@UnderSiege` of its own. `InterceptionFactory.requiresInterception(Class<?>)` is the
seam consulted by the container; its default delegates to `@UnderSiege` inspection and the
calamity engine overrides it to include bandit-edge dependency targets.

- The container constructs the real Guild instance normally via constructor injection.
- A generated subclass overrides every public, non-final, non-static, non-synthetic
  method and routes it through `@RuntimeType` bridge
  (`InterceptorBridge` → `BeanProxyState.invoke`).
- `BeanProxyState` resolves the method on the real target and calls the chain:

  ```java
  public interface Interception { Object invoke(Invocation invocation) throws Throwable; }
  public record Invocation(Object target, Method method, Object[] args) {}
  ```

- The terminal interceptor invokes `method.invoke(target, args)` and unwraps
  `InvocationTargetException`.
- `equals`, `hashCode` and `toString` bypass the chain and delegate to the real instance
  (`equals` additionally treats the proxy and its target as equal so it stays reflexive
  and symmetric for the common cases).
- Guilds without `@UnderSiege` are not proxied, except dependency targets of a Guild
  declaring `Calamity.BANDIT_RAID` (proxied so the incoming edge guard can fail a cut call).
- Lifecycle hooks (`@OnCoronation`, `@OnAbdication`) run on the real unproxied instance:
  coronation runs after construction/injection and before wrapping; abdication runs at
  close on the real target. Because non-public instance methods make a Guild unproxyable,
  a package-private or protected hook on a besieged Guild triggers `REALM-CAL-001`; use
  `private` or `public` non-final hooks.
- Generated types are **stateless** and cached in a static map keyed by bean class.
  Instance-specific state (target + chain) lives in a `volatile` field on each proxy
  instance, set after allocation. This keeps the cache safe across multiple realm boots
  in the same JVM (important for tests) and avoids metaspace growth.
- The proxy shell is allocated without re-running the Guild constructor
  (`sun.misc.Unsafe.allocateInstance`), so constructor side effects happen exactly once,
  on the real instance. The generated type is loaded with
  `ClassLoadingStrategy.Default.WRAPPER`, which requires no `--add-opens`.
- If a Guild cannot be intercepted — final or non-public Guild class, no public constructor,
  a `public final` / package-private / protected instance method, or a `private` method
  explicitly annotated `@UnderSiege` — startup does **not** fail and no `VerifyError` is
  thrown. Static methods are ignored and never intercepted. The container emits diagnostic
  **`REALM-CAL-001`** through the Royal Advisor and continues with the unwrapped real instance.

## Consequences

### Good

- Plain concrete classes are intercepted with no interfaces and no extra annotations.
- Constructor injection and the real object graph remain normal Java.
- The generated type is cached once per bean class.
- No `--add-opens`, no agent, no build step; works on the Java 25 toolchain (class file
  version 69) with ByteBuddy 1.17.8.
- The chaos seam is one small interface (`Interception`) that later milestones can
  compose (multiple calamities become a linked chain of interceptors).

### Limitations and trade-offs

- **Some Guild shapes cannot be proxied.** A Guild is rejected with `REALM-CAL-001` (and left
  unwrapped) when the Guild class is `final` or non-public, has no public constructor, or when
  its method hierarchy contains a `public final`, package-private/protected instance method, or
  a `private` method explicitly annotated `@UnderSiege`. ByteBuddy cannot override those methods
  (so they could execute on the uninitialised proxy shell and silently return wrong state) or
  cannot observe a `private @UnderSiege` method at all. Unannotated `private` helper methods ARE
  allowed: they execute on the real target when reached through an intercepted public entry
  point. The remedy is to make the class public and non-final with a public constructor and
  externally reachable instance methods `public` and non-`final` (or remove `@UnderSiege`).
- **Self-invocation bypasses interception.** If a besieged Guild method calls a sibling
  besieged method via `this`, the call does not go through the proxy, so no calamity
  fires on the inner call. This is the classic subclass-proxy limitation; the docs call it out,
  and a later milestone may add a diagnostic warning for it.
- **Object methods always bypass the chain, even when overridden.** `toString`/`hashCode`/`equals`
  are detected by name+signature (not by declaring class), so a Guild that overrides them will
  still have them forwarded directly to the target, never through the interception chain. A live
  calamity therefore cannot fire on `toString()`, `hashCode()`, or `equals()`. `proxy.equals(proxy)`
  and `proxy.equals(target)` are true (the proxy normalises self-reference to the target, then
  lets the target's own `equals` decide). `target.equals(proxy)` follows the target's own
  `equals` implementation; if that uses identity comparison, it returns false.
- **`Unsafe.allocateInstance`** is used instead of re-running a constructor. It is
  available on Java 25 via `jdk.unsupported`, but it is an internal API; a later
  milestone may replace it with a generated no-arg/marker constructor or a small
  Objenesis-style helper behind the same `ProxyFactory` API.
- **Only public overridable methods are intercepted.** Package-private/protected methods
  are not part of the M0 contract. An unannotated `private` helper method is allowed: it
  runs on the real target when reached through an intercepted public entry point. A
  `private` `@UnderSiege` method triggers `REALM-CAL-001` because it cannot be observed.
- **A bandit-edge dependency target must be proxyable to fail calls.** If such a dependency
  is final/non-public or otherwise unproxyable, it emits `REALM-CAL-001` and stays
  unwrapped; the consumer's outgoing bandit raid still records `EDGE_CUT` but the call to
  the dependency is not blocked. Bandit self-invocation behaves like any other
  self-invocation: the edge context is only observed across proxy entry points.
- **Generated proxy types live in a wrapper class loader** (child of the bean's loader),
  so they are assignable to the bean class but not loaded by the same loader. No code
  should depend on `proxy.getClass() == Bean.class`; use `instanceof` / the declared
  type.
- **`@UnderSiege` on an overridden superclass method is not inherited** when the
  subclass overrides the method (Java method annotations are not inherited). The M0
  scan looks at annotations present on the resolved method and on the declared bean
  class.

## Verification

- `ProxyFactoryTest` — proxy is assignable to the concrete type, delegates transparently
  (real method runs), chain receives the real target/method, generated types are cached,
  Object methods are sane, and a Realm boot wraps a concrete `@Guild` with no interface.
- `ProxyTransparencyTest` — state mutations round-trip through the proxy, the proxy works as a
  `HashMap`/`HashSet` key, and framework bookkeeping keys on the declared bean type.
- `ProxyContractDefectTest` — overridden `Object` contract methods still bypass the chain, and a
  Guild with a `final` method is left unwrapped with `REALM-CAL-001` while staying functional.
- `SealedGuildTest` — final Guild and final besieged method emit `REALM-CAL-001` and
  startup succeeds unwrapped.
- `FinalGuildRoutingTest` — a final besieged Guild emits `REALM-CAL-001`, stays unwrapped, and
  still serves its routes.
- `PrivateHelperInterceptionTest` — unannotated private helpers on besieged Guilds are allowed
  and proxied; a `private @UnderSiege` method emits `REALM-CAL-001` and stays unwrapped.
- `NonPublicMethodRejectionTest` — package-private and protected instance methods emit
  `REALM-CAL-001` and leave the Guild unwrapped but usable.
- `LifecycleHookTest` (M1) — lifecycle hooks run on the real instance, not through the
  proxy; a package-private hook on a besieged Guild emits `REALM-CAL-001`.
- `DragonAttackConcurrencyTest` — concurrent calls consume each per-method call index exactly
  once so the hit count matches the sequential deterministic sequence.
- `DiagnosticsTest` — diagnostics are capped, overflow is still printed, and concurrent emits
  never exceed the cap.
- `HttpIntegrationTest` — end-to-end boot on port 0, HTTP route, dragon → 503, clean
  shutdown with no leaked non-daemon threads.

## M4 update — The Calamities

The following changes were introduced in M4 ("The Calamities") without altering any of
the decisions above.

### Bandit Raid and `requiresInterception`

A Guild that is the **target** of a Bandit Raid dependency edge (i.e. it is injected into
a Guild that declares `Calamity.BANDIT_RAID`) is now proxied even when it has no
`@UnderSiege` annotation of its own. The seam for this is
`InterceptionFactory.requiresInterception(Class<?>)`: the default implementation delegates
to `@UnderSiege` inspection; the calamity engine overrides it to also return `true` for
any class identified as a bandit-edge dependency target at boot. The incoming edge guard
sits outermost on the dependency proxy so it can fail the call when the edge is cut.

If such a dependency is unproxyable (final/non-public class, no public constructor, or a
non-overridable method) the engine emits `REALM-CAL-001` and startup continues with the
unwrapped instance; the consumer's outgoing bandit interceptor still records `EDGE_CUT`
but the call to the dependency is not blocked.

### Multi-link chain composition

M4 introduces a **multi-link chain** per proxied bean instance. The fixed link order is:

```
BanditIncomingEdgeGuard → KingsMadness → WinterIscoming → Famine → Plague
    → DragonAttack → PeasantRebellion → BanditOutgoing → Terminal
```

Each link consults `UnderSiegeInspector.covers(method, calamity)` (or its own equivalent
condition, e.g. "is this bean a bandit-edge target?") and passes straight through without
touching counters or the ledger when the calamity does not apply to the resolved method.
This keeps per-calamity call indices independent: the dragon's indices are unaffected by
plague, peasant rebellion, or any other calamity declared on the same Guild.

King's Madness sits after the Bandit incoming guard and before Winter. On a hit it
delegates to the selected calamity's own interceptor with a Terminal continuation, so the
selected calamity makes its own decision, records its own ledger entry and throws its own
exception if it fires.

### Self-invocation (unchanged)

Self-invocation still bypasses interception. This limitation is documented and accepted.
