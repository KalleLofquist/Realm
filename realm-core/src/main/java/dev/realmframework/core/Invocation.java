package dev.realmframework.core;

import java.lang.reflect.Method;

/**
 * A single intercepted call. {@code target} is the real Guild instance, {@code method} the method
 * being invoked on it.
 */
public record Invocation(Object target, Method method, Object[] args) {
}
