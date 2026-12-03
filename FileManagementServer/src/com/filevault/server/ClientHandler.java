package com.filevault.server;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import static com.filevault.server.Protocol.ERROR_PREFIX;
import static com.filevault.server.Protocol.OK;
import static com.filevault.server.Protocol.RS;
import static com.filevault.server.Protocol.US;

/** Serves one connected client: reads commands, executes them, writes replies. */
final class ClientHandler implements Runnable {

    private static final Logger LOG = Logger.getLogger(ClientHandler.class.getName());
    private static final int BUFFER = 64 * 1024;
    private static final int MAX_LOGIN_FAILURES = 5;

    private final Socket socket;
    private final AuthService auth;
    private final FileStorage storage;
    private final ShareRegistry shares;
    private final ServerConfig config;

    private DataInputStream in;
    private DataOutputStream out;
    private String user;
    private int failedLogins;

    ClientHandler(Socket socket, AuthService auth, FileStorage storage,
                  ShareRegistry shares, ServerConfig config) {
        this.socket = socket;
        this.auth = auth;
        this.storage = storage;
        this.shares = shares;
        this.config = config;
    }

    // ------------------------------------------------------------------ loop

    @Override
    public void run() {
        String peer = String.valueOf(socket.getRemoteSocketAddress());
        LOG.info("Connected: " + peer);
        try (socket) {
            in = new DataInputStream(new BufferedInputStream(socket.getInputStream(), BUFFER));
            out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream(), BUFFER));
            while (true) {
                handle(in.readUTF());
            }
        } catch (EOFException normalClose) {
            // client went away
        } catch (IOException e) {
            LOG.fine("Connection error (" + peer + "): " + e.getMessage());
        } finally {
            LOG.info("Disconnected: " + peer + (user == null ? "" : " (" + user + ")"));
        }
    }

    private void handle(String message) throws IOException {
        int space = message.indexOf(' ');
        String command = (space < 0 ? message : message.substring(0, space)).toUpperCase(Locale.ROOT);
        String arg = space < 0 ? "" : message.substring(space + 1);

        try {
            switch (command) {
                case "LOGIN" -> login(arg);
                case "REGISTER" -> register(arg);
                default -> {
                    if (user == null) throw new CommandException("Not logged in");
                    dispatch(command, arg);
                }
            }
        } catch (CommandException e) {
            error(e.getMessage());
        } catch (RuntimeException e) {
            LOG.warning("Command " + command + " failed: " + e);
            error("Unexpected server error");
        }
    }

    private void dispatch(String command, String arg) throws IOException {
        // never log LOGIN/REGISTER arguments (they contain passwords) – handled above
        LOG.fine(user + " " + command + " " + arg.replace(US, '|'));
        switch (command) {
            case "LISTDIR" -> listDir(arg);
            case "LISTFOLDERS" -> reply(String.join(String.valueOf(RS), storage.listFolders(user)));
            case "MKDIR" -> mkdir(arg);
            case "DELETE" -> delete(arg);
            case "RENAME" -> rename(arg);
            case "MOVE" -> move(arg);
            case "UPLOAD" -> upload(arg);
            case "DOWNLOAD" -> sendFile(storage.resolve(user, arg));
            case "USAGE" -> reply(OK + " " + storage.sizeOf(storage.userRoot(user)) + " " + config.quotaBytes());

            case "LISTBIN" -> listBin();
            case "RESTORE" -> { storage.restore(user, arg.strip()); ok(); }
            case "PERMANENTDELETE" -> { storage.purge(user, arg.strip()); ok(); }
            case "EMPTYBIN" -> { storage.emptyBin(user); ok(); }

            case "SHARE" -> share(arg);
            case "UNSHARE" -> unshare(arg);
            case "LISTSHARED" -> listShared();
            case "DOWNLOADSHARED" -> downloadShared(arg);

            case "LISTUSERS" -> { requireAdmin(); listUsers(); }
            case "VIEWUSERFILES" -> { requireAdmin(); viewUserFiles(arg); }
            case "DELETEUSER" -> { requireAdmin(); deleteUser(arg.strip()); }
            default -> throw new CommandException("Unknown command");
        }
    }

    // -------------------------------------------------------- authentication

    private void login(String arg) throws IOException {
        String[] p = fields(arg, 2);
        if (failedLogins >= MAX_LOGIN_FAILURES) {
            error("Too many failed attempts – reconnect and try again later");
            throw new EOFException("login throttled");
        }
        if (auth.authenticate(p[0], p[1])) {
            user = p[0];
            storage.ensureUserRoot(user);
            LOG.info("Login: " + user);
            ok();
        } else {
            failedLogins++;
            LOG.warning("Failed login for '" + p[0] + "'");
            pause(400);   // slows down password guessing
            error("Invalid username or password");
        }
    }

    private void register(String arg) throws IOException {
        String[] p = fields(arg, 2);
        String problem = auth.register(p[0], p[1]);
        if (problem != null) throw new CommandException(problem);
        storage.ensureUserRoot(p[0]);
        LOG.info("Registered: " + p[0]);
        ok();
    }

    private void requireAdmin() {
        if (!AuthService.ADMIN.equals(user)) throw new CommandException("Unauthorized");
    }

    // ---------------------------------------------------------- file commands

    private void listDir(String arg) throws IOException {
        Path dir = storage.resolve(user, arg);
        if (!Files.isDirectory(dir)) throw new CommandException("Folder not found");
        reply(entries(storage.list(dir)));
    }

    private void mkdir(String arg) throws IOException {
        Path dir = storage.resolve(user, arg);
        if (dir.equals(storage.userRoot(user))) throw new CommandException("Invalid folder name");
        if (Files.exists(dir)) throw new CommandException("A file or folder with that name already exists");
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new CommandException("Could not create folder");
        }
        ok();
    }

    private void delete(String arg) throws IOException {
        Path target = storage.resolve(user, arg);
        if (!Files.exists(target)) throw new CommandException("Item not found");
        storage.moveToBin(user, target);
        ok();
    }

    private void rename(String arg) throws IOException {
        String[] p = fields(arg, 2);
        Path from = storage.resolve(user, p[0]);
        Path to = storage.resolve(user, p[1]);
        if (from.equals(storage.userRoot(user)) || to.equals(storage.userRoot(user))) {
            throw new CommandException("Invalid path");
        }
        if (!Files.exists(from)) throw new CommandException("Item not found");
        if (Files.exists(to)) throw new CommandException("An item with that name already exists");
        storage.move(from, to);
        ok();
    }

    private void move(String arg) throws IOException {
        String[] p = fields(arg, 2);
        Path source = storage.resolve(user, p[0]);
        Path destDir = storage.resolve(user, p[1]);
        if (source.equals(storage.userRoot(user)) || !Files.exists(source)) {
            throw new CommandException("Item not found");
        }
        if (!Files.isDirectory(destDir)) throw new CommandException("Destination folder not found");
        if (destDir.startsWith(source)) throw new CommandException("Cannot move a folder into itself");
        Path target = destDir.resolve(source.getFileName());
        if (target.equals(source)) throw new CommandException("Item is already in that folder");
        if (Files.exists(target)) throw new CommandException("An item with that name already exists there");
        storage.move(source, target);
        ok();
    }

    private void upload(String arg) throws IOException {
        String[] p = fields(arg, 2);
        long size;
        try {
            size = Long.parseLong(p[1].strip());
        } catch (NumberFormatException e) {
            throw new CommandException("Malformed upload request");
        }
        if (size < 0) throw new CommandException("Malformed upload request");

        // The client streams the bytes right behind the command, so every
        // rejection below must first swallow them or the stream desynchronises.
        Path dest;
        try {
            dest = storage.resolve(user, p[0]);
            if (dest.equals(storage.userRoot(user)) || Files.isDirectory(dest)) {
                throw new CommandException("Invalid file name");
            }
            long used = storage.sizeOf(storage.userRoot(user));
            if (used + size > config.quotaBytes()) throw new CommandException("Storage quota exceeded");
        } catch (CommandException e) {
            in.skipNBytes(size);
            throw e;
        }

        Path tmp = storage.newTempFile();
        boolean diskOk = true;
        try (OutputStream file = Files.newOutputStream(tmp)) {
            byte[] buffer = new byte[BUFFER];
            long remaining = size;
            while (remaining > 0) {
                int read = in.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                if (read < 0) throw new EOFException("client closed during upload");
                remaining -= read;
                if (diskOk) {
                    try {
                        file.write(buffer, 0, read);
                    } catch (IOException e) {
                        diskOk = false;   // keep draining the socket, report afterwards
                    }
                }
            }
        } catch (IOException e) {
            Files.deleteIfExists(tmp);
            throw e;
        }

        if (!diskOk) {
            Files.deleteIfExists(tmp);
            throw new CommandException("Server could not write the file");
        }
        try {
            Files.createDirectories(dest.getParent());
            Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Files.deleteIfExists(tmp);
            throw new CommandException("Server could not save the file");
        }
        LOG.info(user + " uploaded " + storage.relative(user, dest) + " (" + size + " bytes)");
        ok();
    }

    private void sendFile(Path file) throws IOException {
        if (!Files.isRegularFile(file)) throw new CommandException("File not found");
        long size = Files.size(file);
        out.writeUTF(OK + " " + size);
        try (InputStream src = Files.newInputStream(file)) {
            byte[] buffer = new byte[BUFFER];
            long remaining = size;
            while (remaining > 0) {
                int read = src.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                if (read < 0) throw new IOException("file shrank while sending");
                out.write(buffer, 0, read);
                remaining -= read;
            }
        }
        out.flush();
    }

    // ------------------------------------------------------------ recycle bin

    private void listBin() throws IOException {
        reply(storage.listBin(user).stream()
                .map(e -> join("B", e.binName(), e.originalPath(),
                        e.directory() ? "1" : "0", String.valueOf(e.size()), String.valueOf(e.modified())))
                .collect(Collectors.joining(String.valueOf(RS))));
    }

    // ---------------------------------------------------------------- sharing

    private void share(String arg) throws IOException {
        String[] p = fields(arg, 2);
        String target = p[0].strip();
        String path = FileStorage.clean(p[1]);
        if (!auth.exists(target)) throw new CommandException("User not found");
        if (target.equals(user)) throw new CommandException("You cannot share a file with yourself");
        if (path.contains("|")) throw new CommandException("This file name cannot be shared");
        Path file = storage.resolve(user, path);
        if (!Files.isRegularFile(file)) throw new CommandException("File not found");

        shares.add(new ShareRegistry.Share(user, target, path, file.getFileName().toString()));
        LOG.info(user + " shared " + path + " with " + target);
        ok();
    }

    private void unshare(String arg) throws IOException {
        String[] p = fields(arg, 2);
        shares.remove(user, p[0].strip(), FileStorage.clean(p[1]));
        ok();
    }

    private void listShared() throws IOException {
        StringBuilder sb = new StringBuilder();
        for (ShareRegistry.Share s : shares.sharedWith(user)) {
            Path file;
            try {
                file = storage.resolve(s.owner(), s.path());
            } catch (CommandException e) {
                continue;
            }
            if (!Files.isRegularFile(file)) continue;   // file was deleted or renamed since sharing
            if (sb.length() > 0) sb.append(RS);
            sb.append(join("S", s.owner(), s.path(), s.name(),
                    String.valueOf(Files.size(file)), String.valueOf(Files.getLastModifiedTime(file).toMillis())));
        }
        reply(sb.toString());
    }

    private void downloadShared(String arg) throws IOException {
        String[] p = fields(arg, 2);
        String owner = p[0].strip();
        String path = FileStorage.clean(p[1]);
        if (!shares.isShared(owner, user, path)) throw new CommandException("Not authorized");
        sendFile(storage.resolve(owner, path));
    }

    // ------------------------------------------------------------------ admin

    private void listUsers() throws IOException {
        reply(auth.allUsers().stream()
                .map(u -> join("U", u, String.valueOf(storage.sizeOf(storage.userRoot(u)))))
                .collect(Collectors.joining(String.valueOf(RS))));
    }

    private void viewUserFiles(String arg) throws IOException {
        String[] p = fields(arg.indexOf(US) < 0 ? arg + US : arg, 2);
        String target = p[0].strip();
        if (!auth.exists(target)) throw new CommandException("User not found");
        Path dir = storage.resolve(target, p[1]);
        if (!Files.isDirectory(dir)) throw new CommandException("Folder not found");
        reply(entries(storage.list(dir)));
    }

    private void deleteUser(String target) throws IOException {
        if (AuthService.ADMIN.equals(target)) throw new CommandException("The administrator cannot be deleted");
        if (!auth.delete(target)) throw new CommandException("User not found");
        storage.deleteRecursive(storage.userRoot(target));
        shares.removeUser(target);
        LOG.info("Admin deleted user " + target);
        ok();
    }

    // ---------------------------------------------------------------- helpers

    private static String entries(List<FileStorage.Entry> list) {
        return list.stream()
                .map(e -> join(e.directory() ? "D" : "F", e.name(),
                        String.valueOf(e.size()), String.valueOf(e.modified())))
                .collect(Collectors.joining(String.valueOf(RS)));
    }

    private static String join(String... fields) {
        return String.join(String.valueOf(US), fields);
    }

    /** Splits {@code arg} into exactly {@code count} US-separated fields. */
    private static String[] fields(String arg, int count) {
        String[] p = arg.split(String.valueOf(US), -1);
        if (p.length != count) throw new CommandException("Malformed request");
        return p;
    }

    private void ok() throws IOException {
        reply(OK);
    }

    private void error(String message) throws IOException {
        reply(ERROR_PREFIX + message);
    }

    private void reply(String text) throws IOException {
        out.writeUTF(text);
        out.flush();
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
