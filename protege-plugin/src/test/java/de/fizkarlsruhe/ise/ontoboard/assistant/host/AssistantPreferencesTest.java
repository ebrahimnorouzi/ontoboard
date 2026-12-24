package de.fizkarlsruhe.ise.ontoboard.assistant.host;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.connect.Connection;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.ConnectionKind;
import de.fizkarlsruhe.ise.ontoboard.assistant.roles.RoleStore;
import de.fizkarlsruhe.ise.ontoboard.collab.CollabSettingsStoreAccess;
import de.fizkarlsruhe.ise.ontoboard.tools.FakeVault;
import de.fizkarlsruhe.ise.ontoboard.tools.PreferenceStorage;
import de.fizkarlsruhe.ise.ontoboard.tools.QueuedBackground;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

/**
 * The assistant's per-person settings in Protégé's preferences, and above all the key (spec D2):
 * nothing stored unless the person ticked the box, and unticking erases it.
 */
class AssistantPreferencesTest {

    private final FakePreferences preferences = new FakePreferences();
    private final AssistantPreferences store = new AssistantPreferences(preferences);

    @Test
    void connectionsRoundTrip() {
        List<Connection> saved = Arrays.asList(
                Connection.of("Claude", ConnectionKind.ANTHROPIC).withModel("claude-x"),
                Connection.of("Ollama", ConnectionKind.OLLAMA).withModel("llama3.1"));

        store.saveConnections(saved);
        store.setActiveConnection("Ollama");

        assertEquals(saved, store.connections());
        assertEquals("Ollama", store.activeConnection());
        assertEquals("Ollama", store.active().getName());
    }

    @Test
    void theFirstConnectionIsActiveWhenNoneWasChosen() {
        store.saveConnections(Arrays.asList(Connection.of("A", ConnectionKind.OLLAMA)));

        assertEquals("A", store.active().getName());
        assertNull(new AssistantPreferences(new FakePreferences()).active());
    }

    @Test
    void unreadableConnectionsAreNoConnections() {
        preferences.putString("assistant.connections", "not json");

        assertTrue(store.connections().isEmpty());
    }

    @Test
    void aKeyIsNotStoredUnlessRemembered() {
        assertEquals("", store.rememberedKey("Claude"));
        assertFalse(store.isKeyRemembered("Claude"));
        for (Map.Entry<String, Object> value : preferences.all().entrySet()) {
            assertFalse(String.valueOf(value.getValue()).contains("sk-"), value.getKey());
        }

        store.rememberKey("Claude", "  sk-secret\n");

        assertEquals("sk-secret", store.rememberedKey("Claude"));
        assertTrue(store.isKeyRemembered("Claude"));
    }

    @Test
    void forgettingOverwritesTheStoredKey() {
        store.rememberKey("Claude", "sk-secret");

        store.forgetKey("Claude");

        assertEquals("", store.rememberedKey("Claude"));
        assertFalse(store.isKeyRemembered("Claude"));
        for (Map.Entry<String, Object> value : preferences.all().entrySet()) {
            assertFalse(String.valueOf(value.getValue()).contains("sk-secret"),
                    "the key is still on disk under " + value.getKey());
        }
    }

    @Test
    void preferenceKeysStayWithinJavasEightyCharacters() throws IOException {
        String longName = "A connection with a really quite long name for the lab's Ollama server";
        store.rememberKey(longName, "k");
        store.roles().save("a-very-long-custom-role-name-that-goes-on-and-on-and-on-and-on", "x");

        for (String key : preferences.all().keySet()) {
            assertTrue(key.length() <= 80, key.length() + ": " + key);
        }
        assertEquals("k", store.rememberedKey(longName));
    }

    @Test
    void rolesWithoutAProjectFolderLiveInPreferences() throws IOException {
        RoleStore roles = store.roles();

        roles.save("ontology-expert", "# Ontology expert\nedited");
        roles.save("materials", "# Materials\nsteel");
        roles.remove("ontology-expert");

        Map<String, String> loaded = store.roles().load();
        assertEquals(1, loaded.size());
        assertEquals("# Materials\nsteel", loaded.get("materials"));
    }

    @Test
    void theRoleAndTheFieldAreRemembered() {
        assertEquals("ontology-expert", store.roleId());

        store.setRoleId("domain-expert");
        store.setField("materials science");

        assertEquals("domain-expert", store.roleId());
        assertEquals("materials science", store.field());
    }

    @Test
    void withoutAStoreTheKeyIsPlainTextWhereTheTokenIs() {
        assertEquals("plain text in " + PreferenceStorage.where(), store.keyStorageDescription());
        assertEquals(store.keyStorageDescription(),
                CollabSettingsStoreAccess.tokenStorageDescription(preferences));
    }

    // The operating system's store (K1, 1.160.0), with a stand-in store and the background work
    // held until a test runs it.

    private final FakeVault vault = new FakeVault();
    private final QueuedBackground background = new QueuedBackground();

    private AssistantPreferences withTheStore() {
        return new AssistantPreferences(preferences, vault, background);
    }

    /** As 1.159.0 left a remembered key: the box ticked, the key in plain text, no marker. */
    private void rememberedBy1159(String name, String key) {
        List<Connection> connections = new ArrayList<Connection>(
                new AssistantPreferences(preferences).connections());
        connections.add(Connection.of(name, ConnectionKind.ANTHROPIC));
        new AssistantPreferences(preferences).saveConnections(connections);
        preferences.putBoolean("assistant.rememberKey." + name, true);
        preferences.putString("assistant.key." + name, key);
    }

    private void assertNoPreferenceHolds(String key) {
        for (Map.Entry<String, Object> value : preferences.all().entrySet()) {
            assertFalse(String.valueOf(value.getValue()).contains(key),
                    "the key is in the preferences under " + value.getKey());
        }
    }

    @Test
    void aRememberedKeyGoesToTheVaultNotThePreferences() {
        AssistantPreferences store = withTheStore();

        store.rememberKey("Claude", "  sk-secret\n");

        assertEquals("sk-secret", store.rememberedKey("Claude"), "before the store has it");
        assertTrue(store.isKeyRemembered("Claude"));
        assertNoPreferenceHolds("sk-secret");

        background.runAll();

        assertEquals("sk-secret", vault.kept.get("assistant.keyProtected.Claude"));
        assertEquals("", preferences.getString("assistant.key.Claude", ""));
        assertNoPreferenceHolds("sk-secret");
        assertEquals("sk-secret", store.rememberedKey("Claude"));
        assertTrue(store.isKeyRemembered("Claude"));
        assertEquals("the stand-in store", store.keyStorageDescription());
        assertEquals("", store.keyStorageProblem());
    }

    @Test
    void aKeyFrom1159IsMovedOnlyAfterAGoodReadBack() {
        rememberedBy1159("Claude", "sk-old");
        final List<String> plainAtTheReadBack = new ArrayList<String>();
        vault.onGet = () -> plainAtTheReadBack.add(
                preferences.getString("assistant.key.Claude", ""));
        AssistantPreferences store = withTheStore();
        assertEquals("sk-old", store.rememberedKey("Claude"), "before the move");

        background.runAll();

        assertEquals(Arrays.asList("sk-old"), plainAtTheReadBack,
                "the plain key was erased before the read-back");
        assertEquals("sk-old", vault.kept.get("assistant.keyProtected.Claude"));
        assertEquals("", preferences.getString("assistant.key.Claude", "not written"));
        assertTrue(preferences.getBoolean("assistant.keyIn.Claude", false));
        assertEquals("sk-old", store.rememberedKey("Claude"));
        assertTrue(store.isKeyRemembered("Claude"));
        assertEquals("", store.keyStorageProblem());
    }

    @Test
    void aFailedReadBackKeepsThePlainKeyAndSaysWhy() {
        rememberedBy1159("Claude", "sk-old");
        vault.givesBack = "sk-something-else";
        AssistantPreferences store = withTheStore();

        background.runAll();

        assertEquals("sk-old", preferences.getString("assistant.key.Claude", ""));
        assertFalse(preferences.getBoolean("assistant.keyIn.Claude", false));
        assertEquals("sk-old", store.rememberedKey("Claude"));
        assertTrue(store.isKeyRemembered("Claude"));
        assertTrue(store.keyStorageDescription("Claude").contains("plain text"),
                store.keyStorageDescription("Claude"));
        assertTrue(store.keyStorageProblem("Claude").contains("another key"),
                store.keyStorageProblem("Claude"));

        // A store that does not answer: the same.
        FakePreferences other = new FakePreferences();
        FakeVault silent = new FakeVault();
        silent.failure = new IOException("The stand-in store did not answer within 20 seconds.");
        QueuedBackground later = new QueuedBackground();
        new AssistantPreferences(other).saveConnections(
                Arrays.asList(Connection.of("Claude", ConnectionKind.ANTHROPIC)));
        other.putBoolean("assistant.rememberKey.Claude", true);
        other.putString("assistant.key.Claude", "sk-old");
        AssistantPreferences waiting = new AssistantPreferences(other, silent, later);

        later.runAll();

        assertEquals("sk-old", other.getString("assistant.key.Claude", ""));
        assertEquals("sk-old", waiting.rememberedKey("Claude"));
        assertEquals("The stand-in store did not answer within 20 seconds.",
                waiting.keyStorageProblem("Claude"));
    }

    @Test
    void aFailureIsSaidForItsOwnConnectionOnly() {
        // The probe's finding (Task 36): one connection's failed move made every connection's
        // words say plain text, and they still did once that key was forgotten.
        AssistantPreferences store = withTheStore();
        background.runAll();
        store.rememberKey("Claude", "sk-claude");
        background.runAll();
        vault.failure = new IOException("The stand-in store did not answer within 20 seconds.");
        store.rememberKey("Gemini", "gm-gemini");
        background.runAll();

        assertEquals("the stand-in store", store.keyStorageDescription("Claude"));
        assertEquals("", store.keyStorageProblem("Claude"));
        assertEquals("plain text in " + PreferenceStorage.where(),
                store.keyStorageDescription("Gemini"));
        assertEquals("The stand-in store did not answer within 20 seconds.",
                store.keyStorageProblem("Gemini"));
        assertEquals("the stand-in store", store.keyStorageDescription(), "a new connection's");
        assertEquals("", store.keyStorageProblem(), "a new connection's");

        vault.failure = null;
        store.forgetKey("Gemini");
        background.runAll();

        assertEquals("the stand-in store", store.keyStorageDescription("Gemini"));
        assertEquals("", store.keyStorageProblem("Gemini"), "said after the key was forgotten");
    }

    @Test
    void aStoredKeyThatCannotBeReadIsSaidForItsOwnConnection() {
        rememberedBy1159("Claude", "");
        preferences.putBoolean("assistant.keyIn.Claude", true);
        vault.kept.put("assistant.keyProtected.Claude", "sk-kept");
        vault.failure = new IOException("The stand-in store did not answer within 20 seconds.");
        AssistantPreferences store = withTheStore();

        background.runAll();

        assertEquals("", store.rememberedKey("Claude"), "nothing was read");
        assertTrue(store.isKeyRemembered("Claude"), "the key is still in the store");
        assertEquals("the stand-in store", store.keyStorageDescription("Claude"));
        assertEquals("The stand-in store did not answer within 20 seconds.",
                store.keyStorageProblem("Claude"));
        assertEquals("", store.keyStorageProblem("Ollama"));
        assertEquals("", store.keyStorageProblem(), "a new connection's");

        // Typed and remembered again: said at once, and after the store answers.
        vault.failure = null;
        store.rememberKey("Claude", "sk-typed");
        assertEquals("", store.keyStorageProblem("Claude"), "said at once");
        background.runAll();
        assertEquals("", store.keyStorageProblem("Claude"));
        assertEquals("sk-typed", vault.kept.get("assistant.keyProtected.Claude"));

        // A key given while the store was being read: the read's failure is not said of it.
        vault.failure = new IOException("The stand-in store did not answer within 20 seconds.");
        final AssistantPreferences[] again = new AssistantPreferences[1];
        vault.onGet = () -> {
            vault.onGet = null;
            again[0].rememberKey("Claude", "sk-meanwhile");
        };
        again[0] = withTheStore();
        assertTrue(background.runNext(), "the read was queued");
        assertEquals("", again[0].keyStorageProblem("Claude"), "the read's failure");
        vault.failure = null;
        background.runAll();
        assertEquals("sk-meanwhile", vault.kept.get("assistant.keyProtected.Claude"));
        assertEquals("", again[0].keyStorageProblem("Claude"));
    }

    @Test
    void aFailedRemovalIsSaidOnlyWhileTheKeyStaysForgotten() {
        AssistantPreferences store = withTheStore();
        background.runAll();
        store.rememberKey("Claude", "sk-secret");
        background.runAll();
        vault.failure = new IOException("The stand-in store did not answer within 20 seconds.");

        // A removal that fails after the key was given again says nothing of the new key.
        store.forgetKey("Claude");
        store.rememberKey("Claude", "sk-again");
        assertTrue(background.runNext(), "the removal was queued");
        assertEquals("", store.keyStorageProblem("Claude"), "the old removal's failure");
        vault.failure = null;
        background.runAll();
        assertEquals("sk-again", vault.kept.get("assistant.keyProtected.Claude"));
        assertEquals("", store.keyStorageProblem("Claude"));

        // Forgotten for good: said, for that connection only.
        vault.failure = new IOException("The stand-in store did not answer within 20 seconds.");
        store.forgetKey("Claude");
        background.runAll();
        assertEquals("The stand-in store did not answer within 20 seconds.",
                store.keyStorageProblem("Claude"));
        assertEquals("", store.keyStorageProblem("Ollama"));
        assertEquals("", store.keyStorageProblem(), "a new connection's");
    }

    @Test
    void forgetRemovesFromTheVaultAndThePreferences() {
        AssistantPreferences store = withTheStore();
        store.rememberKey("Claude", "sk-secret");
        background.runAll();

        store.forgetKey("Claude");

        assertEquals("", store.rememberedKey("Claude"));
        assertFalse(store.isKeyRemembered("Claude"));

        background.runAll();

        assertFalse(vault.kept.containsKey("assistant.keyProtected.Claude"), vault.kept.toString());
        assertFalse(preferences.getBoolean("assistant.keyIn.Claude", false));
        assertNoPreferenceHolds("sk-secret");
        assertEquals("", store.rememberedKey("Claude"));
    }

    @Test
    void theEventThreadNeverStartsAProcess() throws Exception {
        // One key in the store, one from 1.159.0 still in plain text.
        rememberedBy1159("Claude", "");
        preferences.putBoolean("assistant.keyIn.Claude", true);
        vault.kept.put("assistant.keyProtected.Claude", "sk-kept");
        rememberedBy1159("Ollama", "sk-plain");
        final AssistantPreferences[] made = new AssistantPreferences[1];
        final AtomicInteger during = new AtomicInteger();

        SwingUtilities.invokeAndWait(() -> {
            made[0] = withTheStore();
            asked(made[0]);
            during.set(vault.calls.get());
        });
        assertEquals(0, during.get(), "the event thread started a process");

        background.runAll();
        final int afterTheBackground = vault.calls.get();
        SwingUtilities.invokeAndWait(() -> {
            asked(made[0]);
            made[0].rememberKey("Claude", "sk-new");
            made[0].forgetKey("Ollama");
            during.set(vault.calls.get());
        });
        assertEquals(afterTheBackground, during.get(), "the event thread started a process");
        assertEquals("sk-new", made[0].rememberedKey("Claude"));
    }

    private static void asked(AssistantPreferences store) {
        for (String name : Arrays.asList("Claude", "Ollama")) {
            store.rememberedKey(name);
            store.isKeyRemembered(name);
        }
        store.keyStorageDescription();
        store.keyStorageProblem();
    }

    @Test
    void noStoreKeepsThePlainKeyAndSaysSo() {
        AssistantPreferences store = new AssistantPreferences(preferences, null, background);

        store.rememberKey("Claude", "sk-secret");

        assertEquals("sk-secret", preferences.getString("assistant.key.Claude", ""));
        assertEquals("sk-secret", store.rememberedKey("Claude"));
        assertTrue(store.isKeyRemembered("Claude"));
        assertEquals("plain text in " + PreferenceStorage.where(), store.keyStorageDescription());
        assertEquals("", store.keyStorageProblem());
        assertTrue(background.isEmpty(), "work was queued for no store");
    }

    @Test
    void aStoreThatIsNotThereKeepsPlainTextAndSaysWhy() {
        vault.available = false;
        AssistantPreferences store = withTheStore();

        store.rememberKey("Claude", "sk-secret");
        background.runAll();

        assertEquals("sk-secret", preferences.getString("assistant.key.Claude", ""));
        assertEquals(0, vault.calls.get());
        assertEquals("plain text in " + PreferenceStorage.where(), store.keyStorageDescription());
        assertTrue(store.keyStorageProblem().startsWith("The stand-in store"),
                store.keyStorageProblem());
    }

    @Test
    void aKeyNeverRememberedIsForgottenWithoutTheStore() {
        // Every Save with the box unticked forgets the key: with none remembered, nothing runs.
        AssistantPreferences store = withTheStore();
        background.runAll();

        store.forgetKey("Claude");

        assertTrue(background.isEmpty(), "the store was asked to forget a key it never had");
        assertEquals(0, vault.calls.get());
    }

    @Test
    void aKeyForgottenBeforeItsMoveEndsStaysForgotten() {
        AssistantPreferences store = withTheStore();

        store.rememberKey("Claude", "sk-secret");
        store.forgetKey("Claude");
        background.runAll();

        assertFalse(vault.kept.containsKey("assistant.keyProtected.Claude"), vault.kept.toString());
        assertFalse(preferences.getBoolean("assistant.keyIn.Claude", false));
        assertFalse(preferences.getBoolean("assistant.rememberKey.Claude", false));
        assertNoPreferenceHolds("sk-secret");
        assertEquals("", store.rememberedKey("Claude"));
    }

    @Test
    void whenTheKeysAreReadTheViewIsTold() {
        rememberedBy1159("Claude", "");
        preferences.putBoolean("assistant.keyIn.Claude", true);
        vault.kept.put("assistant.keyProtected.Claude", "sk-kept");
        AssistantPreferences store = withTheStore();
        final List<String> seen = new ArrayList<String>();
        store.whenKeysRead(() -> seen.add(store.rememberedKey("Claude")));
        assertEquals("", store.rememberedKey("Claude"), "read before the background work");
        assertTrue(store.isKeyRemembered("Claude"), "the box is ticked before the store is read");
        assertTrue(seen.isEmpty());

        background.runAll();

        assertEquals(Arrays.asList("sk-kept"), seen);
        store.whenKeysRead(() -> seen.add("again"));
        background.runAll();
        assertEquals(Arrays.asList("sk-kept"), seen, "told again once read");
    }

    @Test
    void aWatcherIsToldAfterEachAnswerOfTheStoreUntilItStops() {
        // Settings' words follow what the store answers in the background (K1, 1.160.0).
        AssistantPreferences store = withTheStore();
        final AtomicInteger told = new AtomicInteger();
        Runnable watcher = told::incrementAndGet;
        store.watchKeys(watcher);
        store.watchKeys(watcher);

        background.runAll();
        assertEquals(1, told.get(), "once the keys were read, and once per watcher");

        store.rememberKey("Claude", "sk-secret");
        assertEquals(1, told.get(), "told before the store answered");
        background.runAll();
        assertEquals(2, told.get());

        store.unwatchKeys(watcher);
        store.forgetKey("Claude");
        background.runAll();
        assertEquals(2, told.get(), "told after it stopped watching");
    }
}
