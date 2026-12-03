package com.filevault.client;

import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;

/** Reusable behaviour for password inputs: show/hide toggle and a strength meter. */
final class PasswordUi {

    private PasswordUi() { }

    /**
     * Lets {@code eye} swap the masked field for a plain-text twin.
     * Both fields stay in sync, so submitting works regardless of which is visible.
     */
    static void installReveal(PasswordField masked, TextField plain, Button eye) {
        plain.textProperty().bindBidirectional(masked.textProperty());
        plain.setVisible(false);
        plain.setManaged(false);
        eye.setGraphic(Icons.of("eye"));
        eye.setFocusTraversable(false);
        eye.setOnAction(e -> {
            boolean show = !plain.isVisible();
            plain.setVisible(show);
            plain.setManaged(show);
            masked.setVisible(!show);
            masked.setManaged(!show);
            eye.setGraphic(Icons.of(show ? "eye-off" : "eye"));
            (show ? plain : masked).requestFocus();
            (show ? plain : masked).positionCaret(masked.getText().length());
        });
    }

    /** Colours four segments and writes a verdict ("Weak" … "Strong") as the user types. */
    static void installStrength(PasswordField field, HBox segments, Label verdict) {
        String[] names = {"", "Weak", "Fair", "Good", "Strong"};
        for (int i = 0; i < 4; i++) segments.getChildren().get(i).getStyleClass().add("strength-seg");
        field.textProperty().addListener((o, a, text) -> {
            int score = Formats.passwordStrength(text);
            for (int i = 0; i < 4; i++) {
                var classes = segments.getChildren().get(i).getStyleClass();
                classes.removeIf(c -> c.startsWith("strength-") && !c.equals("strength-seg"));
                if (i < score) classes.add("strength-" + score);
            }
            verdict.setText(names[score]);
        });
    }
}
