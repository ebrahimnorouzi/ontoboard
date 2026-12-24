package de.fizkarlsruhe.ise.ontoboard.tools;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.protege.editor.core.prefs.Preferences;

/**
 * The secrets a person chose to remember (K1, 1.160.0) - the assistant's API keys and the
 * collaboration token: in the operating system's own store when there is one, Protégé's
 * preferences then holding only the tick and a marker that the secret is in the store; as plain
 * text in the preferences, as before, when there is none. Where each part lives is the
 * {@link Names}' choice.
 *
 * <p><b>Nothing here starts a program on the calling thread.</b> The store is read once, in the
 * background, when the first preferences are made ({@link #preload}); a secret is given to it in
 * the background too, and every answer comes from memory meanwhile. A secret 1.159.0 left as
 * plain text is moved only once the store gives it back unchanged. A newer action on a name
 * always wins over older background work on it: each action counts the name's generation up, and
 * background work changes nothing once its generation is gone.
 */
public final class RememberedKeys {

    /** Where one remembered secret's parts live in Protégé's preferences, by its name. */
    public interface Names {

        /** The tick: the person asked for it to be remembered. */
        String flag(String name);

        /** The secret as plain text: where no store works, or until it is moved. */
        String plain(String name);

        /** That the secret is in the store. */
        String marker(String name);

        /** The store's account for it; on Windows, the preference holding the protected copy. */
        String account(String name);

        /** What it is, for the words: "key", "token". */
        String what();
    }

    /** One thread for every store's programs in this Protégé, in order, gone when idle. */
    private static Executor shared;

    private final Preferences preferences;
    private final Names names;
    /** The store in use: null when there is none, or when its program is not there. */
    private final KeyVault vault;
    /** A store whose program is not there, kept to say so; null otherwise. */
    private final KeyVault missing;
    private final Executor background;

    /** The secrets the store gave back or was given, by name. */
    private final Map<String, String> read = new ConcurrentHashMap<String, String>();
    private final Map<String, Integer> generations = new HashMap<String, Integer>();
    private final List<Runnable> listeners = new ArrayList<Runnable>();
    /** Told after each answer of the store (Settings' words, Task 36). */
    private final CopyOnWriteArrayList<Runnable> watchers = new CopyOnWriteArrayList<Runnable>();
    private boolean preloading;
    private boolean loaded;
    /** Why a secret is not where it should be, by name. */
    private final Map<String, String> problems = new ConcurrentHashMap<String, String>();
    /** The names whose secret the store did not take: their words say plain text. */
    private final Set<String> plainAfterFailure = ConcurrentHashMap.newKeySet();

    /** With a store, whose programs run on {@code background}; a null store is none. */
    public RememberedKeys(Preferences preferences, Names names, KeyVault vault,
            Executor background) {
        this.preferences = preferences;
        this.names = names;
        boolean usable = vault != null && vault.available();
        this.vault = usable ? vault : null;
        this.missing = usable ? null : vault;
        this.background = background;
    }

    /**
     * The secrets under {@code names} in Protégé's {@code preferences}, with this system's store
     * and the one thread every store's programs share. Outside Protégé - a test - these are this
     * account's real preferences, so there is no store and nothing is moved out of them.
     */
    public static RememberedKeys inProtege(final Preferences preferences, Names names) {
        KeyVault vault = insideProtege()
                ? KeyVaults.forThisSystem(SecretProcess.SYSTEM, new BlobStore() {
                    @Override
                    public String get(String name) {
                        return preferences.getString(name, "");
                    }

                    @Override
                    public void put(String name, String blob) {
                        preferences.putString(name, blob);
                    }

                    @Override
                    public void remove(String name) {
                        preferences.putString(name, "");
                    }
                })
                : null;
        return new RememberedKeys(preferences, names, vault, sharedBackground());
    }

    /**
     * "in <the store>" or "as plain text in <where>", for a {@link #description}: Settings and
     * the collaboration dialog say "Stored " before it.
     */
    public static String placed(String description) {
        return (description.startsWith("plain text") ? "as " : "in ") + description;
    }

    /**
     * Once: reads the secrets kept in the store and moves 1.159.0's plain ones there, in the
     * background, then tells whoever asked ({@link #whenRead}).
     */
    public void preload(Collection<String> toRead) {
        final List<String> all = new ArrayList<String>(toRead);
        final Map<String, Integer> at = new HashMap<String, Integer>();
        synchronized (this) {
            if (preloading) {
                return;
            }
            preloading = true;
            if (vault == null) {
                loaded = true;
                return;
            }
            for (String name : all) {
                at.put(name, generation(name));
            }
        }
        background.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    for (String name : all) {
                        readOrMove(name, at.get(name));
                    }
                } finally {
                    told();
                    changed();
                }
            }
        });
    }

    /** Told after each answer of the store, on the thread that got it, until unwatched. */
    public void watch(Runnable watcher) {
        watchers.addIfAbsent(watcher);
    }

    public void unwatch(Runnable watcher) {
        watchers.remove(watcher);
    }

    /** Runs once the store has been read, on the thread that read it; never once it has been. */
    public void whenRead(Runnable listener) {
        synchronized (this) {
            if (!loaded) {
                listeners.add(listener);
            }
        }
    }

    /** Never starts a program: the secret read or given in this session, else the plain one. */
    public String get(String name) {
        if (!preferences.getBoolean(flag(name), false)) {
            return "";
        }
        String kept = read.get(name);
        return kept != null ? kept : preferences.getString(plain(name), "").trim();
    }

    /** The tick, and the marker or a secret known: never the store itself. */
    public boolean isRemembered(String name) {
        if (!preferences.getBoolean(flag(name), false)) {
            return false;
        }
        return (vault != null && preferences.getBoolean(marker(name), false))
                || read.containsKey(name)
                || !preferences.getString(plain(name), "").trim().isEmpty();
    }

    /** Kept in memory at once and given to the store in the background; plain without one. */
    public void remember(final String name, String secret) {
        final String trimmed = secret == null ? "" : secret.trim();
        if (vault == null) {
            preferences.putBoolean(flag(name), true);
            preferences.putString(plain(name), trimmed);
            unmark(name);
            return;
        }
        if (trimmed.isEmpty()) {
            drop(name, true);
            return;
        }
        final int generation;
        synchronized (this) {
            generation = next(name);
            read.put(name, trimmed);
            preferences.putBoolean(flag(name), true);
            clearTrouble(name);
        }
        background.execute(new Runnable() {
            @Override
            public void run() {
                keep(name, trimmed, generation);
                changed();
            }
        });
    }

    public void forget(String name) {
        drop(name, false);
    }

    /** The store in use, or where the plain text is when there is none. */
    public String description() {
        if (vault == null) {
            return plainWords();
        }
        return vault.where();
    }

    /** Where this name's secret is: plain text too when the store did not take it. */
    public String description(String name) {
        if (vault == null || plainAfterFailure.contains(name)) {
            return plainWords();
        }
        return vault.where();
    }

    /** Empty, or why no secret can go to the store on this computer. */
    public String problem() {
        if (missing != null) {
            return capitalised(missing.where()) + " is not available on this computer.";
        }
        return "";
    }

    /** Empty, or why this name's secret is plain text or could not be read. */
    public String problem(String name) {
        if (missing != null) {
            return problem();
        }
        String why = problems.get(name);
        return why == null ? "" : why;
    }

    private static String plainWords() {
        return "plain text in " + PreferenceStorage.where();
    }

    private void readOrMove(String name, int generation) {
        if (!isCurrent(name, generation) || !preferences.getBoolean(flag(name), false)) {
            return;
        }
        if (preferences.getBoolean(marker(name), false)) {
            try {
                String secret = vault.get(account(name)).trim();
                synchronized (this) {
                    if (isCurrent(name, generation) && !secret.isEmpty()) {
                        read.put(name, secret);
                    }
                }
            } catch (IOException unreadable) {
                synchronized (this) {
                    if (isCurrent(name, generation)) {
                        problems.put(name, said(unreadable));
                    }
                }
            }
            return;
        }
        String text = preferences.getString(plain(name), "").trim();
        if (!text.isEmpty()) {
            keep(name, text, generation);
        }
    }

    /** Gives the store a secret and reads it back: the plain text goes only if they match. */
    private void keep(String name, String secret, int generation) {
        if (!isCurrent(name, generation)) {
            return;
        }
        String account = account(name);
        String back;
        try {
            vault.put(account, secret);
            back = vault.get(account);
        } catch (IOException failed) {
            plainBecause(name, secret, generation, said(failed));
            return;
        }
        synchronized (this) {
            if (!isCurrent(name, generation)) {
                return;
            }
            if (!secret.equals(back)) {
                plainBecause(name, secret, generation, capitalised(vault.where())
                        + " gave back another " + names.what() + ", so it stays as plain text.");
                return;
            }
            // Memory first, so a look meanwhile still finds the secret.
            read.put(name, secret);
            preferences.putString(plain(name), "");
            preferences.putBoolean(marker(name), true);
        }
    }

    private synchronized void plainBecause(String name, String secret, int generation,
            String why) {
        if (!isCurrent(name, generation)) {
            return;
        }
        preferences.putString(plain(name), secret);
        preferences.putBoolean(marker(name), false);
        problems.put(name, why);
        plainAfterFailure.add(name);
    }

    private void clearTrouble(String name) {
        problems.remove(name);
        plainAfterFailure.remove(name);
    }

    /** Forgets the secret, keeping the tick or not; the store forgets it in the background. */
    private void drop(final String name, boolean tick) {
        boolean wasKept;
        final int generation;
        synchronized (this) {
            generation = next(name);
            wasKept = read.remove(name) != null || preferences.getBoolean(flag(name), false)
                    || preferences.getBoolean(marker(name), false);
            preferences.putString(plain(name), "");
            preferences.putBoolean(flag(name), tick);
            unmark(name);
            clearTrouble(name);
        }
        if (vault != null && wasKept) {
            background.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        vault.remove(account(name));
                    } catch (IOException failed) {
                        synchronized (RememberedKeys.this) {
                            if (isCurrent(name, generation)) {
                                problems.put(name, said(failed));
                            }
                        }
                    }
                    changed();
                }
            });
        }
    }

    private void unmark(String name) {
        if (preferences.getBoolean(marker(name), false)) {
            preferences.putBoolean(marker(name), false);
        }
    }

    private void told() {
        List<Runnable> waiting;
        synchronized (this) {
            loaded = true;
            waiting = new ArrayList<Runnable>(listeners);
            listeners.clear();
        }
        for (Runnable listener : waiting) {
            listener.run();
        }
    }

    private void changed() {
        for (Runnable watcher : watchers) {
            watcher.run();
        }
    }

    private synchronized boolean isCurrent(String name, int generation) {
        return generation(name) == generation;
    }

    /** Called holding this object's lock. */
    private int generation(String name) {
        Integer at = generations.get(name);
        return at == null ? 0 : at;
    }

    /** Called holding this object's lock. */
    private int next(String name) {
        int at = generation(name) + 1;
        generations.put(name, at);
        return at;
    }

    private String said(IOException failed) {
        String message = failed.getMessage();
        return message == null || message.trim().isEmpty()
                ? capitalised(vault.where()) + " failed, and said nothing." : message;
    }

    private static String capitalised(String words) {
        return words.isEmpty() ? words
                : words.substring(0, 1).toUpperCase(Locale.ROOT) + words.substring(1);
    }

    private String flag(String name) {
        return names.flag(name);
    }

    private String plain(String name) {
        return names.plain(name);
    }

    private String marker(String name) {
        return names.marker(name);
    }

    private String account(String name) {
        return names.account(name);
    }

    /** One thread, in order, gone when idle: a store's programs never run two at once. */
    private static synchronized Executor sharedBackground() {
        if (shared == null) {
            shared = new ThreadPoolExecutor(0, 1, 30, TimeUnit.SECONDS,
                    new LinkedBlockingQueue<Runnable>(), work -> {
                        Thread thread = new Thread(work, "ontoboard-remembered-keys");
                        thread.setDaemon(true);
                        return thread;
                    });
        }
        return shared;
    }

    /** Whether this runs in Protégé's OSGi framework, as {@code RobotMemory} asks. */
    private static boolean insideProtege() {
        try {
            return org.osgi.framework.FrameworkUtil.getBundle(RememberedKeys.class) != null;
        } catch (RuntimeException | LinkageError notInOsgi) {
            return false;
        }
    }
}
