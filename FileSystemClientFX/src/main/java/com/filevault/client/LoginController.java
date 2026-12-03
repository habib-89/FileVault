package com.filevault.client;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;

/** Sign-in screen. */
public class LoginController {

    @FXML private TextField usernameField;
    @FXML private PasswordField passwordField;
    @FXML private TextField passwordReveal;
    @FXML private Button eyeButton;
    @FXML private CheckBox rememberCheck;
    @FXML private HBox messageBox;
    @FXML private Label messageLabel;
    @FXML private Button signInButton;
    @FXML private Button serverToggle;
    @FXML private HBox serverBox;
    @FXML private TextField hostField;
    @FXML private TextField portField;

    @FXML
    private void initialize() {
        PasswordUi.installReveal(passwordField, passwordReveal, eyeButton);

        rememberCheck.setSelected(AppPrefs.rememberUsername());
        usernameField.setText(AppPrefs.username());
        hostField.setText(AppPrefs.host());
        portField.setText(String.valueOf(AppPrefs.port()));

        // land the cursor where the user needs it
        javafx.application.Platform.runLater(() ->
                (usernameField.getText().isEmpty() ? usernameField : passwordField).requestFocus());
    }

    @FXML
    private void handleToggleServer() {
        boolean show = !serverBox.isVisible();
        serverBox.setVisible(show);
        serverBox.setManaged(show);
        serverToggle.setText(show ? "Hide server settings" : "Server settings");
    }

    @FXML
    private void handleLogin() {
        String username = usernameField.getText().strip();
        String password = passwordField.getText();
        if (username.isEmpty() || password.isEmpty()) {
            showError("Enter your username and password.");
            return;
        }
        int port;
        try {
            port = Integer.parseInt(portField.getText().strip());
            if (port < 1 || port > 65535) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            showError("The server port must be a number between 1 and 65535.");
            return;
        }
        String host = hostField.getText().isBlank() ? "localhost" : hostField.getText().strip();

        hideMessage();
        setBusy(true);
        NetworkManager network = new NetworkManager();
        network.setServer(host, port);
        network.async(() -> {
            network.connect();
            network.login(username, password);
            return username;
        }, user -> {
            AppPrefs.saveLogin(user, rememberCheck.isSelected());
            AppPrefs.saveServer(host, port);
            Navigator.showDashboard(network, user);
        }, error -> {
            network.close();
            setBusy(false);
            showError(error.getMessage() == null ? "Could not sign in." : error.getMessage());
            passwordField.requestFocus();
            passwordField.selectAll();
        });
    }

    @FXML
    private void handleShowRegister() {
        AppPrefs.saveServer(hostField.getText().isBlank() ? "localhost" : hostField.getText().strip(),
                parsePort());
        Navigator.showRegister();
    }

    private int parsePort() {
        try {
            return Integer.parseInt(portField.getText().strip());
        } catch (NumberFormatException e) {
            return AppPrefs.port();
        }
    }

    private void setBusy(boolean busy) {
        signInButton.setDisable(busy);
        signInButton.setText(busy ? "Signing in…" : "Sign in");
    }

    private void showError(String text) {
        messageLabel.setText(text);
        messageBox.setVisible(true);
        messageBox.setManaged(true);
    }

    private void hideMessage() {
        messageBox.setVisible(false);
        messageBox.setManaged(false);
    }
}
