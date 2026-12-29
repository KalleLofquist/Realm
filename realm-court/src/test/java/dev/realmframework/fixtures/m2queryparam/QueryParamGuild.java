package dev.realmframework.fixtures.m2queryparam;

import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.QueryParam;
import dev.realmframework.core.RoyalDecree;

import java.util.Map;
import java.util.UUID;

@Guild
public class QueryParamGuild {

    public QueryParamGuild() {
    }

    @RoyalDecree(path = "/search", method = HttpMethod.GET)
    public Map<String, String> search(@QueryParam("term") String term) {
        return Map.of("term", term);
    }

    @RoyalDecree(path = "/page", method = HttpMethod.GET)
    public Map<String, Object> page(@QueryParam("n") int n) {
        return Map.of("page", n);
    }

    @RoyalDecree(path = "/large", method = HttpMethod.GET)
    public Map<String, Object> large(@QueryParam("val") long val) {
        return Map.of("value", val);
    }

    @RoyalDecree(path = "/rate", method = HttpMethod.GET)
    public Map<String, Object> rate(@QueryParam("value") double value) {
        return Map.of("rate", value);
    }

    @RoyalDecree(path = "/flag", method = HttpMethod.GET)
    public Map<String, Object> flag(@QueryParam("enabled") boolean enabled) {
        return Map.of("enabled", enabled);
    }

    @RoyalDecree(path = "/uuid", method = HttpMethod.GET)
    public Map<String, String> uuid(@QueryParam("id") UUID id) {
        return Map.of("id", id.toString());
    }

    @RoyalDecree(path = "/items/{id}", method = HttpMethod.GET)
    public Map<String, Object> item(String id, @QueryParam("format") String format) {
        return Map.of("id", id, "format", format);
    }

    @RoyalDecree(path = "/multi", method = HttpMethod.GET)
    public Map<String, Object> multi(@QueryParam("a") String a, @QueryParam("b") int b) {
        return Map.of("a", a, "b", b);
    }
}
