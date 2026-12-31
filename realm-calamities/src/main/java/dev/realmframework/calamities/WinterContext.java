package dev.realmframework.calamities;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Thread-local stack of active Winter Is Coming ramp factors for the duration of a covered call.
 *
 * <p>Each winter interceptor pushes an entry on entry and always pops it in a {@code finally}
 * block. Nested calls on the same thread stack cleanly. Downstream calamity interceptors on
 * the <em>same bean class</em> check {@link #findFor(Class)} to scale their effective
 * probability and delay by the winter effect factor. Cross-bean calls each have their own
 * chain and therefore their own independent context.
 */
final class WinterContext {

    /** One active winter ramp entry: the winterEffectFactor and the bean class it belongs to. */
    record Entry(double winterEffectFactor, Class<?> beanClass, Method method) {
    }

    private static final ThreadLocal<Deque<Entry>> ACTIVE = new ThreadLocal<>();

    private WinterContext() {
    }

    static void push(Entry entry) {
        Deque<Entry> stack = ACTIVE.get();
        if (stack == null) {
            stack = new ArrayDeque<>();
            ACTIVE.set(stack);
        }
        stack.push(entry);
    }

    static void pop() {
        Deque<Entry> stack = ACTIVE.get();
        if (stack == null || stack.isEmpty()) {
            throw new IllegalStateException("No active winter context to pop");
        }
        stack.pop();
        if (stack.isEmpty()) {
            ACTIVE.remove();
        }
    }

    /**
     * Returns the winter effect factor for the given bean class if there is an active winter
     * entry on this thread for that class, or {@code -1.0} when no entry is active.
     * Returns the innermost (most recently pushed) matching entry.
     */
    static double findFor(Class<?> beanClass) {
        Deque<Entry> stack = ACTIVE.get();
        if (stack == null) {
            return -1.0;
        }
        for (Entry entry : stack) {
            if (entry.beanClass() == beanClass) {
                return entry.winterEffectFactor();
            }
        }
        return -1.0;
    }

    static int depth() {
        Deque<Entry> stack = ACTIVE.get();
        return stack == null ? 0 : stack.size();
    }
}
