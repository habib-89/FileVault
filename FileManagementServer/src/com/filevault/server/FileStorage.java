package com.filevault.server;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Everything that touches the disk. Each user gets a private folder below the
 * data directory; all client-supplied paths are resolved through
 * {@link #resolve(String, String)} so they can never escape that folder.
 */
final class FileStorage {

    static final String RECYCLE = ".recycle";
    private static final String TMP = ".tmp";
    private static final Pattern NEW_BIN_NAME = Pattern.compile("\\d+##.*");

    /** One row of a directory listing. */
    record Entry(boolean directory, String name, long size, long modified) { }

    /** One item inside a user's recycle bin. */
    record BinEntry(String binName, String originalPath, boolean directory, long size, long modified) {
        String displayName() {
            int slash = originalPath.lastIndexOf('/');
            return slash < 0 ? originalPath : originalPath.substring(slash + 1);
        }
    }

    private final Path root;

    FileStorage(Path root) throws IOException {
        this.root = root.toAbsolutePath().normalize();
        Files.createDirectories(this.root);
        Files.createDirectories(this.root.resolve(TMP));
    }

    // ------------------------------------------------------------ path handling

    Path userRoot(String user) {
        Path p = root.resolve(user).normalize();
        if (user.isEmpty() || !p.startsWith(root) || p.equals(root) || user.startsWith(".")) {
            throw new CommandException("Invalid user");
        }
        return p;
    }

    void ensureUserRoot(String user) {
        try {
            Files.createDirectories(userRoot(user));
        } catch (IOException e) {
            throw new CommandException("Could not create user folder");
        }
    }

    /** Normalises a client path: forward slashes, no leading/trailing slash. */
    static String clean(String relative) {
        String p = relative == null ? "" : relative.replace('\\', '/').strip();
        while (p.startsWith("/")) p = p.substring(1);
        while (p.endsWith("/")) p = p.substring(0, p.length() - 1);
        return p;
    }

    /**
     * Resolves a client path inside the user's folder.
     *
     * @throws CommandException if the path escapes the folder or targets the recycle bin
     */
    Path resolve(String user, String relative) {
        Path base = userRoot(user);
        try {
            Path p = base.resolve(clean(relative)).normalize();
            if (!p.startsWith(base)) throw new CommandException("Invalid path");
            if (p.getNameCount() > base.getNameCount()
                    && p.getName(base.getNameCount()).toString().equals(RECYCLE)) {
                throw new CommandException("Invalid path");
            }
            return p;
        } catch (InvalidPathException e) {
            throw new CommandException("Invalid path");
        }
    }

    /** Relative path (forward slashes) of {@code p} inside the user's folder. */
    String relative(String user, Path p) {
        return userRoot(user).relativize(p).toString().replace('\\', '/');
    }

    // ----------------------------------------------------------------- listing

    List<Entry> list(Path dir) {
        List<Entry> result = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path p : stream) {
                String name = p.getFileName().toString();
                if (name.equals(RECYCLE)) continue;
                try {
                    BasicFileAttributes a = Files.readAttributes(p, BasicFileAttributes.class);
                    result.add(new Entry(a.isDirectory(), name,
                            a.isDirectory() ? 0 : a.size(), a.lastModifiedTime().toMillis()));
                } catch (IOException ignored) {
                    // entry vanished while listing – skip it
                }
            }
        } catch (IOException e) {
            throw new CommandException("Could not read folder");
        }
        result.sort(Comparator.comparing(Entry::directory).reversed()
                .thenComparing(Entry::name, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    /** Every folder below the user's root, as relative paths (recycle bin excluded). */
    List<String> listFolders(String user) {
        Path base = userRoot(user);
        List<String> folders = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(base)) {
            walk.filter(Files::isDirectory)
                .filter(p -> !p.equals(base))
                .map(p -> relative(user, p))
                .filter(rel -> !rel.equals(RECYCLE) && !rel.startsWith(RECYCLE + "/"))
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .forEach(folders::add);
        } catch (IOException | UncheckedIOException e) {
            throw new CommandException("Could not read folders");
        }
        return folders;
    }

    long sizeOf(Path path) {
        if (!Files.exists(path)) return 0;
        long[] total = {0};
        try {
            Files.walkFileTree(path, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
                    total[0] += a.size();
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path f, IOException e) {
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException ignored) {
            // best effort
        }
        return total[0];
    }

    // -------------------------------------------------------------- operations

    void move(Path from, Path to) {
        try {
            Files.createDirectories(to.getParent());
            Files.move(from, to);
        } catch (IOException e) {
            throw new CommandException("Could not move item");
        }
    }

    Path newTempFile() {
        try {
            return Files.createTempFile(root.resolve(TMP), "upload-", ".part");
        } catch (IOException e) {
            throw new CommandException("Server storage is unavailable");
        }
    }

    void deleteRecursive(Path path) {
        if (!Files.exists(path)) return;
        try {
            Files.walkFileTree(path, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path f, BasicFileAttributes a) throws IOException {
                    Files.delete(f);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path d, IOException e) throws IOException {
                    Files.delete(d);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            throw new CommandException("Could not delete item");
        }
    }

    // ------------------------------------------------------------ recycle bin

    private Path binDir(String user) {
        return userRoot(user).resolve(RECYCLE);
    }

    /** Moves a file or folder into the user's recycle bin. */
    void moveToBin(String user, Path target) {
        Path base = userRoot(user);
        if (target.equals(base)) throw new CommandException("Cannot delete the root folder");
        String original = relative(user, target);
        String binName = System.currentTimeMillis() + "##" + URLEncoder.encode(original, StandardCharsets.UTF_8);
        try {
            Files.createDirectories(binDir(user));
            Files.move(target, binDir(user).resolve(binName));
        } catch (IOException e) {
            throw new CommandException("Could not move item to the recycle bin");
        }
    }

    List<BinEntry> listBin(String user) {
        List<BinEntry> result = new ArrayList<>();
        Path bin = binDir(user);
        if (!Files.isDirectory(bin)) return result;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(bin)) {
            for (Path p : stream) {
                String binName = p.getFileName().toString();
                boolean dir = Files.isDirectory(p);
                result.add(new BinEntry(binName, originalPathOf(binName), dir,
                        dir ? sizeOf(p) : Files.size(p), Files.getLastModifiedTime(p).toMillis()));
            }
        } catch (IOException e) {
            throw new CommandException("Could not read the recycle bin");
        }
        result.sort(Comparator.comparing(BinEntry::displayName, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    /** Restores an item to its original location (adding a suffix if the name is taken). */
    void restore(String user, String binName) {
        Path source = binItem(user, binName);
        Path destination = resolve(user, originalPathOf(binName));
        try {
            Files.createDirectories(destination.getParent());
            Files.move(source, uniqueSibling(destination));
        } catch (IOException e) {
            throw new CommandException("Could not restore item");
        }
    }

    void purge(String user, String binName) {
        deleteRecursive(binItem(user, binName));
    }

    void emptyBin(String user) {
        for (BinEntry e : listBin(user)) deleteRecursive(binDir(user).resolve(e.binName()));
    }

    private Path binItem(String user, String binName) {
        if (binName.contains("/") || binName.contains("\\") || binName.contains("..")) {
            throw new CommandException("Invalid item");
        }
        Path p = binDir(user).resolve(binName);
        if (!Files.exists(p)) throw new CommandException("Item not found in the recycle bin");
        return p;
    }

    /** Understands both the current ({@code millis##encoded}) and the legacy ({@code a__b##b}) naming. */
    static String originalPathOf(String binName) {
        if (NEW_BIN_NAME.matcher(binName).matches()) {
            String encoded = binName.substring(binName.indexOf("##") + 2);
            return URLDecoder.decode(encoded, StandardCharsets.UTF_8);
        }
        int hash = binName.lastIndexOf("##");
        String legacy = hash < 0 ? binName : binName.substring(0, hash);
        return legacy.replace("__", "/");
    }

    private static Path uniqueSibling(Path wanted) {
        if (!Files.exists(wanted)) return wanted;
        String name = wanted.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 1; ; i++) {
            Path candidate = wanted.resolveSibling(stem + " (restored" + (i > 1 ? " " + i : "") + ")" + ext);
            if (!Files.exists(candidate)) return candidate;
        }
    }
}
