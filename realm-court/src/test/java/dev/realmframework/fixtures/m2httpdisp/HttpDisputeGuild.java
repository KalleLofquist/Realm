package dev.realmframework.fixtures.m2httpdisp;

import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.HttpRoyalDispute;
import dev.realmframework.core.RoyalDecree;

import java.util.Map;

@Guild
public class HttpDisputeGuild {

    public HttpDisputeGuild() {
    }

    @RoyalDecree(path = "/items/{id}", method = HttpMethod.GET)
    public Map<String, String> getItem(String id) {
        if ("unknown".equals(id)) {
            throw new HttpRoyalDispute(404, "REALM-HTTP-002", "Not found");
        }
        return Map.of("id", id);
    }

    @RoyalDecree(path = "/validate/{id}", method = HttpMethod.GET)
    public Map<String, String> validate(String id) {
        if ("invalid".equals(id)) {
            throw new HttpRoyalDispute(422, "REALM-APP-001", "Validation failed for '" + id + "'");
        }
        return Map.of("id", id);
    }

    @RoyalDecree(path = "/unavailable", method = HttpMethod.GET)
    public Map<String, String> unavailable() {
        throw new HttpRoyalDispute(503, "REALM-APP-002", "Service temporarily unavailable");
    }
}
