package dev.realmframework.guilds;

import java.util.List;
import java.util.Optional;

/**
 * Royal Archives — the realm's repository abstraction: a place to keep, seek out and strike from
 * the rolls the records of a kingdom.
 *
 * <p>An archive is keyed by an identifier of type {@code ID} and holds entities of type
 * {@code T}. Implementations must be safe for concurrent use.
 *
 * @param <T>  the archived record type
 * @param <ID> the identifier type
 */
public interface RoyalArchive<T, ID> {

    /**
     * Stores {@code entity} in the archive, replacing any record already filed under the same
     * identifier, and returns the stored entity.
     */
    T save(T entity);

    /**
     * Looks up the record filed under {@code id}, if any.
     */
    Optional<T> findById(ID id);

    /**
     * Returns every record in the archive as an immutable snapshot.
     */
    List<T> findAll();

    /**
     * Strikes the record filed under {@code id} from the rolls.
     *
     * @return {@code true} if a record was removed, {@code false} if none was filed under {@code id}
     */
    boolean deleteById(ID id);

    /**
     * Returns {@code true} if a record is filed under {@code id}.
     */
    boolean existsById(ID id);

    /**
     * Returns the number of records in the archive.
     */
    long count();

    /**
     * Strikes every record from the archive.
     */
    void clear();
}
