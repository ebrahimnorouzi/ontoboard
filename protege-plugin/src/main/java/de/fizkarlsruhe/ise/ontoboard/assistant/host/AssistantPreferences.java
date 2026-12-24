package de.fizkarlsruhe.ise.ontoboard.assistant.host;

import de.fizkarlsruhe.ise.ontoboard.assistant.connect.Connection;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.Connections;
import de.fizkarlsruhe.ise.ontoboard.assistant.roles.RoleStore;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.SettingsStore;
import de.fizkarlsruhe.ise.ontoboard.tools.BlobStore;
import de.fizkarlsruhe.ise.ontoboard.tools.KeyVault;
import de.fizkarlsruhe.ise.ontoboard.tools.KeyVaults;
import de.fizkarlsruhe.ise.ontoboard.tools.PreferenceStorage;
import de.fizkarlsruhe.ise.ontoboard.tools.SecretProcess;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.protege.editor.core.prefs.Preferences;
import org.protege.editor.core.prefs.PreferencesManager;

/**
 * The assistant's per-person settings in Protégé's preferences, beside the collaboration
 * settings in the same set ({@code de.fizkarlsruhe.ise.ontoboard}).
 *
 * <p><b>A key is stored only when the person ticks "Remember the key on this computer"</b>, as
 * {@code CollabSettingsStore} does for the collaboration token. Since 1.160.0 (K1) it goes to the
 * operating system's own store ({@link RememberedKeys}); only where there is none is it plain
 * text in these preferences ({@link PreferenceStorage#where}), as before. Forgetting overwrites
 * the value rather than leaving it.
 *
 * <p>Two limits of the store shape the keys: Protégé's {@code Preferences} has no remove and no
 * way to list keys, so custom role ids are kept in one comma-separated value and a removed role
 * is written empty; and a Java preference key is at most 80 characters, so a connection's name or
 * a role's id is shortened and suffixed with its hash when it would not fit.
 */
public final class AssistantPreferences implements SettingsStore {

    static final String PREFERENCE_SET = "de.fizkarlsruhe.ise.ontoboard";
    static final String CONNECTIONS = "assistant.connections";
    static final String ACTIVE = "assistant.active";
    static final String KEY = "assistant.key.";
    static final String REMEMBER = "assistant.rememberKey.";
    /** Marks a key that is in the operating system's store (K1, 1.160.0). */
    static final String KEY_IN = "assistant.keyIn.";
    /** The store's account for a connection's key; on Windows, the protected copy's name. */
    static final String KEY_PROTECTED = "assistant.keyProtected.";
    static final String ROLE = "assistant.role";
    static final String FIELD = "assistant.field";
    static final String PROVENANCE = "assistant.provenance";
    static final String ROLE_IDS = "assistant.roleIds";
    static final String ROLE_TEXT = "assistant.roleText.";
    static final String TASK_IDS = "assistant.taskIds";
    static final String TASK_TEXT = "assistant.taskText.";
    static final String SHARING = "assistant.sharing.";

    /** {@code java.util.prefs.Preferences.MAX_KEY_LENGTH}. */
    static final int MAX_KEY = 80;

    /** The keys of every column and dialog in this Protégé, read from the store once. */
    private static RememberedKeys shared;

    private final Preferences preferences;
    private final RememberedKeys keys;

    /** Without the operating system's store: a remembered key is plain text, as in 1.159.0. */
    public AssistantPreferences(Preferences preferences) {
        this(preferences, new RememberedKeys(preferences, null, Runnable::run));
    }

    /** With a store, whose programs run on {@code background}; a null store is none. */
    public AssistantPreferences(Preferences preferences, KeyVault vault, Executor background) {
        this(preferences, new RememberedKeys(preferences, vault, background));
    }

    private AssistantPreferences(Preferences preferences, RememberedKeys keys) {
        this.preferences = preferences;
        this.keys = keys;
        List<String> names = new ArrayList<String>();
        for (Connection connection : connections()) {
            names.add(connection.getName());
        }
        keys.preload(names);
    }

    public static AssistantPreferences load() {
        Preferences preferences =
                PreferencesManager.getInstance().getApplicationPreferences(PREFERENCE_SET);
        return new AssistantPreferences(preferences, sharedKeys(preferences));
    }

    private static synchronized RememberedKeys sharedKeys(final Preferences preferences) {
        if (shared == null) {
            // Outside Protégé - a test - these are this account's real preferences: nothing is
            // moved out of them there.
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
            // One thread, in order, gone when idle: a store's programs never run on the event
            // thread, and never two at once.
            ThreadPoolExecutor background = new ThreadPoolExecutor(0, 1, 30, TimeUnit.SECONDS,
                    new LinkedBlockingQueue<Runnable>(), work -> {
                        Thread thread = new Thread(work, "ontoboard-remembered-keys");
                        thread.setDaemon(true);
                        return thread;
                    });
            shared = new RememberedKeys(preferences, vault, background);
        }
        return shared;
    }

    /** Whether this runs in Protégé's OSGi framework, as {@code RobotMemory} asks. */
    private static boolean insideProtege() {
        try {
            return org.osgi.framework.FrameworkUtil.getBundle(AssistantPreferences.class) != null;
        } catch (RuntimeException | LinkageError notInOsgi) {
            return false;
        }
    }

    @Override
    public List<Connection> connections() {
        try {
            return Connections.fromJson(preferences.getString(CONNECTIONS, ""));
        } catch (IllegalArgumentException unreadable) {
            // A hand-edited or half-written value must not take the column down with it.
            return new ArrayList<Connection>();
        }
    }

    @Override
    public void saveConnections(List<Connection> connections) {
        preferences.putString(CONNECTIONS, Connections.toJson(connections));
    }

    @Override
    public String activeConnection() {
        return preferences.getString(ACTIVE, "");
    }

    @Override
    public void setActiveConnection(String name) {
        preferences.putString(ACTIVE, name == null ? "" : name);
    }

    /** Never starts a program: a key in the store is the one read in the background. */
    @Override
    public String rememberedKey(String connectionName) {
        return keys.get(connectionName);
    }

    @Override
    public void rememberKey(String connectionName, String apiKey) {
        keys.remember(connectionName, apiKey);
    }

    @Override
    public void forgetKey(String connectionName) {
        keys.forget(connectionName);
    }

    @Override
    public boolean isKeyRemembered(String connectionName) {
        return keys.isRemembered(connectionName);
    }

    @Override
    public String keyStorageDescription() {
        return keys.description();
    }

    @Override
    public String keyStorageProblem() {
        return keys.problem();
    }

    @Override
    public String keyStorageDescription(String connectionName) {
        return keys.description(connectionName);
    }

    @Override
    public String keyStorageProblem(String connectionName) {
        return keys.problem(connectionName);
    }

    /**
     * Runs once the keys kept in the operating system's store have been read, on the thread that
     * read them; never when they were read before it was asked.
     */
    public void whenKeysRead(Runnable listener) {
        keys.whenRead(listener);
    }

    /** Told after each answer of the store, on the thread that got it (Settings' words). */
    @Override
    public void watchKeys(Runnable watcher) {
        keys.watch(watcher);
    }

    @Override
    public void unwatchKeys(Runnable watcher) {
        keys.unwatch(watcher);
    }

    @Override
    public String roleId() {
        String id = preferences.getString(ROLE, "");
        return id.isEmpty() ? "ontology-expert" : id;
    }

    @Override
    public void setRoleId(String id) {
        preferences.putString(ROLE, id == null ? "" : id);
    }

    @Override
    public String field() {
        return preferences.getString(FIELD, "");
    }

    @Override
    public void setField(String field) {
        preferences.putString(FIELD, field == null ? "" : field.trim());
    }

    @Override
    public boolean isProvenance() {
        return preferences.getBoolean(PROVENANCE, true);
    }

    @Override
    public void setProvenance(boolean on) {
        preferences.putBoolean(PROVENANCE, on);
    }

    /** Task prompts edited without a project (1.159.0, Phase 2), apart from the roles. */
    @Override
    public RoleStore tasks() {
        return store(TASK_IDS, TASK_TEXT);
    }

    @Override
    public RoleStore roles() {
        return store(ROLE_IDS, ROLE_TEXT);
    }

    /** Texts by id in the preferences: their ids listed under {@code idsKey}, each text apart. */
    private RoleStore store(final String idsKey, final String textKey) {
        return new RoleStore() {
            @Override
            public Map<String, String> load() {
                Map<String, String> texts = new LinkedHashMap<String, String>();
                for (String id : ids(idsKey)) {
                    String text = preferences.getString(key(textKey, id), "");
                    if (!text.isEmpty()) {
                        texts.put(id, text);
                    }
                }
                return texts;
            }

            @Override
            public void save(String id, String text) {
                List<String> ids = ids(idsKey);
                if (!ids.contains(id)) {
                    ids.add(id);
                    preferences.putString(idsKey, String.join(",", ids));
                }
                preferences.putString(key(textKey, id), text == null ? "" : text);
            }

            @Override
            public void remove(String id) {
                List<String> ids = ids(idsKey);
                if (ids.remove(id)) {
                    preferences.putString(idsKey, String.join(",", ids));
                }
                preferences.putString(key(textKey, id), "");
            }
        };
    }

    private List<String> ids(String idsKey) {
        List<String> ids = new ArrayList<String>();
        for (String id : preferences.getString(idsKey, "").split(",")) {
            if (!id.trim().isEmpty()) {
                ids.add(id.trim());
            }
        }
        return ids;
    }

    /** A preference key within Java's 80 characters, readable where it fits. */
    @Override
    public String conversationSharing(String project) {
        return preferences.getString(key(SHARING, project), "");
    }

    @Override
    public void setConversationSharing(String project, String choice) {
        preferences.putString(key(SHARING, project), choice == null ? "" : choice);
    }

    static String key(String prefix, String name) {
        String plain = prefix + (name == null ? "" : name);
        if (plain.length() <= MAX_KEY) {
            return plain;
        }
        String hash = Integer.toHexString(plain.hashCode());
        String start = name.replaceAll("[^A-Za-z0-9-]", "").toLowerCase(Locale.ROOT);
        int room = MAX_KEY - prefix.length() - hash.length() - 1;
        return prefix + start.substring(0, Math.max(0, Math.min(room, start.length()))) + "."
                + hash;
    }
}
