package dev.realmframework.fixtures.m5validation.badbody;

import dev.realmframework.guard.NotBlank;

public record BadBodyPayload(@NotBlank int count) {
}
