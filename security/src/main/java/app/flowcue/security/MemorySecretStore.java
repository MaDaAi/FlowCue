package app.flowcue.security;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Session-only store, used where no supported OS credential storage is available. Users must sign
 * in again after each restart; FlowCue tells them so instead of silently writing plaintext.
 */
public final class MemorySecretStore implements SecretStore {
    private final ConcurrentHashMap<String, String> map = new ConcurrentHashMap<>();

    @Override
    public void put(String key, String secret) {
        SecretStore.validateKey(key);
        map.put(key, secret);
    }

    @Override
    public Optional<String> get(String key) {
        SecretStore.validateKey(key);
        return Optional.ofNullable(map.get(key));
    }

    @Override
    public void delete(String key) {
        SecretStore.validateKey(key);
        map.remove(key);
    }

    @Override
    public void clear() {
        map.clear();
    }

    @Override
    public boolean isPersistent() {
        return false;
    }

    @Override
    public String description() {
        return "Session only (not saved on this platform)";
    }
}
