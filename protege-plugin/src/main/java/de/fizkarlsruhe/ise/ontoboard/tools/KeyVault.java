package de.fizkarlsruhe.ise.ontoboard.tools;

import java.io.IOException;

/**
 * The operating system's own store for a secret OntoBoard remembers - a model's API key, the
 * collaboration token - instead of Protégé's preferences, which are plain text on disk
 * ({@link PreferenceStorage#where}).
 *
 * <p>Every call but {@link #where} and {@link #available} may start a program and wait for it, at
 * most 20 seconds: never on the event thread. A secret never goes into a program's arguments,
 * where anything running as the same person can read them; it travels on standard input.
 *
 * <p>{@code account} names what is kept, the same in every store: on Windows the name of its
 * protected copy in the preferences, on macOS the keychain item's account, on Linux the
 * {@code account} attribute; the service is {@code ontoboard} on both.
 */
public interface KeyVault {

    /** The store, in words a person can check: "your login keychain". */
    String where();

    /**
     * Whether this store can be tried here: its program is there. Only a round trip says whether
     * it works, so this starts nothing.
     */
    boolean available();

    /** Keeps {@code secret}, which is not empty, under {@code account}; or says why not. */
    void put(String account, String secret) throws IOException;

    /** The secret kept under {@code account}, or "" when there is none. */
    String get(String account) throws IOException;

    /** Removes what is kept under {@code account}; nothing kept is not a failure. */
    void remove(String account) throws IOException;
}
