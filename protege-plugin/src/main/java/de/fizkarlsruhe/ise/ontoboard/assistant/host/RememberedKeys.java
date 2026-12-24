package de.fizkarlsruhe.ise.ontoboard.assistant.host;

import de.fizkarlsruhe.ise.ontoboard.tools.KeyVault;
import de.fizkarlsruhe.ise.ontoboard.tools.PreferenceStorage;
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
import org.protege.editor.core.prefs.Preferences;

/**
 * The keys a person chose to remember (K1, 1.160.0): in the operating system's own store when
 * there is one, Protégé's preferences then holding only the tick and a marker that the key is in
 * the store; as plain text in the preferences, as before, when there is none.
 *
 * <p><b>Nothing here starts a program on the calling thread.</b> The store is read once, in the
 * background, when the first preferences are made ({@link #preload}); a key is given to it in the
 * background too, and every answer comes from memory meanwhile. A key 1.159.0 left as plain text
 * is moved only once the store gives it back unchanged. A newer action on a name always wins over
 * older background work on it: each action counts the name's generation up, and background work
 * changes nothing once its generation is gone.
 */
final class RememberedKeys {

    private final Preferences preferences;
    /** The store in use: null when there is none, or when its program is not there. */
    private final KeyVault vault;
    /** A store whose program is not there, kept to say so; null otherwise. */
    private final KeyVault missing;
    private final Executor background;

    /** The keys the store gave back or was given, by connection name. */
    private final Map<String, String> read = new ConcurrentHashMap<String, String>();
    private final Map<String, Integer> generations = new HashMap<String, Integer>();
    private final List<Runnable> listeners = new ArrayList<Runnable>();
    /** Told after each answer of the store (Settings' words, Task 36). */
    private final CopyOnWriteArrayList<Runnable> watchers = new CopyOnWriteArrayList<Runnable>();
    private boolean preloading;
    private boolean loaded;
    /** Why a connection's key is not where it should be, by connection name. */
    private final Map<String, String> problems = new ConcurrentHashMap<String, String>();
    /** The connections whose key the store did not take: their words say plain text. */
    private final Set<String> plainAfterFailure = ConcurrentHashMap.newKeySet();

    RememberedKeys(Preferences preferences, KeyVault vault, Executor background) {
        this.preferences = preferences;
        boolean usable = vault != null && vault.available();
        this.vault = usable ? vault : null;
        this.missing = usable ? null : vault;
        this.background = background;
    }

    /**
     * Once: reads the keys kept in the store and moves 1.159.0's plain ones there, in the
     * background, then tells whoever asked ({@link #whenRead}).
     */
    void preload(Collection<String> names) {
        final List<String> all = new ArrayList<String>(names);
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
    void watch(Runnable watcher) {
        watchers.addIfAbsent(watcher);
    }

    void unwatch(Runnable watcher) {
        watchers.remove(watcher);
    }

    /** Runs once the store has been read, on the thread that read it; never once it has been. */
    void whenRead(Runnable listener) {
        synchronized (this) {
            if (!loaded) {
                listeners.add(listener);
            }
        }
    }

    /** Never starts a program: the key read or given in this session, else the plain one. */
    String get(String name) {
        if (!preferences.getBoolean(flag(name), false)) {
            return "";
        }
        String kept = read.get(name);
        return kept != null ? kept : preferences.getString(plain(name), "").trim();
    }

    /** The tick, and the marker or a key known: never the store itself. */
    boolean isRemembered(String name) {
        if (!preferences.getBoolean(flag(name), false)) {
            return false;
        }
        return (vault != null && preferences.getBoolean(marker(name), false))
                || read.containsKey(name)
                || !preferences.getString(plain(name), "").trim().isEmpty();
    }

    /** Kept in memory at once and given to the store in the background; plain without one. */
    void remember(final String name, String key) {
        final String trimmed = key == null ? "" : key.trim();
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

    void forget(String name) {
        drop(name, false);
    }

    /** The store in use, or where the plain text is when there is none. */
    String description() {
        if (vault == null) {
            return plainWords();
        }
        return vault.where();
    }

    /** Where this connection's key is: plain text too when the store did not take it. */
    String description(String name) {
        if (vault == null || plainAfterFailure.contains(name)) {
            return plainWords();
        }
        return vault.where();
    }

    /** Empty, or why no key can go to the store on this computer. */
    String problem() {
        if (missing != null) {
            return capitalised(missing.where()) + " is not available on this computer.";
        }
        return "";
    }

    /** Empty, or why this connection's key is plain text or could not be read. */
    String problem(String name) {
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
                String key = vault.get(account(name)).trim();
                synchronized (this) {
                    if (isCurrent(name, generation) && !key.isEmpty()) {
                        read.put(name, key);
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

    /** Gives the store a key and reads it back; only a key given back unchanged leaves the text. */
    private void keep(String name, String key, int generation) {
        if (!isCurrent(name, generation)) {
            return;
        }
        String account = account(name);
        String back;
        try {
            vault.put(account, key);
            back = vault.get(account);
        } catch (IOException failed) {
            plainBecause(name, key, generation, said(failed));
            return;
        }
        synchronized (this) {
            if (!isCurrent(name, generation)) {
                return;
            }
            if (!key.equals(back)) {
                plainBecause(name, key, generation, capitalised(vault.where())
                        + " gave back another key, so it stays as plain text.");
                return;
            }
            // Memory first, so a look meanwhile still finds the key.
            read.put(name, key);
            preferences.putString(plain(name), "");
            preferences.putBoolean(marker(name), true);
        }
    }

    private synchronized void plainBecause(String name, String key, int generation, String why) {
        if (!isCurrent(name, generation)) {
            return;
        }
        preferences.putString(plain(name), key);
        preferences.putBoolean(marker(name), false);
        problems.put(name, why);
        plainAfterFailure.add(name);
    }

    private void clearTrouble(String name) {
        problems.remove(name);
        plainAfterFailure.remove(name);
    }

    /** Forgets the key, keeping the tick or not; the store forgets it in the background. */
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

    private static String flag(String name) {
        return AssistantPreferences.key(AssistantPreferences.REMEMBER, name);
    }

    private static String plain(String name) {
        return AssistantPreferences.key(AssistantPreferences.KEY, name);
    }

    private static String marker(String name) {
        return AssistantPreferences.key(AssistantPreferences.KEY_IN, name);
    }

    /** The store's account for a connection: the whole name, the same in every store. */
    static String account(String name) {
        return AssistantPreferences.key(AssistantPreferences.KEY_PROTECTED, name);
    }
}
