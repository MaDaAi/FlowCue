package app.flowcue.app.ui;

import javafx.scene.Node;

/** A screen in the main window. Views load data lazily when shown. */
public interface View {
    String title();

    Node node();

    default void onShow() {
    }

    default void onHide() {
    }
}
