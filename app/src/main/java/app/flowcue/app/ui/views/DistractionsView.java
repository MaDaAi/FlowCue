package app.flowcue.app.ui.views;

import app.flowcue.analytics.DataExporter;
import app.flowcue.app.AppContext;
import app.flowcue.app.ui.Forms;
import app.flowcue.app.ui.Ui;
import app.flowcue.app.ui.View;
import app.flowcue.core.model.DistractionRule;
import app.flowcue.core.model.FocusProfile;
import app.flowcue.core.model.RestrictionLevel;
import app.flowcue.core.model.RuleKind;
import app.flowcue.platform.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.scene.Node;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.util.List;

public final class DistractionsView implements View {
    private static final String[][] SUGGESTIONS = {
            {"APP", "discord.exe", "Discord"}, {"APP", "steam.exe", "Steam"}, {"APP", "epicgameslauncher.exe", "Epic Games"},
            {"APP", "whatsapp.exe", "WhatsApp"}, {"APP", "telegram.exe", "Telegram"},
            {"WEBSITE", "youtube shorts", "YouTube Shorts"}, {"WEBSITE", "- youtube", "YouTube"},
            {"WEBSITE", "instagram", "Instagram"}, {"WEBSITE", "tiktok", "TikTok"}, {"WEBSITE", "reddit", "Reddit"},
            {"WEBSITE", "facebook", "Facebook"}, {"WEBSITE", "/ x", "X"}, {"WEBSITE", "netflix", "Netflix"},
            {"WEBSITE", "twitch", "Twitch"}};

    private final AppContext ctx;
    private final VBox root = new VBox(16);
    private final TableView<DistractionRule> table = new TableView<>();
    private List<FocusProfile> profiles = List.of();

    public DistractionsView(AppContext ctx) {
        this.ctx = ctx;
        build();
    }

    @Override
    public String title() {
        return "Distractions";
    }

    @Override
    public Node node() {
        return Ui.page(root);
    }

    @Override
    public void onShow() {
        reload();
    }

    private void build() {
        root.getChildren().addAll(Ui.label("Distractions", "h1"),
                Ui.label("Optional. You decide what counts as a distraction. Nothing is restricted during breaks or "
                        + "outside a focus session, and nothing is ever closed or uninstalled.", "muted"),
                levelCard(), rulesCard());
    }

    private Node levelCard() {
        ToggleGroup g = new ToggleGroup();
        VBox box = new VBox(10);
        for (RestrictionLevel l : RestrictionLevel.values()) {
            RadioButton rb = new RadioButton(l.toString());
            rb.setToggleGroup(g);
            rb.setSelected(ctx.settings().restrictionLevel == l);
            rb.setOnAction(e -> choose(l, g));
            box.getChildren().addAll(rb, Ui.label(l.description(), "caption"));
        }
        CheckBox titles = new CheckBox("Match websites by browser window title");
        titles.setSelected(ctx.settings().matchBrowserTitles);
        titles.setOnAction(e -> ctx.updateSettings(s -> s.matchBrowserTitles = titles.isSelected()));
        boolean supported = ctx.platform.supports(Platform.Feature.FOREGROUND_APP);
        VBox card = Ui.card(Ui.label("Focus level", "h3"), box, titles,
                Ui.label("Website matching compares the title of the browser window in front (for example \"YouTube Shorts\") "
                        + "with your list, in memory only. FlowCue never reads page contents, history or messages, and never "
                        + "stores titles. Precise per-page blocking would need a browser extension, which isn't available yet.",
                        "caption"),
                Ui.label(supported ? "Emergency exit: \"Pause restrictions\" on the Focus screen, Take a Break, or End Session "
                        + "all lift restrictions immediately." : "App detection isn't supported on this platform yet; "
                        + "levels 2 and 3 will act like level 1.", "caption"));
        return card;
    }

    private void choose(RestrictionLevel l, ToggleGroup g) {
        if (l == RestrictionLevel.STRICT && !ctx.settings().strictModeAcknowledged) {
            boolean ok = Ui.confirm(root.getScene().getWindow(), "Turn on strict focus?",
                    "During focus sessions, FlowCue will minimize apps on your list whenever they come to the front, and remind "
                            + "you about listed websites. It never closes apps, so you won't lose work. Taking a break, ending "
                            + "the session or \"Pause restrictions\" stops it at once, and it stops by itself if FlowCue quits.",
                    "Turn on");
            if (!ok) {
                g.getToggles().stream().filter(t -> ((RadioButton) t).getText().equals(ctx.settings().restrictionLevel.toString()))
                        .findFirst().ifPresent(t -> t.setSelected(true));
                return;
            }
            ctx.updateSettings(s -> s.strictModeAcknowledged = true);
        }
        ctx.updateSettings(s -> s.restrictionLevel = l);
    }

    private Node rulesCard() {
        TableColumn<DistractionRule, String> kind = col("Type", r -> r.kind().toString(), 150);
        TableColumn<DistractionRule, String> name = col("Name", DistractionRule::displayName, 160);
        TableColumn<DistractionRule, String> pat = col("Matches", DistractionRule::pattern, 180);
        TableColumn<DistractionRule, String> list = col("List", r -> r.allow() ? "Allow" : "Block", 70);
        TableColumn<DistractionRule, String> prof = col("Profile", r -> r.profileId() == null ? "All"
                : profiles.stream().filter(p -> p.id() == r.profileId()).map(FocusProfile::name).findFirst().orElse("?"), 110);
        TableColumn<DistractionRule, String> on = col("On", r -> r.enabled() ? "Yes" : "No", 50);
        table.getColumns().setAll(List.of(kind, name, pat, list, prof, on));
        table.setPrefHeight(300);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(Ui.label("Your list is empty. Add your own or pick from suggestions.", "muted"));

        ComboBox<String> suggest = new ComboBox<>();
        for (String[] s : SUGGESTIONS) {
            suggest.getItems().add(s[2] + " (" + (s[0].equals("APP") ? "app" : "website") + ")");
        }
        suggest.setPromptText("Add a suggestion...");
        suggest.setOnAction(e -> {
            int i = suggest.getSelectionModel().getSelectedIndex();
            if (i >= 0) {
                String[] s = SUGGESTIONS[i];
                save(new DistractionRule(0, RuleKind.valueOf(s[0]), s[1], s[2], false, true, null));
                javafx.application.Platform.runLater(() -> suggest.getSelectionModel().clearSelection());
            }
        });

        return Ui.card(Ui.label("Your lists", "h3"),
                Ui.row(8, Ui.button("Add rule", () -> edit(null), "primary"), Ui.button("Edit", () -> sel(this::edit), "ghost"),
                        Ui.button("Enable / disable", () -> sel(r -> save(new DistractionRule(r.id(), r.kind(), r.pattern(),
                                r.label(), r.allow(), !r.enabled(), r.profileId()))), "ghost"),
                        Ui.button("Delete", () -> sel(r -> Ui.then(ctx.async(() -> ctx.store.rules.delete(r.id())),
                                x -> reload(), err -> { })), "ghost", "danger"), suggest),
                table,
                Ui.row(8, Ui.button("Import...", this::importRules, "ghost"), Ui.button("Export...", this::exportRules, "ghost"),
                        Ui.label("Allow rules win over block rules (e.g. block \"- youtube\" but allow \"lecture\").", "caption")));
    }

    private static TableColumn<DistractionRule, String> col(String n, java.util.function.Function<DistractionRule, String> f, double w) {
        TableColumn<DistractionRule, String> c = new TableColumn<>(n);
        c.setCellValueFactory(cd -> new SimpleStringProperty(f.apply(cd.getValue())));
        c.setPrefWidth(w);
        return c;
    }

    private void sel(java.util.function.Consumer<DistractionRule> c) {
        DistractionRule r = table.getSelectionModel().getSelectedItem();
        if (r != null) {
            c.accept(r);
        }
    }

    private void reload() {
        Ui.then(ctx.async(() -> {
            profiles = ctx.store.profiles.all();
            return ctx.store.rules.all();
        }), table.getItems()::setAll, err -> { });
    }

    private void save(DistractionRule r) {
        Ui.then(ctx.async(() -> ctx.store.rules.save(r)), x -> reload(),
                err -> Ui.error(root.getScene().getWindow(), "Couldn't save the rule", err));
    }

    private void edit(DistractionRule e) {
        ComboBox<RuleKind> kind = new ComboBox<>();
        kind.getItems().setAll(RuleKind.values());
        kind.setValue(e == null ? RuleKind.APP : e.kind());
        TextField pattern = new TextField(e == null ? "" : e.pattern());
        pattern.setPromptText("discord.exe   or   youtube shorts");
        TextField label = new TextField(e == null || e.label() == null ? "" : e.label());
        CheckBox allow = new CheckBox("Allow list (exception)");
        allow.setSelected(e != null && e.allow());
        ComboBox<FocusProfile> profile = new ComboBox<>();
        profile.getItems().add(null);
        profile.getItems().addAll(profiles);
        profile.setPromptText("All profiles");
        if (e != null && e.profileId() != null) {
            profiles.stream().filter(p -> p.id() == e.profileId()).findFirst().ifPresent(profile::setValue);
        }
        new Forms().add("Type", kind).add("Matches", pattern).add("Display name", label).add("", allow).add("Profile", profile)
                .note("Apps match the program file name. Websites match text in the browser tab title.")
                .show(root.getScene().getWindow(), e == null ? "Add rule" : "Edit rule", "Save", () -> {
                    if (kind.getValue() == RuleKind.APP && app.flowcue.core.distraction.DistractionMatcher.isProtected(pattern.getText())) {
                        throw new IllegalArgumentException("That's a system app FlowCue never restricts.");
                    }
                    return new DistractionRule(e == null ? 0 : e.id(), kind.getValue(), pattern.getText(), label.getText(),
                            allow.isSelected(), e == null || e.enabled(), profile.getValue() == null ? null : profile.getValue().id());
                }).ifPresent(this::save);
    }

    private void exportRules() {
        FileChooser fc = new FileChooser();
        fc.setInitialFileName("flowcue-rules.json");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("JSON", "*.json"));
        File f = fc.showSaveDialog(root.getScene().getWindow());
        if (f != null) {
            Ui.then(ctx.async(() -> {
                try {
                    ctx.exporter.exportRules(f.toPath());
                    return f;
                } catch (java.io.IOException ex) {
                    throw new RuntimeException(ex.getMessage());
                }
            }), x -> Ui.info(root.getScene().getWindow(), "Exported", "Rules saved to " + f), err ->
                    Ui.error(root.getScene().getWindow(), "Export failed", err));
        }
    }

    private void importRules() {
        FileChooser fc = new FileChooser();
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("FlowCue rules", "*.json"));
        File f = fc.showOpenDialog(root.getScene().getWindow());
        if (f == null) {
            return;
        }
        Ui.then(ctx.async(() -> {
            try {
                return DataExporter.parseRules(f.toPath());
            } catch (java.io.IOException ex) {
                throw new RuntimeException(ex.getMessage());
            }
        }), rules -> {
            if (Ui.confirm(root.getScene().getWindow(), "Replace your rules?",
                    "Your current " + table.getItems().size() + " rule(s) will be replaced by " + rules.size()
                            + " rule(s) from the file. Profile-specific rules become rules for all profiles.", "Replace")) {
                Ui.then(ctx.async(() -> {
                    ctx.store.rules.replaceAll(rules);
                    return true;
                }), x -> reload(), err -> Ui.error(root.getScene().getWindow(), "Import failed", err));
            }
        }, err -> Ui.error(root.getScene().getWindow(), "Can't import that file", err));
    }
}
