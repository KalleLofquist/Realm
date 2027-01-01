package dev.realmframework.fixtures.m5validation.basic;

import java.util.Map;

public record ValidationInventory(Map<String, ValidationItem> items) {
}
