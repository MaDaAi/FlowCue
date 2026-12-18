package app.flowcue.core.python;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Runs the optional Python utilities as short-lived subprocesses.
 *
 * <p>Contract (see docs/ARCHITECTURE.md): {@code python -E -X utf8 run_flowcue_tools.py <command>},
 * one JSON object on stdin, one JSON object on stdout:
 * {@code {"ok": true, "result": ...}} or {@code {"ok": false, "error": "..."}}.
 *
 * <p>Safety: only commands in {@link #ALLOWED} can run; arguments travel as JSON on stdin, never
 * on the command line or through a shell; output is size-capped; every call has a timeout after
 * which the process tree is killed. Failure never affects the rest of the app: callers get an
 * {@link Result} with {@code ok=false}.
 */
public final class PythonRunner {
    private static final Logger LOG = Logger.getLogger(PythonRunner.class.getName());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_OUTPUT = 4 * 1024 * 1024;

    public static final Set<String> ALLOWED = Set.of("ping", "report", "insights", "media.sessions",
            "media.state", "media.command");

    public record Result(boolean ok, JsonNode result, String error) {
        static Result fail(String error) {
            return new Result(false, null, error);
        }
    }

    private final List<String> interpreter;
    private final Path script;

    PythonRunner(List<String> interpreter, Path script) {
        this.interpreter = List.copyOf(interpreter);
        this.script = script;
    }

    /**
     * Locates the tools script and a Python 3.12+ interpreter. Order: bundled runtime under the
     * app folder, then {@code py -3}, {@code python3}, {@code python} on PATH.
     */
    public static Optional<PythonRunner> discover(Path toolsDir) {
        if (toolsDir == null) {
            return Optional.empty();
        }
        Path script = toolsDir.resolve("run_flowcue_tools.py");
        if (!Files.isRegularFile(script)) {
            return Optional.empty();
        }
        List<List<String>> candidates = new ArrayList<>();
        Path bundled = toolsDir.resolve("runtime").resolve(isWindows() ? "python.exe" : "bin/python3");
        if (Files.isExecutable(bundled)) {
            candidates.add(List.of(bundled.toString()));
        }
        if (isWindows()) {
            candidates.add(List.of("py", "-3"));
        }
        candidates.add(List.of("python3"));
        candidates.add(List.of("python"));
        for (List<String> c : candidates) {
            if (versionOk(c)) {
                return Optional.of(new PythonRunner(c, script));
            }
        }
        return Optional.empty();
    }

    private static boolean versionOk(List<String> cmd) {
        List<String> full = new ArrayList<>(cmd);
        full.add("-c");
        full.add("import sys;print(sys.version_info[0]*100+sys.version_info[1])");
        try {
            Process p = new ProcessBuilder(full).redirectErrorStream(true).start();
            p.getOutputStream().close();
            if (!p.waitFor(5, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return false;
            }
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
            return p.exitValue() == 0 && Integer.parseInt(out) >= 312;
        } catch (IOException | NumberFormatException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().startsWith("windows");
    }

    public String describe() {
        return String.join(" ", interpreter);
    }

    public Result run(String command, JsonNode input, Duration timeout) {
        if (!ALLOWED.contains(command)) {
            return Result.fail("command not allowed");
        }
        List<String> cmd = new ArrayList<>(interpreter);
        cmd.add("-E");
        cmd.add("-X");
        cmd.add("utf8");
        cmd.add(script.toString());
        cmd.add(command);
        Process p;
        try {
            ProcessBuilder pb = new ProcessBuilder(cmd).directory(script.getParent().toFile());
            pb.environment().keySet().removeIf(k -> k.toUpperCase().startsWith("PYTHON"));
            pb.redirectError(ProcessBuilder.Redirect.DISCARD);
            p = pb.start();
        } catch (IOException e) {
            return Result.fail("Python could not be started");
        }
        try {
            CompletableFuture<byte[]> out = CompletableFuture.supplyAsync(() -> readCapped(p.getInputStream()));
            try (OutputStream in = p.getOutputStream()) {
                in.write(JSON.writeValueAsBytes(input == null ? JSON.createObjectNode() : input));
            }
            if (!p.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                p.descendants().forEach(ProcessHandle::destroyForcibly);
                p.destroyForcibly();
                return Result.fail("timed out");
            }
            byte[] bytes = out.get(2, TimeUnit.SECONDS);
            if (bytes == null) {
                return Result.fail("output too large");
            }
            JsonNode n = JSON.readTree(bytes);
            if (n == null || !n.isObject() || !n.has("ok")) {
                return Result.fail("invalid response");
            }
            if (!n.get("ok").asBoolean()) {
                return Result.fail(n.path("error").asText("failed"));
            }
            return new Result(true, n.get("result"), null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            p.destroyForcibly();
            return Result.fail("interrupted");
        } catch (Exception e) {
            LOG.log(Level.FINE, "Python call failed", e);
            p.destroyForcibly();
            return Result.fail("Python utility failed");
        }
    }

    private static byte[] readCapped(InputStream in) {
        try (in) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = in.read(chunk)) > 0) {
                if (buf.size() + n > MAX_OUTPUT) {
                    return null;
                }
                buf.write(chunk, 0, n);
            }
            return buf.toByteArray();
        } catch (IOException e) {
            return new byte[0];
        }
    }
}
