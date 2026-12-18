package dev.realmframework.core.calamity;

import dev.realmframework.core.Interception;
import dev.realmframework.core.Invocation;

import java.lang.reflect.InvocationTargetException;

/**
 * Final link of every interception chain: invokes the real method on the real instance.
 */
public final class TerminalInterception implements Interception {

    public static final TerminalInterception INSTANCE = new TerminalInterception();

    private TerminalInterception() {
    }

    @Override
    public Object invoke(Invocation invocation) throws Throwable {
        try {
            return invocation.method().invoke(invocation.target(), invocation.args());
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }
}
