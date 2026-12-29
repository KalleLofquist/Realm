package dev.realmframework.fixtures.m1provided;

/**
 * Public interface implemented by a {@code @Guild}; used to verify that provided beans match
 * exact requested types only and never a supertype or interface.
 */
public interface Herald {
    String name();
}
