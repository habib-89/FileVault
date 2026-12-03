package com.filevault.client;

import javafx.beans.binding.Bindings;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * Themed modal dialogs that replace the stock JavaFX {@code Alert} /
 * {@code TextInputDialog}, which cannot be styled consistently.
 */
public final class Dialogs {

    private Dialogs() { }

    /** Yes/no question. */
    public static boolean confirm(Window owner, String title, String message, String okText, boolean danger) {
        return show(owner, danger ? "delete" : "info", danger ? "danger" : "accent", title, message,
                null, () -> "", null, okText, danger).isPresent();
    }

    /** Asks for one line of text; empty input is not accepted. */
    public static Optional<String> prompt(Window owner, String icon, String title, String message,
                                          String initial, String placeholder, String okText) {
        TextField field = new TextField(initial);
        field.setPromptText(placeholder);
        field.getStyleClass().addAll("input", "input-plain");
        var invalid = Bindings.createBooleanBinding(() -> field.getText().isBlank(), field.textProperty());
        field.setOnAction(e -> { });   // Enter is handled by the default button
        Optional<String> result = show(owner, icon, "accent", title, message, field,
                () -> field.getText().strip(), invalid, okText, false);
        return result;
    }

    /**
     * Lets the user pick one entry from a list of folder paths.
     * The empty string stands for the home folder.
     */
    public static Optional<String> chooseFolder(Window owner, String title, String message,
                                                List<String> folders, String okText) {
        ListView<String> list = new ListView<>();
        list.getItems().add("");
        list.getItems().addAll(folders);
        list.getStyleClass().add("choice-list");
        list.setPrefHeight(260);
        list.setCellFactory(v -> new ListCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    setText(item.isEmpty() ? "Home" : item.replace("/", "  ›  "));
                    setGraphic(Icons.of(item.isEmpty() ? "home" : "folder"));
                }
            }
        });
        list.getSelectionModel().selectFirst();
        var none = Bindings.createBooleanBinding(
                () -> list.getSelectionModel().getSelectedItem() == null,
                list.getSelectionModel().selectedItemProperty());
        return show(owner, "folder-move", "accent", title, message, list,
                () -> list.getSelectionModel().getSelectedItem(), none, okText, false);
    }

    // ------------------------------------------------------------------ core

    private static Optional<String> show(Window owner, String iconName, String tone, String title,
                                         String message, Node extra, Supplier<String> result,
                                         javafx.beans.value.ObservableBooleanValue okDisabled,
                                         String okText, boolean danger) {
        Stage stage = new Stage(StageStyle.TRANSPARENT);
        stage.initModality(Modality.WINDOW_MODAL);
        if (owner != null) stage.initOwner(owner);

        StackPane iconBox = new StackPane(Icons.of(iconName, "icon-lg"));
        iconBox.getStyleClass().addAll("dialog-icon-box", "tone-" + tone);

        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("dialog-title");
        Label messageLabel = new Label(message);
        messageLabel.getStyleClass().add("dialog-message");
        messageLabel.setWrapText(true);
        VBox text = new VBox(5, titleLabel, messageLabel);
        HBox.setHgrow(text, Priority.ALWAYS);
        HBox head = new HBox(16, iconBox, text);
        head.setAlignment(Pos.TOP_LEFT);

        Button cancel = new Button("Cancel");
        cancel.getStyleClass().addAll("btn", "btn-secondary");
        cancel.setCancelButton(true);
        Button ok = new Button(okText);
        ok.getStyleClass().addAll("btn", danger ? "btn-danger" : "btn-primary");
        ok.setDefaultButton(true);
        if (okDisabled != null) ok.disableProperty().bind(okDisabled);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox buttons = new HBox(10, spacer, cancel, ok);
        buttons.setAlignment(Pos.CENTER_RIGHT);

        VBox card = new VBox();
        card.getStyleClass().add("dialog-card");
        card.setPrefWidth(460);
        card.setMaxWidth(460);
        card.getChildren().add(head);
        if (extra != null) card.getChildren().add(extra);
        card.getChildren().add(buttons);

        StackPane root = new StackPane(card);
        root.setPadding(new Insets(30));          // room for the drop shadow
        root.setStyle("-fx-background-color: transparent;");
        Scene scene = new Scene(root);
        scene.setFill(Color.TRANSPARENT);
        Theme.install(scene);

        AtomicReference<String> answer = new AtomicReference<>();
        ok.setOnAction(e -> {
            answer.set(result.get());
            stage.close();
        });
        cancel.setOnAction(e -> stage.close());

        double[] drag = new double[2];
        card.setOnMousePressed(e -> {
            drag[0] = e.getScreenX() - stage.getX();
            drag[1] = e.getScreenY() - stage.getY();
        });
        card.setOnMouseDragged(e -> {
            stage.setX(e.getScreenX() - drag[0]);
            stage.setY(e.getScreenY() - drag[1]);
        });

        stage.setScene(scene);
        stage.setOnShown(e -> {
            if (owner != null) {
                stage.setX(owner.getX() + (owner.getWidth() - stage.getWidth()) / 2);
                stage.setY(owner.getY() + (owner.getHeight() - stage.getHeight()) / 2.4);
            }
            if (extra instanceof TextField tf) {
                tf.requestFocus();
                tf.selectAll();
            }
        });
        stage.showAndWait();
        return Optional.ofNullable(answer.get());
    }
}
