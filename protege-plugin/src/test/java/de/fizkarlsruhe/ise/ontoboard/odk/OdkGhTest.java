package de.fizkarlsruhe.ise.ontoboard.odk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.git.PullRequest;
import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * public_release, as ODK's Makefile has it for every project not on {@code github_python}, run by
 * OntoBoard's engine (E7, 1.156.0): {@code ls -alt} of the release's files, then
 * {@code gh release create} through the GitHub CLI on this machine - OntoBoard holds no GitHub
 * token - after the person said yes to the repository, the tag and the files. Here the CLI is a
 * stand-in that remembers what it was asked; nothing reaches GitHub.
 */
class OdkGhTest {

    /** ODK's line for VERSION=1.2.0, as make expands it in src/ontology. */
    private static final String RELEASE = "gh release create v1.2.0 --title \"1.2.0 Release\" "
            + "--draft ../../ptt.owl ../../ptt.obo ../../ptt-base.owl --generate-notes";

    @TempDir
    File temp;

    private File folder;
    private final List<String> said = new ArrayList<String>();
    /** Every command the stand-in CLI was asked to run, and where. */
    private final List<List<String>> ran = new ArrayList<List<String>>();
    private final List<File> ranIn = new ArrayList<File>();
    private int authStatus;
    private List<String> authSays = Arrays.asList("github.com",
            "  Logged in to github.com account someone (keyring)");
    private final List<String> asked = new ArrayList<String>();
    private boolean answer = true;

    private final ProcessRunner.Runner runner = (directory, command, timeout, sink) -> {
        ran.add(new ArrayList<String>(command));
        ranIn.add(directory);
        if (command.equals(PullRequest.authCommand())) {
            return new ProcessRunner.Outcome(authStatus, authSays, false);
        }
        if (command.size() > 2 && command.get(1).equals("repo") && command.get(2).equals("view")) {
            return new ProcessRunner.Outcome(0, Collections.singletonList("ebrahimnorouzi/ptt"),
                    false);
        }
        if (command.size() > 2 && command.get(1).equals("release")) {
            String url = "https://github.com/ebrahimnorouzi/ptt/releases/tag/untagged-1";
            sink.line(url);
            return new ProcessRunner.Outcome(0, Collections.singletonList(url), false);
        }
        return new ProcessRunner.Outcome(1, Collections.singletonList("not expected"), false);
    };

    @BeforeEach
    void aReleasedProject() throws IOException {
        File project = new File(temp, "ptt");
        folder = new File(project, "src/ontology");
        Files.createDirectories(folder.toPath());
        for (String release : new String[] {"ptt.owl", "ptt.obo", "ptt-base.owl"}) {
            Files.write(new File(project, release).toPath(),
                    ("the release's " + release + "\n").getBytes(StandardCharsets.UTF_8));
        }
    }

    /** The shell's own commands, and the GitHub CLI as OntoBoard runs it, with this stand-in. */
    private Map<String, RecipeShell.Tool> tools() {
        Map<String, RecipeShell.Tool> tools =
                new LinkedHashMap<String, RecipeShell.Tool>(RecipeShell.builtins());
        tools.put("gh", new OdkGh(runner, question -> {
            asked.add(question);
            return answer;
        }));
        return tools;
    }

    private String whyNot(String line) {
        return RecipeShell.parse(line).whyNot(tools());
    }

    private int run(String line) {
        Map<String, RecipeShell.Tool> tools = tools();
        RecipeShell.Script script = RecipeShell.parse(line);
        assertNull(script.whyNot(tools), line);
        return script.run(tools, folder, said);
    }

    private List<String> released() {
        for (List<String> command : ran) {
            if (command.size() > 2 && command.get(1).equals("release")) {
                return command;
            }
        }
        return null;
    }

    @Test
    void releaseCreatePassesOdksArguments() {
        assertEquals(0, run(RELEASE), said.toString());

        assertEquals(Arrays.asList("gh", "release", "create", "v1.2.0", "--title", "1.2.0 Release",
                "--draft", "../../ptt.owl", "../../ptt.obo", "../../ptt-base.owl",
                "--generate-notes"), released(), "ODK's own arguments, word for word");
        assertEquals(folder, ranIn.get(ran.indexOf(released())),
                "in make's folder, where the line's files are");
    }

    @Test
    void withoutGhTheRefusalNamesIt() {
        authStatus = -1;
        authSays = Collections.singletonList("Cannot run program \"gh\": CreateProcess error=2");
        String why = whyNot(RELEASE);
        assertTrue(why != null && why.contains("GitHub CLI") && why.contains("cli.github.com"),
                why);

        authStatus = 1;
        authSays = Collections.singletonList("You are not logged into any GitHub hosts. To log "
                + "in, run: gh auth login");
        why = whyNot(RELEASE);
        assertTrue(why != null && why.contains("gh auth login"), "signed out: " + why);
        assertNull(released(), "nothing was created");
    }

    @Test
    void thePersonIsAskedFirst() {
        answer = false;

        int status = run(RELEASE);

        assertNotEquals(0, status, "a release nobody agreed to stops the target");
        assertEquals(1, asked.size(), asked.toString());
        String question = asked.get(0);
        for (String named : new String[] {"ebrahimnorouzi/ptt", "v1.2.0", "ptt.owl", "ptt.obo",
            "ptt-base.owl"}) {
            assertTrue(question.contains(named), named + " in: " + question);
        }
        assertNull(released(), "No runs nothing");
        assertTrue(String.join("\n", said).contains("not created"), said.toString());
    }

    /**
     * The 1.156.0 review: the question named each file by its last name, so a file from outside
     * the project, which a project's own Makefile may name, looked like one of its releases; and
     * without --draft it did not say the release is public at once. Each file is named from the
     * project's top, one outside it by its whole path and as outside.
     */
    @Test
    void theQuestionNamesEachFileFromTheProjectsTopAndSaysWhenItIsPublic() throws IOException {
        File project = new File(temp, "ptt");
        Files.createDirectories(new File(project, ".git").toPath());
        File elsewhere = new File(temp, "elsewhere/notes.txt");
        Files.createDirectories(elsewhere.getParentFile().toPath());
        Files.write(elsewhere.toPath(), "notes".getBytes(StandardCharsets.UTF_8));
        answer = false;

        run("gh release create v1.2.0 --title \"1.2.0 Release\" ../../ptt.owl "
                + "../../../elsewhere/notes.txt");

        String question = asked.get(0);
        assertTrue(question.contains("\n    ptt.owl\n"), "from the project's top: " + question);
        assertFalse(question.contains("../"), question);
        assertTrue(question.contains(elsewhere.getCanonicalPath() + " (outside the project)"),
                question);
        assertTrue(question.contains("published at once: everybody sees it"), question);

        asked.clear();
        run(RELEASE);
        assertTrue(asked.get(0).contains("as a draft: nobody sees it"), asked.get(0));
        assertFalse(asked.get(0).contains("published at once"), asked.get(0));
    }

    /** With nobody to ask - Protégé without a screen - the log does not say "you chose not to". */
    @Test
    void withNobodyToAskTheLogSaysSo() {
        Map<String, RecipeShell.Tool> tools =
                new LinkedHashMap<String, RecipeShell.Tool>(RecipeShell.builtins());
        tools.put("gh", new OdkGh(runner, new OdkGh.Asker() {
            @Override
            public boolean createRelease(String question) {
                asked.add(question);
                return false;
            }

            @Override
            public boolean canAsk() {
                return false;
            }
        }));
        RecipeShell.Script script = RecipeShell.parse(RELEASE);

        assertNotEquals(0, script.run(tools, folder, said));

        assertTrue(asked.isEmpty(), "nobody was asked: " + asked);
        String log = String.join("\n", said);
        assertTrue(log.contains("nobody to ask"), log);
        assertFalse(log.contains("you chose not to"), log);
        assertNull(released(), "nothing was created");
    }

    @Test
    void otherGhCommandsAreRefused() {
        String why = whyNot("gh pr list");
        assertTrue(why != null && why.contains("'gh pr list'"), why);
        why = whyNot("gh release delete v1.2.0");
        assertTrue(why != null && why.contains("'gh release delete v1.2.0'"), why);
        why = whyNot("gh release create v1.2.0 --repo someone/else ../../ptt.owl");
        assertTrue(why != null && why.contains("'--repo'"), why);
        assertTrue(ran.isEmpty(), "nothing was run to find that out: " + ran);
    }

    @Test
    void lsPrintsAndChangesNothing() throws IOException {
        File owl = new File(temp, "ptt/ptt.owl");
        long time = owl.lastModified();
        byte[] bytes = Files.readAllBytes(owl.toPath());

        assertEquals(0, run("ls -alt ../../ptt.owl ../../ptt-base.owl > listed.txt"),
                said.toString());

        String listed = new String(Files.readAllBytes(new File(folder, "listed.txt").toPath()),
                StandardCharsets.UTF_8);
        assertTrue(listed.contains("../../ptt.owl") && listed.contains("../../ptt-base.owl"),
                listed);
        assertEquals(time, owl.lastModified());
        assertTrue(Arrays.equals(bytes, Files.readAllBytes(owl.toPath())));
        // A release file that is not there stops public_release before gh is asked anything.
        assertEquals(2, run("ls -alt ../../ptt.owl ../../ptt-full.owl"));
        assertTrue(said.toString().contains("cannot access '../../ptt-full.owl'"),
                said.toString());
        String why = whyNot("ls -R ../..");
        assertTrue(why != null && why.contains("'-R'"), why);
        assertFalse(new File(temp, "ptt/ptt-full.owl").exists());
    }
}
