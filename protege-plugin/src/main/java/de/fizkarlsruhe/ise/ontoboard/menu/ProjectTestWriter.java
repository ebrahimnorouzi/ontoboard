package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.assistant.session.TestWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * The assistant's test cards, written into a project (1.159.0, C4) as Check and test > Write a
 * test from a question... writes them: {@code src/sparql/<name>.rq}, and in an ODK project the
 * rule that asks the project's questions in its own makefile. Removing a test leaves the rule,
 * which asks nothing when there is no test.
 */
public final class ProjectTestWriter implements TestWriter {

    private final File root;
    private final boolean odk;

    public ProjectTestWriter(File root, boolean odk) {
        this.root = root;
        this.odk = odk;
    }

    /** The project around {@code ontologyFile}, or null when it is in none. */
    public static File projectRootOf(File ontologyFile) {
        return QuestionTestAction.projectRoot(ontologyFile);
    }

    /** The writer for the project around {@code ontologyFile}, or null when it is in none. */
    public static ProjectTestWriter forOntologyFile(File ontologyFile) {
        File root = QuestionTestAction.projectRoot(ontologyFile);
        return root == null ? null
                : new ProjectTestWriter(root, QuestionTestAction.inAnOdkProject(ontologyFile));
    }

    @Override
    public Written write(String question, String text) throws IOException {
        QuestionTestAction.Saved saved = QuestionTestAction.save(root, odk, question, text);
        if (!saved.isWritten()) {
            throw new IOException(saved.getMessage().trim());
        }
        return new Written("src/sparql/" + saved.getFile().getName(), saved.getMessage().trim());
    }

    @Override
    public String textAt(String path) {
        File file = inside(path);
        if (file == null || !file.isFile()) {
            return null;
        }
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            return null;
        }
    }

    @Override
    public void remove(String path) throws IOException {
        File file = inside(path);
        if (file != null) {
            Files.deleteIfExists(file.toPath());
        }
    }

    /** The project's file at {@code path}, or null for a path that leaves src/sparql. */
    private File inside(String path) {
        if (path == null || !path.startsWith("src/sparql/") || path.contains("..")) {
            return null;
        }
        return new File(root, path);
    }
}
