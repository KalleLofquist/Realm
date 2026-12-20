package dev.realmframework.core;

/**
 * HTTP methods understood by {@link RoyalDecree} routes. {@code POST} and {@code PUT} may bind
 * one JSON body parameter; the other methods bind only path variables.
 */
public enum HttpMethod {
    GET,
    POST,
    PUT,
    DELETE,
    PATCH
}
