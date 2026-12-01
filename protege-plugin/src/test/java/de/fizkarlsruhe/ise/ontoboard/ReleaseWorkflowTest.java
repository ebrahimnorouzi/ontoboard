package de.fizkarlsruhe.ise.ontoboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * The release workflow publishes nothing it built (D19, ruling N11, 1.156.0). The jar on the
 * release page is the jar the smoke ran, uploaded by the publish block; {@code release.yml} checks
 * that its sha256 is the one the receipt names, and builds no jar of its own. Until 1.155.0 it
 * built one from the tagged commit, and that jar - javac's output on the runner's JDK 25 - was not
 * the jar the receipt's smoke had loaded.
 */
class ReleaseWorkflowTest {

    private static final Path WORKFLOW = Paths.get("..", ".github", "workflows", "release.yml");

    /** The receipt's line, as the workflow's grep reads it. */
    private static final Pattern RECEIPT_HASH = Pattern.compile("The jar: sha256 ([0-9a-f]{64})");

    @SuppressWarnings("unchecked")
    private static Map<String, Object> workflow() throws IOException {
        assertTrue(Files.isRegularFile(WORKFLOW), WORKFLOW + " is there");
        String text = new String(Files.readAllBytes(WORKFLOW), StandardCharsets.UTF_8);
        return (Map<String, Object>) new Yaml().load(text);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> steps() throws IOException {
        Map<String, Object> jobs = (Map<String, Object>) workflow().get("jobs");
        assertNotNull(jobs, "release.yml has jobs");
        assertEquals(Collections.singleton("release"), jobs.keySet(), "one job, the release's");
        Map<String, Object> job = (Map<String, Object>) jobs.get("release");
        return (List<Map<String, Object>>) job.get("steps");
    }

    private static List<String> field(String name) throws IOException {
        List<String> values = new ArrayList<>();
        for (Map<String, Object> step : steps()) {
            Object value = step.get(name);
            if (value != null) {
                values.add(value.toString());
            }
        }
        return values;
    }

    private static String runs() throws IOException {
        return String.join("\n", field("run"));
    }

    @Test
    void theTagJobChecksTheReceiptsHashAndBuildsNothing() throws IOException {
        String runs = runs();
        assertFalse(Pattern.compile("\\bmvn\\b").matcher(runs).find(),
                "no step builds or tests with Maven:\n" + runs);
        for (String action : field("uses")) {
            assertFalse(action.startsWith("actions/setup-java"), "no JDK is set up: " + action);
            assertFalse(action.startsWith("softprops/action-gh-release"),
                    "nothing built here is uploaded: " + action);
        }

        assertTrue(runs.contains("gh release download \"$TAG\""), "the release's files are fetched");
        assertTrue(runs.contains("'The jar: sha256 [0-9a-f]{64}'"),
                "the hash is read from the receipt's line");
        assertTrue(runs.contains("sha256sum \"release-files/$f\""), "each jar's sha256 is taken");
        assertTrue(runs.contains("for f in \"ontoboard-$version.jar\" ontoboard.jar; do"),
                "the versioned jar and its stable copy are both checked");
        assertTrue(runs.contains("if [ \"$got\" != \"$want\" ]; then"),
                "a jar whose hash is not the receipt's fails the run");
    }

    @Test
    @SuppressWarnings("unchecked")
    void itStartsOnceTheReleaseIsPublishedNotOnTheTagsPush() throws IOException {
        Map<String, Object> top = workflow();
        // YAML 1.1 reads a bare `on` as true.
        Object on = top.containsKey("on") ? top.get("on") : top.get(Boolean.TRUE);
        assertTrue(on instanceof Map, "release.yml says when it runs");
        Map<String, Object> triggers = (Map<String, Object>) on;
        assertEquals(Collections.singleton("release"), triggers.keySet(),
                "a tag's push comes before the release it checks exists");
        Map<String, Object> release = (Map<String, Object>) triggers.get("release");
        assertEquals(Collections.singletonList("published"), release.get("types"));
    }

    @Test
    void itKeepsTheTagCheckTheDatedTitleTheReceiptAsTextAndTheLicences() throws IOException {
        String runs = runs();
        assertTrue(runs.contains("pom.xml") && runs.contains("tag=\"${TAG#v}\""),
                "the tag must match the pom's version");
        assertTrue(runs.contains("git log -1 --format=%cd --date=short"),
                "the date comes from the tagged commit");
        assertTrue(runs.contains("receipt=\"tools/smoke-receipt/${{ steps.version.outputs.version }}.txt\""),
                "a receipt is required");
        assertTrue(runs.contains("unzip -t"), "the jar is checked as an archive");
        assertTrue(runs.contains("protege-plugin/licenses/THIRD-PARTY-NOTICES.txt"),
                "the licences beside the jar are the tagged commit's");
        assertTrue(runs.contains("--title \"OntoBoard ${{ steps.version.outputs.version }} "
                + "(${{ steps.when.outputs.date }})\""), "the title carries the version and the date");
        assertTrue(runs.contains("--notes-file \"tools/smoke-receipt/"),
                "the receipt is the release's text");
    }

    @Test
    void aReleaseThatFailsACheckGoesBackToADraft() throws IOException {
        List<Map<String, Object>> steps = steps();
        Map<String, Object> last = steps.get(steps.size() - 1);
        assertEquals("failure()", String.valueOf(last.get("if")),
                "the last step runs when a check failed");
        assertTrue(String.valueOf(last.get("run")).contains("gh release edit \"$TAG\" --draft=true"),
                "and takes the release back to a draft");
    }

    /**
     * The receipt of the version in the pom, once there is one, names its jar as the workflow
     * reads it. Before the smoke there is none: the receipt is written after the jar is built.
     */
    @Test
    void theReceiptOfThisVersionNamesTheJarTheWorkflowLooksFor() throws IOException {
        String pom = new String(Files.readAllBytes(Paths.get("pom.xml")), StandardCharsets.UTF_8);
        Matcher version = Pattern.compile("(?m)^  <version>([^<]+)</version>").matcher(pom);
        assertTrue(version.find(), "pom.xml has a version");
        Path receipt = Paths.get("tools", "smoke-receipt", version.group(1) + ".txt");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isRegularFile(receipt),
                "no receipt for " + version.group(1) + " yet");
        String text = new String(Files.readAllBytes(receipt), StandardCharsets.UTF_8);
        assertTrue(RECEIPT_HASH.matcher(text).find(),
                receipt + " has no line 'The jar: sha256 <64 hex digits>'");
    }
}
