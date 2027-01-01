package dev.realmframework.guard;

import dev.realmframework.core.HttpRoyalDispute;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link GuardContext} API contracts: no response exists before {@code proceed()}, decorating or
 * replacing before {@code proceed()} is rejected, {@code proceed()} runs the downstream supplier
 * exactly once, post-processing updates the stored response, and {@code abort} always throws an
 * {@link HttpRoyalDispute} with a 4xx/5xx status.
 */
class GuardContextTest {

    @Test
    void responseIsUnavailableBeforeProceedAndDecorationIsRejected() {
        GuardContext context = new GuardContext(request(), GuardContextTest::ok);

        assertNull(context.response());
        assertFalse(context.proceeded());
        assertThrows(IllegalStateException.class, () -> context.addHeader("X-Guard", "too-early"));
        assertThrows(IllegalStateException.class,
                () -> context.setResponse(new GuardResponse(200, Map.of(), new byte[0])));
        assertThrows(NullPointerException.class, () -> context.setResponse(null));
    }

    @Test
    void proceedRunsTheNextSupplierExactlyOnceAndExposesTheResponse() {
        AtomicInteger calls = new AtomicInteger();
        GuardResponse downstream = new GuardResponse(201,
                Map.of("Content-Type", "application/json"), "{}".getBytes(StandardCharsets.UTF_8));
        GuardContext context = new GuardContext(request(), () -> {
            calls.incrementAndGet();
            return downstream;
        });

        GuardResponse first = context.proceed();
        assertSame(downstream, first);
        assertTrue(context.proceeded());
        assertSame(downstream, context.response());
        assertEquals(1, calls.get());

        GuardResponse decorated = context.addHeader("X-Guard", "checked");
        assertEquals("checked", decorated.header("X-Guard"));
        assertSame(decorated, context.response());
        assertEquals("checked", context.response().header("x-guard"));

        GuardResponse replacement = new GuardResponse(202, Map.of("X-Replaced", "yes"), new byte[0]);
        context.setResponse(replacement);
        assertSame(replacement, context.response());

        assertThrows(IllegalStateException.class, context::proceed);
        assertEquals(1, calls.get(), "proceed() must never run the downstream supplier twice");
    }

    @Test
    void abortAlwaysThrowsHttpRoyalDisputeAndRejectsNonErrorStatuses() {
        GuardContext context = new GuardContext(request(), GuardContextTest::ok);

        HttpRoyalDispute dispute = assertThrows(HttpRoyalDispute.class,
                () -> context.abort(429, "REALM-GATE-429", "Slow down."));

        assertEquals(429, dispute.statusCode());
        assertEquals("REALM-GATE-429", dispute.code());
        assertEquals("Slow down.", dispute.getMessage());
        assertFalse(context.proceeded(), "abort must short-circuit without proceeding");

        assertThrows(IllegalArgumentException.class,
                () -> context.abort(200, "REALM-GATE-200", "Not an error status."));
        assertThrows(NullPointerException.class,
                () -> context.abort(400, "REALM-GATE-400", null));
    }

    @Test
    void calamityResponseIsRememberedAfterProceedEvenIfResponseIsReplaced() {
        GuardResponse calamity = new GuardResponse(503,
                Map.of("X-Realm-Calamity", "DRAGON_ATTACK"), new byte[0]);
        GuardContext context = new GuardContext(request(), () -> calamity);

        assertNull(context.calamityResponse(), "no calamity before proceed");

        context.proceed();
        assertSame(calamity, context.calamityResponse(), "calamity captured at proceed time");

        GuardResponse replacement = new GuardResponse(200, Map.of(), new byte[0]);
        context.setResponse(replacement);
        assertSame(calamity, context.calamityResponse(),
                "calamity response must survive setResponse() — it was captured at proceed time");
        assertSame(replacement, context.response());
    }

    @Test
    void calamityResponseIsNullForNonCalamityDownstream() {
        GuardContext context = new GuardContext(request(), GuardContextTest::ok);
        context.proceed();
        assertNull(context.calamityResponse(), "non-calamity downstream must not set calamityResponse");
    }

    private static GuardRequest request() {
        return new GuardRequest("GET", "/guarded/item/sword", null, Map.of(), new byte[0],
                "/guarded/item/{id}", "GET", null);
    }

    private static GuardResponse ok() {
        return new GuardResponse(200, Map.of("Content-Type", "application/json"),
                "{}".getBytes(StandardCharsets.UTF_8));
    }
}
