package com.filevault.server;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * User accounts and credential verification.
 *
 * <p>Passwords are stored as salted PBKDF2-HMAC-SHA256 hashes
 * ({@code pbkdf2$iterations$salt$hash}). Accounts written by older versions of
 * the server with a plain-text password are upgraded automatically on startup.
 */
final class AuthService {

    static final String ADMIN = "admin";

    private static final Logger LOG = Logger.getLogger(AuthService.class.getName());
    private static final String PREFIX = "pbkdf2";
    private static final int ITERATIONS = 120_000;
    private static final int SALT_BYTES = 16;
    private static final int HASH_BITS = 256;

    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{2,31}");
    private static final Set<String> RESERVED = Set.of(
            "con", "prn", "aux", "nul", "com1", "com2", "com3", "com4", "com5",
            "com6", "com7", "com8", "com9", "lpt1", "lpt2", "lpt3", "lpt4",
            "lpt5", "lpt6", "lpt7", "lpt8", "lpt9");

    static final int MIN_PASSWORD = 6;
    private static final int MAX_PASSWORD = 128;

    private final Path file;
    private final Map<String, String> users = new LinkedHashMap<>();
    private final SecureRandom random = new SecureRandom();
    /** Verified against when a username is unknown, so timing does not reveal valid names. */
    private final String decoyHash;

    AuthService(Path file) {
        this.file = file;
        this.decoyHash = hash("decoy-password", newSalt());
        load();
        if (users.isEmpty()) {
            createInitialAdmin();
        }
    }

    // ------------------------------------------------------------------ queries

    synchronized boolean authenticate(String username, String password) {
        String stored = users.get(username);
        boolean known = stored != null;
        boolean ok = verify(password, known ? stored : decoyHash);
        return known && ok;
    }

    synchronized boolean exists(String username) {
        return users.containsKey(username);
    }

    synchronized List<String> allUsers() {
        return new ArrayList<>(users.keySet());
    }

    // ---------------------------------------------------------------- mutations

    /** @return {@code null} on success, otherwise a message explaining why registration failed. */
    synchronized String register(String username, String password) {
        String problem = validateUsername(username);
        if (problem == null) problem = validatePassword(password);
        if (problem != null) return problem;

        // Folders live on case-insensitive file systems on Windows/macOS, so
        // "Admin" must not be allowed to coexist with "admin".
        for (String existing : users.keySet()) {
            if (existing.equalsIgnoreCase(username)) return "Username is already taken";
        }
        users.put(username, hash(password, newSalt()));
        save();
        return null;
    }

    synchronized boolean delete(String username) {
        if (ADMIN.equals(username) || !users.containsKey(username)) return false;
        users.remove(username);
        save();
        return true;
    }

    // --------------------------------------------------------------- validation

    static String validateUsername(String username) {
        if (username == null || !USERNAME.matcher(username).matches()) {
            return "Username must be 3–32 characters: letters, digits, '.', '_' or '-'";
        }
        if (RESERVED.contains(username.toLowerCase(Locale.ROOT))) {
            return "That username is reserved";
        }
        return null;
    }

    static String validatePassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD) {
            return "Password must be at least " + MIN_PASSWORD + " characters";
        }
        if (password.length() > MAX_PASSWORD) return "Password is too long";
        if (password.chars().anyMatch(Character::isISOControl)) return "Password contains invalid characters";
        return null;
    }

    // ------------------------------------------------------------------ hashing

    private byte[] newSalt() {
        byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        return salt;
    }

    private static String hash(String password, byte[] salt) {
        return PREFIX + '$' + ITERATIONS + '$'
                + Base64.getEncoder().encodeToString(salt) + '$'
                + Base64.getEncoder().encodeToString(derive(password, salt, ITERATIONS));
    }

    private static byte[] derive(String password, byte[] salt, int iterations) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, HASH_BITS);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2 is not available", e);
        }
    }

    private static boolean verify(String password, String stored) {
        String[] p = stored.split("\\$");
        if (p.length != 4 || !PREFIX.equals(p[0])) return false;
        try {
            int iterations = Integer.parseInt(p[1]);
            byte[] salt = Base64.getDecoder().decode(p[2]);
            byte[] expected = Base64.getDecoder().decode(p[3]);
            return MessageDigest.isEqual(expected, derive(password, salt, iterations));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    // -------------------------------------------------------------- persistence

    private void load() {
        if (!Files.exists(file)) return;
        boolean migrated = false;
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                int colon = line.indexOf(':');
                if (colon <= 0) continue;
                String name = line.substring(0, colon).trim();
                String value = line.substring(colon + 1).trim();
                if (name.isEmpty() || value.isEmpty()) continue;
                if (!value.startsWith(PREFIX + "$")) {   // legacy plain-text entry
                    value = hash(value, newSalt());
                    migrated = true;
                }
                users.put(name, value);
            }
        } catch (IOException e) {
            LOG.severe("Could not read " + file + ": " + e.getMessage());
        }
        if (migrated) {
            LOG.info("Upgraded plain-text passwords in " + file + " to salted hashes");
            save();
        }
    }

    private void save() {
        List<String> lines = new ArrayList<>();
        users.forEach((name, hash) -> lines.add(name + ":" + hash));
        try {
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(tmp, lines, StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOG.severe("Could not save " + file + ": " + e.getMessage());
        }
    }

    /** First run: create an administrator with a random password and print it once. */
    private void createInitialAdmin() {
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";
        StringBuilder password = new StringBuilder();
        for (int i = 0; i < 12; i++) password.append(chars.charAt(random.nextInt(chars.length())));
        users.put(ADMIN, hash(password.toString(), newSalt()));
        save();
        LOG.warning("""

                ============================================================
                 First start: administrator account created
                   username: %s
                   password: %s
                 Change it by deleting the line in users.txt and restarting.
                ============================================================""".formatted(ADMIN, password));
    }
}
