package com.filevault.client;

import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Window;

import java.util.List;

/** Loads the shared stylesheets and switches between the dark and light palette. */
public final class Theme {

    private static final String LIGHT = "root-light";
    private static final List<String> SHEETS = List.of(
            Theme.class.getResource("icons.css").toExternalForm(),
            Theme.class.getResource("app.css").toExternalForm());

    private static boolean dark = AppPrefs.darkTheme();

    private Theme() { }

    public static boolean isDark() { return dark; }

    /** Applies stylesheets and the current palette to a scene. */
    public static void install(Scene scene) {
        scene.getStylesheets().setAll(SHEETS);
        style(scene.getRoot());
    }

    /** Switches palette and restyles every open window (main, admin, dialogs). */
    public static void setDark(boolean value) {
        dark = value;
        AppPrefs.saveDarkTheme(value);
        for (Window w : Window.getWindows()) {
            if (w.getScene() != null) style(w.getScene().getRoot());
        }
    }

    private static void style(Parent root) {
        root.getStyleClass().remove(LIGHT);
        if (!dark) root.getStyleClass().add(LIGHT);
    }
}
