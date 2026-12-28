package dev.realmframework.fixtures.m1qualifier.precedence;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;

/**
 * Declares both a class qualifier and a different bean name. When a class qualifier is present it
 * is the only qualifier that can match; the bean name {@code alias} must not.
 */
@Guild(name = "alias")
@Qualifier("primary")
public class PrimaryGuild implements Badge {

    @Override
    public String badge() {
        return "primary";
    }
}
