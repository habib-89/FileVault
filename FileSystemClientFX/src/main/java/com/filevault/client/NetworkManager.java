package com.filevault.client;

import javafx.application.Platform;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

/**
 * Client side of the FileVault protocol (see the server README).
 *
 * <p>All requests share one socket, so they must never overlap. Every method is
 * therefore {@code synchronized}, and UI code should use {@link #async} which
 * queues work on a single background thread and delivers results on the JavaFX
 * thread – the interface never blocks on the network.
 */
public final class NetworkManager implements AutoCloseable {

    private static final char US = '\u001F';
    private static final char RS = '\u001E';
    private static final int BUFFER = 64 * 1024;
    private static final int CONNECT_TIMEOUT_MS = 5000;

    // ------------------------------------------------------------------ types

    /** The server refused a request; the message is safe to show to the user. */
    public static final class RemoteException extends IOException {
        private static final long serialVersionUID = 1L;
        public RemoteException(String message) { super(message); }
    }

    public record RemoteEntry(boolean folder, String name, long size, long modified) { }
    public record BinEntry(String id, String originalPath, boolean folder, long size, long modified) { }
    public record SharedEntry(String owner, String path, String name, long size, long modified) { }
    public record UserEntry(String username, long storageBytes) { }
    public record Usage(long used, long quota) { }

    // ----------------------------------------------------------------- state

    private String host = "localhost";
    private int port = 5001;
    private Socket socket;
    private DataInputStream in;
    private DataOutputStream out;

    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "network-io");
        t.setDaemon(true);
        return t;
    });

    public void setServer(String host, int port) {
        this.host = host.trim();
        this.port = port;
    }

    public String getHost() { return host; }
    public int getPort() { return port; }

    public synchronized boolean isConnected() {
        return socket != null && socket.isConnected() && !socket.isClosed();
    }

    // ------------------------------------------------------------ connection

    public synchronized void connect() throws IOException {
        closeSocket();
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
        } catch (SocketTimeoutException e) {
            throw new IOException("Server " + host + ":" + port + " did not respond");
        } catch (IOException e) {
            throw new IOException("Cannot reach server at " + host + ":" + port);
        }
        s.setTcpNoDelay(true);
        socket = s;
        in = new DataInputStream(new BufferedInputStream(s.getInputStream(), BUFFER));
        out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream(), BUFFER));
    }

    @Override
    public void close() {
        synchronized (this) {
            closeSocket();
        }
        worker.shutdownNow();
    }

    private void closeSocket() {
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
                // nothing useful to do
            }
        }
        socket = null;
    }

    // ----------------------------------------------------------------- async

    /** Runs {@code job} on the network thread, then calls back on the JavaFX thread. */
    public <T> void async(Callable<T> job, Consumer<T> onSuccess, Consumer<Throwable> onError) {
        worker.submit(() -> {
            try {
                T result = job.call();
                Platform.runLater(() -> onSuccess.accept(result));
            } catch (Throwable t) {
                Platform.runLater(() -> onError.accept(t));
            }
        });
    }

    // -------------------------------------------------------------- requests

    private String request(String message) throws IOException {
        if (out == null) throw new IOException("Not connected to the server");
        out.writeUTF(message);
        out.flush();
        return in.readUTF();
    }

    private static String args(String... parts) {
        return String.join(String.valueOf(US), parts);
    }

    private static void expectOk(String response) throws RemoteException {
        failIfError(response);
    }

    private static void failIfError(String response) throws RemoteException {
        if (response.startsWith("ERROR ")) throw new RemoteException(response.substring(6));
    }

    private static List<String[]> records(String response) throws RemoteException {
        failIfError(response);
        List<String[]> result = new ArrayList<>();
        if (response.isEmpty()) return result;
        for (String record : response.split(String.valueOf(RS), -1)) {
            result.add(record.split(String.valueOf(US), -1));
        }
        return result;
    }

    private static long num(String s) {
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    // ------------------------------------------------------------------ auth

    public synchronized void login(String username, String password) throws IOException {
        expectOk(request("LOGIN " + args(username, password)));
    }

    public synchronized void register(String username, String password) throws IOException {
        expectOk(request("REGISTER " + args(username, password)));
    }

    // ----------------------------------------------------------------- files

    public synchronized List<RemoteEntry> listDir(String path) throws IOException {
        List<RemoteEntry> list = new ArrayList<>();
        for (String[] f : records(request("LISTDIR " + path))) {
            if (f.length >= 4) list.add(new RemoteEntry(f[0].equals("D"), f[1], num(f[2]), num(f[3])));
        }
        return list;
    }

    /** Every folder in the user's home as a relative path. */
    public synchronized List<String> listFolders() throws IOException {
        List<String> list = new ArrayList<>();
        for (String[] f : records(request("LISTFOLDERS"))) list.add(f[0]);
        return list;
    }

    public synchronized void makeDir(String path) throws IOException { expectOk(request("MKDIR " + path)); }

    /** Moves a file or folder to the recycle bin. */
    public synchronized void delete(String path) throws IOException { expectOk(request("DELETE " + path)); }

    public synchronized void rename(String oldPath, String newPath) throws IOException {
        expectOk(request("RENAME " + args(oldPath, newPath)));
    }

    public synchronized void move(String path, String destFolder) throws IOException {
        expectOk(request("MOVE " + args(path, destFolder)));
    }

    public synchronized Usage usage() throws IOException {
        String r = request("USAGE");
        failIfError(r);
        String[] p = r.split(" ");
        return new Usage(num(p[1]), num(p[2]));
    }

    // -------------------------------------------------------------- transfers

    public synchronized void upload(File file, String remotePath, DoubleConsumer progress) throws IOException {
        long size = file.length();
        out.writeUTF("UPLOAD " + args(remotePath, String.valueOf(size)));
        Throttle t = new Throttle(progress);
        try (InputStream src = Files.newInputStream(file.toPath())) {
            byte[] buf = new byte[BUFFER];
            long sent = 0;
            while (sent < size) {
                int n = src.read(buf, 0, (int) Math.min(buf.length, size - sent));
                if (n < 0) throw new IOException("File changed while uploading: " + file.getName());
                out.write(buf, 0, n);
                sent += n;
                t.update(sent, size);
            }
        }
        out.flush();
        expectOk(in.readUTF());
    }

    public synchronized void download(String remotePath, Path target, DoubleConsumer progress) throws IOException {
        receive("DOWNLOAD " + remotePath, target, progress);
    }

    public synchronized void downloadShared(String owner, String path, Path target, DoubleConsumer progress)
            throws IOException {
        receive("DOWNLOADSHARED " + args(owner, path), target, progress);
    }

    private void receive(String command, Path target, DoubleConsumer progress) throws IOException {
        String header = request(command);
        failIfError(header);
        long size = num(header.substring(3).trim());
        Path part = target.resolveSibling(target.getFileName() + ".part");
        Throttle t = new Throttle(progress);
        try (OutputStream dst = Files.newOutputStream(part)) {
            byte[] buf = new byte[BUFFER];
            long got = 0;
            while (got < size) {
                int n = in.read(buf, 0, (int) Math.min(buf.length, size - got));
                if (n < 0) throw new EOFException("Connection closed during download");
                dst.write(buf, 0, n);
                got += n;
                t.update(got, size);
            }
        } catch (IOException e) {
            Files.deleteIfExists(part);
            throw e;
        }
        Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Reports progress at most once per percent so the UI thread is not flooded. */
    private static final class Throttle {
        private final DoubleConsumer sink;
        private int last = -1;

        Throttle(DoubleConsumer sink) { this.sink = sink; }

        void update(long done, long total) {
            if (sink == null) return;
            int pct = total == 0 ? 100 : (int) (done * 100 / total);
            if (pct != last) {
                last = pct;
                sink.accept(pct / 100.0);
            }
        }
    }

    // ------------------------------------------------------------ recycle bin

    public synchronized List<BinEntry> listBin() throws IOException {
        List<BinEntry> list = new ArrayList<>();
        for (String[] f : records(request("LISTBIN"))) {
            if (f.length >= 6) list.add(new BinEntry(f[1], f[2], f[3].equals("1"), num(f[4]), num(f[5])));
        }
        return list;
    }

    public synchronized void restore(String id) throws IOException { expectOk(request("RESTORE " + id)); }
    public synchronized void purge(String id) throws IOException { expectOk(request("PERMANENTDELETE " + id)); }
    public synchronized void emptyBin() throws IOException { expectOk(request("EMPTYBIN")); }

    // ---------------------------------------------------------------- sharing

    public synchronized void share(String user, String path) throws IOException {
        expectOk(request("SHARE " + args(user, path)));
    }

    public synchronized List<SharedEntry> listShared() throws IOException {
        List<SharedEntry> list = new ArrayList<>();
        for (String[] f : records(request("LISTSHARED"))) {
            if (f.length >= 6) list.add(new SharedEntry(f[1], f[2], f[3], num(f[4]), num(f[5])));
        }
        return list;
    }

    // ------------------------------------------------------------------ admin

    public synchronized List<UserEntry> listUsers() throws IOException {
        List<UserEntry> list = new ArrayList<>();
        for (String[] f : records(request("LISTUSERS"))) {
            if (f.length >= 3) list.add(new UserEntry(f[1], num(f[2])));
        }
        return list;
    }

    public synchronized List<RemoteEntry> viewUserFiles(String user, String path) throws IOException {
        List<RemoteEntry> list = new ArrayList<>();
        for (String[] f : records(request("VIEWUSERFILES " + args(user, path)))) {
            if (f.length >= 4) list.add(new RemoteEntry(f[0].equals("D"), f[1], num(f[2]), num(f[3])));
        }
        return list;
    }

    public synchronized void deleteUser(String user) throws IOException { expectOk(request("DELETEUSER " + user)); }
}
