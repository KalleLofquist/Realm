package dev.realmframework.fixtures.emptykingdom;

import dev.realmframework.core.Kingdom;

/**
 * A Kingdom with no @Guild beans at all. The framework should start cleanly on a port and
 * serve 404s for all requests — not throw.
 */
@Kingdom
public class EmptyKingdom {
}
