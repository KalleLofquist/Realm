package dev.realmframework.guard;

import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;

import java.lang.annotation.Annotation;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A compiled, immutable validation plan for the parameters of a {@code @RoyalDecree} method.
 *
 * <p>Plans are compiled once at boot ({@code Route.create}) so that malformed constraint
 * declarations fail startup with {@code REALM-GUARD-003}. At request time
 * {@link #validate(Object[])} returns every violation in deterministic order: method parameters
 * in declaration order, each target's constraints in the fixed order {@code @Required},
 * {@code @NotBlank}, {@code @Min}, {@code @Max}, {@code @Size}, then nested body fields in
 * declaration order (including collection/array elements).
 *
 * <p>Null semantics: {@code @NotBlank}, {@code @Min}, {@code @Max} and {@code @Size} accept a
 * {@code null} value and a {@code null} nested object is not descended into. Add {@link Required}
 * to reject {@code null}.
 *
 * <p>Nested traversal covers concrete classes and records declared as parameter, field, collection
 * element, map value or array element types (up to {@link #MAX_DEPTH} levels, with cycle
 * protection). Fields declared as interfaces, abstract classes or type variables are not descended
 * into because their dynamic type is unknown at boot; concrete nested classes with a common
 * interface must be declared as that concrete type (or the constraints placed on the field itself).
 * For POJOs, constraint annotations may be placed on the field, its getter, or both; a field
 * annotation takes precedence over the same constraint kind on the getter.
 */
public final class ValidationPlan {

    /** Maximum nested object/collection depth inspected before recursion stops. */
    public static final int MAX_DEPTH = 16;

    private final List<ParameterPlan> parameters;

    private ValidationPlan(List<ParameterPlan> parameters) {
        this.parameters = parameters;
    }

    /**
     * Compiles a plan for {@code method}, labelling each parameter as
     * {@code parameter '<name>'}.
     */
    public static ValidationPlan compile(Method method) {
        return compile(method, null);
    }

    /**
     * Compiles a plan for {@code method} using the given human-readable labels (one per method
     * parameter) in violation messages, for example {@code path variable 'id'} or
     * {@code request body}.
     *
     * @throws RealmDispute with {@code REALM-GUARD-003} when a constraint is declared on an
     *                      incompatible type or with nonsensical bounds
     */
    public static ValidationPlan compile(Method method, List<String> parameterLabels) {
        Objects.requireNonNull(method, "method");
        Parameter[] parameters = method.getParameters();
        if (parameterLabels != null && parameterLabels.size() != parameters.length) {
            throw new IllegalArgumentException("parameterLabels must have one label per parameter (expected "
                    + parameters.length + ", got " + parameterLabels.size() + ")");
        }
        Compiler compiler = new Compiler();
        List<ParameterPlan> plans = new ArrayList<>(parameters.length);
        for (int i = 0; i < parameters.length; i++) {
            Parameter parameter = parameters[i];
            String label = parameterLabels == null
                    ? "parameter '" + parameter.getName() + "'"
                    : parameterLabels.get(i);
            String location = "parameter " + i + " ('" + parameter.getName() + "') of method "
                    + describe(method);
            List<Rule> rules = compiler.compileRules(parameter.getAnnotations(), parameter.getType(), location);
            Nested nested = compiler.compileNested(parameter.getParameterizedType(), location);
            plans.add(new ParameterPlan(label, rules, nested));
        }
        return new ValidationPlan(List.copyOf(plans));
    }

    /**
     * Validates the bound argument array and returns every violation in deterministic order.
     * The returned list is immutable and empty when the arguments are valid.
     */
    public List<String> validate(Object[] arguments) {
        Objects.requireNonNull(arguments, "arguments");
        if (parameters.isEmpty()) {
            return List.of();
        }
        List<String> violations = new ArrayList<>();
        Set<Object> visiting = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int i = 0; i < parameters.size(); i++) {
            Object value = i < arguments.length ? arguments[i] : null;
            ParameterPlan plan = parameters.get(i);
            applyRules(plan.label(), plan.rules(), value, violations);
            if (plan.nested() != null) {
                plan.nested().validate(value, plan.label(), 0, visiting, violations);
            }
        }
        return List.copyOf(violations);
    }

    private static String describe(Method method) {
        return method.getDeclaringClass().getName() + "#" + method.getName() + "()";
    }

    private static void applyRules(String label, List<Rule> rules, Object value, List<String> violations) {
        for (Rule rule : rules) {
            rule.check(label, value, violations);
        }
    }

    private record ParameterPlan(String label, List<Rule> rules, Nested nested) {
    }

    private interface Rule {
        void check(String label, Object value, List<String> violations);
    }

    private interface Nested {
        void validate(Object value, String path, int depth, Set<Object> visiting, List<String> violations);
    }

    @FunctionalInterface
    private interface ValueAccessor {
        Object get(Object target) throws ReflectiveOperationException;
    }

    private static final class FieldPlan {
        private final String name;
        private final ValueAccessor accessor;
        private final List<Rule> rules;
        private final Nested nested;

        private FieldPlan(String name, ValueAccessor accessor, List<Rule> rules, Nested nested) {
            this.name = name;
            this.accessor = accessor;
            this.rules = rules;
            this.nested = nested;
        }

        private Object read(Object target) {
            try {
                return accessor.get(target);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Could not read field '" + name + "' while validating a request body.", e);
            }
        }
    }

    private static final class ObjectPlan {
        private final Class<?> type;
        private List<FieldPlan> fields = List.of();

        private ObjectPlan(Class<?> type) {
            this.type = type;
        }
    }

    private static final class ObjectNested implements Nested {
        private final ObjectPlan plan;

        private ObjectNested(ObjectPlan plan) {
            this.plan = plan;
        }

        @Override
        public void validate(Object value, String path, int depth, Set<Object> visiting, List<String> violations) {
            if (value == null || depth > MAX_DEPTH) {
                return;
            }
            if (!visiting.add(value)) {
                return;
            }
            try {
                for (FieldPlan field : plan.fields) {
                    String childPath = path + "." + field.name;
                    Object child = field.read(value);
                    applyRules(childPath, field.rules, child, violations);
                    if (field.nested != null) {
                        field.nested.validate(child, childPath, depth + 1, visiting, violations);
                    }
                }
            } finally {
                visiting.remove(value);
            }
        }
    }

    private static final class SequenceNested implements Nested {
        private final boolean map;
        private final Nested elementNested;

        private SequenceNested(boolean map, Nested elementNested) {
            this.map = map;
            this.elementNested = elementNested;
        }

        @Override
        public void validate(Object value, String path, int depth, Set<Object> visiting, List<String> violations) {
            if (value == null || elementNested == null || depth > MAX_DEPTH) {
                return;
            }
            if (!visiting.add(value)) {
                return;
            }
            try {
                if (value.getClass().isArray()) {
                    int length = Array.getLength(value);
                    for (int i = 0; i < length; i++) {
                        elementNested.validate(Array.get(value, i), path + "[" + i + "]", depth + 1,
                                visiting, violations);
                    }
                } else if (map) {
                    for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                        elementNested.validate(entry.getValue(),
                                path + "[" + renderMapKey(entry.getKey()) + "]", depth + 1,
                                visiting, violations);
                    }
                } else {
                    int index = 0;
                    for (Object element : (Iterable<?>) value) {
                        elementNested.validate(element, path + "[" + index++ + "]", depth + 1,
                                visiting, violations);
                    }
                }
            } finally {
                visiting.remove(value);
            }
        }

        /** Keeps echoed map keys short and free of control characters in violation messages. */
        private static String renderMapKey(Object key) {
            String text = String.valueOf(key);
            StringBuilder safe = new StringBuilder(Math.min(text.length(), 64));
            for (int i = 0; i < text.length() && safe.length() < 64; i++) {
                char c = text.charAt(i);
                safe.append(Character.isISOControl(c) ? '?' : c);
            }
            if (text.length() > 64) {
                safe.append("...");
            }
            return safe.toString();
        }
    }

    private static final class RequiredRule implements Rule {
        @Override
        public void check(String label, Object value, List<String> violations) {
            if (value == null) {
                violations.add(label + " must not be null");
            }
        }
    }

    private static final class NotBlankRule implements Rule {
        @Override
        public void check(String label, Object value, List<String> violations) {
            if (value == null) {
                return;
            }
            if (value instanceof CharSequence sequence && sequence.toString().isBlank()) {
                violations.add(label + " must not be blank");
            }
        }
    }

    private static final class MinRule implements Rule {
        private final long min;

        private MinRule(long min) {
            this.min = min;
        }

        @Override
        public void check(String label, Object value, List<String> violations) {
            if (value == null) {
                return;
            }
            if (value instanceof Number number && isBelow(number, min)) {
                violations.add(label + " must be at least " + min);
            }
        }
    }

    private static final class MaxRule implements Rule {
        private final long max;

        private MaxRule(long max) {
            this.max = max;
        }

        @Override
        public void check(String label, Object value, List<String> violations) {
            if (value == null) {
                return;
            }
            if (value instanceof Number number && isAbove(number, max)) {
                violations.add(label + " must be at most " + max);
            }
        }
    }

    private static final class SizeRule implements Rule {
        private final int min;
        private final int max;
        private final boolean text;

        private SizeRule(int min, int max, boolean text) {
            this.min = min;
            this.max = max;
            this.text = text;
        }

        @Override
        public void check(String label, Object value, List<String> violations) {
            if (value == null) {
                return;
            }
            int size = sizeOf(value);
            if (size >= min && size <= max) {
                return;
            }
            if (text) {
                if (min > 0 && max < Integer.MAX_VALUE) {
                    violations.add(label + " must be between " + min + " and " + max + " characters long");
                } else if (min > 0) {
                    violations.add(label + " must be at least " + min + " characters long");
                } else {
                    violations.add(label + " must be at most " + max + " characters long");
                }
            } else {
                if (min > 0 && max < Integer.MAX_VALUE) {
                    violations.add(label + " must have a size between " + min + " and " + max);
                } else if (min > 0) {
                    violations.add(label + " must have a size of at least " + min);
                } else {
                    violations.add(label + " must have a size of at most " + max);
                }
            }
        }

        private static int sizeOf(Object value) {
            if (value instanceof CharSequence sequence) {
                return sequence.length();
            }
            if (value instanceof Collection<?> collection) {
                return collection.size();
            }
            if (value instanceof Map<?, ?> map) {
                return map.size();
            }
            return Array.getLength(value);
        }
    }

    private static boolean isBelow(Number number, long min) {
        if (number instanceof BigDecimal decimal) {
            return decimal.compareTo(BigDecimal.valueOf(min)) < 0;
        }
        if (number instanceof BigInteger integer) {
            return integer.compareTo(BigInteger.valueOf(min)) < 0;
        }
        if (number instanceof Double || number instanceof Float) {
            return !(number.doubleValue() >= min);
        }
        return number.longValue() < min;
    }

    private static boolean isAbove(Number number, long max) {
        if (number instanceof BigDecimal decimal) {
            return decimal.compareTo(BigDecimal.valueOf(max)) > 0;
        }
        if (number instanceof BigInteger integer) {
            return integer.compareTo(BigInteger.valueOf(max)) > 0;
        }
        if (number instanceof Double || number instanceof Float) {
            return !(number.doubleValue() <= max);
        }
        return number.longValue() > max;
    }

    private static final class Compiler {

        private final Map<Class<?>, ObjectPlan> objectPlans = new HashMap<>();

        private List<Rule> compileRules(Annotation[] annotations, Class<?> type, String location) {
            List<Rule> rules = new ArrayList<>();
            if (find(annotations, Required.class) != null) {
                rules.add(new RequiredRule());
            }
            if (find(annotations, NotBlank.class) != null) {
                if (!CharSequence.class.isAssignableFrom(type)) {
                    throw invalidConstraint("NotBlank", location, type,
                            "@NotBlank applies only to CharSequence types.",
                            "Apply @NotBlank to a String/CharSequence or remove it.");
                }
                rules.add(new NotBlankRule());
            }
            Min min = find(annotations, Min.class);
            if (min != null) {
                if (!isNumeric(type)) {
                    throw invalidConstraint("Min", location, type,
                            "@Min applies only to numeric types.",
                            "Apply @Min to an integral or floating-point type, BigDecimal or BigInteger, or remove it.");
                }
                rules.add(new MinRule(min.value()));
            }
            Max max = find(annotations, Max.class);
            if (max != null) {
                if (!isNumeric(type)) {
                    throw invalidConstraint("Max", location, type,
                            "@Max applies only to numeric types.",
                            "Apply @Max to an integral or floating-point type, BigDecimal or BigInteger, or remove it.");
                }
                rules.add(new MaxRule(max.value()));
            }
            Size size = find(annotations, Size.class);
            if (size != null) {
                if (!isSizable(type)) {
                    throw invalidConstraint("Size", location, type,
                            "@Size applies only to CharSequence, Collection, Map or array types.",
                            "Apply @Size to a String/CharSequence, Collection, Map or array, or remove it.");
                }
                if (size.min() < 0) {
                    throw invalidConstraint("Size", location, type,
                            "@Size min must be >= 0 (was " + size.min() + ").",
                            "Declare @Size with min >= 0 and max >= min.");
                }
                if (size.max() < size.min()) {
                    throw invalidConstraint("Size", location, type,
                            "@Size max must be >= min (min=" + size.min() + ", max=" + size.max() + ").",
                            "Declare @Size with min >= 0 and max >= min.");
                }
                if (size.min() == 0 && size.max() == Integer.MAX_VALUE) {
                    throw invalidConstraint("Size", location, type,
                            "@Size declares both bounds at their defaults (min=0, max=" + Integer.MAX_VALUE
                                    + "), which is nonsensical.",
                            "Specify an explicit min and/or max on @Size, or remove the constraint.");
                }
                rules.add(new SizeRule(size.min(), size.max(), CharSequence.class.isAssignableFrom(type)));
            }
            return List.copyOf(rules);
        }

        private Nested compileNested(Type genericType, String location) {
            if (genericType == null) {
                return null;
            }
            if (genericType instanceof GenericArrayType arrayType) {
                Nested elementNested = compileNested(arrayType.getGenericComponentType(), location + "[]");
                return elementNested == null ? null : new SequenceNested(false, elementNested);
            }
            Class<?> raw = rawClass(genericType);
            if (raw == null) {
                return null;
            }
            if (raw.isArray()) {
                Nested elementNested = compileNested(raw.getComponentType(), location + "[]");
                return elementNested == null ? null : new SequenceNested(false, elementNested);
            }
            if (Map.class.isAssignableFrom(raw)) {
                Type valueType = typeArgument(genericType, 1);
                Nested valueNested = valueType == null ? null : compileNested(valueType, location + "[*]");
                return valueNested == null ? null : new SequenceNested(true, valueNested);
            }
            if (Collection.class.isAssignableFrom(raw)) {
                Type elementType = typeArgument(genericType, 0);
                Nested elementNested = elementType == null ? null : compileNested(elementType, location + "[]");
                return elementNested == null ? null : new SequenceNested(false, elementNested);
            }
            if (isScalar(raw) || raw == Object.class
                    || raw.isInterface() || Modifier.isAbstract(raw.getModifiers())) {
                return null;
            }
            ObjectPlan plan = compileObject(raw);
            return plan == null ? null : new ObjectNested(plan);
        }

        private ObjectPlan compileObject(Class<?> type) {
            ObjectPlan existing = objectPlans.get(type);
            if (existing != null) {
                return existing;
            }
            ObjectPlan plan = new ObjectPlan(type);
            objectPlans.put(type, plan);
            try {
                List<FieldPlan> fields = type.isRecord()
                        ? compileRecordFields(type)
                        : compilePojoFields(type);
                plan.fields = List.copyOf(fields);
            } catch (RuntimeException e) {
                objectPlans.remove(type);
                throw e;
            }
            return plan;
        }

        private List<FieldPlan> compileRecordFields(Class<?> type) {
            List<FieldPlan> fields = new ArrayList<>();
            RecordComponent[] components = type.getRecordComponents();
            if (components == null) {
                return fields;
            }
            for (RecordComponent component : components) {
                String name = component.getName();
                String location = "record component '" + name + "' of " + type.getName();
                List<Rule> rules = compileRules(component.getAnnotations(), component.getType(), location);
                Nested nested = compileNested(component.getGenericType(), location);
                Method accessor = component.getAccessor();
                makeAccessible(accessor);
                fields.add(new FieldPlan(name, target -> accessor.invoke(target), rules, nested));
            }
            return fields;
        }

        private List<FieldPlan> compilePojoFields(Class<?> type) {
            List<FieldPlan> fields = new ArrayList<>();
            List<Class<?>> hierarchy = new ArrayList<>();
            for (Class<?> current = type; current != null && current != Object.class;
                 current = current.getSuperclass()) {
                hierarchy.add(current);
            }
            Collections.reverse(hierarchy);
            for (Class<?> current : hierarchy) {
                for (Field field : current.getDeclaredFields()) {
                    int modifiers = field.getModifiers();
                    if (Modifier.isStatic(modifiers) || field.isSynthetic()) {
                        continue;
                    }
                    Annotation[] annotations = field.getAnnotations();
                    Method getter = findGetter(type, field.getName());
                    if (getter != null) {
                        annotations = mergeConstraints(annotations, getter.getAnnotations());
                    }
                    String location = "field '" + field.getName() + "' of " + type.getName();
                    List<Rule> rules = compileRules(annotations, field.getType(), location);
                    Nested nested = compileNested(field.getGenericType(), location);
                    makeAccessible(field);
                    fields.add(new FieldPlan(field.getName(), target -> field.get(target), rules, nested));
                }
            }
            return fields;
        }

        private static void makeAccessible(java.lang.reflect.AccessibleObject member) {
            try {
                member.setAccessible(true);
            } catch (RuntimeException ignored) {
                // Public members are already accessible; failures surface at validation time.
            }
        }

        private static Method findGetter(Class<?> type, String fieldName) {
            if (fieldName.isEmpty()) {
                return null;
            }
            String capitalized = Character.toUpperCase(fieldName.charAt(0)) + fieldName.substring(1);
            String[] candidates = {"get" + capitalized, "is" + capitalized};
            for (Method method : type.getMethods()) {
                if (method.getParameterCount() != 0 || method.getReturnType() == void.class) {
                    continue;
                }
                for (String candidate : candidates) {
                    if (method.getName().equals(candidate)
                            && method.getDeclaringClass() != Object.class) {
                        return method;
                    }
                }
            }
            return null;
        }

        /**
         * Combines field constraints with getter constraints: when both declare the same constraint
         * kind, the field annotation wins; constraints declared only on either side are kept.
         */
        private static Annotation[] mergeConstraints(Annotation[] fieldAnnotations,
                                                     Annotation[] getterAnnotations) {
            List<Annotation> merged = new ArrayList<>();
            for (Annotation annotation : fieldAnnotations) {
                merged.add(annotation);
            }
            for (Annotation annotation : getterAnnotations) {
                if (isConstraint(annotation) && !hasConstraintKind(fieldAnnotations, annotation)) {
                    merged.add(annotation);
                }
            }
            return merged.toArray(new Annotation[0]);
        }

        private static boolean isConstraint(Annotation annotation) {
            return annotation instanceof Required
                    || annotation instanceof NotBlank
                    || annotation instanceof Min
                    || annotation instanceof Max
                    || annotation instanceof Size;
        }

        private static boolean hasConstraintKind(Annotation[] annotations, Annotation candidate) {
            for (Annotation annotation : annotations) {
                if (annotation.annotationType() == candidate.annotationType()) {
                    return true;
                }
            }
            return false;
        }

        private static Class<?> rawClass(Type type) {
            if (type instanceof Class<?> clazz) {
                return clazz;
            }
            if (type instanceof ParameterizedType parameterized
                    && parameterized.getRawType() instanceof Class<?> clazz) {
                return clazz;
            }
            return null;
        }

        private static Type typeArgument(Type type, int index) {
            if (type instanceof ParameterizedType parameterized) {
                Type[] arguments = parameterized.getActualTypeArguments();
                if (arguments.length > index) {
                    return arguments[index];
                }
            }
            return null;
        }

        private static boolean isNumeric(Class<?> type) {
            return type == byte.class || type == short.class || type == int.class
                    || type == long.class || type == float.class || type == double.class
                    || Number.class.isAssignableFrom(type);
        }

        private static boolean isSizable(Class<?> type) {
            return CharSequence.class.isAssignableFrom(type)
                    || Collection.class.isAssignableFrom(type)
                    || Map.class.isAssignableFrom(type)
                    || type.isArray();
        }

        private static boolean isScalar(Class<?> type) {
            if (type.isPrimitive() || type.isEnum()) {
                return true;
            }
            if (CharSequence.class.isAssignableFrom(type)
                    || Number.class.isAssignableFrom(type)
                    || type == Boolean.class || type == Character.class
                    || type == java.util.UUID.class || type == Class.class) {
                return true;
            }
            String name = type.getName();
            return name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("jdk.");
        }

        private static <A extends Annotation> A find(Annotation[] annotations, Class<A> type) {
            for (Annotation annotation : annotations) {
                if (type.isInstance(annotation)) {
                    return type.cast(annotation);
                }
            }
            return null;
        }

        private static RealmDispute invalidConstraint(String annotation, String location, Class<?> type,
                                                      String reason, String remedy) {
            return new RealmDispute(new RealmDiagnostic(
                    DiagnosticCodes.GUARD_INVALID_CONSTRAINT,
                    Severity.ERROR,
                    "Invalid @" + annotation + " constraint on " + location + " of type " + type.getName()
                            + ": " + reason,
                    "The Royal Guard cannot enforce @" + annotation + " on " + location + ": the constraint is malformed.",
                    remedy));
        }
    }
}
