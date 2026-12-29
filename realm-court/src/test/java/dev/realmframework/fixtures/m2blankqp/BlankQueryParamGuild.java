package dev.realmframework.fixtures.m2blankqp;

import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.QueryParam;
import dev.realmframework.core.RoyalDecree;

@Guild
public class BlankQueryParamGuild {

    public BlankQueryParamGuild() {
    }

    @RoyalDecree(path = "/oops", method = HttpMethod.GET)
    public String oops(@QueryParam("") String term) {
        return term;
    }
}
