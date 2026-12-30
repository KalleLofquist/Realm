package dev.realmframework.guilds;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * An in-memory {@link RoyalArchive}: the records are kept in insertion order on the Guild's own
 * shelves, safe for concurrent use.
 *
 * <p>Subclass it as a {@code @Guild} and supply the identifier extraction:
 *
 * <pre>{@code
 * @Guild
 * public class LedgerArchive extends InMemoryArchive<Entry, String> {
 *     @Override
 *     protected String idOf(Entry entry) {
 *         return entry.id();
 *     }
 * }
 * }</pre>
 *
 * @param <T>  the archived record type
 * @param <ID> the identifier type
 */
public abstract class InMemoryArchive<T, ID> implements RoyalArchive<T, ID> {

    private final Map<ID, T> entries = new LinkedHashMap<>();

    /**
     * Extracts the identifier of {@code entity}. The identifier must not be {@code null}.
     */
    protected abstract ID idOf(T entity);

    /**
     * Stores {@code entity} under its identifier. An existing record with the same identifier is
     * replaced in place, keeping its position in the rolls.
     *
     * @throws NullPointerException     if {@code entity} is {@code null}
     * @throws IllegalArgumentException if {@code idOf} returns {@code null}
     */
    @Override
    public synchronized T save(T entity) {
        Objects.requireNonNull(entity, "entity");
        ID id = idOf(entity);
        if (id == null) {
            throw new IllegalArgumentException("idOf returned null for entity "
                    + entity.getClass().getName() + ": " + entity);
        }
        entries.put(id, entity);
        return entity;
    }

    @Override
    public synchronized Optional<T> findById(ID id) {
        Objects.requireNonNull(id, "id");
        return Optional.ofNullable(entries.get(id));
    }

    @Override
    public synchronized List<T> findAll() {
        return List.copyOf(entries.values());
    }

    @Override
    public synchronized boolean deleteById(ID id) {
        Objects.requireNonNull(id, "id");
        return entries.remove(id) != null;
    }

    @Override
    public synchronized boolean existsById(ID id) {
        Objects.requireNonNull(id, "id");
        return entries.containsKey(id);
    }

    @Override
    public synchronized long count() {
        return entries.size();
    }

    @Override
    public synchronized void clear() {
        entries.clear();
    }
}
