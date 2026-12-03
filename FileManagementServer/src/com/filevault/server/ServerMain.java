package com.filevault.server;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

/**
 * FileVault server entry point.
 *
 * <pre>
 *   java -cp out com.filevault.server.ServerMain [port]
 * </pre>
 */
public final class ServerMain {

    private static final Logger LOG = Logger.getLogger(ServerMain.class.getName());

    private ServerMain() { }

    public static void main(String[] args) throws IOException {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "%1$tF %1$tT  %4$-7s %5$s%6$s%n");

        ServerConfig config = ServerConfig.load(args);
        AuthService auth = new AuthService(config.usersFile());
        FileStorage storage = new FileStorage(config.dataDir());
        ShareRegistry shares = new ShareRegistry(config.sharesFile());

        AtomicInteger counter = new AtomicInteger();
        ExecutorService pool = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "client-" + counter.incrementAndGet());
            t.setDaemon(true);
            return t;
        });

        try (ServerSocket server = new ServerSocket(config.port())) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                LOG.info("Shutting down");
                pool.shutdownNow();
            }));
            LOG.info("FileVault server listening on port " + config.port()
                    + "  (data: " + config.dataDir().toAbsolutePath() + ")");

            while (!server.isClosed()) {
                Socket socket = server.accept();
                pool.execute(new ClientHandler(socket, auth, storage, shares, config));
            }
        }
    }
}
