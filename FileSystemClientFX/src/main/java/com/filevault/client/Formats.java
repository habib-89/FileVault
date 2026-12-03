package com.filevault.client;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Human-friendly formatting helpers. */
public final class Formats {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);
    private static final DateTimeFormatter SAME_YEAR = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH);
    private static final DateTimeFormatter OTHER_YEAR = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter FULL = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH);

    private Formats() { }

    public static String size(long bytes) {
        if (bytes < 0) return "—";
        if (bytes < 1024) return bytes + " B";
        String[] units = {"KB", "MB", "GB", "TB"};
        double v = bytes;
        int i = -1;
        do {
            v /= 1024;
            i++;
        } while (v >= 1024 && i < units.length - 1);
        return String.format(Locale.ENGLISH, v >= 100 ? "%.0f %s" : "%.1f %s", v, units[i]);
    }

    /** "Today, 14:05" · "Yesterday, 09:12" · "2 Dec, 14:05" · "2 Dec 2025". */
    public static String date(long millis) {
        if (millis <= 0) return "—";
        LocalDateTime t = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(millis), ZoneId.systemDefault());
        LocalDate today = LocalDate.now();
        if (t.toLocalDate().equals(today)) return "Today, " + TIME.format(t);
        if (t.toLocalDate().equals(today.minusDays(1))) return "Yesterday, " + TIME.format(t);
        return (t.getYear() == today.getYear() ? SAME_YEAR : OTHER_YEAR).format(t);
    }

    public static String fullDate(long millis) {
        if (millis <= 0) return "—";
        return FULL.format(LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(millis), ZoneId.systemDefault()));
    }

    public static String initial(String name) {
        return name == null || name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT);
    }

    /** Last path segment of a '/'-separated path. */
    public static String baseName(String path) {
        int i = path.lastIndexOf('/');
        return i < 0 ? path : path.substring(i + 1);
    }

    /** Parent of a '/'-separated path ("" for top-level items). */
    public static String parentOf(String path) {
        int i = path.lastIndexOf('/');
        return i < 0 ? "" : path.substring(0, i);
    }

    /** 0 (empty) … 4 (strong). */
    public static int passwordStrength(String pw) {
        if (pw == null || pw.isEmpty()) return 0;
        int score = 0;
        if (pw.length() >= 6) score++;
        if (pw.length() >= 10) score++;
        if (pw.chars().anyMatch(Character::isUpperCase) && pw.chars().anyMatch(Character::isLowerCase)) score++;
        if (pw.chars().anyMatch(Character::isDigit) && pw.chars().anyMatch(c -> !Character.isLetterOrDigit(c))) score++;
        return Math.max(1, Math.min(4, score));
    }
}
