package dev.realmframework.core.proxy;

import net.bytebuddy.implementation.bind.annotation.AllArguments;
import net.bytebuddy.implementation.bind.annotation.FieldValue;
import net.bytebuddy.implementation.bind.annotation.Origin;
import net.bytebuddy.implementation.bind.annotation.RuntimeType;
import net.bytebuddy.implementation.bind.annotation.This;

import java.lang.reflect.Method;

/**
 * Static MethodDelegation target for every generated proxy. The generated type is stateless; each
 * proxy instance carries its own {@link BeanProxyState} in a field.
 */
public final class InterceptorBridge {

    private InterceptorBridge() {
    }

    @RuntimeType
    public static Object intercept(
            @This Object proxy,
            @FieldValue(ProxyFactory.STATE_FIELD) BeanProxyState state,
            @Origin Method method,
            @AllArguments Object[] args) throws Throwable {
        if (state == null) {
            throw new IllegalStateException("Realm proxy has no interception state attached");
        }
        return state.invoke(proxy, method, args);
    }
}
