package app.flowcue.security;

import java.nio.file.Path;

public final class SecretStores {
    private SecretStores() {
    }

    /**
     * Best available store for this OS. macOS Keychain and Linux Secret Service are not yet
     * implemented, so those platforms get a session-only store (never plaintext on disk).
     */
    public static SecretStore platformDefault(Path dataDir) {
        if (DpapiSecretStore.isSupported()) {
            return new DpapiSecretStore(dataDir.resolve("secrets"));
        }
        return new MemorySecretStore();
    }
}
