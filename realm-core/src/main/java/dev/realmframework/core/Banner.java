package dev.realmframework.core;

/**
 * How loudly the realm announces itself on startup.
 */
public enum Banner {
    /** Full ceremonial banner plus log lines. */
    VERBOSE,
    /** Log lines only; no ceremonial frame. */
    QUIET,
    /** Nothing at all. */
    OFF
}
