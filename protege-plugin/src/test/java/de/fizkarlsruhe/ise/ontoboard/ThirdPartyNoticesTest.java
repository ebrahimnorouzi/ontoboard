package de.fizkarlsruhe.ise.ontoboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * What the plugin jar embeds, and the licences it carries for them (Part G, 1.156.0).
 *
 * <p>The 1.155.0 jar embedded 103 libraries and carried the licence texts of two of them: no
 * OntoBoard LICENSE or NOTICE, and no ROBOT or JGraphX BSD text, though their licences ask for
 * one in every binary distribution. The tests that read the built jar look at the newest
 * {@code target/ontoboard-*.jar} and are skipped, with a message, when there is none - as
 * {@link BundleConfigurationTest}'s are.
 */
class ThirdPartyNoticesTest {

    /** The table: every embedded library with its licence and where that was read. */
    private static final Path TABLE = Paths.get("licenses", "third-party.tsv");
    /** The notice file, rendered from the table and committed. */
    private static final Path RENDERED = Paths.get("licenses", "THIRD-PARTY-NOTICES.txt");
    /** The licence texts and the NOTICE files the table names, carried under META-INF/licenses/. */
    private static final Path TEXTS = Paths.get("licenses", "texts");

    // ------------------------------------------------------------------ G1 and G3: the table

    /** G1: each row's licence texts and NOTICE files are there to be carried. */
    @Test
    void everyRowsTextExists() throws IOException {
        for (ThirdPartyNotices.Row row : ThirdPartyNotices.rows(TABLE)) {
            assertFalse(row.texts.isEmpty(), row.jar + " names no licence text");
            for (String file : row.texts) {
                assertTrue(Files.isRegularFile(TEXTS.resolve(file)), row.jar + ": " + file);
            }
            for (String file : row.notices) {
                assertTrue(Files.isRegularFile(TEXTS.resolve(file)), row.jar + ": " + file);
            }
        }
    }

    /** Every row says its licence, its source and where the licence was read - no guess. */
    @Test
    void everyRowSaysWhereItsLicenceWasRead() throws IOException {
        for (ThirdPartyNotices.Row row : ThirdPartyNotices.rows(TABLE)) {
            assertTrue(row.spdx.matches("[A-Za-z0-9.+()\\- ]+"), row.jar + ": '" + row.spdx + "'");
            assertFalse(row.spdx.contains("UNKNOWN"), row.jar);
            assertFalse(row.knownFrom.trim().isEmpty(), row.jar + " says nothing of where");
            assertFalse(row.source.trim().isEmpty(), row.jar + " names no source");
        }
    }

    /**
     * G1: the committed THIRD-PARTY-NOTICES.txt is the table rendered. To write it after the
     * table changed: {@code mvn -o test -Dtest=ThirdPartyNoticesTest -Dthirdparty.write=true}.
     */
    @Test
    void theNoticeFileIsTheTableRendered() throws IOException {
        String rendered = ThirdPartyNotices.render(TABLE);
        if (Boolean.getBoolean("thirdparty.write")) {
            Files.write(RENDERED, rendered.getBytes(StandardCharsets.UTF_8));
        }
        String committed = new String(Files.readAllBytes(RENDERED), StandardCharsets.UTF_8)
                .replace("\r\n", "\n");
        assertEquals(rendered, committed, "licenses/THIRD-PARTY-NOTICES.txt is not the table "
                + "rendered: run the test with -Dthirdparty.write=true and commit the file");
    }

    /** G3: the repository's NOTICE names every library the jar embeds. */
    @Test
    void noticeNamesEveryComponent() throws IOException {
        String notice = new String(Files.readAllBytes(Paths.get("..", "NOTICE")),
                StandardCharsets.UTF_8);
        List<String> missing = new ArrayList<String>();
        for (ThirdPartyNotices.Row row : ThirdPartyNotices.rows(TABLE)) {
            if (!notice.contains(row.name())) {
                missing.add(row.name());
            }
        }
        assertEquals(Collections.<String>emptyList(), missing, "not in NOTICE");
    }

    /** G1: the built jar's Bundle-ClassPath and the table's rows are the same jars. */
    @Test
    void everyEmbeddedJarHasARow() throws Exception {
        File jar = newestBuiltJar();
        Assumptions.assumeTrue(jar != null, "no built jar yet; run mvn package");

        Set<String> embedded = new TreeSet<String>(bundleClassPath(jar));
        Set<String> rows = new TreeSet<String>();
        for (ThirdPartyNotices.Row row : ThirdPartyNotices.rows(TABLE)) {
            rows.add(row.jar);
        }
        assertEquals(embedded, rows, "the jars embedded against the table's rows");
    }

    /**
     * G1: the jar carries OntoBoard's LICENSE and NOTICE, the rendered notices, and every text
     * and NOTICE file the table names under META-INF/licenses/.
     */
    @Test
    void theJarCarriesTheNotices() throws Exception {
        File jar = newestBuiltJar();
        Assumptions.assumeTrue(jar != null, "no built jar yet; run mvn package");

        Set<String> wanted = new TreeSet<String>(Arrays.asList("META-INF/LICENSE",
                "META-INF/NOTICE", "META-INF/THIRD-PARTY-NOTICES.txt"));
        for (ThirdPartyNotices.Row row : ThirdPartyNotices.rows(TABLE)) {
            for (String file : row.texts) {
                wanted.add("META-INF/licenses/" + file);
            }
            for (String file : row.notices) {
                wanted.add("META-INF/licenses/" + file);
            }
        }
        Set<String> missing = new TreeSet<String>(wanted);
        try (JarFile open = new JarFile(jar)) {
            for (JarEntry entry : Collections.list(open.entries())) {
                missing.remove(entry.getName());
            }
        }
        assertEquals(Collections.<String>emptySet(), missing, "not in " + jar.getName());
    }

    /**
     * G2: JUnit 4 and Hamcrest came in through ROBOT's pom, which names JUnit at compile scope.
     * Nothing in Protégé runs them, and JUnit 4 is under the EPL, which the bundle need not carry.
     */
    @Test
    void noTestLibraryIsEmbedded() throws Exception {
        File jar = newestBuiltJar();
        Assumptions.assumeTrue(jar != null, "no built jar yet; run mvn package");

        List<String> testLibraries = new ArrayList<String>();
        for (String embedded : bundleClassPath(jar)) {
            if (embedded.startsWith("junit-") || embedded.startsWith("hamcrest-")) {
                testLibraries.add(embedded);
            }
        }
        assertEquals(Collections.<String>emptyList(), testLibraries);
    }

    /** The newest plugin jar in target/, or null when nothing has been packaged yet. */
    static File newestBuiltJar() {
        File[] candidates = new File("target").listFiles((dir, name) ->
                name.startsWith("ontoboard-") && name.endsWith(".jar"));
        if (candidates == null || candidates.length == 0) {
            return null;
        }
        File newest = candidates[0];
        for (File candidate : candidates) {
            if (candidate.lastModified() > newest.lastModified()) {
                newest = candidate;
            }
        }
        return newest;
    }

    /** The embedded jars, in the order of the jar's Bundle-ClassPath, without its own ".". */
    static List<String> bundleClassPath(File jar) throws Exception {
        List<String> embedded = new ArrayList<String>();
        try (JarFile open = new JarFile(jar)) {
            String value = open.getManifest().getMainAttributes().getValue("Bundle-ClassPath");
            for (String entry : value == null ? new String[0] : value.split(",")) {
                if (!entry.trim().isEmpty() && !entry.trim().equals(".")) {
                    embedded.add(entry.trim());
                }
            }
        }
        return embedded;
    }
}
