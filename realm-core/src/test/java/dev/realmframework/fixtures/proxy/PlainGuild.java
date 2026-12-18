package dev.realmframework.fixtures.proxy;

/**
 * Plain concrete class used for direct ProxyFactory tests (not a @Guild).
 */
public class PlainGuild {

    private int calls;

    public String greet(String name) {
        calls++;
        return "Hello, " + name + "!";
    }

    public int calls() {
        return calls;
    }
}
