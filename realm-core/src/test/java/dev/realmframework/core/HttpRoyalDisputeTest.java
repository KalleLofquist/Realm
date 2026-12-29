package dev.realmframework.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HttpRoyalDisputeTest {

    @Test
    void constructorRejects2xx() {
        assertThrows(IllegalArgumentException.class, () -> new HttpRoyalDispute(200, "X", "y"));
    }

    @Test
    void constructorRejects399() {
        assertThrows(IllegalArgumentException.class, () -> new HttpRoyalDispute(399, "X", "y"));
    }

    @Test
    void constructorRejects600() {
        assertThrows(IllegalArgumentException.class, () -> new HttpRoyalDispute(600, "X", "y"));
    }

    @Test
    void constructorAccepts400() {
        HttpRoyalDispute d = new HttpRoyalDispute(400, "X", "y");
        assertEquals(400, d.statusCode());
        assertEquals("X", d.code());
        assertEquals("y", d.getMessage());
    }

    @Test
    void constructorAccepts599() {
        HttpRoyalDispute d = new HttpRoyalDispute(599, "X", "y");
        assertEquals(599, d.statusCode());
    }

    @Test
    void constructorRejectsNullCode() {
        assertThrows(NullPointerException.class, () -> new HttpRoyalDispute(400, null, "y"));
    }
}
