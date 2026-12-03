package com.filevault.client;

import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Administrator window: list/delete users and browse their files. */
public class AdminController {

    @FXML private TableView<NetworkManager.UserEntry> userTable;
    @FXML private TableColumn<NetworkManager.UserEntry, NetworkManager.UserEntry> userColumn;
    @FXML private TableColumn<NetworkManager.UserEntry, NetworkManager.UserEntry> storageColumn;
    @FXML private TableView<FileItem> fileTable;
    @FXML private TableColumn<FileItem, FileItem> nameColumn;
    @FXML private TableColumn<FileItem, FileItem> modifiedColumn;
    @FXML private TableColumn<FileItem, FileItem> sizeColumn;
    @FXML private Label userCount;
    @FXML private Label pathLabel;
    @FXML private Label statusLabel;
    @FXML private Region statusDot;
    @FXML private Button deleteUserBtn;
    @FXML private Button upBtn;
    @FXML private VBox toastHost;

    private NetworkManager network;
    private String selectedUser;
    private String path = "";

    @FXML
    private void initialize() {
        userTable.setPlaceholder(new Label("No accounts"));
        fileTable.setPlaceholder(new Label("Select a user to browse their files."));
        userTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        fileTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);

        userColumn.setCellValueFactory(d -> new ReadOnlyObjectWrapper<>(d.getValue()));
        storageColumn.setCellValueFactory(d -> new ReadOnlyObjectWrapper<>(d.getValue()));
        userColumn.setCellFactory(c -> Cells.text(NetworkManager.UserEntry::username));
        storageColumn.setCellFactory(c -> Cells.text(u -> Formats.size(u.storageBytes())));
        userColumn.setComparator(Comparator.comparing(NetworkManager.UserEntry::username, String.CASE_INSENSITIVE_ORDER));
        storageColumn.setComparator(Comparator.comparingLong(NetworkManager.UserEntry::storageBytes));

        for (TableColumn<FileItem, FileItem> c : List.of(nameColumn, modifiedColumn, sizeColumn)) {
            c.setCellValueFactory(d -> new ReadOnlyObjectWrapper<>(d.getValue()));
        }
        nameColumn.setCellFactory(c -> new Cells.NameCell());
        modifiedColumn.setCellFactory(c -> Cells.text(i -> Formats.date(i.getModified())));
        sizeColumn.setCellFactory(c -> Cells.text(i -> i.isFolder() ? "—" : Formats.size(i.getSize())));

        userTable.getSelectionModel().selectedItemProperty().addListener((o, a, user) -> {
            deleteUserBtn.setDisable(user == null || "admin".equals(user.username()));
            if (user != null) {
                selectedUser = user.username();
                path = "";
                loadFiles();
            }
        });

        fileTable.setRowFactory(t -> {
            var row = new javafx.scene.control.TableRow<FileItem>();
            row.setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2
                        && !row.isEmpty() && row.getItem().isFolder()) {
                    path = row.getItem().getPath();
                    loadFiles();
                }
            });
            return row;
        });
    }

    void start(NetworkManager network) {
        this.network = network;
        loadUsers();
    }

    private void loadUsers() {
        network.async(network::listUsers, users -> {
            userTable.setItems(FXCollections.observableArrayList(users));
            userCount.setText(users.size() + (users.size() == 1 ? " account" : " accounts"));
            status("Ready", false);
        }, this::fail);
    }

    private void loadFiles() {
        final String user = selectedUser;
        final String dir = path;
        pathLabel.setText(user + (dir.isEmpty() ? "" : " / " + dir.replace("/", " / ")));
        upBtn.setDisable(dir.isEmpty());
        network.async(() -> network.viewUserFiles(user, dir), list -> {
            if (!user.equals(selectedUser) || !dir.equals(path)) return;
            List<FileItem> items = new ArrayList<>();
            for (var e : list) items.add(FileItem.own(dir, e.name(), e.folder(), e.size(), e.modified()));
            fileTable.setItems(FXCollections.observableArrayList(items));
        }, this::fail);
    }

    @FXML
    private void handleUp() {
        path = Formats.parentOf(path);
        loadFiles();
    }

    @FXML
    private void handleRefresh() {
        loadUsers();
        if (selectedUser != null) loadFiles();
    }

    @FXML
    private void handleDeleteUser() {
        var user = userTable.getSelectionModel().getSelectedItem();
        if (user == null || "admin".equals(user.username())) return;
        boolean yes = Dialogs.confirm(userTable.getScene().getWindow(), "Delete user?",
                "“" + user.username() + "” and ALL of their files will be permanently deleted.", "Delete user", true);
        if (!yes) return;
        network.async(() -> { network.deleteUser(user.username()); return null; }, v -> {
            Toasts.show(toastHost, Toasts.Type.SUCCESS, "Deleted user " + user.username());
            selectedUser = null;
            fileTable.setItems(FXCollections.observableArrayList());
            pathLabel.setText("Select a user");
            loadUsers();
        }, this::fail);
    }

    private void fail(Throwable t) {
        String message = t.getMessage() == null ? "Something went wrong" : t.getMessage();
        Toasts.show(toastHost, Toasts.Type.ERROR, message);
        status(message, true);
    }

    private void status(String text, boolean error) {
        statusLabel.setText(text);
        statusDot.getStyleClass().removeAll("status-ok", "status-err");
        statusDot.getStyleClass().add(error ? "status-err" : "status-ok");
    }
}
