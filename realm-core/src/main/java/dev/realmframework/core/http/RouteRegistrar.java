package dev.realmframework.core.http;

import dev.realmframework.core.RoyalDecree;
import dev.realmframework.core.di.Container;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;

/**
 * Turns {@code @RoyalDecree} methods on beans into {@link Route}s.
 */
public final class RouteRegistrar {

    private RouteRegistrar() {
    }

    public static Router buildRouter(Collection<Container.Bean> beans) {
        Router router = new Router();
        for (Container.Bean bean : beans) {
            Class<?> beanType = bean.type();
            Object instance = bean.instance();
            Method[] methods = beanType.getMethods();
            Arrays.sort(methods, Comparator.comparing(Method::getName)
                    .thenComparing(m -> Arrays.toString(m.getParameterTypes())));
            for (Method method : methods) {
                if (method.getDeclaringClass() == Object.class) {
                    continue;
                }
                RoyalDecree decree = method.getAnnotation(RoyalDecree.class);
                if (decree == null) {
                    continue;
                }
                router.register(Route.create(decree.method(), decree.path(), instance, method));
            }
        }
        return router;
    }
}
