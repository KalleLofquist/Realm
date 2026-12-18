package dev.realmframework.core;

/**
 * The chaos seam: a single link in a guild method's interception chain.
 */
public interface Interception {

    Object invoke(Invocation invocation) throws Throwable;
}
