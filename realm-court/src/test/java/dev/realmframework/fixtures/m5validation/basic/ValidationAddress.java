package dev.realmframework.fixtures.m5validation.basic;

import dev.realmframework.guard.NotBlank;
import dev.realmframework.guard.Size;

public record ValidationAddress(@NotBlank String city, @Size(max = 6) String gate) {
}
