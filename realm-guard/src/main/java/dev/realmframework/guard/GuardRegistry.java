package dev.realmframework.guard;

import dev.realmframework.core.HttpRoyalDispute;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.calamity.DisplayNames;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * An immutable, frozen chain of {@link RoyalGuard} methods built by {@link RoyalGuardRegistrar}.
 *
 * <p>Guards are stored in deterministic order: ascending {@link RoyalGuard#order()}, then Guild
 * class name, then method name and parameter signature. {@link #execute(GuardRequest, Supplier)}
 * runs the chain around a downstream pipeline (the remainder of the request handling) and returns
 * the final {@link GuardResponse}.
 *
 * <p>Guard failures are reported as a {@link RealmDispute} whose diagnostic is
 * {@code REALM-HTTP-004}: a guard that returns without calling {@link GuardContext#proceed()} or
 * aborting (even if it decorated or replaced a response it never obtained), that calls
 * {@code proceed()} more than once, or that throws an unexpected exception.
 * {@link HttpRoyalDispute} propagates so the Royal Court can map it — unless the guard already
 * produced a calamity response (a response carrying {@code X-Realm-Calamity}), which always wins.
 */
public final class GuardRegistry {

    /** A registered guard as exposed for inspection and tests. */
    public record Entry(Class<?> guildType, Method method, int order) {
    }

    /** A registered guard including the real (unproxied) target instance it runs on. */
    record RegisteredGuard(Class<?> guildType, Object target, Method method, int order) {
    }

    private static final GuardRegistry EMPTY = new GuardRegistry(List.of());

    private final List<RegisteredGuard> guards;

    GuardRegistry(List<RegisteredGuard> guards) {
        this.guards = List.copyOf(Objects.requireNonNull(guards, "guards"));
    }

    /** A registry with no guards: {@link #execute} invokes the downstream pipeline directly. */
    public static GuardRegistry empty() {
        return EMPTY;
    }

    /** {@code true} when no guard is registered. */
    public boolean isEmpty() {
        return guards.isEmpty();
    }

    /** The number of registered guards. */
    public int size() {
        return guards.size();
    }

    /** The registered guards in chain order, without exposing target instances. */
    public List<Entry> entries() {
        return guards.stream()
                .map(guard -> new Entry(guard.guildType(), guard.method(), guard.order()))
                .toList();
    }

    /**
     * Runs the guard chain around {@code downstream} for {@code request}.
     *
     * @param request    the immutable request snapshot handed to every guard
     * @param downstream the pipeline that binds, validates, invokes the decree and maps outcomes;
     *                   invoked at most once when the innermost guard calls
     *                   {@link GuardContext#proceed()}
     * @return the final response, after every guard's post-processing
     * @throws HttpRoyalDispute when a guard short-circuits via {@link GuardContext#abort} or throws
     *                          it directly (and no calamity response was already produced)
     * @throws RealmDispute     with a {@code REALM-HTTP-004} diagnostic when a guard misbehaves,
     *                          or when a guard itself throws a {@link RealmDispute}
     */
    public GuardResponse execute(GuardRequest request, Supplier<GuardResponse> downstream) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(downstream, "downstream");
        return run(0, request, downstream);
    }

    private GuardResponse run(int index, GuardRequest request, Supplier<GuardResponse> downstream) {
        if (index >= guards.size()) {
            return Objects.requireNonNull(downstream.get(), "downstream GuardResponse");
        }
        RegisteredGuard guard = guards.get(index);
        GuardContext context = new GuardContext(request, () -> run(index + 1, request, downstream));
        try {
            guard.method().invoke(guard.target(), context);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            if (cause instanceof HttpRoyalDispute dispute) {
                GuardResponse prior = context.response();
                if (prior != null && prior.hasHeader(GuardContext.CALAMITY_HEADER)) {
                    // A calamity response always wins over a guard dispute thrown after proceed().
                    return prior;
                }
                throw dispute;
            }
            if (cause instanceof RealmDispute dispute) {
                throw dispute;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw unexpectedFailure(guard, cause);
        } catch (IllegalAccessException e) {
            throw unexpectedFailure(guard, e);
        }
        // A guard must pass the petition on: returning without proceed() (even after decorating a
        // response it never obtained) is a guard misconfiguration.
        GuardResponse response = context.response();
        if (!context.proceeded() || response == null) {
            throw misconfigured(guard);
        }
        return response;
    }

    private static RealmDispute misconfigured(RegisteredGuard guard) {
        String described = GuardMethodScan.describe(guard.method());
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.HTTP_INTERNAL_ERROR,
                Severity.ERROR,
                "Royal Guard method " + described + " on Guild " + guard.guildType().getName()
                        + " returned without calling context.proceed() or short-circuiting via "
                        + "context.abort(...) or HttpRoyalDispute.",
                "A Royal Guard abandoned its post: the guard of " + DisplayNames.of(guard.guildType())
                        + " neither passed the petition on nor turned it away.",
                "Call context.proceed() exactly once (and optionally post-process the returned "
                        + "GuardResponse), or short-circuit with context.abort(status, code, message) "
                        + "or HttpRoyalDispute."));
    }

    private static RealmDispute unexpectedFailure(RegisteredGuard guard, Throwable cause) {
        String described = GuardMethodScan.describe(guard.method());
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.HTTP_INTERNAL_ERROR,
                Severity.ERROR,
                "Royal Guard method " + described + " on Guild " + guard.guildType().getName()
                        + " threw " + cause + ".",
                "A Royal Guard stumbled while keeping its watch over the Royal Court.",
                "Inspect the diagnostic cause; a @RoyalGuard method should short-circuit with "
                        + "context.abort(status, code, message) or HttpRoyalDispute instead of throwing "
                        + "unexpected exceptions."), cause);
    }
}
