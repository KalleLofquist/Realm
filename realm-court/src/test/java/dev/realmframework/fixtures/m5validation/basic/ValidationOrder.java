package dev.realmframework.fixtures.m5validation.basic;

import dev.realmframework.guard.Min;
import dev.realmframework.guard.NotBlank;
import dev.realmframework.guard.Required;
import dev.realmframework.guard.Size;

import java.util.List;

public record ValidationOrder(
        @NotBlank String holder,
        @Min(1) long amount,
        @Required ValidationAddress address,
        List<ValidationItem> items,
        @Size(min = 1, max = 2) int[] scores,
        ValidationNote note) {
}
