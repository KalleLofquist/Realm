package dev.realmframework.fixtures.literalvariable;

import dev.realmframework.core.Kingdom;

/**
 * Kingdom for testing that GET /items/total (literal) beats GET /items/{id} (variable)
 * when both are registered as GET routes.
 */
@Kingdom
public class LiteralVariableKingdom {
}
