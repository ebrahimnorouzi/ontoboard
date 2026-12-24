package de.fizkarlsruhe.ise.ontoboard.collab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.tools.FakeVault;
import de.fizkarlsruhe.ise.ontoboard.tools.PreferenceStorage;
import de.fizkarlsruhe.ise.ontoboard.tools.QueuedBackground;
import de.fizkarlsruhe.ise.ontoboard.tools.RememberedKeys;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.protege.editor.core.prefs.Preferences;

/**
 * Settings persistence, and in particular the handling of the access token.
 *
 * <p>The token is a bearer credential and Protege's preferences are plain text on disk, so the
 * rules asserted here are about consent rather than convenience: nothing is written unless asked
 * for, and unticking the box removes what was already there. A default-on token would put a
 * credential somewhere the user never agreed to and would not think to clear.
 */
class CollabSettingsStoreTest {

    /** In-memory Preferences. Protege's is an interface, so no running Protege is needed. */
    private static final class FakePreferences implements Preferences {
        private final Map<String, Object> values = new LinkedHashMap<String, Object>();

        @Override
        public void clear() {
            values.clear();
        }

        @Override
        public String getString(String key, String fallback) {
            Object value = values.get(key);
            return value instanceof String ? (String) value : fallback;
        }

        @Override
        public void putString(String key, String value) {
            values.put(key, value);
        }

        @Override
        public List<String> getStringList(String key, List<String> fallback) {
            return fallback;
        }

        @Override
        public void putStringList(String key, List<String> value) {
            values.put(key, new ArrayList<String>(value));
        }

        @Override
        public int getInt(String key, int fallback) {
            Object value = values.get(key);
            return value instanceof Integer ? (Integer) value : fallback;
        }

        @Override
        public void putInt(String key, int value) {
            values.put(key, value);
        }

        @Override
        public float getFloat(String key, float fallback) {
            Object value = values.get(key);
            return value instanceof Float ? (Float) value : fallback;
        }

        @Override
        public void putFloat(String key, float value) {
            values.put(key, value);
        }

        @Override
        public long getLong(String key, long fallback) {
            Object value = values.get(key);
            return value instanceof Long ? (Long) value : fallback;
        }

        @Override
        public void putLong(String key, long value) {
            values.put(key, value);
        }

        @Override
        public double getDouble(String key, double fallback) {
            Object value = values.get(key);
            return value instanceof Double ? (Double) value : fallback;
        }

        @Override
        public void putDouble(String key, double value) {
            values.put(key, value);
        }

        @Override
        public boolean getBoolean(String key, boolean fallback) {
            Object value = values.get(key);
            return value instanceof Boolean ? (Boolean) value : fallback;
        }

        @Override
        public void putBoolean(String key, boolean value) {
            values.put(key, value);
        }

        @Override
        public byte[] getByteArray(String key, byte[] fallback) {
            return fallback;
        }

        @Override
        public void putByteArray(String key, byte[] value) {
            values.put(key, value);
        }

        @Override
        public List<byte[]> getByteArrayList(String key, List<byte[]> fallback) {
            return fallback;
        }

        @Override
        public void putByteArrayList(String key, List<byte[]> value) {
            values.put(key, value);
        }

        /** What actually reached the store, for asserting on the token directly. */
        String raw(String key) {
            Object value = values.get(key);
            return value == null ? null : String.valueOf(value);
        }

        /** Whether any value holds {@code text}, under whatever name. */
        boolean holds(String text) {
            for (Object value : values.values()) {
                if (String.valueOf(value).contains(text)) {
                    return true;
                }
            }
            return false;
        }
    }

    private final FakePreferences preferences = new FakePreferences();

    private static CollabSettings configured() {
        return new CollabSettings("ws://team.example:1235", "board-7", "jwt-secret-value",
                "alice", "#AA0000");
    }

    @Test
    void nothingSavedYetLoadsAsGitMode() {
        CollabSettings loaded = CollabSettingsStore.load(preferences);

        assertEquals(CollabSettings.Mode.GIT, loaded.getMode());
        assertFalse(loaded.isLive());
    }

    @Test
    void everythingExceptTheTokenSurvivesARestart() {
        CollabSettingsStore.save(preferences, configured(), false);

        CollabSettings loaded = CollabSettingsStore.load(preferences);
        assertEquals("ws://team.example:1235", loaded.getBridgeUrl());
        assertEquals("board-7", loaded.getBoard());
        assertEquals("alice", loaded.getDisplayName());
        assertEquals("#AA0000", loaded.getColour());
    }

    /**
     * The default. A token left on disk without being asked for is a credential the user never
     * consented to storing, and Protege's preferences are plain text.
     */
    @Test
    void theTokenIsNotWrittenUnlessRememberingWasAskedFor() {
        CollabSettingsStore.save(preferences, configured(), false);

        assertEquals("", preferences.raw(CollabSettingsStore.KEY_TOKEN),
                "the token reached disk without being asked for");
        assertEquals("", CollabSettingsStore.load(preferences).getToken());
        assertFalse(CollabSettingsStore.isTokenRemembered(preferences));
    }

    @Test
    void theTokenIsWrittenAndReloadedWhenRememberingWasAskedFor() {
        CollabSettingsStore.save(preferences, configured(), true);

        assertEquals("jwt-secret-value", CollabSettingsStore.load(preferences).getToken());
        assertTrue(CollabSettingsStore.isTokenRemembered(preferences));
        assertTrue(CollabSettingsStore.load(preferences).isLive(),
                "a fully configured, remembered session should come back live");
    }

    /**
     * Only writing the token when the box is ticked would leave an earlier one behind, so
     * unticking has to overwrite. Otherwise the user asks for the credential to be removed and it
     * quietly stays.
     */
    @Test
    void untickingRememberRemovesATokenAlreadyOnDisk() {
        CollabSettingsStore.save(preferences, configured(), true);
        assertEquals("jwt-secret-value", preferences.raw(CollabSettingsStore.KEY_TOKEN));

        CollabSettingsStore.save(preferences, configured(), false);

        assertEquals("", preferences.raw(CollabSettingsStore.KEY_TOKEN),
                "the old token was left on disk after the user asked for it not to be");
    }

    @Test
    void forgettingTheTokenLeavesTheRestOfTheConfigurationAlone() {
        CollabSettingsStore.save(preferences, configured(), true);

        CollabSettingsStore.forgetToken(preferences);

        CollabSettings loaded = CollabSettingsStore.load(preferences);
        assertEquals("", loaded.getToken());
        assertEquals("board-7", loaded.getBoard(), "only the credential should have gone");
        assertEquals("ws://team.example:1235", loaded.getBridgeUrl());
        assertFalse(loaded.isLive(),
                "without a token the session is git mode, which is the honest state");
    }

    /**
     * A ticked box with an empty value is not a remembered token. Reporting it as one would show
     * the user a session that cannot connect as though it were configured.
     */
    @Test
    void aTickedBoxWithNoTokenDoesNotCountAsRemembered() {
        preferences.putBoolean(CollabSettingsStore.KEY_REMEMBER_TOKEN, true);
        preferences.putString(CollabSettingsStore.KEY_TOKEN, "   ");

        assertFalse(CollabSettingsStore.isTokenRemembered(preferences));
    }

    @Test
    void nullFieldsAreStoredAsEmptyRatherThanCrashingTheStore() {
        CollabSettingsStore.save(preferences,
                new CollabSettings(null, null, null, null, null), true);

        CollabSettings loaded = CollabSettingsStore.load(preferences);
        assertEquals(CollabSettings.Mode.GIT, loaded.getMode());
    }

    /** Naming the location is what makes the checkbox informed consent rather than a click. */
    @Test
    void theStorageLocationIsNamedSpecificallyEnoughToBeFound() {
        String description = CollabSettingsStore.tokenStorageDescription(
                CollabSettingsStore.tokenKeys(preferences, null, Runnable::run));

        assertTrue(description.length() > 15, description);
        assertTrue(description.contains("registry") || description.contains("~/"),
                "the description must point somewhere a user could actually look: "
                        + description);
    }

    @Test
    void ourKeysAreNamespacedSoTheyCannotCollideWithProteges() {
        for (String key : new String[] {CollabSettingsStore.KEY_SERVER,
            CollabSettingsStore.KEY_BOARD, CollabSettingsStore.KEY_TOKEN,
            CollabSettingsStore.KEY_REMEMBER_TOKEN, CollabSettingsStore.KEY_DISPLAY_NAME,
            CollabSettingsStore.KEY_COLOUR, CollabSettingsStore.KEY_TOKEN_IN,
            CollabSettingsStore.KEY_TOKEN_PROTECTED}) {
            assertTrue(key.startsWith("collab."), key);
        }
        assertTrue(CollabSettingsStore.PREFERENCE_SET.startsWith("de.fizkarlsruhe"),
                CollabSettingsStore.PREFERENCE_SET);
    }

    // The operating system's store (K1, 1.160.0), as the assistant's keys use it: a stand-in
    // store, and the background work held until a test runs it.

    private final FakeVault vault = new FakeVault();
    private final QueuedBackground background = new QueuedBackground();

    private RememberedKeys withTheStore() {
        return CollabSettingsStore.tokenKeys(preferences, vault, background);
    }

    @Test
    void aRememberedTokenGoesToTheVault() {
        RememberedKeys token = withTheStore();
        background.runAll();

        CollabSettingsStore.save(preferences, token, configured(), true);

        assertEquals("jwt-secret-value", CollabSettingsStore.load(preferences, token).getToken(),
                "before the store has it");
        assertFalse(preferences.holds("jwt-secret-value"), "written as plain text meanwhile");

        background.runAll();

        assertEquals("jwt-secret-value", vault.kept.get(CollabSettingsStore.KEY_TOKEN_PROTECTED));
        assertFalse(preferences.holds("jwt-secret-value"), "the token reached the preferences");
        assertTrue(preferences.getBoolean(CollabSettingsStore.KEY_TOKEN_IN, false));
        assertTrue(CollabSettingsStore.isTokenRemembered(token));
        assertEquals("jwt-secret-value", CollabSettingsStore.load(preferences, token).getToken());
        assertEquals("the stand-in store", CollabSettingsStore.tokenStorageDescription(token));
        assertEquals("ws://team.example:1235",
                CollabSettingsStore.load(preferences, token).getBridgeUrl());
    }

    @Test
    void aPlainTokenIsMovedAfterAGoodReadBack() {
        // As 1.159.0 left a remembered token: the box ticked, the token in plain text.
        CollabSettingsStore.save(preferences, configured(), true);
        final List<String> plainAtTheReadBack = new ArrayList<String>();
        vault.onGet = () -> plainAtTheReadBack.add(preferences.raw(CollabSettingsStore.KEY_TOKEN));
        RememberedKeys token = withTheStore();
        assertEquals("jwt-secret-value", CollabSettingsStore.load(preferences, token).getToken(),
                "before the move");

        background.runAll();

        assertEquals(Arrays.asList("jwt-secret-value"), plainAtTheReadBack,
                "the plain token was erased before the read-back");
        assertEquals("jwt-secret-value", vault.kept.get(CollabSettingsStore.KEY_TOKEN_PROTECTED));
        assertFalse(preferences.holds("jwt-secret-value"), "the plain token stayed");
        assertEquals("jwt-secret-value", CollabSettingsStore.load(preferences, token).getToken());
        assertTrue(CollabSettingsStore.isTokenRemembered(token));

        // A store that gives back another token leaves it where it was, and says why.
        FakePreferences other = new FakePreferences();
        CollabSettingsStore.save(other, configured(), true);
        FakeVault wrong = new FakeVault();
        wrong.givesBack = "jwt-something-else";
        QueuedBackground later = new QueuedBackground();
        RememberedKeys kept = CollabSettingsStore.tokenKeys(other, wrong, later);
        later.runAll();
        assertEquals("jwt-secret-value", other.raw(CollabSettingsStore.KEY_TOKEN));
        assertEquals("jwt-secret-value", CollabSettingsStore.load(other, kept).getToken());
        assertEquals("plain text in " + PreferenceStorage.where(),
                CollabSettingsStore.tokenStorageDescription(kept));
        assertEquals("The stand-in store gave back another token, so it stays as plain text.",
                CollabSettingsStore.tokenStorageProblem(kept));
    }

    @Test
    void forgettingTheTokenRemovesBoth() {
        RememberedKeys token = withTheStore();
        background.runAll();
        CollabSettingsStore.save(preferences, token, configured(), true);
        background.runAll();

        CollabSettingsStore.forgetToken(token);

        assertEquals("", CollabSettingsStore.load(preferences, token).getToken());
        assertFalse(CollabSettingsStore.isTokenRemembered(token));
        background.runAll();
        assertFalse(vault.kept.containsKey(CollabSettingsStore.KEY_TOKEN_PROTECTED),
                vault.kept.toString());
        assertFalse(preferences.getBoolean(CollabSettingsStore.KEY_TOKEN_IN, false));
        assertFalse(preferences.holds("jwt-secret-value"));

        // Unticking the box in the dialog does the same.
        CollabSettingsStore.save(preferences, token, configured(), true);
        background.runAll();
        CollabSettingsStore.save(preferences, token, configured(), false);
        background.runAll();
        assertFalse(vault.kept.containsKey(CollabSettingsStore.KEY_TOKEN_PROTECTED),
                vault.kept.toString());
        assertEquals("", CollabSettingsStore.load(preferences, token).getToken());
        assertEquals("board-7", CollabSettingsStore.load(preferences, token).getBoard());
    }

    @Test
    void noStoreKeepsTheTokenAsToday() {
        RememberedKeys token = CollabSettingsStore.tokenKeys(preferences, null, background);

        CollabSettingsStore.save(preferences, token, configured(), true);

        assertEquals("jwt-secret-value", preferences.raw(CollabSettingsStore.KEY_TOKEN));
        assertTrue(background.isEmpty(), "work was queued for no store");
        assertEquals("jwt-secret-value", CollabSettingsStore.load(preferences, token).getToken());
        assertTrue(CollabSettingsStore.isTokenRemembered(token));
        assertEquals("plain text in " + PreferenceStorage.where(),
                CollabSettingsStore.tokenStorageDescription(token));

        CollabSettingsStore.save(preferences, token, configured(), false);
        assertEquals("", preferences.raw(CollabSettingsStore.KEY_TOKEN));
    }

    @Test
    void aTokenStillBeingReadIsNotErasedByAnEmptyForm() {
        // The dialog opened in the seconds before the store is read shows an empty token field;
        // its OK must not erase the token kept in the store.
        preferences.putBoolean(CollabSettingsStore.KEY_REMEMBER_TOKEN, true);
        preferences.putBoolean(CollabSettingsStore.KEY_TOKEN_IN, true);
        vault.kept.put(CollabSettingsStore.KEY_TOKEN_PROTECTED, "jwt-kept");
        RememberedKeys token = withTheStore();
        CollabSettings shown = CollabSettingsStore.load(preferences, token);
        assertEquals("", shown.getToken(), "read already");
        assertTrue(CollabSettingsStore.isTokenRemembered(token),
                "the box would show unticked, and its OK erase the token");

        CollabSettingsStore.save(preferences, token, shown, true);
        background.runAll();

        assertEquals("jwt-kept", vault.kept.get(CollabSettingsStore.KEY_TOKEN_PROTECTED));
        assertEquals("jwt-kept", CollabSettingsStore.load(preferences, token).getToken());

        // Once it is known, an emptied field is what the person asked for.
        CollabSettingsStore.save(preferences, token, new CollabSettings(
                "ws://team.example:1235", "board-7", "", "alice", "#AA0000"), true);
        background.runAll();
        assertEquals("", CollabSettingsStore.load(preferences, token).getToken());
        assertFalse(vault.kept.containsKey(CollabSettingsStore.KEY_TOKEN_PROTECTED),
                vault.kept.toString());
    }

    @Test
    void theDialogSaysWhereTheTokenIsKept() {
        RememberedKeys none = CollabSettingsStore.tokenKeys(preferences, null, Runnable::run);
        assertEquals("Stored as plain text in " + PreferenceStorage.where() + ".",
                CollabSettingsStore.tokenTooltip(none));
        assertEquals("The token is a credential. Left unticked it is kept only for this Protege"
                + " session; ticked, it is stored as plain text in " + PreferenceStorage.where()
                + ".", CollabSettingsStore.tokenNotice(none));

        RememberedKeys token = withTheStore();
        background.runAll();
        assertEquals("Stored in the stand-in store.", CollabSettingsStore.tokenTooltip(token));
        assertEquals("The token is a credential. Left unticked it is kept only for this Protege"
                + " session; ticked, it is stored in the stand-in store.",
                CollabSettingsStore.tokenNotice(token));

        // A store that did not take it: said, with the reason.
        vault.givesBack = "jwt-something-else";
        CollabSettingsStore.save(preferences, token, configured(), true);
        background.runAll();
        assertEquals("The token is a credential. Left unticked it is kept only for this Protege"
                + " session; ticked, it is stored as plain text in " + PreferenceStorage.where()
                + ". The stand-in store gave back another token, so it stays as plain text.",
                CollabSettingsStore.tokenNotice(token));
    }
}
