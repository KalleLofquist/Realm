package dev.realmframework.fixtures.m5validation.badconstraint;

import dev.realmframework.core.Guild;
import dev.realmframework.core.RoyalDecree;
import dev.realmframework.guard.Min;

import java.util.Map;

@Guild
public class BadConstraintGuild {

    @RoyalDecree(path = "/bad-constraint/{code}")
    public Map<String, Object> bad(@Min(1) String code) {
        return Map.of("code", code);
    }
}
