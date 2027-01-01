package dev.realmframework.guard;

import dev.realmframework.core.HttpRoyalDispute;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * The context handed to a {@link RoyalGuard} method for one matched route invocation.
 *
 * <p>A guard runs its pre-logic, calls {@link #proceed()} exactly once to execute the remainder of
 * the chain (subsequent guards, binding, validation, the {@code @RoyalDecree} method, serialization
 * and error mapping) and may then post-process the returned {@link GuardResponse} — for example
 * with {@link #addHeader(String, String)} or {@link #setResponse(GuardResponse)} — before returning.
 *
 * <p>To short-circuit, a guard calls {@link #abort(int, String, String)} (or throws
 * {@link HttpRoyalDispute} directly). The Royal Court maps the dispute to a JSON error body
 * {@code {"code":"...","message":"..."}} with the given status and the {@code X-Realm-Seed}
 * header. A calamity response already produced by {@code proceed()} (a response carrying the
 * {@code X-Realm-Calamity} header) always wins over a guard's dispute or failure, even if the
 * guard later decorates or replaces the response.
 *
 * <p>Returning from a guard without calling {@link #proceed()} or aborting, or throwing an
 * unexpected exception, is treated as a guard failure: the realm emits a {@code REALM-HTTP-004}
 * diagnostic and answers {@code 500} without leaking internal details.
 */
public final class GuardContext {

    /** Header marking a calamity response; it outranks any guard dispute thrown after proceed(). */
    public static final String CALAMITY_HEADER = "X-Realm-Calamity";

    private final GuardRequest request;
    private final Supplier<GuardResponse> next;
    private GuardResponse response;
    private GuardResponse calamityResponse;
    private boolean proceeded;

    GuardContext(GuardRequest request, Supplier<GuardResponse> next) {
        this.request = Objects.requireNonNull(request, "request");
        this.next = Objects.requireNonNull(next, "next");
    }

    /** The immutable snapshot of the incoming request and its matched route. */
    public GuardRequest request() {
        return request;
    }

    /** {@code true} once this context has run the remainder of the chain via {@link #proceed()}. */
    boolean proceeded() {
        return proceeded;
    }

    /**
     * Runs the remainder of the guard chain (and the route pipeline) and returns its response.
     * May be called only once per guard invocation.
     *
     * @throws IllegalStateException when called more than once
     */
    public GuardResponse proceed() {
        if (proceeded) {
            throw new IllegalStateException(
                    "GuardContext.proceed() may only be called once per guard invocation");
        }
        proceeded = true;
        response = Objects.requireNonNull(next.get(), "downstream GuardResponse");
        if (response.hasHeader(CALAMITY_HEADER)) {
            calamityResponse = response;
        }
        return response;
    }

    /**
     * The calamity response obtained from {@link #proceed()} (a response carrying the
     * {@code X-Realm-Calamity} header), remembered even if the guard later replaces or decorates
     * the current response. Returns {@code null} when {@code proceed()} has not produced a
     * calamity response.
     */
    GuardResponse calamityResponse() {
        return calamityResponse;
    }

    /**
     * The current response: the downstream response after {@link #proceed()}, possibly replaced by
     * {@link #setResponse(GuardResponse)} or {@link #addHeader(String, String)}. Returns
     * {@code null} before the route pipeline has produced a response.
     */
    public GuardResponse response() {
        return response;
    }

    /**
     * Replaces the response that will be returned to the caller (post-processing).
     *
     * @throws IllegalStateException when no response is available yet (call {@link #proceed()}
     *                               first)
     * @throws NullPointerException  when {@code response} is {@code null}
     */
    public void setResponse(GuardResponse response) {
        Objects.requireNonNull(response, "response");
        if (this.response == null) {
            throw new IllegalStateException(
                    "No response to replace: call proceed() before setResponse(...)");
        }
        this.response = response;
    }

    /**
     * Adds or overrides a header on the current response and returns the updated response.
     *
     * @throws IllegalStateException when no response is available yet (call {@link #proceed()}
     *                               first, or short-circuit with {@link #abort(int, String, String)})
     */
    public GuardResponse addHeader(String name, String value) {
        GuardResponse current = response;
        if (current == null) {
            throw new IllegalStateException(
                    "No response to decorate: call proceed() before addHeader(...)");
        }
        GuardResponse updated = current.withHeader(name, value);
        response = updated;
        return updated;
    }

    /**
     * Short-circuits the request with the given HTTP status (4xx–5xx), diagnostic code and
     * message. This method always throws an {@link HttpRoyalDispute}; code after the call does not
     * run. The Royal Court maps it to a JSON error body with the {@code X-Realm-Seed} header.
     *
     * @throws HttpRoyalDispute      always
     * @throws IllegalArgumentException when the status is not a 4xx or 5xx code
     * @throws NullPointerException  when {@code code} or {@code message} is {@code null}
     */
    public GuardResponse abort(int status, String code, String message) {
        Objects.requireNonNull(message, "message");
        throw new HttpRoyalDispute(status, code, message);
    }
}
