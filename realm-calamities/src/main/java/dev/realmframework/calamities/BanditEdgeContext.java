package dev.realmframework.calamities;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Thread-local stack of cut bandit edges for the duration of a covered call. Each outgoing raid
 * pushes one cut edge and always pops it in a {@code finally} block; nested calls on the same
 * thread stack cleanly and never overwrite outer cuts. Threads do not share context.
 */
final class BanditEdgeContext {

    /** One cut consumer&rarr;dependency edge, with the roll that cut it. */
    record EdgeCut(Class<?> consumer, Class<?> dependency, String consumerDisplayName,
                   String dependencyDisplayName, double roll) {

        String label() {
            return consumerDisplayName + " -> " + dependencyDisplayName;
        }
    }

    private static final ThreadLocal<Deque<EdgeCut>> ACTIVE = new ThreadLocal<>();

    private BanditEdgeContext() {
    }

    static void push(EdgeCut edge) {
        Deque<EdgeCut> stack = ACTIVE.get();
        if (stack == null) {
            stack = new ArrayDeque<>();
            ACTIVE.set(stack);
        }
        stack.push(edge);
    }

    static void pop() {
        Deque<EdgeCut> stack = ACTIVE.get();
        if (stack == null || stack.isEmpty()) {
            throw new IllegalStateException("No active bandit edge cut to pop");
        }
        stack.pop();
        if (stack.isEmpty()) {
            ACTIVE.remove();
        }
    }

    /**
     * Returns an active cut edge targeting the given dependency bean class, or {@code null} when
     * the dependency is not currently cut on this thread. When several nested cuts target the
     * same dependency, the innermost (most recently pushed) edge is returned.
     */
    static EdgeCut findCutTo(Class<?> dependencyClass) {
        Deque<EdgeCut> stack = ACTIVE.get();
        if (stack == null) {
            return null;
        }
        for (EdgeCut edge : stack) {
            if (edge.dependency() == dependencyClass) {
                return edge;
            }
        }
        return null;
    }

    static int depth() {
        Deque<EdgeCut> stack = ACTIVE.get();
        return stack == null ? 0 : stack.size();
    }
}
