package dev.realmframework.fixtures.m5validation.basic;

import dev.realmframework.guard.Min;
import dev.realmframework.guard.NotBlank;

public record ValidationItem(@NotBlank String sku, @Min(0) int qty) {
}
