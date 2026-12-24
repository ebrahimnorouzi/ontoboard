package de.fizkarlsruhe.ise.ontoboard.collab;

import de.fizkarlsruhe.ise.ontoboard.tools.KeyVault;
import de.fizkarlsruhe.ise.ontoboard.tools.RememberedKeys;
import java.util.Collections;
import java.util.concurrent.Executor;
import org.protege.editor.core.prefs.Preferences;
import org.protege.editor.core.prefs.PreferencesManager;

/**
 * Remembers a user's collaboration settings between Protege sessions.
 *
 * <p>OntoBoard ships no server. A team runs its own and each member points the plugin at it, so
 * these five fields are per-user configuration rather than anything shared, and Protege's own
 * preference store is the right home for them.
 *
 * <p><b>The access token is not saved unless asked for.</b> It is a bearer credential. Saving it
 * by default would keep a credential somewhere the user never agreed to and would not think to
 * clear, so {@link #isTokenRemembered} defaults to false and the dialog says plainly where it goes
 * when they turn it on. Since 1.160.0 (K1) a remembered token goes where the assistant's
 * remembered keys go ({@link RememberedKeys}): the operating system's own store, the preferences
 * then holding only the tick and a marker. Only where there is no store is it plain text in
 * Protege's preferences, as before - the Windows registry under
 * {@code HKCU\\SOFTWARE\\JavaSoft\\Prefs}, a file under {@code ~/.java} elsewhere - readable by
 * anything running as that user. Everything else is harmless to keep: a server address, a board
 * id, a display name and a colour.
 *
 * <p>The methods taking a {@link Preferences} exist so all of this is testable against a fake -
 * the interface is Protege's, but nothing here needs a running Protege.
 */
public final class CollabSettingsStore {

    /** Our own preference set, so nothing here can disturb Protege's own keys. */
    static final String PREFERENCE_SET = "de.fizkarlsruhe.ise.ontoboard";

    static final String KEY_SERVER = "collab.server";
    static final String KEY_BOARD = "collab.board";
    static final String KEY_TOKEN = "collab.token";
    static final String KEY_REMEMBER_TOKEN = "collab.rememberToken";
    /** Marks a token that is in the operating system's store (K1, 1.160.0). */
    static final String KEY_TOKEN_IN = "collab.tokenIn";
    /** The store's account for the token; on Windows, the protected copy's name. */
    static final String KEY_TOKEN_PROTECTED = "collab.tokenProtected";
    static final String KEY_DISPLAY_NAME = "collab.displayName";
    static final String KEY_COLOUR = "collab.colour";

    /** The token's name among the remembered secrets: there is one, so its parts are fixed. */
    static final String TOKEN = "token";

    static final RememberedKeys.Names NAMES = new RememberedKeys.Names() {
        @Override
        public String flag(String name) {
            return KEY_REMEMBER_TOKEN;
        }

        @Override
        public String plain(String name) {
            return KEY_TOKEN;
        }

        @Override
        public String marker(String name) {
            return KEY_TOKEN_IN;
        }

        @Override
        public String account(String name) {
            return KEY_TOKEN_PROTECTED;
        }

        @Override
        public String what() {
            return "token";
        }
    };

    /** The token of every dialog in this Protege, read from the store once. */
    private static RememberedKeys shared;

    private CollabSettingsStore() {
    }

    /** Settings as last saved, or {@link CollabSettings#offline()} if never configured. */
    public static CollabSettings load() {
        return load(preferences(), token());
    }

    /**
     * Saves everything except the token, which is remembered only when {@code rememberToken} is
     * set and otherwise actively forgotten - so turning the option off removes a token already
     * kept rather than leaving it there.
     */
    public static void save(CollabSettings settings, boolean rememberToken) {
        save(preferences(), token(), settings, rememberToken);
    }

    /** True when a token was saved on this machine, so the dialog can show the box ticked. */
    public static boolean isTokenRemembered() {
        return isTokenRemembered(token());
    }

    /** Forgets the token without touching the rest, for a "sign out of the board" action. */
    public static void forgetToken() {
        forgetToken(token());
    }

    /**
     * Starts reading a token kept in the operating system's store, in the background, so that
     * the dialog finds it there when it opens. OntoBoard's start calls it; it never waits.
     */
    public static void readRememberedToken() {
        token();
    }

    /** The remember box's tooltip: where a remembered token is. */
    static String tokenTooltip() {
        return tokenTooltip(token());
    }

    /** The notice under the box: what ticking it does with the token, and why, if it must. */
    static String tokenNotice() {
        return tokenNotice(token());
    }

    // ------------------------------------------------------------------ testable core

    /**
     * The token in {@code preferences}, with {@code vault} - none if null - whose programs run on
     * {@code background}. Reading the store starts at once.
     */
    static RememberedKeys tokenKeys(Preferences preferences, KeyVault vault,
            Executor background) {
        RememberedKeys keys = new RememberedKeys(preferences, NAMES, vault, background);
        keys.preload(Collections.singletonList(TOKEN));
        return keys;
    }

    static CollabSettings load(Preferences preferences) {
        return load(preferences, plainOnly(preferences));
    }

    static CollabSettings load(Preferences preferences, RememberedKeys keys) {
        return new CollabSettings(
                preferences.getString(KEY_SERVER, ""),
                preferences.getString(KEY_BOARD, ""),
                keys.get(TOKEN),
                preferences.getString(KEY_DISPLAY_NAME, ""),
                preferences.getString(KEY_COLOUR, ""));
    }

    static void save(Preferences preferences, CollabSettings settings, boolean rememberToken) {
        save(preferences, plainOnly(preferences), settings, rememberToken);
    }

    static void save(Preferences preferences, RememberedKeys keys, CollabSettings settings,
            boolean rememberToken) {
        preferences.putString(KEY_SERVER, nullToEmpty(settings.getBridgeUrl()));
        preferences.putString(KEY_BOARD, nullToEmpty(settings.getBoard()));
        preferences.putString(KEY_DISPLAY_NAME, nullToEmpty(settings.getDisplayName()));
        preferences.putString(KEY_COLOUR, nullToEmpty(settings.getColour()));
        String token = nullToEmpty(settings.getToken()).trim();
        if (!rememberToken) {
            // Forgotten rather than left: a user who unticks the box has asked for the
            // credential to stop being kept, and only writing when true would leave it.
            keys.forget(TOKEN);
        } else if (!stillBeingRead(keys, token)) {
            keys.remember(TOKEN, token);
        }
    }

    static boolean isTokenRemembered(Preferences preferences) {
        return isTokenRemembered(plainOnly(preferences));
    }

    static boolean isTokenRemembered(RememberedKeys keys) {
        return keys.isRemembered(TOKEN);
    }

    static void forgetToken(Preferences preferences) {
        forgetToken(plainOnly(preferences));
    }

    static void forgetToken(RememberedKeys keys) {
        keys.forget(TOKEN);
    }

    /**
     * Where a remembered token is, for the dialog to say out loud: the store, or where the plain
     * text is when there is none or it did not take the token.
     *
     * <p>Naming the location is the difference between a user consenting to storing a credential
     * and merely clicking past a checkbox.
     */
    static String tokenStorageDescription(RememberedKeys keys) {
        return keys.description(TOKEN);
    }

    /** Empty, or why the token is plain text or could not be read. */
    static String tokenStorageProblem(RememberedKeys keys) {
        return keys.problem(TOKEN).trim();
    }

    static String tokenTooltip(RememberedKeys keys) {
        return "Stored " + RememberedKeys.placed(tokenStorageDescription(keys)) + ".";
    }

    static String tokenNotice(RememberedKeys keys) {
        String problem = tokenStorageProblem(keys);
        return "The token is a credential. Left unticked it is kept only for this Protege session;"
                + " ticked, it is stored " + RememberedKeys.placed(tokenStorageDescription(keys))
                + "." + (problem.isEmpty() ? "" : " " + sentence(problem));
    }

    /**
     * An empty field while a token kept in the store is not read back yet: a dialog opened in
     * the seconds before showed the field empty, and its OK is no wish to erase the token.
     */
    private static boolean stillBeingRead(RememberedKeys keys, String token) {
        return token.isEmpty() && keys.isRemembered(TOKEN) && keys.get(TOKEN).isEmpty();
    }

    /** Without the operating system's store: a remembered token is plain text, as in 1.159.0. */
    private static RememberedKeys plainOnly(Preferences preferences) {
        return tokenKeys(preferences, null, Runnable::run);
    }

    private static synchronized RememberedKeys token() {
        if (shared == null) {
            RememberedKeys keys = RememberedKeys.inProtege(preferences(), NAMES);
            keys.preload(Collections.singletonList(TOKEN));
            shared = keys;
        }
        return shared;
    }

    private static Preferences preferences() {
        return PreferencesManager.getInstance().getApplicationPreferences(PREFERENCE_SET);
    }

    private static String sentence(String words) {
        return words.endsWith(".") || words.endsWith("?") || words.endsWith("!") ? words
                : words + ".";
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
