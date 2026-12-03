package com.filevault.client;

import javafx.scene.layout.Region;

/** Creates vector icons defined in {@code icons.css} (class {@code ic-<name>}). */
public final class Icons {

    private Icons() { }

    /** An 18px icon. Extra style classes (e.g. {@code "icon-lg"}, {@code "tone-pdf"}) may follow. */
    public static Region of(String name, String... extraClasses) {
        Region r = new Region();
        r.getStyleClass().addAll("icon", "ic-" + name);
        r.getStyleClass().addAll(extraClasses);
        r.setMouseTransparent(true);
        return r;
    }
}
