package com.filevault.client;

import javafx.scene.layout.Region;

import java.util.Locale;
import java.util.Set;

/** Maps file names to an icon, a colour tone and a readable type label. */
public final class FileTypes {

    public record Kind(String label, String icon, String tone) { }

    public static final Set<String> IMAGES = Set.of("jpg", "jpeg", "png", "gif", "bmp");
    public static final Set<String> VIDEOS = Set.of("mp4", "m4v", "mov", "avi", "mkv", "flv");

    private static final Kind FOLDER = new Kind("Folder", "folder", "tone-folder");

    private FileTypes() { }

    public static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 || dot == name.length() - 1 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    public static Kind of(String name, boolean folder) {
        if (folder) return FOLDER;
        String ext = extension(name);
        return switch (ext) {
            case "jpg", "jpeg", "png", "gif", "bmp", "webp", "svg" -> new Kind(label(ext, "Image"), "image", "tone-image");
            case "mp4", "m4v", "mov", "avi", "mkv", "flv", "wmv", "webm" -> new Kind(label(ext, "Video"), "video", "tone-video");
            case "mp3", "wav", "flac", "aac", "ogg", "m4a" -> new Kind(label(ext, "Audio"), "audio", "tone-audio");
            case "pdf" -> new Kind("PDF document", "doc", "tone-pdf");
            case "doc", "docx", "odt", "rtf", "txt", "md" -> new Kind(label(ext, "Document"), "doc", "tone-doc");
            case "xls", "xlsx", "csv", "ods" -> new Kind(label(ext, "Spreadsheet"), "sheet", "tone-sheet");
            case "ppt", "pptx", "odp" -> new Kind(label(ext, "Presentation"), "slides", "tone-slides");
            case "zip", "rar", "7z", "tar", "gz" -> new Kind(label(ext, "Archive"), "archive", "tone-archive");
            case "java", "py", "js", "ts", "html", "css", "json", "xml", "c", "cpp", "h", "cs", "sql", "sh", "kt" ->
                    new Kind(label(ext, "Source file"), "code", "tone-code");
            default -> new Kind(ext.isEmpty() ? "File" : ext.toUpperCase(Locale.ROOT) + " file", "file", "tone-other");
        };
    }

    /** Icon node coloured for the given kind. */
    public static Region icon(Kind kind, String... extraClasses) {
        Region r = Icons.of(kind.icon(), extraClasses);
        r.getStyleClass().add(kind.tone());
        return r;
    }

    private static String label(String ext, String base) {
        return ext.toUpperCase(Locale.ROOT) + " " + base.toLowerCase(Locale.ROOT);
    }
}
