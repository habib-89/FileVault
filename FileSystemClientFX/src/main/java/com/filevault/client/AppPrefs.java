package com.filevault.client;

import java.util.prefs.Preferences;

/**
 * Small user-level settings store (backed by the OS: registry / plist / ~/.java).
 *
 * <p>Replaces the old {@code session.txt}, which kept the password in plain text.
 * Only non-sensitive values are stored here – never a password.
 */
public final class AppPrefs {

    private static final Preferences PREFS = Preferences.userNodeForPackage(AppPrefs.class);

    private AppPrefs() { }

    public static String username() { return PREFS.get("username", ""); }
    public static boolean rememberUsername() { return PREFS.getBoolean("remember", true); }
    public static boolean darkTheme() { return PREFS.getBoolean("dark", true); }
    public static String host() { return PREFS.get("host", "localhost"); }
    public static int port() { return PREFS.getInt("port", 5001); }

    public static void saveLogin(String username, boolean remember) {
        PREFS.putBoolean("remember", remember);
        PREFS.put("username", remember ? username : "");
    }

    public static void saveServer(String host, int port) {
        PREFS.put("host", host);
        PREFS.putInt("port", port);
    }

    public static void saveDarkTheme(boolean dark) { PREFS.putBoolean("dark", dark); }
}
