package de.fizkarlsruhe.ise.ontoboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yaml.snakeyaml.Yaml;

/**
 * A tag whose version is not the pom's stops the build at once (N59, 1.157.0). 1.156.0's tag was
 * put on 1.155.0's commit, and build.yml built and passed it: nothing there compared the two.
 * {@code release.yml} does, but only once the release is published. Read as
 * {@link ReleaseWorkflowTest} reads release.yml.
 */
class BuildWorkflowTest {

    private static final Path WORKFLOW = Paths.get("..", ".github", "workflows", "build.yml");

    /** The step's name, as the run shows it. */
    private static final String NAME = "The tag must match the version in pom.xml";

    @TempDir
    File temp;

    @SuppressWarnings("unchecked")
    private static Map<String, Object> jobs() throws IOException {
        assertTrue(Files.isRegularFile(WORKFLOW), WORKFLOW + " is there");
        String text = new String(Files.readAllBytes(WORKFLOW), StandardCharsets.UTF_8);
        Map<String, Object> jobs = (Map<String, Object>) ((Map<String, Object>) new Yaml()
                .load(text)).get("jobs");
        assertNotNull(jobs, "build.yml has jobs");
        return jobs;
    }

    /** The steps of the first job, which every push runs. */
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> firstJobsSteps() throws IOException {
        Map<String, Object> job = (Map<String, Object>) jobs().values().iterator().next();
        return (List<Map<String, Object>>) job.get("steps");
    }

    private static Map<String, Object> theCheck() throws IOException {
        for (Map<String, Object> step : firstJobsSteps()) {
            if (NAME.equals(step.get("name"))) {
                return step;
            }
        }
        throw new AssertionError("build.yml's first job has no step \"" + NAME + "\"");
    }

    /**
     * A bash that runs the step as the runner does: Git for Windows' on Windows - not WSL's, which
     * the PATH may give - else the system's.
     */
    private static String bash() {
        if (File.separatorChar == '\\') {
            for (String programs : new String[] {System.getenv("ProgramW6432"),
                System.getenv("ProgramFiles"), "C:\\Program Files"}) {
                File bash = programs == null ? null : new File(programs, "Git\\bin\\bash.exe");
                if (bash != null && bash.isFile()) {
                    return bash.getAbsolutePath();
                }
            }
            return null;
        }
        return new File("/bin/bash").isFile() ? "/bin/bash" : null;
    }

    /** The step's script, run in a folder whose pom.xml is 1.157.0's, on that tag: its exit. */
    private int runOn(String tag, StringBuilder said) throws Exception {
        String bash = bash();
        assumeTrue(bash != null, "no bash to run the step with");
        File plugin = new File(temp, "protege-plugin-" + tag);
        assertTrue(plugin.mkdirs());
        Files.write(new File(plugin, "pom.xml").toPath(), ("<project>\n"
                + "  <groupId>de.fizkarlsruhe.ise</groupId>\n"
                + "  <parent>\n    <version>9.9.9</version>\n  </parent>\n"
                + "  <version>1.157.0</version>\n"
                + "  <dependencies>\n    <dependency>\n      <version>2.0.0</version>\n"
                + "    </dependency>\n  </dependencies>\n</project>\n")
                .getBytes(StandardCharsets.UTF_8));
        File script = new File(temp, "step-" + tag + ".sh");
        Files.write(script.toPath(), theCheck().get("run").toString().replace("\r\n", "\n")
                .getBytes(StandardCharsets.UTF_8));
        ProcessBuilder step = new ProcessBuilder(bash, script.getAbsolutePath())
                .directory(plugin).redirectErrorStream(true);
        step.environment().put("TAG", tag);
        Process running = step.start();
        said.append(new String(readAll(running), StandardCharsets.UTF_8));
        assertTrue(running.waitFor(60, TimeUnit.SECONDS), "the step finished");
        return running.exitValue();
    }

    private static byte[] readAll(Process process) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        for (int read; (read = process.getInputStream().read(buffer)) > 0;) {
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    @Test
    void aTagThatIsNotThePomsStopsTheBuild() throws Exception {
        StringBuilder said = new StringBuilder();
        assertEquals(0, runOn("v1.157.0", said), said.toString());
        assertEquals(0, runOn("1.157.0", said), said.toString());

        StringBuilder stopped = new StringBuilder();
        assertEquals(1, runOn("1.156.0", stopped), stopped.toString());
        assertEquals(1, runOn("v1.156.0", stopped), stopped.toString());
        assertTrue(stopped.toString().contains(
                "::error::Tag v1.156.0 says 1.156.0, pom.xml says 1.157.0."), stopped.toString());
    }

    @Test
    void theCheckRunsOnlyOnATag() throws IOException {
        Map<String, Object> check = theCheck();
        assertEquals("startsWith(github.ref, 'refs/tags/')", check.get("if"));
        assertEquals("protege-plugin", check.get("working-directory"));
        assertEquals("${{ github.ref_name }}", ((Map<?, ?>) check.get("env")).get("TAG"),
                "the tag, as the push names it");
    }

    @Test
    void itRunsBeforeAnythingIsBuilt() throws IOException {
        List<Map<String, Object>> steps = firstJobsSteps();
        assertTrue(String.valueOf(steps.get(0).get("uses")).startsWith("actions/checkout"),
                "the checkout first, for its pom.xml");
        assertEquals(NAME, steps.get(1).get("name"), "then the check, before anything else");
        assertFalse(String.valueOf(steps.get(1).get("run")).contains("mvn"),
                "it builds nothing itself");
    }
}
