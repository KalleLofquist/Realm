package dev.realmframework.core.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.diagnostics.Advisor;
import dev.realmframework.core.diagnostics.AdvisorStyle;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.Diagnostics;
import dev.realmframework.core.spi.HttpRequest;
import dev.realmframework.core.spi.HttpResponse;
import dev.realmframework.fixtures.edge.EdgeGuild;
import org.junit.jupiter.api.Test;

import java.io.PrintStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Percent-decoding rules tested at the router/dispatcher seam (malformed escapes cannot be sent
 * through {@code java.net.http.HttpClient}, which rejects them client-side).
 */
class RouterTest {

    private final EdgeGuild guild = new EdgeGuild();

    @Test
    void percentEncodedSlashStaysInsideOneVariable() throws Exception {
        Router.Match match = router().match("GET", "/edge/echo/a%2Fb");
        assertEquals(Router.MatchStatus.FOUND, match.status());
        assertEquals("a/b", match.pathVariables().get("id"));
    }

    @Test
    void plusIsPreservedInPathSegments() throws Exception {
        Router.Match match = router().match("GET", "/edge/echo/one+two");
        assertEquals(Router.MatchStatus.FOUND, match.status());
        assertEquals("one+two", match.pathVariables().get("id"));
    }

    @Test
    void encodedLiteralSegmentMatchesDecodedRoute() throws Exception {
        Router.Match match = router().match("GET", "/edge/%6Dulti");
        assertEquals(Router.MatchStatus.FOUND, match.status());
        assertEquals("/edge/multi", match.route().pathPattern());
    }

    @Test
    void malformedPercentEncodingIsReportedAsBadRequest() throws Exception {
        Router router = router();
        for (String bad : new String[]{"/edge/echo/bad%ZZ", "/edge/echo/%", "/edge/echo/%2"}) {
            Router.Match match = router.match("GET", bad);
            assertEquals(Router.MatchStatus.BAD_REQUEST, match.status(),
                    "expected BAD_REQUEST for path " + bad);
        }
    }

    @Test
    void malformedPercentEncodingBecomesA400JsonResponseWithSeedHeader() throws Exception {
        Diagnostics diagnostics = new Diagnostics(new Advisor(AdvisorStyle.PLAIN),
                new PrintStream(OutputStream.nullOutputStream(), true, StandardCharsets.UTF_8));
        HttpDispatcher dispatcher = new HttpDispatcher(router(), new ObjectMapper(), 42, diagnostics);

        HttpResponse response = dispatcher.handle(
                new HttpRequest("GET", "/edge/echo/bad%ZZ", null, Map.of(), new byte[0]));

        assertEquals(400, response.status());
        assertEquals("42", response.headers().get(HttpDispatcher.SEED_HEADER));
        assertEquals(DiagnosticCodes.HTTP_BAD_REQUEST,
                new ObjectMapper().readTree(response.body()).get("code").asText());
    }

    private Router router() throws Exception {
        Router router = new Router();
        router.register(Route.create(HttpMethod.GET, "/edge/echo/{id}", guild,
                EdgeGuild.class.getMethod("echo", String.class)));
        router.register(Route.create(HttpMethod.GET, "/edge/multi", guild,
                EdgeGuild.class.getMethod("multiGet")));
        return router;
    }
}
