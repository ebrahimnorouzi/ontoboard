package de.fizkarlsruhe.ise.ontoboard.odk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.odk.seed.Goldens;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * Opening a project that is open in this window already. Protégé listed the eleven ontologies it
 * had ("They have not been replaced/overwritten") and OntoBoard then said "Project opened",
 * though nothing was opened (Phase 7, nfdicore in the probe host, 2026-11-20).
 */
class ProjectOpenerTest {

    private static File ontologyFile(File folder, String name) throws Exception {
        File file = new File(folder, name);
        Files.write(file.toPath(), ("Ontology(<https://example.org/" + name + ">\n"
                + "Declaration(Class(<https://example.org/A>))\n)\n")
                .getBytes(StandardCharsets.UTF_8));
        return file;
    }

    @Test
    void theProjectOpenInThisWindowIsFoundByItsEditFile(@TempDir File folder) throws Exception {
        File edit = ontologyFile(folder, "proj-edit.owl");
        File other = ontologyFile(folder, "other-edit.owl");
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology open = manager.loadOntologyFromOntologyDocument(edit);

        assertSame(open, ProjectOpener.openFrom(manager, edit));
        assertSame(open, ProjectOpener.openFrom(manager,
                new File(new File(folder, "."), "proj-edit.owl")), "the same file, spelt otherwise");
        assertNull(ProjectOpener.openFrom(manager, other));
    }

    @Test
    void whatIsSaidNamesTheProjectAndHowToReadItAgain(@TempDir File folder) throws Exception {
        File edit = ontologyFile(folder, "proj-edit.owl");

        String said = ProjectOpener.alreadyOpen("Project Ontology", edit);

        assertTrue(said.contains("Project Ontology"), said);
        assertTrue(said.contains("already open in this window"), said);
        assertTrue(said.contains(edit.getAbsolutePath()), said);
        assertTrue(said.contains("Nothing was read again"), said);
        assertTrue(said.contains("File > Reload"), said);
    }

    // ---------- a second copy of a project open in this window (L2, 1.160.0) ----------

    /** A copy of a project's edit file in another folder: the same ontology, the same IRI. */
    private static File copyIn(File folder, File editFile) throws Exception {
        assertTrue(folder.mkdirs());
        File copy = new File(folder, editFile.getName());
        Files.copy(editFile.toPath(), copy.toPath());
        return copy;
    }

    private static File folder(File root, String name) {
        File folder = new File(root, name);
        assertTrue(folder.mkdirs());
        return folder;
    }

    @Test
    void heldElsewhereNamesTheOtherCopy(@TempDir File root) throws Exception {
        File a = ontologyFile(folder(root, "a"), "proj-edit.owl");
        File b = copyIn(new File(root, "b"), a);
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        manager.loadOntologyFromOntologyDocument(a);

        String held = ProjectOpener.heldElsewhere(manager, b);

        assertEquals(a.getCanonicalPath(), new File(held).getCanonicalPath());
    }

    @Test
    void heldElsewhereIsNullForAnotherIri(@TempDir File root) throws Exception {
        File a = ontologyFile(folder(root, "a"), "proj-edit.owl");
        File other = ontologyFile(folder(root, "b"), "other-edit.owl");
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        manager.loadOntologyFromOntologyDocument(a);

        assertNull(ProjectOpener.heldElsewhere(manager, other));
    }

    @Test
    void heldElsewhereIsNullWhenTheHolderIsThisFile(@TempDir File folder) throws Exception {
        File a = ontologyFile(folder, "proj-edit.owl");
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        manager.loadOntologyFromOntologyDocument(a);

        assertNull(ProjectOpener.heldElsewhere(manager, a));
        assertNull(ProjectOpener.heldElsewhere(manager,
                new File(new File(folder, "."), "proj-edit.owl")),
                "the same file, spelt otherwise");
    }

    /** The ontology opened from a URL, as the hand check's knowledge graph was: no file. */
    @Test
    void heldElsewhereSaysSoWhenTheHolderIsNoFile(@TempDir File folder) throws Exception {
        File b = ontologyFile(folder, "proj-edit.owl");
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        manager.createOntology(IRI.create("https://example.org/proj-edit.owl"));

        assertEquals(ProjectOpener.NOT_A_FILE, ProjectOpener.heldElsewhere(manager, b));
        assertEquals("a source that is not a file", ProjectOpener.NOT_A_FILE);
    }

    /** A file whose IRI cannot be read is left to Protégé's own load, which says why. */
    @Test
    void heldElsewhereIsNullWhenTheFileCannotBeRead(@TempDir File folder) throws Exception {
        File a = ontologyFile(folder(folder, "a"), "proj-edit.owl");
        File broken = new File(folder(folder, "b"), "proj-edit.owl");
        Files.write(broken.toPath(), "Ontology(<https://example.org/proj-edit.owl>\n"
                .getBytes(StandardCharsets.UTF_8));
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        manager.loadOntologyFromOntologyDocument(a);

        assertNull(ProjectOpener.heldElsewhere(manager, broken));
    }

    /**
     * L2 (1.160.0): with a project open, a second copy of it in another folder opened as the
     * project - its scripts listed - while the window went on showing the first (the Linux hand
     * check of 1.157.0). Asked as {@code open} asks, the copy is refused before anything is read
     * into the window, in the "Not opened" words.
     */
    @Test
    void aSecondCopyIsRefusedBeforeLoading(@TempDir File root) throws Exception {
        File a = ontologyFile(folder(root, "a"), "proj-edit.owl");
        File b = copyIn(new File(root, "b"), a);
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology open = manager.loadOntologyFromOntologyDocument(a);

        assertNull(ProjectOpener.openFrom(manager, b), "not open from the copy's own file");
        String held = ProjectOpener.heldElsewhere(manager, b);
        String said = ProjectOpener.notOpened(held, b);

        assertTrue(said.startsWith("Not opened"), said);
        assertTrue(said.contains(held), said);
        assertTrue(said.contains(b.getAbsolutePath()), said);
        assertTrue(said.contains("Nothing was read from"), said);
        assertEquals(java.util.Collections.singleton(open), manager.getOntologies(),
                "nothing more was read into the window");
        assertSame(open, ProjectOpener.openFrom(manager, a), "the first still from its file");
    }

    // ---------- a project whose ID ranges name nobody (1.155.0) ----------

    /** ODK's seeded project: the edit file and the ranges file allocated to the placeholders. */
    private static File seededProject(File root) throws Exception {
        File ontology = new File(root, "src/ontology");
        assertTrue(ontology.mkdirs());
        java.util.Map<String, byte[]> seed = Goldens.seedTree("eggboil");
        for (String name : new String[] {"eggboil-edit.owl", "eggboil-idranges.owl"}) {
            Files.write(new File(ontology, name).toPath(), seed.get("src/ontology/" + name));
        }
        return new File(ontology, "eggboil-edit.owl");
    }

    private static String ranges(File editFile) throws Exception {
        return new String(Files.readAllBytes(new File(editFile.getParentFile(),
                "eggboil-idranges.owl").toPath()), StandardCharsets.UTF_8);
    }

    /**
     * Protege reads the ranges as it opens the project and asked "No Id Range Found For Current
     * User" - and again each time the edit file was read again, after every pattern imported.
     * Asked here first, before the project opens: the board's question.
     */
    @Test
    void aProjectWhoseRangesNameNobodyIsAskedAboutBeforeItOpens(@TempDir File root)
            throws Exception {
        File edit = seededProject(root);
        java.util.List<String[]> asked = new java.util.ArrayList<String[]>();

        String claimed = ProjectOpener.claimBeforeOpening(edit, "Ada Lovelace", choices -> {
            asked.add(choices);
            return choices[0];
        });

        assertEquals("ONTOLOGY-CREATOR", claimed);
        assertEquals(1, asked.size());
        assertEquals(2, asked.get(0).length);
        assertTrue(asked.get(0)[0].startsWith("ONTOLOGY-CREATOR: 0 to 999999"), asked.get(0)[0]);
        assertTrue(ranges(edit).contains("allocatedto: \"Ada Lovelace\""), ranges(edit));
    }

    @Test
    void cancelledNothingIsWritten(@TempDir File root) throws Exception {
        File edit = seededProject(root);
        String before = ranges(edit);

        assertNull(ProjectOpener.claimBeforeOpening(edit, "Ada Lovelace", choices -> null));
        assertEquals(before, ranges(edit));
    }

    /**
     * A project that chose readable names is not told its new terms are numbered from the range
     * claimed: the board names them from what is typed, and the range is Protege's, for its own
     * Add subclass... (the 1.155.0 review's M11).
     */
    @Test
    void aProjectWithReadableNamesIsNotToldItsTermsAreNumbered() {
        String readable = ProjectOpener.openingQuestion("Ada", "eggboil-idranges.owl", true);
        String numbered = ProjectOpener.openingQuestion("Ada", "eggboil-idranges.owl", false);

        assertFalse(readable.contains("numbered from it"), readable);
        assertTrue(readable.contains("from what you type"), readable);
        assertTrue(numbered.contains("new terms are numbered from it"), numbered);
    }

    /** Nor is it told so once the project is open (seen in the hand check of 1.155.0). */
    @Test
    void anOpenedProjectWithReadableNamesIsToldHowItsTermsAreNamed(@TempDir File folder) {
        File edit = new File(folder, "eggboil-edit.owl");
        String readable = ProjectOpener.opened("Eggs", edit, true, true);
        String numbered = ProjectOpener.opened("Eggs", edit, false, true);

        assertTrue(readable.startsWith("Opened Eggs"), readable);
        assertFalse(readable.contains("numbered"), readable);
        assertTrue(readable.contains("named from what you type"), readable);
        assertTrue(numbered.contains("is numbered from your ID range"), numbered);
    }

    /**
     * M13 (1.160.0): a block declined, or no placeholder claimed, and the project was still said
     * to number its new terms "from your ID range" - there was none. It says there is none yet.
     */
    @Test
    void openedWithoutARangePromisesNone(@TempDir File folder) {
        File edit = new File(folder, "eggboil-edit.owl");
        String without = ProjectOpener.opened("Eggs", edit, false, false);
        String with = ProjectOpener.opened("Eggs", edit, false, true);

        assertFalse(without.contains("your ID range"), without);
        assertTrue(without.contains("none in this project is yours yet"), without);
        assertTrue(with.contains("is numbered from your ID range"), with);
    }

    /**
     * What is said once the project is open follows its ranges as the questions before left
     * them: a block declined, a placeholder not claimed, the author's own range - and a project
     * without a ranges file, whose new terms are named from what is typed.
     */
    @Test
    void whatIsSaidOnceOpenFollowsTheRangesAsLeft(@TempDir File root) throws Exception {
        File authors = authorsProject(new File(root, "authors"));
        assertNull(ProjectOpener.offerBeforeOpening(authors, "Ada Lovelace", question -> false));
        File seeded = seededProject(new File(root, "seeded"));
        assertNull(ProjectOpener.claimBeforeOpening(seeded, "Ada Lovelace", choices -> null));
        File bare = new File(root, "bare");
        assertTrue(bare.mkdirs());

        String declined = ProjectOpener.openedFor("Eggs", authors, "Ada Lovelace");
        String author = ProjectOpener.openedFor("Eggs", authors, "FirstEditor");
        String unclaimed = ProjectOpener.openedFor("Eggs", seeded, "Ada Lovelace");
        String named = ProjectOpener.openedFor("Eggs", ontologyFile(bare, "eggboil-edit.owl"),
                "Ada Lovelace");
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertTrue(declined.contains("none in this project is yours yet"),
                        declined),
                () -> assertTrue(author.contains("is numbered from your ID range"), author),
                () -> assertTrue(unclaimed.contains("none in this project is yours yet"),
                        unclaimed),
                () -> assertTrue(named.contains("is named from what you type"), named));
    }

    /** Once a range names somebody, the project allocates as it does: nothing is asked. */
    @Test
    void aProjectWhoseRangesNameSomebodyIsNotAsked(@TempDir File root) throws Exception {
        File edit = seededProject(root);
        ProjectOpener.claimBeforeOpening(edit, "Grace Hopper", choices -> choices[0]);

        assertNull(ProjectOpener.claimBeforeOpening(edit, "Ada Lovelace", choices -> {
            throw new AssertionError("asked");
        }));
        assertNull(ProjectOpener.claimBeforeOpening(edit, "Grace Hopper", choices -> {
            throw new AssertionError("asked");
        }));
    }

    // ---------- a project whose ranges name others, and not you (E1, 1.156.0) ----------

    /** A project made by OntoBoard 1.135.2: one range, its author's, FirstEditor's. */
    private static File authorsProject(File root) throws Exception {
        File edit = seededProject(root);
        Files.copy(new File("src/test/resources/odk/migration/eggboil-1.135.2/src/ontology/"
                + "eggboil-idranges.owl").toPath(), rangesFile(edit).toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return edit;
    }

    private static File rangesFile(File editFile) {
        return new File(editFile.getParentFile(), "eggboil-idranges.owl");
    }

    /**
     * E1 (1.156.0): a ranges file that names its author and not you is not ODK's placeholders, so
     * nothing was asked before the project opened, and Protégé asked on its own - "No Id Range
     * Found For Current User". The opener offers your block first; yes writes it, as Project &gt;
     * ID ranges... does, and the author's block stays.
     */
    @Test
    void aRangesFileWithOnlyTheAuthorsBlockOffersAnAllocationBeforeOpening(@TempDir File root)
            throws Exception {
        File edit = authorsProject(root);
        java.util.List<String> asked = new java.util.ArrayList<String>();

        IdRanges.Range given = ProjectOpener.offerBeforeOpening(edit, "Ada Lovelace", question -> {
            asked.add(question);
            return true;
        });

        assertEquals(1, asked.size());
        String question = asked.get(0);
        assertTrue(question.contains("Ada Lovelace") && question.contains("FirstEditor")
                && question.contains("9,000") && question.contains("Protege asks"), question);
        assertEquals("Ada Lovelace", given.getAllocatedTo());
        assertTrue(ranges(edit).contains("allocatedto: \"Ada Lovelace\""), ranges(edit));
        assertTrue(ranges(edit).contains("allocatedto: \"FirstEditor\""), "the author's stays");
    }

    @Test
    void noLeavesTheFileUntouched(@TempDir File root) throws Exception {
        File edit = authorsProject(root);
        byte[] before = Files.readAllBytes(rangesFile(edit).toPath());

        assertNull(ProjectOpener.offerBeforeOpening(edit, "Ada Lovelace", question -> false));

        org.junit.jupiter.api.Assertions.assertArrayEquals(before,
                Files.readAllBytes(rangesFile(edit).toPath()));
    }

    /** Nobody with a range is asked, nor anybody in ODK's placeholders, which the claim asks. */
    @Test
    void anEditorWithARangeIsNotAsked(@TempDir File root) throws Exception {
        File edit = authorsProject(new File(root, "authors"));
        assertNull(ProjectOpener.offerBeforeOpening(edit, "FirstEditor", question -> {
            throw new AssertionError("asked");
        }));
        File seeded = seededProject(new File(root, "seeded"));
        assertNull(ProjectOpener.offerBeforeOpening(seeded, "Ada Lovelace", question -> {
            throw new AssertionError("asked: the placeholders are the claim's question");
        }));
    }
}
