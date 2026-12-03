package com.filevault.server;

import java.nio.file.Path;

/**
 * Runtime configuration. Every value can be overridden with an environment
 * variable, and the port can also be given as the first command-line argument.
 *
 * <pre>
 * FILEVAULT_PORT       TCP port                     (default 5001)
 * FILEVAULT_DATA_DIR   where user files are stored  (default ./server_files)
 * FILEVAULT_QUOTA_MB   per-user quota in megabytes  (default 5120)
 * </pre>
 */
record ServerConfig(int port, Path dataDir, long quotaBytes, Path usersFile, Path sharesFile) {

    static ServerConfig load(String[] args) {
        int port = intOf(args.length > 0 ? args[0] : System.getenv("FILEVAULT_PORT"), 5001);
        String dir = System.getenv("FILEVAULT_DATA_DIR");
        long quotaMb = intOf(System.getenv("FILEVAULT_QUOTA_MB"), 5120);
        return new ServerConfig(
                port,
                Path.of(dir == null || dir.isBlank() ? "server_files" : dir),
                quotaMb * 1024 * 1024,
                Path.of("users.txt"),
                Path.of("shared_files.txt"));
    }

    private static int intOf(String value, int fallback) {
        try {
            return value == null ? fallback : Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
