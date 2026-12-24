package de.fizkarlsruhe.ise.ontoboard.collab;

import org.protege.editor.core.prefs.Preferences;

/** Reaches the package-private description from another test package. */
public final class CollabSettingsStoreAccess {

    private CollabSettingsStoreAccess() {
    }

    /** Where a remembered token is kept when no store works, in {@code preferences}. */
    public static String tokenStorageDescription(Preferences preferences) {
        return CollabSettingsStore.tokenStorageDescription(
                CollabSettingsStore.tokenKeys(preferences, null, Runnable::run));
    }
}
