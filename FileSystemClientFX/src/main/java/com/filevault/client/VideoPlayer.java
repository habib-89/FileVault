package com.filevault.client;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.layout.StackPane;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

import java.nio.file.Path;
import java.util.function.Consumer;

/** Wraps a {@link MediaPlayer} and the on-screen controls that drive it. */
final class VideoPlayer {

    private final MediaView view;
    private final Slider seek;
    private final Slider volume;
    private final Label time;
    private final Button playButton;
    private final Button muteButton;
    private final Consumer<String> onError;

    private MediaPlayer player;
    private boolean seeking;

    VideoPlayer(StackPane stage, MediaView view, Slider seek, Slider volume, Label time,
                Button playButton, Button muteButton, Consumer<String> onError) {
        this.view = view;
        this.seek = seek;
        this.volume = volume;
        this.time = time;
        this.playButton = playButton;
        this.muteButton = muteButton;
        this.onError = onError;

        // fit the video to its stage and let the stage shrink freely
        view.fitWidthProperty().bind(stage.widthProperty());
        view.fitHeightProperty().bind(stage.heightProperty());
        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(stage.widthProperty());
        clip.heightProperty().bind(stage.heightProperty());
        stage.setClip(clip);

        seek.setOnMousePressed(e -> seeking = true);
        seek.setOnMouseReleased(e -> {
            seeking = false;
            if (player != null) player.seek(Duration.seconds(seek.getValue()));
        });
        seek.valueProperty().addListener((o, a, b) -> paintFill(seek, seek.getMax() == 0 ? 0 : b.doubleValue() / seek.getMax()));
        volume.valueProperty().addListener((o, a, b) -> {
            if (player != null) player.setVolume(b.doubleValue() / 100.0);
            setIcon(muteButton, b.doubleValue() == 0 ? "volume-off" : "volume");
            paintFill(volume, b.doubleValue() / 100.0);
        });
        Platform.runLater(() -> paintFill(volume, volume.getValue() / 100.0));
    }

    void open(Path file) {
        dispose();
        seek.setValue(0);
        time.setText("00:00 / 00:00");
        setIcon(playButton, "play", "icon-lg");

        Media media = new Media(file.toUri().toString());
        player = new MediaPlayer(media);
        view.setMediaPlayer(player);

        player.setOnReady(() -> {
            seek.setMax(media.getDuration().toSeconds());
            player.setVolume(volume.getValue() / 100.0);
            player.play();
            setIcon(playButton, "pause", "icon-lg");
        });
        player.currentTimeProperty().addListener((o, a, now) -> {
            if (!seeking) seek.setValue(now.toSeconds());
            time.setText(format(now) + " / " + format(media.getDuration()));
        });
        player.setOnEndOfMedia(() -> {
            player.pause();
            player.seek(Duration.ZERO);
            setIcon(playButton, "play", "icon-lg");
        });
        player.setOnError(() -> onError.accept(player != null && player.getError() != null
                ? player.getError().getMessage() : "unknown error"));
        media.setOnError(() -> onError.accept(media.getError() != null
                ? media.getError().getMessage() : "unknown error"));
    }

    void togglePlay() {
        if (player == null) return;
        if (player.getStatus() == MediaPlayer.Status.PLAYING) {
            player.pause();
            setIcon(playButton, "play", "icon-lg");
        } else {
            player.play();
            setIcon(playButton, "pause", "icon-lg");
        }
    }

    void skip(double seconds) {
        if (player != null) player.seek(player.getCurrentTime().add(Duration.seconds(seconds)));
    }

    void toggleMute() {
        if (player == null) return;
        player.setMute(!player.isMute());
        setIcon(muteButton, player.isMute() ? "volume-off" : "volume");
    }

    void dispose() {
        if (player != null) {
            player.stop();
            player.dispose();
            player = null;
        }
        view.setMediaPlayer(null);
    }

    // ---------------------------------------------------------------- helpers

    private static void setIcon(Button button, String icon, String... extra) {
        button.setGraphic(Icons.of(icon, extra));
    }

    /** Paints the elapsed part of a slider track in the accent colour. */
    private static void paintFill(Slider slider, double fraction) {
        Node track = slider.lookup(".track");
        if (track == null) return;
        int p = (int) Math.round(Math.max(0, Math.min(1, fraction)) * 100);
        track.setStyle("-fx-background-color: linear-gradient(to right, -fv-accent " + p + "%, -fv-border-strong " + p + "%);");
    }

    private static String format(Duration d) {
        if (d == null || d.isUnknown()) return "00:00";
        int s = (int) d.toSeconds();
        return s >= 3600
                ? String.format("%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
                : String.format("%02d:%02d", s / 60, s % 60);
    }
}
