package de.fizkarlsruhe.ise.ontoboard.tools;

/**
 * Where Windows' protected copy of a secret is kept: Protégé's preferences, by name. The copy
 * goes under a name of its own ({@code assistant.keyProtected.<name>},
 * {@code collab.tokenProtected}), never under the plain secret's, where an older OntoBoard would
 * send the copy as a key.
 */
public interface BlobStore {

    /** What is kept under {@code name}, or "" when nothing is. */
    String get(String name);

    void put(String name, String blob);

    void remove(String name);
}
