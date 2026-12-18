package dev.realmframework.core.proxy;

import dev.realmframework.core.Interception;
import dev.realmframework.core.Invocation;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Per-proxy-instance state: the real Guild instance and its interception chain. Stored in a field
 * on the generated subclass so generated proxy types can be cached per bean class and shared
 * across realm boots.
 */
public final class BeanProxyState {

    private final Object target;
    private final Interception chain;
    private final ConcurrentMap<Method, Method> targetMethods = new ConcurrentHashMap<>();

    public BeanProxyState(Object target, Interception chain) {
        this.target = Objects.requireNonNull(target, "target");
        this.chain = Objects.requireNonNull(chain, "chain");
    }

    public Object invoke(Object proxy, Method proxyMethod, Object[] args) throws Throwable {
        // equals, hashCode and toString always bypass the chain, regardless of which class declared
        // them, so that a live calamity cannot fire on these Object-contract methods.
        if (isObjectContractMethod(proxyMethod)) {
            return invokeObjectMethod(proxy, proxyMethod, args);
        }
        Method targetMethod = resolveTargetMethod(proxyMethod);
        return chain.invoke(new Invocation(target, targetMethod, args));
    }

    /**
     * Returns true when the method is one of the three Object-contract methods that must always
     * bypass the interception chain, regardless of which class declared the override.
     */
    private static boolean isObjectContractMethod(Method method) {
        String name = method.getName();
        Class<?>[] params = method.getParameterTypes();
        if ("hashCode".equals(name) && params.length == 0) {
            return true;
        }
        if ("toString".equals(name) && params.length == 0) {
            return true;
        }
        if ("equals".equals(name) && params.length == 1 && params[0] == Object.class) {
            return true;
        }
        return false;
    }

    /**
     * Object contract methods go straight to the real instance and bypass the chain.
     * {@code equals}/{@code hashCode}/{@code toString} always delegate to the target.
     * For {@code equals}, we let the target's own implementation decide — no shortcut
     * for {@code other == target}, because that would break symmetry when the target's
     * {@code equals} has custom logic.
     */
    private Object invokeObjectMethod(Object proxy, Method method, Object[] args) throws Throwable {
        if ("equals".equals(method.getName()) && args != null && args.length == 1) {
            Object other = args[0];
            if (other == null) {
                return false;
            }
            // If the caller passes the proxy itself, normalise to the target so target.equals works.
            if (other == proxy) {
                return invokeDirect(method, new Object[]{target});
            }
            return invokeDirect(method, args);
        }
        return invokeDirect(method, args);
    }

    private Method resolveTargetMethod(Method proxyMethod) {
        if (proxyMethod.getDeclaringClass().isInstance(target)) {
            return proxyMethod;
        }
        return targetMethods.computeIfAbsent(proxyMethod, m -> {
            try {
                return target.getClass().getMethod(m.getName(), m.getParameterTypes());
            } catch (NoSuchMethodException e) {
                // Fall back to the intercepted method itself; it is likely declared by the target
                // class or one of its supertypes.
                return m;
            }
        });
    }

    private Object invokeDirect(Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }
}
