package com.filevault.client;

import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.PauseTransition;
import javafx.animation.SequentialTransition;
import javafx.animation.TranslateTransition;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.util.Duration;

/** Non-blocking notifications that fade in at the top-right and dismiss themselves. */
public final class Toasts {

    public enum Type {
        SUCCESS("check-circle", "toast-success", 3.2),
        ERROR("error", "toast-error", 5.5),
        INFO("info", "toast-info", 3.2);

        final String icon;
        final String styleClass;
        final double seconds;

        Type(String icon, String styleClass, double seconds) {
            this.icon = icon;
            this.styleClass = styleClass;
            this.seconds = seconds;
        }
    }

    private static final int MAX_VISIBLE = 4;

    private Toasts() { }

    public static void show(Pane host, Type type, String message) {
        Label text = new Label(message);
        text.setWrapText(true);
        text.setMaxWidth(300);

        HBox toast = new HBox(icon(type), text);
        toast.getStyleClass().addAll("toast", type.styleClass);
        toast.setAlignment(Pos.CENTER_LEFT);
        toast.setOpacity(0);

        if (host.getChildren().size() >= MAX_VISIBLE) host.getChildren().remove(0);
        host.getChildren().add(toast);

        FadeTransition fadeIn = new FadeTransition(Duration.millis(180), toast);
        fadeIn.setToValue(1);
        TranslateTransition slideIn = new TranslateTransition(Duration.millis(220), toast);
        slideIn.setFromX(28);
        slideIn.setToX(0);
        FadeTransition fadeOut = new FadeTransition(Duration.millis(260), toast);
        fadeOut.setToValue(0);

        SequentialTransition life = new SequentialTransition(
                new ParallelTransition(fadeIn, slideIn),
                new PauseTransition(Duration.seconds(type.seconds)),
                fadeOut);
        life.setOnFinished(e -> host.getChildren().remove(toast));
        life.play();

        toast.setOnMouseClicked(e -> {      // click to dismiss
            life.stop();
            host.getChildren().remove(toast);
        });
    }

    private static javafx.scene.Node icon(Type type) {
        return Icons.of(type.icon, "icon-lg");
    }
}
