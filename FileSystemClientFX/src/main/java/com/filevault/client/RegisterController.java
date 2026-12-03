package com.filevault.client;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;

/** Account creation screen. */
public class RegisterController {

    @FXML private TextField usernameField;
    @FXML private PasswordField passwordField;
    @FXML private TextField passwordReveal;
    @FXML private Button eyeButton;
    @FXML private PasswordField confirmField;
    @FXML private HBox strengthBars;
    @FXML private Label strengthLabel;
    @FXML private HBox messageBox;
    @FXML private Region messageIcon;
    @FXML private Label messageLabel;
    @FXML private Button createButton;

    @FXML
    private void initialize() {
        PasswordUi.installReveal(passwordField, passwordReveal, eyeButton);
        PasswordUi.installStrength(passwordField, strengthBars, strengthLabel);
        javafx.application.Platform.runLater(usernameField::requestFocus);
    }

    @FXML
    private void handleRegister() {
        String username = usernameField.getText().strip();
        String password = passwordField.getText();

        if (!username.matches("[A-Za-z0-9][A-Za-z0-9_.-]{2,31}")) {
            showMessage(false, "Username must be 3–32 characters: letters, digits, '.', '_' or '-'.");
        } else if (password.length() < 6) {
            showMessage(false, "Password must be at least 6 characters.");
        } else if (!password.equals(confirmField.getText())) {
            showMessage(false, "The two passwords do not match.");
        } else {
            submit(username, password);
        }
    }

    private void submit(String username, String password) {
        createButton.setDisable(true);
        createButton.setText("Creating account…");
        NetworkManager network = new NetworkManager();
        network.setServer(AppPrefs.host(), AppPrefs.port());
        network.async(() -> {
            network.connect();
            network.register(username, password);
            return username;
        }, user -> {
            network.close();
            AppPrefs.saveLogin(user, true);
            Navigator.showLogin();
        }, error -> {
            network.close();
            createButton.setDisable(false);
            createButton.setText("Create account");
            showMessage(false, error.getMessage());
        });
    }

    @FXML
    private void handleBackToLogin() {
        Navigator.showLogin();
    }

    private void showMessage(boolean success, String text) {
        messageLabel.setText(text);
        messageBox.getStyleClass().removeAll("banner-error", "banner-success");
        messageBox.getStyleClass().add(success ? "banner-success" : "banner-error");
        messageIcon.getStyleClass().removeAll("ic-error", "ic-check-circle");
        messageIcon.getStyleClass().add(success ? "ic-check-circle" : "ic-error");
        messageBox.setVisible(true);
        messageBox.setManaged(true);
    }
}
