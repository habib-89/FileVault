package com.filevault.server;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Persists "user A shared file F with user B" records in {@code shared_files.txt}
 * using the original {@code owner|target|path|filename} line format.
 */
final class ShareRegistry {

    record Share(String owner, String target, String path, String name) {
        String toLine() {
            return owner + "|" + target + "|" + path + "|" + name;
        }
    }

    private static final Logger LOG = Logger.getLogger(ShareRegistry.class.getName());

    private final Path file;
    private final Set<Share> shares = new LinkedHashSet<>();

    ShareRegistry(Path file) {
        this.file = file;
        load();
    }

    synchronized boolean add(Share share) {
        boolean added = shares.add(share);
        if (added) save();
        return added;
    }

    synchronized boolean remove(String owner, String target, String path) {
        boolean removed = shares.removeIf(s ->
                s.owner().equals(owner) && s.target().equals(target) && s.path().equals(path));
        if (removed) save();
        return removed;
    }

    synchronized boolean isShared(String owner, String target, String path) {
        return shares.stream().anyMatch(s ->
                s.owner().equals(owner) && s.target().equals(target) && s.path().equals(path));
    }

    synchronized List<Share> sharedWith(String target) {
        return shares.stream().filter(s -> s.target().equals(target)).toList();
    }

    /** Drops every share the user owns or received (used when an account is deleted). */
    synchronized void removeUser(String user) {
        if (shares.removeIf(s -> s.owner().equals(user) || s.target().equals(user))) save();
    }

    private void load() {
        if (!Files.exists(file)) return;
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String[] p = line.split("\\|", 4);   // duplicates collapse because shares is a Set
                if (p.length == 4) shares.add(new Share(p[0], p[1], p[2], p[3]));
            }
        } catch (IOException e) {
            LOG.severe("Could not read " + file + ": " + e.getMessage());
        }
    }

    private void save() {
        List<String> lines = new ArrayList<>();
        shares.forEach(s -> lines.add(s.toLine()));
        try {
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(tmp, lines, StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOG.severe("Could not save " + file + ": " + e.getMessage());
        }
    }
}
