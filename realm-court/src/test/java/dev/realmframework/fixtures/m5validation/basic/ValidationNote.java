package dev.realmframework.fixtures.m5validation.basic;

import dev.realmframework.guard.NotBlank;

public record ValidationNote(@NotBlank String text) {
}
