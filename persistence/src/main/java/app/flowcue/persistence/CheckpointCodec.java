package app.flowcue.persistence;

import app.flowcue.core.focus.ActiveCheckpoint;
import app.flowcue.core.focus.FocusState;
import app.flowcue.core.focus.PomodoroSettings;
import app.flowcue.core.focus.SessionConfig;
import app.flowcue.core.focus.SessionMode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.time.Duration;
import java.time.Instant;

/** Explicit JSON encoding for checkpoints and session configs (no reflection on core records). */
final class CheckpointCodec {
    private static final ObjectMapper JSON = new ObjectMapper();

    private CheckpointCodec() {
    }

    static String encode(ActiveCheckpoint cp) {
        ObjectNode n = JSON.createObjectNode();
        n.put("v", 1);
        n.put("sessionId", cp.sessionId());
        n.put("state", cp.state().name());
        n.set("config", encodeConfig(cp.config()));
        n.put("startedAt", cp.startedAt().toEpochMilli());
        n.put("focusMillis", cp.focusMillis());
        n.put("breakMillis", cp.breakMillis());
        n.put("breakCount", cp.breakCount());
        n.put("currentBreakMillis", cp.currentBreakMillis());
        if (cp.breakPlannedMillis() != null) {
            n.put("breakPlannedMillis", cp.breakPlannedMillis());
        }
        n.put("completedBlocks", cp.completedBlocks());
        n.put("blockStartFocusMillis", cp.blockStartFocusMillis());
        n.put("savedAt", cp.savedAt().toEpochMilli());
        return n.toString();
    }

    static ActiveCheckpoint decode(String json) {
        try {
            JsonNode n = JSON.readTree(json);
            return new ActiveCheckpoint(
                    n.get("sessionId").asLong(),
                    FocusState.valueOf(n.get("state").asText()),
                    decodeConfig(n.get("config")),
                    Instant.ofEpochMilli(n.get("startedAt").asLong()),
                    nonNeg(n.get("focusMillis").asLong()),
                    nonNeg(n.get("breakMillis").asLong()),
                    Math.max(0, n.path("breakCount").asInt()),
                    nonNeg(n.path("currentBreakMillis").asLong()),
                    n.hasNonNull("breakPlannedMillis") ? nonNeg(n.get("breakPlannedMillis").asLong()) : null,
                    Math.max(0, n.path("completedBlocks").asInt()),
                    nonNeg(n.path("blockStartFocusMillis").asLong()),
                    Instant.ofEpochMilli(n.get("savedAt").asLong()));
        } catch (Exception e) {
            throw new DatabaseException("Unreadable session checkpoint", e);
        }
    }

    private static long nonNeg(long v) {
        return Math.max(0, v);
    }

    static ObjectNode encodeConfig(SessionConfig c) {
        ObjectNode n = JSON.createObjectNode();
        if (c == null) {
            return n;
        }
        n.put("mode", c.mode().name());
        if (c.focusTarget() != null) {
            n.put("focusTargetMs", c.focusTarget().toMillis());
        }
        if (c.pomodoro() != null) {
            PomodoroSettings p = c.pomodoro();
            ObjectNode pn = n.putObject("pomodoro");
            pn.put("focusMs", p.focus().toMillis());
            pn.put("shortMs", p.shortBreak().toMillis());
            pn.put("longMs", p.longBreak().toMillis());
            pn.put("blocks", p.blocksBeforeLongBreak());
            pn.put("autoBreaks", p.autoStartBreaks());
        }
        if (c.defaultBreak() != null) {
            n.put("defaultBreakMs", c.defaultBreak().toMillis());
        }
        n.put("autoResume", c.autoResumeAfterBreak());
        putNullable(n, "profileId", c.profileId());
        putNullable(n, "taskId", c.taskId());
        putNullable(n, "projectId", c.projectId());
        if (c.intention() != null) {
            n.put("intention", c.intention());
        }
        return n;
    }

    static SessionConfig decodeConfig(JsonNode n) {
        if (n == null || !n.has("mode")) {
            return SessionConfig.openEnded();
        }
        PomodoroSettings p = null;
        if (n.has("pomodoro")) {
            JsonNode pn = n.get("pomodoro");
            p = new PomodoroSettings(Duration.ofMillis(pn.get("focusMs").asLong()),
                    Duration.ofMillis(pn.get("shortMs").asLong()), Duration.ofMillis(pn.get("longMs").asLong()),
                    pn.get("blocks").asInt(), pn.get("autoBreaks").asBoolean());
        }
        return new SessionConfig(SessionMode.valueOf(n.get("mode").asText()),
                n.has("focusTargetMs") ? Duration.ofMillis(n.get("focusTargetMs").asLong()) : null,
                p,
                n.has("defaultBreakMs") ? Duration.ofMillis(n.get("defaultBreakMs").asLong()) : null,
                n.path("autoResume").asBoolean(false),
                n.hasNonNull("profileId") ? n.get("profileId").asLong() : null,
                n.hasNonNull("taskId") ? n.get("taskId").asLong() : null,
                n.hasNonNull("projectId") ? n.get("projectId").asLong() : null,
                n.hasNonNull("intention") ? n.get("intention").asText() : null);
    }

    private static void putNullable(ObjectNode n, String k, Long v) {
        if (v != null) {
            n.put(k, v);
        }
    }
}
