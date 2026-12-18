package app.flowcue.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SecurityTest {

    @Test
    void pkceMatchesRfc7636AppendixB() {
        // Test vector from RFC 7636 Appendix B
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
                Pkce.challengeFor("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"));
    }

    @Test
    void pkceGeneratesValidUniquePairs() {
        Pkce.Pair a = Pkce.generate();
        Pkce.Pair b = Pkce.generate();
        assertNotEquals(a.verifier(), b.verifier());
        assertTrue(a.verifier().length() >= 43 && a.verifier().length() <= 128);
        assertEquals(Pkce.challengeFor(a.verifier()), a.challenge());
        assertThrows(IllegalArgumentException.class, () -> Pkce.challengeFor("short"));
    }

    @Test
    void stateComparison() {
        String s = Pkce.newState();
        assertTrue(Pkce.stateMatches(s, s));
        assertFalse(Pkce.stateMatches(s, s + "x"));
        assertFalse(Pkce.stateMatches(s, null));
    }

    @Test
    void redactsTokens() {
        String r = Redaction.redact("Authorization: Bearer abc.DEF-123 and refresh_token=xyz&code=999 {\"access_token\":\"tok\"}");
        assertFalse(r.contains("abc.DEF-123"));
        assertFalse(r.contains("xyz"));
        assertFalse(r.contains("999"));
        assertFalse(r.contains("\"tok\""));
    }

    @Test
    void memoryStore() {
        MemorySecretStore m = new MemorySecretStore();
        m.put("spotify.refresh", "r1");
        assertEquals("r1", m.get("spotify.refresh").orElseThrow());
        m.delete("spotify.refresh");
        assertTrue(m.get("spotify.refresh").isEmpty());
        assertFalse(m.isPersistent());
        assertThrows(IllegalArgumentException.class, () -> m.put("../evil", "x"));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void dpapiStoreEncryptsAtRest(@TempDir Path dir) throws Exception {
        DpapiSecretStore s = new DpapiSecretStore(dir);
        String secret = "refresh-token-value-0123456789";
        s.put("spotify.refresh", secret);
        byte[] onDisk = Files.readAllBytes(dir.resolve("spotify.refresh.bin"));
        assertFalse(new String(onDisk, StandardCharsets.ISO_8859_1).contains(secret), "no plaintext on disk");
        assertEquals(secret, s.get("spotify.refresh").orElseThrow());
        assertEquals(secret, new DpapiSecretStore(dir).get("spotify.refresh").orElseThrow(), "survives restart");
        s.clear();
        assertTrue(s.get("spotify.refresh").isEmpty());
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void dpapiTamperedFileIsTreatedAsSignedOut(@TempDir Path dir) throws Exception {
        DpapiSecretStore s = new DpapiSecretStore(dir);
        s.put("spotify.refresh", "value");
        Files.write(dir.resolve("spotify.refresh.bin"), new byte[]{1, 2, 3, 4});
        assertTrue(s.get("spotify.refresh").isEmpty());
        assertFalse(Files.exists(dir.resolve("spotify.refresh.bin")));
    }
}
