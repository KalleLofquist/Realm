package dev.realmframework.guard;

import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link ValidationPlan}: each constraint, null semantics, nested records and
 * collections, cycle safety, deterministic violation ordering and boot-time invalid declaration
 * errors ({@code REALM-GUARD-003}).
 */
class ValidationPlanTest {

    record Item(@NotBlank String sku, @Min(0) int qty) {
    }

    record Address(@NotBlank String city, @Size(max = 6) String gate) {
    }

    record Note(@Size(max = 5) String text) {
    }

    record Order(
            @NotBlank String holder,
            @Min(1) long amount,
            Address address,
            List<Item> items,
            @Size(min = 1, max = 2) int[] scores,
            Note note,
            Map<String, Item> entries) {
    }

    record RequiredAddress(@Required Address address) {
    }

    static class Node {
        @NotBlank
        String name;
        Node next;

        Node(String name) {
            this.name = name;
        }
    }

    record Bag(Map<String, List<Item>> groups) {
    }

    static class BasePojo {
        @NotBlank
        String title;

        // A static field is not part of the validated state; even an invalid-for-type
        // constraint on it must be ignored.
        @Min(1)
        static String ignoredStaticConstraint;
    }

    static class ChildPojo extends BasePojo {
        private String code;

        @Required
        Integer limit;

        ChildPojo(String title, String code, Integer limit) {
            this.title = title;
            this.code = code;
            this.limit = limit;
        }

        @NotBlank
        public String getCode() {
            return code;
        }
    }

    static class Targets {

        void required(@Required String value) {
        }

        void notBlank(@NotBlank String value) {
        }

        void min(@Min(5) int value) {
        }

        void max(@Max(10) long value) {
        }

        void bounds(@Min(1) @Max(3) Integer value) {
        }

        void doubleBounds(@Min(1) @Max(2) double value) {
        }

        void decimalBounds(@Min(1) @Max(2) BigDecimal value) {
        }

        void bigIntegerBounds(@Min(1) BigInteger value) {
        }

        void sizeString(@Size(min = 2, max = 4) String value) {
        }

        void sizeStringMin(@Size(min = 2) String value) {
        }

        void sizeListMin(@Size(min = 2) List<String> value) {
        }

        void sizeList(@Size(min = 1, max = 2) List<String> value) {
        }

        void bag(Bag bag) {
        }

        void pojo(ChildPojo pojo) {
        }

        void sizeMap(@Size(max = 1) Map<String, String> value) {
        }

        void sizeArray(@Size(max = 2) int[] value) {
        }

        void body(Order order) {
        }

        void requiredBody(@Required Order order) {
        }

        void requiredNested(RequiredAddress body) {
        }

        void node(Node node) {
        }

        void ordering(@Required @NotBlank @Size(max = 3) String first,
                      @Required @Min(1) @Max(2) Integer second) {
        }

        void orderedBody(Ordered order) {
        }

        void minMaxOrder(@Min(5) @Max(3) int value) {
        }
    }

    record Ordered(@Required @Size(max = 2) String alpha, @NotBlank String beta) {
    }

    static class Bad {
        void minOnString(@Min(1) String value) {
        }

        void maxOnString(@Max(1) String value) {
        }

        void notBlankOnInt(@NotBlank int value) {
        }

        void sizeOnInt(@Size(min = 1) int value) {
        }

        void sizeNegative(@Size(min = -1) String value) {
        }

        void sizeInverted(@Size(min = 3, max = 2) String value) {
        }

        void sizeDefaults(@Size String value) {
        }

        void body(BadPositional body) {
        }
    }

    record BadPositional(@Min(1) String code) {
    }

    // --- Individual constraints ---

    @Test
    void requiredRejectsOnlyNull() throws Exception {
        ValidationPlan plan = plan(Targets.class.getDeclaredMethod("required", String.class));
        assertEquals(List.of("parameter 'value' must not be null"),
                plan.validate(new Object[]{null}));
        assertEquals(List.of(), plan.validate(new Object[]{"anything"}));
    }

    @Test
    void notBlankRejectsBlankButAcceptsNull() throws Exception {
        ValidationPlan plan = plan(Targets.class.getDeclaredMethod("notBlank", String.class));
        assertEquals(List.of(), plan.validate(new Object[]{null}),
                "@NotBlank must accept null unless @Required is present");
        assertEquals(List.of("parameter 'value' must not be blank"),
                plan.validate(new Object[]{"   "}));
        assertEquals(List.of("parameter 'value' must not be blank"),
                plan.validate(new Object[]{""}));
        assertEquals(List.of(), plan.validate(new Object[]{"gold"}));
    }

    @Test
    void minBoundsIntegralValuesInclusive() throws Exception {
        ValidationPlan plan = plan(Targets.class.getDeclaredMethod("min", int.class));
        assertEquals(List.of("parameter 'value' must be at least 5"),
                plan.validate(new Object[]{4}));
        assertEquals(List.of(), plan.validate(new Object[]{5}));
        assertEquals(List.of(), plan.validate(new Object[]{6}));
    }

    @Test
    void maxBoundsLongValuesInclusive() throws Exception {
        ValidationPlan plan = plan(Targets.class.getDeclaredMethod("max", long.class));
        assertEquals(List.of(), plan.validate(new Object[]{10L}));
        assertEquals(List.of("parameter 'value' must be at most 10"),
                plan.validate(new Object[]{11L}));
    }

    @Test
    void minAndMaxOnWrappersFloatingAndBigNumbers() throws Exception {
        ValidationPlan bounds = plan(Targets.class.getDeclaredMethod("bounds", Integer.class));
        assertEquals(List.of(), bounds.validate(new Object[]{null}),
                "nullable wrapper constraints accept null");
        assertEquals(List.of("parameter 'value' must be at least 1"),
                bounds.validate(new Object[]{0}));
        assertEquals(List.of("parameter 'value' must be at most 3"),
                bounds.validate(new Object[]{4}));
        assertEquals(List.of(), bounds.validate(new Object[]{2}));

        ValidationPlan doubles = plan(Targets.class.getDeclaredMethod("doubleBounds", double.class));
        assertEquals(List.of(), doubles.validate(new Object[]{1.0}));
        assertEquals(List.of(), doubles.validate(new Object[]{2.0}));
        assertEquals(List.of("parameter 'value' must be at least 1"),
                doubles.validate(new Object[]{0.5}));
        assertEquals(List.of("parameter 'value' must be at most 2"),
                doubles.validate(new Object[]{2.5}));
        assertEquals(List.of(
                        "parameter 'value' must be at least 1",
                        "parameter 'value' must be at most 2"),
                doubles.validate(new Object[]{Double.NaN}),
                "NaN violates both an inclusive lower and an inclusive upper bound");

        ValidationPlan decimal = plan(Targets.class.getDeclaredMethod("decimalBounds", BigDecimal.class));
        assertEquals(List.of(), decimal.validate(new Object[]{new BigDecimal("1.0")}));
        assertEquals(List.of("parameter 'value' must be at most 2"),
                decimal.validate(new Object[]{new BigDecimal("2.1")}));

        ValidationPlan bigInteger = plan(Targets.class.getDeclaredMethod("bigIntegerBounds", BigInteger.class));
        assertEquals(List.of(), bigInteger.validate(new Object[]{BigInteger.ONE}));
        assertEquals(List.of("parameter 'value' must be at least 1"),
                bigInteger.validate(new Object[]{BigInteger.ZERO}));
    }

    @Test
    void sizeBoundsStringsCollectionsMapsAndArrays() throws Exception {
        ValidationPlan stringPlan = plan(Targets.class.getDeclaredMethod("sizeString", String.class));
        assertEquals(List.of(), stringPlan.validate(new Object[]{null}));
        assertEquals(List.of("parameter 'value' must be between 2 and 4 characters long"),
                stringPlan.validate(new Object[]{"a"}));
        assertEquals(List.of("parameter 'value' must be between 2 and 4 characters long"),
                stringPlan.validate(new Object[]{"abcde"}));
        assertEquals(List.of(), stringPlan.validate(new Object[]{"abcd"}));

        ValidationPlan listPlan = plan(Targets.class.getDeclaredMethod("sizeList", List.class));
        assertEquals(List.of("parameter 'value' must have a size between 1 and 2"),
                listPlan.validate(new Object[]{List.of()}));
        assertEquals(List.of("parameter 'value' must have a size between 1 and 2"),
                listPlan.validate(new Object[]{List.of("a", "b", "c")}));
        assertEquals(List.of(), listPlan.validate(new Object[]{List.of("a")}));

        ValidationPlan mapPlan = plan(Targets.class.getDeclaredMethod("sizeMap", Map.class));
        assertEquals(List.of("parameter 'value' must have a size of at most 1"),
                mapPlan.validate(new Object[]{Map.of("a", "1", "b", "2")}));
        assertEquals(List.of(), mapPlan.validate(new Object[]{Map.of("a", "1")}));

        ValidationPlan arrayPlan = plan(Targets.class.getDeclaredMethod("sizeArray", int[].class));
        assertEquals(List.of("parameter 'value' must have a size of at most 2"),
                arrayPlan.validate(new Object[]{new int[]{1, 2, 3}}));
        assertEquals(List.of(), arrayPlan.validate(new Object[]{new int[]{1, 2}}));
    }

    @Test
    void sizeMinOnlyBoundsUseTheAtLeastMessage() throws Exception {
        ValidationPlan stringMin = plan(Targets.class.getDeclaredMethod("sizeStringMin", String.class));
        assertEquals(List.of(), stringMin.validate(new Object[]{null}));
        assertEquals(List.of("parameter 'value' must be at least 2 characters long"),
                stringMin.validate(new Object[]{"a"}));
        assertEquals(List.of(), stringMin.validate(new Object[]{"ab"}));

        ValidationPlan listMin = plan(Targets.class.getDeclaredMethod("sizeListMin", List.class));
        assertEquals(List.of("parameter 'value' must have a size of at least 2"),
                listMin.validate(new Object[]{List.of("a")}));
        assertEquals(List.of(), listMin.validate(new Object[]{List.of("a", "b")}));
    }

    // --- Nested bodies ---

    @Test
    void nestedCollectionsInsideMapsAreValidated() throws Exception {
        ValidationPlan plan = plan(Targets.class.getDeclaredMethod("bag", Bag.class));
        Bag invalid = new Bag(Map.of("g", List.of(new Item("ok", 1), new Item(" ", -1))));

        assertEquals(List.of(
                "parameter 'bag'.groups[g][1].sku must not be blank",
                "parameter 'bag'.groups[g][1].qty must be at least 0"),
                plan.validate(new Object[]{invalid}));
        assertEquals(List.of(), plan.validate(new Object[]{new Bag(null)}),
                "a null map is skipped");
    }

    @Test
    void pojoHierarchyGetterConstraintsAndStaticFieldsAreHandled() throws Exception {
        ValidationPlan plan = plan(Targets.class.getDeclaredMethod("pojo", ChildPojo.class));

        // Superclass fields come first, then subclass fields in declaration order. The constraint
        // on the private 'code' field is read from its annotated getter; the static field is
        // skipped entirely (its @Min would otherwise be a boot error on a String).
        assertEquals(List.of(
                "parameter 'pojo'.title must not be blank",
                "parameter 'pojo'.code must not be blank",
                "parameter 'pojo'.limit must not be null"),
                plan.validate(new Object[]{new ChildPojo(" ", " ", null)}));
        assertEquals(List.of(), plan.validate(new Object[]{new ChildPojo("king", "sword", 1)}));
        assertEquals(List.of(), plan.validate(new Object[]{null}), "a null POJO is skipped");
    }

    @Test
    void validatesNestedRecordsCollectionsArraysAndMaps() throws Exception {
        ValidationPlan plan = plan(Targets.class.getDeclaredMethod("body", Order.class),
                List.of("request body"));

        Order emptyAddress = new Order(
                "king",
                10,
                new Address("", "too-long"),
                List.of(new Item("sword", 1), new Item(" ", -1)),
                new int[]{},
                new Note("too-long"),
                Map.of("first", new Item("", 2)));
        List<String> violations = plan.validate(new Object[]{emptyAddress});
        assertEquals(List.of(
                "request body.address.city must not be blank",
                "request body.address.gate must be at most 6 characters long",
                "request body.items[1].sku must not be blank",
                "request body.items[1].qty must be at least 0",
                "request body.scores must have a size between 1 and 2",
                "request body.note.text must be at most 5 characters long",
                "request body.entries[first].sku must not be blank"), violations);
        assertEquals(7, violations.size());
    }

    @Test
    void validNestedBodyProducesNoViolations() throws Exception {
        ValidationPlan plan = plan(Targets.class.getDeclaredMethod("body", Order.class),
                List.of("request body"));
        Order order = new Order(
                "king",
                10,
                new Address("Camelot", "north"),
                List.of(new Item("sword", 1)),
                new int[]{1, 2},
                new Note("ok"),
                Map.of("first", new Item("shield", 0)));
        assertEquals(List.of(), plan.validate(new Object[]{order}));
    }

    @Test
    void nullNestedObjectsAreSkippedUnlessRequired() throws Exception {
        ValidationPlan body = plan(Targets.class.getDeclaredMethod("body", Order.class),
                List.of("request body"));
        Order order = new Order("king", 10, null, null, new int[]{1}, null, null);
        assertEquals(List.of(), body.validate(new Object[]{order}),
                "null nested records/collections are skipped");

        ValidationPlan requiredBody = plan(Targets.class.getDeclaredMethod("requiredBody", Order.class),
                List.of("request body"));
        assertEquals(List.of("request body must not be null"),
                requiredBody.validate(new Object[]{null}));

        ValidationPlan requiredNested = plan(
                Targets.class.getDeclaredMethod("requiredNested", RequiredAddress.class),
                List.of("request body"));
        assertEquals(List.of("request body.address must not be null"),
                requiredNested.validate(new Object[]{new RequiredAddress(null)}));
    }

    @Test
    void cyclicObjectsAndLongChainsDoNotOverflow() throws Exception {
        ValidationPlan plan = plan(Targets.class.getDeclaredMethod("node", Node.class),
                List.of("request body"));
        Node first = new Node("root");
        Node second = new Node("");
        first.next = second;
        second.next = first;
        assertEquals(List.of("request body.next.name must not be blank"),
                plan.validate(new Object[]{first}));

        Node head = new Node("good");
        Node current = head;
        for (int i = 0; i < 100; i++) {
            Node next = new Node("");
            current.next = next;
            current = next;
        }
        List<String> violations = plan.validate(new Object[]{head});
        assertFalse(violations.isEmpty());
        assertTrue(violations.size() <= ValidationPlan.MAX_DEPTH + 1,
                "depth limit must stop runaway recursion, got " + violations.size());
    }

    // --- Ordering ---

    @Test
    void violationsFollowParameterThenFieldDeclarationThenConstraintOrder() throws Exception {
        ValidationPlan plan = plan(
                Targets.class.getDeclaredMethod("ordering", String.class, Integer.class));
        assertEquals(List.of(
                "parameter 'first' must not be null",
                "parameter 'second' must be at most 2"), plan.validate(new Object[]{null, 5}));

        ValidationPlan body = plan(Targets.class.getDeclaredMethod("orderedBody", Ordered.class),
                List.of("request body"));
        assertEquals(List.of(
                "request body.alpha must not be null",
                "request body.beta must not be blank"),
                body.validate(new Object[]{new Ordered(null, "")}));

        ValidationPlan minMax = plan(Targets.class.getDeclaredMethod("minMaxOrder", int.class));
        assertEquals(List.of(
                "parameter 'value' must be at least 5",
                "parameter 'value' must be at most 3"), minMax.validate(new Object[]{4}));
    }

    @Test
    void constraintsOnOneValueEvaluateInCanonicalOrder() throws Exception {
        ValidationPlan plan = plan(Targets.class.getDeclaredMethod("ordering", String.class, Integer.class));
        List<String> violations = plan.validate(new Object[]{"   ", null});
        assertEquals(List.of(
                "parameter 'first' must not be blank",
                "parameter 'second' must not be null"), violations);
    }

    // --- Invalid declarations ---

    @Test
    void invalidConstraintDeclarationsFailWithGuard003() {
        assertInvalid("minOnString", String.class, "@Min");
        assertInvalid("maxOnString", String.class, "@Max");
        assertInvalid("notBlankOnInt", int.class, "@NotBlank");
        assertInvalid("sizeOnInt", int.class, "@Size");
        assertInvalid("sizeNegative", String.class, "min must be >= 0");
        assertInvalid("sizeInverted", String.class, "max must be >= min");
        assertInvalid("sizeDefaults", String.class, "defaults");
        assertInvalid("body", BadPositional.class, "@Min");
    }

    private void assertInvalid(String methodName, Class<?> parameterType, String expectedFragment) {
        Method method;
        try {
            method = Bad.class.getDeclaredMethod(methodName, parameterType);
        } catch (NoSuchMethodException e) {
            throw new AssertionError("missing test method " + methodName, e);
        }
        RealmDispute dispute = assertThrows(RealmDispute.class, () -> ValidationPlan.compile(method));
        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.GUARD_INVALID_CONSTRAINT, diagnostic.code());
        assertEquals("REALM-GUARD-003", diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(diagnostic.technical().contains(expectedFragment), diagnostic.technical());
        assertFalse(diagnostic.medieval().isBlank());
        assertFalse(diagnostic.remedy().isBlank());
    }

    // --- helpers ---

    private static ValidationPlan plan(Method method) {
        return ValidationPlan.compile(method);
    }

    private static ValidationPlan plan(Method method, List<String> labels) {
        return ValidationPlan.compile(method, labels);
    }
}
