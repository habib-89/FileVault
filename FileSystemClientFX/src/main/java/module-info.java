module com.filevault.client {
    requires javafx.controls;
    requires javafx.fxml;
    requires javafx.media;
    requires java.desktop;   // Desktop.open() for "open with system app"
    requires java.prefs;     // remembered username, theme and server address

    opens com.filevault.client to javafx.fxml;
    exports com.filevault.client;
}
