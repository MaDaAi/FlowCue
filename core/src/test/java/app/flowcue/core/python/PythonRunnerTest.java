package app.flowcue.core.python;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Integration tests of the Java-Python contract. Skipped where no Python 3.12+ is installed. */
class PythonRunnerTest {
    static final Path TOOLS = Path.of("..", "python").toAbsolutePath().normalize();

    Optional<PythonRunner> runner() {
        return PythonRunner.discover(TOOLS);
    }

    @Test
    void missingToolsFolderMeansNoRunner(@TempDir Path dir) {
        assertTrue(PythonRunner.discover(dir).isEmpty());
        assertTrue(PythonRunner.discover(null).isEmpty());
    }

    @Test
    void pingRoundTrip() {
        Optional<PythonRunner> r = runner();
        assumeTrue(r.isPresent(), "Python 3.12+ not installed");
        PythonRunner.Result res = r.get().run("ping", null, Duration.ofSeconds(20));
        assertTrue(res.ok(), res.error());
        assertEquals("0.1.0", res.result().get("version").asText());
    }

    @Test
    void disallowedCommandNeverStartsAProcess() {
        PythonRunner fake = new PythonRunner(java.util.List.of("definitely-not-a-binary"), TOOLS.resolve("run_flowcue_tools.py"));
        PythonRunner.Result res = fake.run("os.system", null, Duration.ofSeconds(1));
        assertFalse(res.ok());
        assertEquals("command not allowed", res.error());
    }

    @Test
    void missingInterpreterFailsCleanly() {
        PythonRunner fake = new PythonRunner(java.util.List.of("definitely-not-a-binary"), TOOLS.resolve("run_flowcue_tools.py"));
        assertFalse(fake.run("ping", null, Duration.ofSeconds(1)).ok());
    }

    @Test
    void badInputIsReportedNotThrown() throws Exception {
        Optional<PythonRunner> r = runner();
        assumeTrue(r.isPresent(), "Python 3.12+ not installed");
        var input = new ObjectMapper().readTree("{\"sessions\":[{\"startedAt\":\"oops\"}]}");
        PythonRunner.Result res = r.get().run("insights", input, Duration.ofSeconds(20));
        assertFalse(res.ok());
        assertTrue(res.error().startsWith("invalid input"));
    }

    @Test
    void timeoutKillsProcess(@TempDir Path dir) throws Exception {
        Optional<PythonRunner> r = runner();
        assumeTrue(r.isPresent(), "Python 3.12+ not installed");
        Path script = dir.resolve("run_flowcue_tools.py");
        Files.writeString(script, "import time\ntime.sleep(30)\n");
        PythonRunner slow = new PythonRunner(java.util.List.of(r.get().describe().split(" ")), script);
        long t0 = System.nanoTime();
        PythonRunner.Result res = slow.run("ping", null, Duration.ofMillis(1500));
        assertFalse(res.ok());
        assertEquals("timed out", res.error());
        assertTrue(Duration.ofNanos(System.nanoTime() - t0).toSeconds() < 10);
    }
}
