package com.filevault.client;

import javafx.application.Application;
import javafx.stage.Stage;

/** FileVault desktop client. */
public class Main extends Application {

    @Override
    public void start(Stage stage) {
        Navigator.init(stage);
        Navigator.showLogin();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
