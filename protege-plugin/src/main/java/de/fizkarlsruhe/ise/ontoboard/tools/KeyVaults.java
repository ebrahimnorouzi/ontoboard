package de.fizkarlsruhe.ise.ontoboard.tools;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The store for remembered secrets on this system, and what the three stores share: one timeout,
 * and a failure said without the secret.
 */
public final class KeyVaults {

    /**
     * How long a store may take. A keychain asking to be unlocked with nobody there to answer is
     * what this bounds: the fallback is then said, not waited for.
     */
    static final long TIMEOUT_MILLIS = 20000L;

    /** The most of a program's complaint that is quoted. */
    private static final int QUOTED = 300;

    private KeyVaults() {
    }

    /** This system's store: Windows', macOS's or Linux's; null on any other system. */
    public static KeyVault forThisSystem(SecretProcess process, BlobStore blobs) {
        return forSystem(System.getProperty("os.name", ""), process, blobs);
    }

    static KeyVault forSystem(String osName, SecretProcess process, BlobStore blobs) {
        String os = osName.toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            return new WindowsKeyVault(process, blobs);
        }
        if (os.contains("mac") || os.contains("darwin")) {
            return new MacKeyVault(process);
        }
        if (os.contains("linux")) {
            return new LinuxKeyVault(process);
        }
        return null;
    }

    /** Runs a store's program; one that did not answer in time is a failure, said. */
    static SecretProcess.Result run(KeyVault vault, SecretProcess process, List<String> command,
            byte[] stdin) throws IOException {
        SecretProcess.Result result = process.run(command, stdin, TIMEOUT_MILLIS);
        if (result.timedOut()) {
            throw new IOException(capitalised(vault.where()) + " did not answer within "
                    + TIMEOUT_MILLIS / 1000 + " seconds (" + named(command) + ").");
        }
        return result;
    }

    /** A program's failure, with what it said and none of {@code secrets}, nor their base64. */
    static IOException failed(KeyVault vault, List<String> command, SecretProcess.Result result,
            String... secrets) {
        String said = said(result, secrets);
        return new IOException(capitalised(vault.where()) + " failed (" + named(command)
                + ", exit " + result.exit() + ")"
                + (said.isEmpty() ? ", and said nothing." : ": " + said));
    }

    /**
     * What a program wrote to its error stream, on one line, with none of {@code secrets}, nor
     * their base64: that is the secret too, for anyone who decodes it.
     */
    static String said(SecretProcess.Result result, String... secrets) {
        String said = text(result.stderr());
        List<String> hidden = new ArrayList<String>();
        for (String secret : secrets) {
            if (!secret.isEmpty()) {
                hidden.add(secret);
                hidden.add(base64(secret));
            }
        }
        // The longest first: a secret inside its own base64 must not leave the rest of it.
        Collections.sort(hidden, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return b.length() - a.length();
            }
        });
        for (String secret : hidden) {
            said = said.replace(secret, "[...]");
        }
        said = said.replaceAll("\\s+", " ").trim();
        return said.length() > QUOTED ? said.substring(0, QUOTED) + "..." : said;
    }

    static String base64(String secret) {
        return Base64.getEncoder().encodeToString(secret.getBytes(StandardCharsets.UTF_8));
    }

    /** A secret a store gave back as base64; anything else is a failure, said. */
    static String fromBase64(KeyVault vault, String encoded) throws IOException {
        try {
            return new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException notBase64) {
            throw new IOException(capitalised(vault.where())
                    + " gave back something that is not base64, so not what it was given.");
        }
    }

    static void requireSecret(String secret) {
        if (secret == null || secret.isEmpty()) {
            throw new IllegalArgumentException("Nothing to keep: an empty secret is removed.");
        }
    }

    static String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }

    static String capitalised(String words) {
        return words.isEmpty() ? words
                : Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    /** The program, and its command when it has one: "secret-tool store". */
    private static String named(List<String> command) {
        String program = command.get(0).replaceAll(".*[\\\\/]", "");
        return command.size() > 1 && !command.get(1).startsWith("-")
                ? program + " " + command.get(1) : program;
    }
}
