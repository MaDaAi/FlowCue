package app.flowcue.security;

import com.sun.jna.platform.win32.Crypt32Util;
import com.sun.jna.platform.win32.WinCrypt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Windows secret store backed by DPAPI ({@code CryptProtectData}) in current-user scope.
 * Each secret is encrypted with the user's Windows credentials plus application entropy and
 * written to its own file under the FlowCue data folder. Only the same Windows user on the same
 * machine can decrypt it. Files are never readable as plaintext.
 */
public final class DpapiSecretStore implements SecretStore {
    private static final Logger LOG = Logger.getLogger(DpapiSecretStore.class.getName());
    private static final byte[] ENTROPY = "FlowCue/secret-store/v1".getBytes(StandardCharsets.UTF_8);

    private final Path dir;

    public DpapiSecretStore(Path dir) {
        this.dir = dir;
    }

    public static boolean isSupported() {
        return System.getProperty("os.name", "").toLowerCase().startsWith("windows");
    }

    private Path fileFor(String key) {
        SecretStore.validateKey(key);
        return dir.resolve(key + ".bin");
    }

    @Override
    public void put(String key, String secret) {
        Path f = fileFor(key);
        try {
            Files.createDirectories(dir);
            byte[] enc = Crypt32Util.cryptProtectData(secret.getBytes(StandardCharsets.UTF_8), ENTROPY,
                    WinCrypt.CRYPTPROTECT_UI_FORBIDDEN, "FlowCue", null);
            Path tmp = Files.createTempFile(dir, key, ".tmp");
            Files.write(tmp, enc);
            try {
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException e) {
            throw new SecretStoreException("Could not save credential securely", e);
        }
    }

    @Override
    public Optional<String> get(String key) {
        Path f = fileFor(key);
        if (!Files.exists(f)) {
            return Optional.empty();
        }
        try {
            byte[] dec = Crypt32Util.cryptUnprotectData(Files.readAllBytes(f), ENTROPY,
                    WinCrypt.CRYPTPROTECT_UI_FORBIDDEN, null);
            return Optional.of(new String(dec, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            // Wrong user, profile migrated, or tampered file: treat as signed out.
            LOG.log(Level.WARNING, "Stored credential could not be decrypted; removing it");
            delete(key);
            return Optional.empty();
        }
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(fileFor(key));
        } catch (IOException e) {
            throw new SecretStoreException("Could not delete credential", e);
        }
    }

    @Override
    public void clear() {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (var files = Files.list(dir)) {
            for (Path p : files.filter(p -> p.getFileName().toString().endsWith(".bin")).toList()) {
                Files.deleteIfExists(p);
            }
        } catch (IOException e) {
            throw new SecretStoreException("Could not clear credentials", e);
        }
    }

    @Override
    public boolean isPersistent() {
        return true;
    }

    @Override
    public String description() {
        return "Windows DPAPI, encrypted for your Windows account";
    }
}
