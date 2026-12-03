package com.filevault.client;

import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.IOException;
import java.io.UncheckedIOException;

/** Switches the main window between screens and opens secondary windows. */
public final class Navigator {

    private static Stage primary;
    private static Image appIcon;

    private Navigator() { }

    public static void init(Stage stage) {
        primary = stage;
        appIcon = new Image(Navigator.class.getResourceAsStream("icon.png"));
        stage.getIcons().add(appIcon);
        stage.setTitle("FileVault");
    }

    public static Stage primaryStage() { return primary; }

    // ------------------------------------------------------------- main window

    public static void showLogin() {
        show("Login.fxml", 1020, 660, 900, 620);
    }

    public static void showRegister() {
        show("Register.fxml", 1020, 660, 900, 620);
    }

    public static void showDashboard(NetworkManager network, String username) {
        DashboardController c = show("Dashboard.fxml", 1280, 780, 1040, 620);
        c.start(network, username);
    }

    private static <T> T show(String fxml, double w, double h, double minW, double minH) {
        FXMLLoader loader = loader(fxml);
        Parent root = load(loader);
        Scene scene = new Scene(root, w, h);
        Theme.install(scene);
        primary.setMinWidth(minW);
        primary.setMinHeight(minH);
        primary.setScene(scene);
        primary.sizeToScene();
        primary.centerOnScreen();
        if (!primary.isShowing()) primary.show();
        return loader.getController();
    }

    // ------------------------------------------------------- secondary windows

    /** Opens {@code fxml} in a new window owned by {@code owner} and returns its controller. */
    public static <T> T openWindow(String fxml, String title, double w, double h, Window owner) {
        FXMLLoader loader = loader(fxml);
        Scene scene = new Scene(load(loader), w, h);
        Theme.install(scene);
        Stage stage = new Stage();
        stage.initOwner(owner);
        stage.setTitle(title);
        stage.getIcons().add(appIcon);
        stage.setMinWidth(720);
        stage.setMinHeight(480);
        stage.setScene(scene);
        stage.show();
        return loader.getController();
    }

    private static FXMLLoader loader(String fxml) {
        return new FXMLLoader(Navigator.class.getResource(fxml));
    }

    private static Parent load(FXMLLoader loader) {
        try {
            return loader.load();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot load view " + loader.getLocation(), e);
        }
    }
}
