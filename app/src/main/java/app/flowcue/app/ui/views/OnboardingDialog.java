package app.flowcue.app.ui.views;

import app.flowcue.app.AppContext;
import app.flowcue.app.ui.Theme;
import app.flowcue.app.ui.Ui;
import app.flowcue.core.focus.SessionMode;
import app.flowcue.core.model.BreakMusicBehavior;
import app.flowcue.core.model.PlaybackPreference;
import app.flowcue.core.model.RestrictionLevel;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/** One short, skippable welcome page. No account, no personal information. */
public final class OnboardingDialog {
    private final AppContext ctx;
    private final Window owner;
    private final Runnable apply;

    public OnboardingDialog(AppContext ctx, Window owner, Runnable apply) {
        this.ctx = ctx;
        this.owner = owner;
        this.apply = apply;
    }

    public void showAndWait() {
        Dialog<ButtonType> d = new Dialog<>();
        d.initOwner(owner);
        d.setTitle("Welcome to FlowCue");
        d.setHeaderText("Welcome to FlowCue\nPress one button, your music starts, and you're focusing.");

        ToggleGroup music = new ToggleGroup();
        RadioButton spotify = radio("Spotify", music, false);
        RadioButton system = radio("Another player / Spotify app (Windows media session)", music, false);
        RadioButton local = radio("My own audio files", music, false);
        RadioButton none = radio("No music for now", music, true);

        CheckBox autoResume = new CheckBox("Resume my music automatically when I Lock In");
        autoResume.setSelected(true);

        ToggleGroup timer = new ToggleGroup();
        RadioButton open = radio("Open-ended: I'll decide when to stop", timer, true);
        RadioButton timed = radio("Timed: 50-minute countdown", timer, false);
        RadioButton pomodoro = radio("Pomodoro: 25 + 5", timer, false);

        ToggleGroup brk = new ToggleGroup();
        RadioButton pause = radio("Pause music on breaks", brk, true);
        RadioButton keep = radio("Keep music playing on breaks", brk, false);

        CheckBox gentle = new CheckBox("Remind me when I open apps I choose as distractions (off by default)");
        CheckBox shortcuts = new CheckBox("Turn on global shortcuts (Ctrl+Alt+F to Lock In / end)");

        VBox body = new VBox(10,
                Ui.label("Which music do you use?", "h3"), spotify, system, local, none, autoResume,
                Ui.label("How do you like to focus?", "h3"), new VBox(6, open, timed, pomodoro),
                Ui.label("What should happen to music during breaks?", "h3"), new VBox(6, pause, keep),
                Ui.label("Optional", "h3"), gentle, shortcuts,
                Ui.label("Everything is stored only on this computer. You can change all of this later in Settings.", "caption"));
        body.setPrefWidth(600);
        d.getDialogPane().setMinWidth(640);
        d.setResizable(true);
        d.getDialogPane().setContent(body);
        ButtonType start = new ButtonType("Start focusing", ButtonBar.ButtonData.OK_DONE);
        ButtonType skip = new ButtonType("Skip", ButtonBar.ButtonData.CANCEL_CLOSE);
        d.getDialogPane().getButtonTypes().addAll(skip, start);
        Theme.styleDialog(d.getDialogPane());
        ((javafx.scene.control.Button) d.getDialogPane().lookupButton(start)).setMinWidth(150);

        var result = d.showAndWait();
        boolean save = result.isPresent() && result.get() == start;
        ctx.updateSettings(s -> {
            s.onboardingComplete = true;
            if (!save) {
                return;
            }
            s.playback = autoResume.isSelected() ? PlaybackPreference.SMART_RESUME : PlaybackPreference.UNMANAGED;
            s.defaultMode = open.isSelected() ? SessionMode.OPEN_ENDED : timed.isSelected() ? SessionMode.COUNTDOWN : SessionMode.POMODORO;
            s.breakMusic = pause.isSelected() ? BreakMusicBehavior.PAUSE : BreakMusicBehavior.CONTINUE;
            s.restrictionLevel = gentle.isSelected() ? RestrictionLevel.GENTLE : RestrictionLevel.MUSIC_ONLY;
            s.globalShortcuts = shortcuts.isSelected();
        });
        if (save) {
            String provider = spotify.isSelected() ? "spotify" : system.isSelected() ? "system" : local.isSelected() ? "local" : "none";
            ctx.music.selectProvider(provider);
            SessionMode mode = ctx.settings().defaultMode;
            // align the default profile's timer with the answer, without touching other profiles
            ctx.async(() -> {
                ctx.store.profiles.findDefault().ifPresent(p -> ctx.store.profiles.save(new app.flowcue.core.model.FocusProfile(
                        p.id(), p.name(), p.musicProvider(), p.playlistUri(), ctx.settings().playback, mode,
                        mode == SessionMode.POMODORO ? 25 : 50, mode == SessionMode.POMODORO ? 5 : 10,
                        ctx.settings().breakMusic, p.restriction(), p.projectId(), p.autoResume(), true, p.builtIn())));
                ctx.store.profiles.findDefault().ifPresent(p -> javafx.application.Platform.runLater(
                        () -> ctx.session.activeProfileProperty().set(p)));
                return true;
            });
            apply.run();
        }
    }

    private static RadioButton radio(String text, ToggleGroup g, boolean selected) {
        RadioButton r = new RadioButton(text);
        r.setToggleGroup(g);
        r.setSelected(selected);
        return r;
    }
}
