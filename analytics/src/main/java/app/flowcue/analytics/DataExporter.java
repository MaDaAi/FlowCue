package app.flowcue.analytics;

import app.flowcue.core.focus.BreakRecord;
import app.flowcue.core.focus.SessionRecord;
import app.flowcue.core.model.DistractionRule;
import app.flowcue.core.model.FocusProfile;
import app.flowcue.core.model.Project;
import app.flowcue.core.model.RuleKind;
import app.flowcue.core.model.TaskItem;
import app.flowcue.persistence.DataStore;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Exports the user's own data. Never includes credentials (they are not in the database). */
public final class DataExporter {
    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private final DataStore store;
    private final ZoneId zone;

    public DataExporter(DataStore store, ZoneId zone) {
        this.store = store;
        this.zone = zone;
    }

    /** Session history as CSV (RFC 4180, UTF-8, formula-injection safe). */
    public void exportSessionsCsv(Path file) throws IOException {
        Map<Long, String> projects = store.projects.all(true).stream().collect(Collectors.toMap(Project::id, Project::name));
        Map<Long, String> tasks = store.tasks.all(true).stream().collect(Collectors.toMap(TaskItem::id, TaskItem::title));
        Map<Long, String> profiles = store.profiles.all().stream().collect(Collectors.toMap(FocusProfile::id, FocusProfile::name));
        try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            w.write("id,started_local,ended_local,focus_minutes,break_minutes,breaks,mode,status,project,task,profile,intention\r\n");
            for (SessionRecord s : store.sessions.all()) {
                List<String> row = List.of(String.valueOf(s.id()),
                        s.startedAt().atZone(zone).toLocalDateTime().toString(),
                        s.endedAt().atZone(zone).toLocalDateTime().toString(),
                        String.format(java.util.Locale.ROOT, "%.2f", s.focusMillis() / 60000.0),
                        String.format(java.util.Locale.ROOT, "%.2f", s.breakMillis() / 60000.0),
                        String.valueOf(s.breakCount()), s.mode().name(), s.status().name(),
                        nz(s.projectId() == null ? null : projects.get(s.projectId())),
                        nz(s.taskId() == null ? null : tasks.get(s.taskId())),
                        nz(s.profileId() == null ? null : profiles.get(s.profileId())),
                        nz(s.intention()));
                w.write(row.stream().map(DataExporter::csv).collect(Collectors.joining(",")));
                w.write("\r\n");
            }
        }
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    static String csv(String v) {
        String s = v;
        // Spreadsheet formula injection: neutralize leading = + - @ (and tab/CR) in text cells.
        if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0 && !s.matches("-?\\d+(\\.\\d+)?")) {
            s = "'" + s;
        }
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r") || s.startsWith("'")) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    /** Everything FlowCue stores locally, as one JSON document. */
    public void exportAllJson(Path file) throws IOException {
        ObjectNode root = JSON.createObjectNode();
        root.put("format", "flowcue-export");
        root.put("version", 1);
        root.put("exportedAt", Instant.now().toString());
        root.put("timeZone", zone.getId());
        root.set("sessions", JSON.valueToTree(store.sessions.all().stream().map(DataExporter::session).toList()));
        root.set("breaks", JSON.valueToTree(store.sessions.allBreaks().stream().map(DataExporter::brk).toList()));
        root.set("projects", JSON.valueToTree(store.projects.all(true).stream().map(p -> Map.of(
                "id", p.id(), "name", p.name(), "color", nz(p.color()), "description", nz(p.description()),
                "archived", p.archived())).toList()));
        root.set("tasks", JSON.valueToTree(store.tasks.all(true).stream().map(DataExporter::task).toList()));
        root.set("profiles", JSON.valueToTree(store.profiles.all().stream().map(p -> Map.of("id", p.id(), "name", p.name(),
                "mode", p.mode().name(), "focusMinutes", p.focusMinutes(), "breakMinutes", p.breakMinutes(),
                "breakMusic", p.breakMusic().name(), "restriction", p.restriction().name())).toList()));
        root.set("distractionRules", rulesNode(store.rules.all()));
        root.set("goals", JSON.valueToTree(store.goals.all().stream().map(g -> Map.of("type", g.type().name(),
                "target", g.target(), "enabled", g.enabled())).toList()));
        JSON.writeValue(file.toFile(), root);
    }

    private static Map<String, Object> session(SessionRecord s) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("id", s.id());
        m.put("startedAt", s.startedAt().toEpochMilli());
        m.put("endedAt", s.endedAt().toEpochMilli());
        m.put("focusMillis", s.focusMillis());
        m.put("breakMillis", s.breakMillis());
        m.put("breakCount", s.breakCount());
        m.put("mode", s.mode().name());
        m.put("status", s.status().name());
        m.put("projectId", s.projectId());
        m.put("taskId", s.taskId());
        m.put("profileId", s.profileId());
        m.put("intention", s.intention());
        return m;
    }

    private static Map<String, Object> brk(BreakRecord b) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("sessionId", b.sessionId());
        m.put("startedAt", b.startedAt().toEpochMilli());
        m.put("actualMillis", b.actualMillis());
        m.put("plannedMillis", b.plannedMillis());
        return m;
    }

    private static Map<String, Object> task(TaskItem t) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("id", t.id());
        m.put("title", t.title());
        m.put("notes", t.notes());
        m.put("priority", t.priority().name());
        m.put("dueDate", t.dueDate() == null ? null : t.dueDate().toString());
        m.put("estimateMinutes", t.estimateMinutes());
        m.put("projectId", t.projectId());
        m.put("completed", t.completed());
        m.put("focusMillis", t.focusMillis());
        return m;
    }

    // ------------------------------------------------------------------ rules import/export

    static ArrayNode rulesNode(List<DistractionRule> rules) {
        ArrayNode arr = JSON.createArrayNode();
        for (DistractionRule r : rules) {
            ObjectNode n = arr.addObject();
            n.put("kind", r.kind().name());
            n.put("pattern", r.pattern());
            if (r.label() != null) {
                n.put("label", r.label());
            }
            n.put("allow", r.allow());
            n.put("enabled", r.enabled());
        }
        return arr;
    }

    public void exportRules(Path file) throws IOException {
        ObjectNode root = JSON.createObjectNode();
        root.put("format", "flowcue-rules");
        root.put("version", 1);
        root.set("rules", rulesNode(store.rules.all()));
        JSON.writeValue(file.toFile(), root);
    }

    /** Parses a rules file; invalid entries are rejected as a whole so nothing is half-imported. */
    public static List<DistractionRule> parseRules(Path file) throws IOException {
        if (Files.size(file) > 1_000_000) {
            throw new IOException("Rules file is too large");
        }
        JsonNode root = JSON.readTree(file.toFile());
        if (!"flowcue-rules".equals(root.path("format").asText())) {
            throw new IOException("Not a FlowCue rules file");
        }
        List<DistractionRule> out = new ArrayList<>();
        for (JsonNode n : root.path("rules")) {
            try {
                out.add(new DistractionRule(0, RuleKind.valueOf(n.path("kind").asText()), n.path("pattern").asText(),
                        n.path("label").asText(null), n.path("allow").asBoolean(false), n.path("enabled").asBoolean(true),
                        null));
            } catch (IllegalArgumentException e) {
                throw new IOException("Invalid rule in file: " + e.getMessage());
            }
            if (out.size() > 1000) {
                throw new IOException("Too many rules");
            }
        }
        return out;
    }

    /** Sessions in the JSON shape the Python report/insights tools expect. */
    public JsonNode pythonPayload(List<SessionRecord> sessions, String title) {
        Map<Long, String> projects = store.projects.all(true).stream().collect(Collectors.toMap(Project::id, Project::name));
        Map<Long, String> tasks = store.tasks.all(true).stream().collect(Collectors.toMap(TaskItem::id, TaskItem::title));
        ObjectNode root = JSON.createObjectNode();
        root.put("zone", zone.getId());
        root.put("title", title);
        ArrayNode arr = root.putArray("sessions");
        for (SessionRecord s : sessions) {
            ObjectNode n = arr.addObject();
            n.put("startedAt", s.startedAt().toEpochMilli());
            n.put("startedLocal", s.startedAt().atZone(zone).toLocalDateTime().toString());
            n.put("focusMillis", s.focusMillis());
            n.put("breakMillis", s.breakMillis());
            n.put("status", s.status().name());
            if (s.projectId() != null && projects.containsKey(s.projectId())) {
                n.put("project", projects.get(s.projectId()));
            }
            if (s.taskId() != null && tasks.containsKey(s.taskId())) {
                n.put("task", tasks.get(s.taskId()));
            }
        }
        return root;
    }
}
