package app.flowcue.security;

import java.util.Optional;

/**
 * Storage for credentials such as OAuth refresh tokens. Implementations must never write secrets
 * in plaintext. Keys are short identifiers like {@code "spotify.refresh"}.
 */
public interface SecretStore {
    void put(String key, String secret);

    Optional<String> get(String key);

    void delete(String key);

    /** Removes every secret this store holds for FlowCue. */
    void clear();

    /** True if secrets survive an application restart. */
    boolean isPersistent();

    /** Human readable description shown in Settings, e.g. "Windows DPAPI (current user)". */
    String description();

    static void validateKey(String key) {
        if (key == null || !key.matches("[a-z0-9][a-z0-9._-]{0,63}")) {
            throw new IllegalArgumentException("Invalid secret key");
        }
    }
}
