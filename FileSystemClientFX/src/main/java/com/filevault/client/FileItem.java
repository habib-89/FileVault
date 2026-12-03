package com.filevault.client;

/**
 * One row in the file table. Depending on the view it represents a file or
 * folder of the user, an entry of the recycle bin, or a file shared by someone.
 */
public final class FileItem {

    public enum Source { OWN, BIN, SHARED }

    private final Source source;
    private final String name;
    /** OWN: path relative to home · BIN: recycle-bin item id · SHARED: path inside the owner's home. */
    private final String path;
    private final boolean folder;
    private final long size;
    private final long modified;
    /** SHARED: the user who shared it. */
    private final String owner;
    /** BIN: where the item lived before it was deleted. */
    private final String originalPath;

    private FileItem(Source source, String name, String path, boolean folder, long size,
                     long modified, String owner, String originalPath) {
        this.source = source;
        this.name = name;
        this.path = path;
        this.folder = folder;
        this.size = size;
        this.modified = modified;
        this.owner = owner;
        this.originalPath = originalPath;
    }

    public static FileItem own(String parentPath, String name, boolean folder, long size, long modified) {
        String path = parentPath.isEmpty() ? name : parentPath + "/" + name;
        return new FileItem(Source.OWN, name, path, folder, folder ? -1 : size, modified, null, null);
    }

    public static FileItem bin(String binName, String originalPath, boolean folder, long size, long modified) {
        return new FileItem(Source.BIN, Formats.baseName(originalPath), binName, folder, folder ? -1 : size,
                modified, null, originalPath);
    }

    public static FileItem shared(String owner, String path, String name, long size, long modified) {
        return new FileItem(Source.SHARED, name, path, false, size, modified, owner, null);
    }

    public Source getSource() { return source; }
    public String getName() { return name; }
    public String getPath() { return path; }
    public boolean isFolder() { return folder; }
    public long getSize() { return size; }
    public long getModified() { return modified; }
    public String getOwner() { return owner; }
    public String getOriginalPath() { return originalPath; }

    public FileTypes.Kind kind() { return FileTypes.of(name, folder); }

    /** Secondary line shown under the name. */
    public String subtitle() {
        return switch (source) {
            case SHARED -> "Shared by " + owner;
            case BIN -> {
                String parent = Formats.parentOf(originalPath);
                yield "From " + (parent.isEmpty() ? "Home" : "Home / " + parent.replace("/", " / "));
            }
            case OWN -> null;
        };
    }
}
