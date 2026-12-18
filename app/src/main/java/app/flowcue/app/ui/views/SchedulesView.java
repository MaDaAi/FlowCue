package app.flowcue.app.ui.views;

import app.flowcue.app.AppContext;
import app.flowcue.app.ui.Forms;
import app.flowcue.app.ui.Ui;
import app.flowcue.app.ui.View;
import app.flowcue.core.model.FocusProfile;
import app.flowcue.core.model.FocusSchedule;
import app.flowcue.core.schedule.ScheduleCalculator;
import javafx.scene.Node;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.TextStyle;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

public final class SchedulesView implements View {
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm");
    private final AppContext ctx;
    private final VBox root = new VBox(16);
    private final ListView<FocusSchedule> list = new ListView<>();
    private List<FocusProfile> profiles = List.of();

    public SchedulesView(AppContext ctx) {
        this.ctx = ctx;
        build();
    }

    @Override
    public String title() {
        return "Schedule";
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
        list.setPrefHeight(360);
        list.setPlaceholder(Ui.label("No schedules. Add one like \"Study, weekdays 19:00-21:00\".", "muted"));
        list.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(FocusSchedule s, boolean empty) {
                super.updateItem(s, empty);
                if (empty || s == null) {
                    setGraphic(null);
                    return;
                }
                String days = s.days().stream().sorted().map(d -> d.getDisplayName(TextStyle.SHORT, Locale.getDefault()))
                        .collect(Collectors.joining(" "));
                String next = ScheduleCalculator.next(s, Instant.now(), ctx.zone).map(o -> "next " + WHEN.format(o.start()))
                        .orElse(s.enabled() ? "" : "disabled");
                String action = s.autoStart() ? "starts focus automatically" : s.remind() ? "reminds you" : "silent";
                setGraphic(new VBox(2, Ui.label(s.name(), "h3"), Ui.label(days + " \u00B7 " + s.start() + "-" + s.end()
                        + " \u00B7 " + action + " \u00B7 " + next, "caption")));
            }
        });
        root.getChildren().addAll(Ui.label("Schedule", "h1"),
                Ui.label("Recurring focus times in your local time zone (daylight-saving changes are handled). "
                        + "Reminders and automatic starts only happen while FlowCue is running, for example in the tray.", "muted"),
                Ui.row(8, Ui.button("New schedule", () -> edit(null), "primary"),
                        Ui.button("Edit", () -> sel(this::edit), "ghost"),
                        Ui.button("Delete", () -> sel(s -> {
                            if (Ui.confirm(root.getScene().getWindow(), "Delete \"" + s.name() + "\"?",
                                    "This schedule will stop reminding you. Past sessions are not affected.", "Delete")) {
                                Ui.then(ctx.async(() -> ctx.store.schedules.delete(s.id())), x -> reload(), err -> { });
                            }
                        }), "ghost", "danger")),
                list);
    }

    private void sel(java.util.function.Consumer<FocusSchedule> c) {
        FocusSchedule s = list.getSelectionModel().getSelectedItem();
        if (s != null) {
            c.accept(s);
        }
    }

    private void reload() {
        Ui.then(ctx.async(() -> {
            profiles = ctx.store.profiles.all();
            return ctx.store.schedules.all();
        }), list.getItems()::setAll, err -> Ui.error(root.getScene().getWindow(), "Couldn't load schedules", err));
    }

    private void edit(FocusSchedule e) {
        TextField name = new TextField(e == null ? "Study" : e.name());
        FlowPane days = new FlowPane(6, 6);
        Map<DayOfWeek, CheckBox> boxes = new LinkedHashMap<>();
        for (DayOfWeek d : DayOfWeek.values()) {
            CheckBox cb = new CheckBox(d.getDisplayName(TextStyle.SHORT, Locale.getDefault()));
            cb.setSelected(e == null ? d.getValue() <= 5 : e.days().contains(d));
            boxes.put(d, cb);
            days.getChildren().add(cb);
        }
        TextField start = new TextField(e == null ? "19:00" : e.start().toString());
        TextField end = new TextField(e == null ? "21:00" : e.end().toString());
        start.setPrefColumnCount(6);
        end.setPrefColumnCount(6);
        ComboBox<FocusProfile> profile = new ComboBox<>();
        profile.getItems().add(null);
        profile.getItems().addAll(profiles);
        profile.setPromptText("Last used profile");
        if (e != null && e.profileId() != null) {
            profiles.stream().filter(p -> p.id() == e.profileId()).findFirst().ifPresent(profile::setValue);
        }
        CheckBox remind = new CheckBox("Remind me when it starts");
        remind.setSelected(e == null || e.remind());
        CheckBox auto = new CheckBox("Start focus automatically (only if I'm not already in a session)");
        auto.setSelected(e != null && e.autoStart());
        CheckBox enabled = new CheckBox("Enabled");
        enabled.setSelected(e == null || e.enabled());
        new Forms().add("Name", name).add("Days", days).add("Start (HH:MM)", start).add("End (HH:MM)", end)
                .add("Profile", profile).add("", remind).add("", auto).add("", enabled)
                .show(root.getScene().getWindow(), e == null ? "New schedule" : "Edit schedule", "Save", () -> {
                    EnumSet<DayOfWeek> sel = EnumSet.noneOf(DayOfWeek.class);
                    boxes.forEach((d, cb) -> {
                        if (cb.isSelected()) {
                            sel.add(d);
                        }
                    });
                    return new FocusSchedule(e == null ? 0 : e.id(), name.getText(), sel, time(start.getText()),
                            time(end.getText()), profile.getValue() == null ? null : profile.getValue().id(),
                            remind.isSelected(), auto.isSelected(), enabled.isSelected());
                }).ifPresent(s -> Ui.then(ctx.async(() -> ctx.store.schedules.save(s)), x -> reload(),
                        err -> Ui.error(root.getScene().getWindow(), "Couldn't save", err)));
    }

    private static LocalTime time(String s) {
        try {
            return LocalTime.parse(s.strip().length() == 4 ? "0" + s.strip() : s.strip());
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Use 24-hour time like 07:30 or 19:00.");
        }
    }
}
