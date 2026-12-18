package app.flowcue.app.ui.views;

import app.flowcue.app.AppContext;
import app.flowcue.app.service.MusicService;
import app.flowcue.app.ui.Forms;
import app.flowcue.app.ui.Ui;
import app.flowcue.app.ui.View;
import app.flowcue.core.focus.SessionMode;
import app.flowcue.core.model.BreakMusicBehavior;
import app.flowcue.core.model.FocusProfile;
import app.flowcue.core.model.PlaybackPreference;
import app.flowcue.core.model.Project;
import app.flowcue.core.model.RestrictionLevel;
import app.flowcue.music.MetadataSanitizer;
import javafx.scene.Node;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

import java.util.List;

public final class ProfilesView implements View {
    private final AppContext ctx;
    private final VBox root = new VBox(16);
    private final ListView<FocusProfile> list = new ListView<>();
    private List<Project> projects = List.of();

    public ProfilesView(AppContext ctx) {
        this.ctx = ctx;
        build();
    }

    @Override
    public String title() {
        return "Focus profiles";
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
        list.setPrefHeight(420);
        list.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(FocusProfile p, boolean empty) {
                super.updateItem(p, empty);
                if (empty || p == null) {
                    setGraphic(null);
                    return;
                }
                String detail = p.mode().label() + (p.mode() == SessionMode.OPEN_ENDED ? "" : " " + p.focusMinutes() + "m")
                        + " \u00B7 " + p.breakMinutes() + "m breaks \u00B7 " + p.breakMusic().toString().toLowerCase()
                        + " \u00B7 " + p.restriction().toString().replaceAll(" - .*", "")
                        + (p.playlistUri() != null ? " \u00B7 own playlist" : "");
                setGraphic(new VBox(2, Ui.label(p.name() + (p.isDefault() ? "  (default)" : ""), "h3"), Ui.label(detail, "caption")));
                setAccessibleText(p.name());
            }
        });
        list.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                sel(this::edit);
            }
        });
        root.getChildren().addAll(Ui.label("Focus profiles", "h1"),
                Ui.label("Reusable setups for different kinds of work. Quick Lock In always uses your last profile.", "muted"),
                Ui.row(8, Ui.button("New profile", () -> edit(null), "primary"),
                        Ui.button("Edit", () -> sel(this::edit), "ghost"),
                        Ui.button("Duplicate", () -> sel(p -> run(() -> ctx.store.profiles.duplicate(p.id()))), "ghost"),
                        Ui.button("Set as default", () -> sel(p -> run(() -> ctx.store.profiles.save(p.withDefault(true)))), "ghost"),
                        Ui.button("Use now", () -> sel(p -> {
                            ctx.session.activeProfileProperty().set(p);
                            ctx.updateSettings(s -> s.lastProfileId = p.id());
                        }), "ghost"),
                        Ui.button("Delete", () -> sel(this::delete), "ghost", "danger")),
                list);
    }

    private void sel(java.util.function.Consumer<FocusProfile> c) {
        FocusProfile p = list.getSelectionModel().getSelectedItem();
        if (p != null) {
            c.accept(p);
        }
    }

    private void run(java.util.function.Supplier<Object> work) {
        Ui.then(ctx.async(work), x -> reload(), err -> Ui.error(root.getScene().getWindow(), "Couldn't update profiles", err));
    }

    private void reload() {
        Ui.then(ctx.async(() -> {
            projects = ctx.store.projects.all(false);
            return ctx.store.profiles.all();
        }), list.getItems()::setAll, err -> Ui.error(root.getScene().getWindow(), "Couldn't load profiles", err));
    }

    private void delete(FocusProfile p) {
        if (Ui.confirm(root.getScene().getWindow(), "Delete profile \"" + p.name() + "\"?",
                "Past sessions keep their time but lose the profile name. Distraction rules that only applied to this "
                        + "profile are deleted too.", "Delete")) {
            run(() -> ctx.store.profiles.delete(p.id()));
        }
    }

    private void edit(FocusProfile e) {
        TextField name = new TextField(e == null ? "" : e.name());
        ComboBox<SessionMode> mode = combo(SessionMode.values(), e == null ? SessionMode.OPEN_ENDED : e.mode());
        Spinner<Integer> focus = new Spinner<>(1, 720, e == null ? 50 : e.focusMinutes(), 5);
        Spinner<Integer> brk = new Spinner<>(1, 240, e == null ? 10 : e.breakMinutes(), 1);
        focus.setEditable(true);
        brk.setEditable(true);
        ComboBox<String> provider = new ComboBox<>();
        provider.getItems().add(null);
        provider.getItems().addAll(MusicService.PROVIDERS.keySet());
        provider.setPromptText("App default");
        provider.setValue(e == null ? null : e.musicProvider());
        TextField playlist = new TextField(e == null || e.playlistUri() == null ? "" : e.playlistUri());
        playlist.setPromptText("Spotify playlist link (optional)");
        ComboBox<PlaybackPreference> playback = combo(PlaybackPreference.values(), e == null ? PlaybackPreference.SMART_RESUME : e.playback());
        ComboBox<BreakMusicBehavior> breakMusic = combo(BreakMusicBehavior.values(), e == null ? BreakMusicBehavior.PAUSE : e.breakMusic());
        ComboBox<RestrictionLevel> restriction = combo(RestrictionLevel.values(), e == null ? RestrictionLevel.MUSIC_ONLY : e.restriction());
        ComboBox<Project> project = new ComboBox<>();
        project.getItems().add(null);
        project.getItems().addAll(projects);
        project.setPromptText("None");
        if (e != null && e.projectId() != null) {
            projects.stream().filter(p -> p.id() == e.projectId()).findFirst().ifPresent(project::setValue);
        }
        CheckBox autoResume = new CheckBox("Resume focus automatically when a timed break ends");
        autoResume.setSelected(e != null && e.autoResume());
        new Forms().add("Name", name).add("Timer", mode).add("Focus length (min)", focus).add("Break length (min)", brk)
                .add("Music source", provider).add("Focus playlist", playlist).add("When I Lock In", playback)
                .add("During breaks", breakMusic).add("Distractions", restriction).add("Project", project).add("", autoResume)
                .note("Focus length applies to Countdown and Pomodoro. Strict focus also needs to be enabled in Distractions.")
                .show(root.getScene().getWindow(), e == null ? "New profile" : "Edit profile", "Save", () -> {
                    String uri = playlist.getText().isBlank() ? null : MetadataSanitizer.normalizeSpotifyUri(playlist.getText());
                    if (!playlist.getText().isBlank() && uri == null) {
                        throw new IllegalArgumentException("The playlist must be a Spotify playlist or album link.");
                    }
                    return new FocusProfile(e == null ? 0 : e.id(), name.getText(), provider.getValue(), uri, playback.getValue(),
                            mode.getValue(), focus.getValue(), brk.getValue(), breakMusic.getValue(), restriction.getValue(),
                            project.getValue() == null ? null : project.getValue().id(), autoResume.isSelected(),
                            e != null && e.isDefault(), e != null && e.builtIn());
                }).ifPresent(p -> run(() -> ctx.store.profiles.save(p)));
    }

    @SafeVarargs
    private static <T> ComboBox<T> combo(T[] values, T selected, T... ignored) {
        ComboBox<T> c = new ComboBox<>();
        c.getItems().setAll(values);
        c.setValue(selected);
        return c;
    }
}
