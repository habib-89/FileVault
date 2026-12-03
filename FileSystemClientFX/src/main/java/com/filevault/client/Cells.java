package com.filevault.client;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.function.Function;

/** Table cells shared by the dashboard and the admin window. */
final class Cells {

    private Cells() { }

    /** Name column: coloured type icon, bold name and an optional grey sub-line. */
    static final class NameCell extends TableCell<FileItem, FileItem> {
        @Override
        protected void updateItem(FileItem item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setGraphic(null);
                return;
            }
            Label name = new Label(item.getName());
            name.getStyleClass().add("file-name");
            VBox text = new VBox(1, name);
            text.setAlignment(Pos.CENTER_LEFT);
            if (item.subtitle() != null) {
                Label sub = new Label(item.subtitle());
                sub.getStyleClass().add("file-sub");
                text.getChildren().add(sub);
            }
            HBox box = new HBox(13, FileTypes.icon(item.kind(), "icon-lg"), text);
            box.setAlignment(Pos.CENTER_LEFT);
            setGraphic(box);
            setText(null);
        }
    }

    /** A plain text cell computed from the row item. */
    static <S> TableCell<S, S> text(Function<S, String> text) {
        return new TableCell<>() {
            @Override
            protected void updateItem(S item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : text.apply(item));
            }
        };
    }
}
