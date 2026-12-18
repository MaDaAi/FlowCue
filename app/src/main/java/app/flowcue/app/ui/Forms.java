package app.flowcue.app.ui;

import javafx.scene.Node;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.Optional;
import java.util.function.Supplier;

/** Simple modal form: label/field rows, validation message, Save/Cancel. */
public final class Forms {
    private final GridPane grid = new GridPane();
    private final Label error = Ui.label("", "caption");
    private int row;

    public Forms() {
        grid.setHgap(12);
        grid.setVgap(10);
        error.setStyle("-fx-text-fill: -fc-error;");
    }

    public Forms add(String label, Node field) {
        Label l = Ui.label(label);
        l.setLabelFor(field);
        grid.addRow(row++, l, field);
        return this;
    }

    public Forms note(String text) {
        grid.add(Ui.label(text, "caption"), 0, row++, 2, 1);
        return this;
    }

    /**
     * Shows the dialog. {@code build} returns the result or throws IllegalArgumentException with a
     * user-facing message, in which case the dialog stays open.
     */
    public <T> Optional<T> show(Window owner, String title, String saveLabel, Supplier<T> build) {
        Dialog<T> d = new Dialog<>();
        d.initOwner(owner);
        d.setTitle(title);
        d.setHeaderText(title);
        ButtonType save = new ButtonType(saveLabel, ButtonBar.ButtonData.OK_DONE);
        d.getDialogPane().getButtonTypes().addAll(save, ButtonType.CANCEL);
        d.getDialogPane().setContent(new VBox(10, grid, error));
        Theme.styleDialog(d.getDialogPane());
        final Object[] result = new Object[1];
        d.getDialogPane().lookupButton(save).addEventFilter(javafx.event.ActionEvent.ACTION, ev -> {
            try {
                result[0] = build.get();
            } catch (IllegalArgumentException ex) {
                error.setText(ex.getMessage());
                ev.consume();
            }
        });
        @SuppressWarnings("unchecked")
        java.util.function.Function<ButtonType, T> conv = bt -> bt == save ? (T) result[0] : null;
        d.setResultConverter(conv::apply);
        return d.showAndWait();
    }
}
