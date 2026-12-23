package de.fizkarlsruhe.ise.ontoboard.odk;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.axiom.EntityFactory;
import de.fizkarlsruhe.ise.ontoboard.odk.seed.Goldens;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.AxiomType;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * Which naming policy a project gets, and whether the resulting term is readable.
 *
 * <p>Two failures are being guarded against, and they pull in opposite directions. Minting a
 * name-derived IRI in an ODK project defeats the ID ranges and lets two editors collide. Minting a
 * numeric identifier in a project that never asked for one produces {@code #O_0001000} where the
 * author expected {@code #Person}, which looks like a bug. So the policy is discovered from the
 * project's own files rather than chosen.
 *
 * <p>The third failure is subtler and is why creation does not go through EntityFactory directly:
 * a numeric identifier with no {@code rdfs:label} is unreadable everywhere - the canvas, the class
 * hierarchy, and every downstream consumer - so the label is not optional.
 */
class TermMinterTest {

    private OWLOntologyManager manager;
    private OWLOntology ontology;
    private OWLDataFactory factory;

    @BeforeEach
    void anOntology() throws Exception {
        manager = OWLManager.createOWLOntologyManager();
        ontology = manager.createOntology(IRI.create("http://purl.obolibrary.org/obo/mwo.owl"));
        factory = manager.getOWLDataFactory();
    }

    /** An ODK-shaped directory: an ontology file with an idranges file beside it. */
    private File odkProject(Path dir, String editor) throws Exception {
        return odkProject(dir, editor, 1000, 1002);
    }

    /** The same, the editor's range from {@code lower} to {@code upper}. */
    private File odkProject(Path dir, String editor, int lower, int upper) throws Exception {
        File ontologyFile = new File(dir.toFile(), "mwo-edit.owl");
        Files.write(ontologyFile.toPath(), "<rdf:RDF/>".getBytes(StandardCharsets.UTF_8));
        String ranges = IdRanges
                .create("http://purl.obolibrary.org/obo/mwo/mwo-idranges.owl", "MWO",
                        "http://purl.obolibrary.org/obo/MWO_", 7)
                .withRange(editor, lower, upper)
                .toManchester();
        Files.write(new File(dir.toFile(), "mwo-idranges.owl").toPath(),
                ranges.getBytes(StandardCharsets.UTF_8));
        return ontologyFile;
    }

    private static String labelOf(OWLOntology ontology, IRI subject) {
        for (OWLAnnotationAssertionAxiom axiom
                : ontology.getAxioms(AxiomType.ANNOTATION_ASSERTION)) {
            if (axiom.getSubject().equals(subject)) {
                return axiom.getValue().asLiteral().get().getLiteral();
            }
        }
        return null;
    }

    // ---------- discovering the policy ----------

    @Test
    void aProjectWithIdRangesMintsNumericIdentifiers(@TempDir Path dir) throws Exception {
        TermMinter minter = TermMinter.forOntologyFile(odkProject(dir, "alice"), "alice");

        assertTrue(minter.isNumeric());
        assertEquals("http://purl.obolibrary.org/obo/MWO_0001000",
                minter.mintFor(ontology, "Measurement").toString());
    }

    @Test
    void aProjectWithoutIdRangesNamesTermsFromWhatIsTyped(@TempDir Path dir) throws Exception {
        File ontologyFile = new File(dir.toFile(), "plain.owl");
        Files.write(ontologyFile.toPath(), "<rdf:RDF/>".getBytes(StandardCharsets.UTF_8));

        TermMinter minter = TermMinter.forOntologyFile(ontologyFile, "alice");

        assertFalse(minter.isNumeric());
        assertEquals("http://purl.obolibrary.org/obo/mwo.owl#Measurement",
                minter.mintFor(ontology, "Measurement").toString());
    }

    @Test
    void anUnsavedOntologyNamesTermsFromWhatIsTyped() {
        assertFalse(TermMinter.forOntologyFile(null, "alice").isNumeric());
    }

    /**
     * Only a sibling counts. An idranges file belonging to a different ontology elsewhere in the
     * repository would hand out identifiers in somebody else's space.
     */
    @Test
    void anIdRangesFileInAnotherDirectoryIsNotUsed(@TempDir Path dir) throws Exception {
        File elsewhere = new File(dir.toFile(), "elsewhere");
        assertTrue(elsewhere.mkdirs());
        odkProject(elsewhere.toPath(), "alice");
        File ontologyFile = new File(dir.toFile(), "plain.owl");
        Files.write(ontologyFile.toPath(), "<rdf:RDF/>".getBytes(StandardCharsets.UTF_8));

        assertFalse(TermMinter.forOntologyFile(ontologyFile, "alice").isNumeric());
        assertNull(TermMinter.findRangesFile(ontologyFile));
    }

    /**
     * Being unable to create a class at all because a metadata file is malformed would be a
     * disproportionate response, and the fallback is what every non-ODK project already does.
     */
    @Test
    void aBrokenIdRangesFileFallsBackRatherThanBlockingCreation(@TempDir Path dir)
            throws Exception {
        File ontologyFile = new File(dir.toFile(), "mwo-edit.owl");
        Files.write(ontologyFile.toPath(), "<rdf:RDF/>".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(dir.toFile(), "mwo-idranges.owl").toPath(),
                "this is not an id ranges file".getBytes(StandardCharsets.UTF_8));

        TermMinter minter = TermMinter.forOntologyFile(ontologyFile, "alice");

        assertFalse(minter.isNumeric());
        assertEquals("http://purl.obolibrary.org/obo/mwo.owl#Person",
                minter.mintFor(ontology, "Person").toString());
    }

    // ---------- the label is not optional ----------

    /** MWO_0001000 with no label is unreadable in every view that shows it. */
    @Test
    void aNumericTermCarriesTheTypedNameAsItsLabel(@TempDir Path dir) throws Exception {
        TermMinter minter = TermMinter.forOntologyFile(odkProject(dir, "alice"), "alice");
        IRI iri = minter.mintFor(ontology, "Measurement datum");

        List<OWLOntologyChange> changes =
                minter.declare(ontology, iri, EntityFactory.Kind.CLASS, "Measurement datum");
        manager.applyChanges(changes);

        assertTrue(ontology.containsClassInSignature(iri));
        assertEquals("Measurement datum", labelOf(ontology, iri));
    }

    /**
     * In from-name mode the IRI already carries the name, so adding a label to every term would be
     * an unrequested change to how the ontology is written.
     */
    @Test
    void aNameDerivedTermIsNotGivenARedundantLabel(@TempDir Path dir) throws Exception {
        File ontologyFile = new File(dir.toFile(), "plain.owl");
        Files.write(ontologyFile.toPath(), "<rdf:RDF/>".getBytes(StandardCharsets.UTF_8));
        TermMinter minter = TermMinter.forOntologyFile(ontologyFile, "alice");
        IRI iri = minter.mintFor(ontology, "Person");

        manager.applyChanges(minter.declare(ontology, iri, EntityFactory.Kind.CLASS, "Person"));

        assertNull(labelOf(ontology, iri));
    }

    @Test
    void aBlankLabelAddsNoAnnotation(@TempDir Path dir) throws Exception {
        TermMinter minter = TermMinter.forOntologyFile(odkProject(dir, "alice"), "alice");
        IRI iri = minter.mintFor(ontology, "x");

        manager.applyChanges(minter.declare(ontology, iri, EntityFactory.Kind.CLASS, "   "));

        assertNull(labelOf(ontology, iri));
    }

    // ---------- minting is collision-safe ----------

    @Test
    void aSecondTermGetsTheNextIdentifier(@TempDir Path dir) throws Exception {
        TermMinter minter = TermMinter.forOntologyFile(odkProject(dir, "alice"), "alice");

        IRI first = minter.mintFor(ontology, "One");
        manager.applyChanges(minter.declare(ontology, first, EntityFactory.Kind.CLASS, "One"));
        IRI second = minter.mintFor(ontology, "Two");

        assertEquals("http://purl.obolibrary.org/obo/MWO_0001000", first.toString());
        assertEquals("http://purl.obolibrary.org/obo/MWO_0001001", second.toString(),
                "the second term must not reuse the first identifier");
    }

    /**
     * C1 (1.158.0): the assistant's Accept may mint several terms before any is declared. Each
     * identifier minted counts as taken for the next, as the ontology's own and the released ones
     * do, so three terms get three identifiers.
     */
    @Test
    void severalNumberedIdentifiersAtOnceAreEachNew(@TempDir Path dir) throws Exception {
        File edit = odkProject(dir, "alice", 1000, 1009);
        File release = new File(dir.toFile(), "releases/1.0.0/mwo.owl");
        assertTrue(release.getParentFile().mkdirs());
        Files.write(release.toPath(), ("Prefix(obo:=<http://purl.obolibrary.org/obo/>)\n"
                + "Ontology(Declaration(Class(obo:MWO_0001001)))\n")
                .getBytes(StandardCharsets.UTF_8));
        manager.addAxiom(ontology, factory.getOWLDeclarationAxiom(factory.getOWLClass(
                IRI.create("http://purl.obolibrary.org/obo/MWO_0001000"))));
        TermMinter minter = TermMinter.forOntologyFile(edit, "alice");

        java.util.Set<String> taken = new java.util.HashSet<String>();
        List<String> minted = new java.util.ArrayList<String>();
        for (String name : new String[] {"thin base", "deep pan base", "has base"}) {
            IRI iri = minter.mintFor(ontology, name, name.startsWith("has")
                    ? EntityFactory.Kind.OBJECT_PROPERTY : EntityFactory.Kind.CLASS, taken);
            taken.add(iri.toString());
            minted.add(iri.toString());
        }

        assertEquals(Arrays.asList("http://purl.obolibrary.org/obo/MWO_0001002",
                "http://purl.obolibrary.org/obo/MWO_0001003",
                "http://purl.obolibrary.org/obo/MWO_0001004"), minted,
                "1000 is in the ontology, 1001 was released, and each minted one is taken");
    }

    /**
     * C1: two names that make one identifier - "thin base" and "thin/base" are both ThinBase -
     * would declare one term with two labels. The second is refused.
     */
    @Test
    void aNameWhoseIdentifierAnotherNewTermGetsIsRefused() {
        TermMinter minter = TermMinter.forOntologyFile(null, "alice");
        IRI first = minter.mintFor(ontology, "thin base", EntityFactory.Kind.CLASS,
                java.util.Collections.<String>emptySet());

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> minter.mintFor(ontology, "thin/base", EntityFactory.Kind.CLASS,
                        java.util.Collections.singleton(first.toString())));

        assertEquals("http://purl.obolibrary.org/obo/mwo.owl#ThinBase", first.toString());
        assertTrue(refused.getMessage().contains("ThinBase"), refused.getMessage());
    }

    /**
     * The 1.158.0 review: the sheets declare their terms in a component the edit file imports, and
     * number them from the same ranges. Only the edit file's own terms were counted as taken, so a
     * class made on the board was given the number of a sheet's term.
     */
    @Test
    void aNumberATermInAComponentHasIsNotGivenAgain(@TempDir Path dir) throws Exception {
        IRI sheet = IRI.create("http://purl.obolibrary.org/obo/mwo/components/steels.owl");
        OWLOntology component = manager.createOntology(sheet);
        manager.addAxiom(component, factory.getOWLDeclarationAxiom(factory.getOWLClass(
                IRI.create("http://purl.obolibrary.org/obo/MWO_0001000"))));
        manager.applyChange(new org.semanticweb.owlapi.model.AddImport(ontology,
                factory.getOWLImportsDeclaration(sheet)));
        TermMinter minter = TermMinter.forOntologyFile(odkProject(dir, "alice"), "alice");

        assertEquals("http://purl.obolibrary.org/obo/MWO_0001001",
                minter.mintFor(ontology, "steel plate", EntityFactory.Kind.CLASS).toString(),
                "MWO_0001000 is a term of the component");
    }

    /**
     * The 1.158.0 review: where the name makes the identifier, a second "thin base" made on the
     * board - or a "thin/base" - was given the first one's. Nothing new was made: the old term got
     * the new one's label and parent. Refused, as a readable name is, and an import's terms count.
     */
    @Test
    void aNameWhoseIdentifierATermHasAlreadyIsRefused() throws Exception {
        String ns = "http://purl.obolibrary.org/obo/mwo.owl#";
        IRI elsewhere = IRI.create("http://example.org/imported.owl");
        OWLOntology imported = manager.createOntology(elsewhere);
        manager.addAxiom(ontology, factory.getOWLDeclarationAxiom(
                factory.getOWLClass(IRI.create(ns + "ThinBase"))));
        manager.addAxiom(imported, factory.getOWLDeclarationAxiom(
                factory.getOWLObjectProperty(IRI.create(ns + "HasBase"))));
        manager.applyChange(new org.semanticweb.owlapi.model.AddImport(ontology,
                factory.getOWLImportsDeclaration(elsewhere)));
        TermMinter minter = TermMinter.forOntologyFile(null, "alice");

        IllegalArgumentException aClass = assertThrows(IllegalArgumentException.class,
                () -> minter.mintFor(ontology, "thin/base", EntityFactory.Kind.CLASS));
        IllegalArgumentException aProperty = assertThrows(IllegalArgumentException.class,
                () -> minter.mintFor(ontology, "has base", EntityFactory.Kind.OBJECT_PROPERTY));

        assertEquals(ns + "ThinBase is the name of a term this ontology has already. Give the new "
                + "class another name.", aClass.getMessage());
        assertEquals(ns + "HasBase is the name of a term this ontology has already. Give the new "
                + "property another name.", aProperty.getMessage());
        assertEquals(ns + "DeepPanBase",
                minter.mintFor(ontology, "deep pan base", EntityFactory.Kind.CLASS).toString());
    }

    /**
     * Creating a term with a colliding identifier is worse than not creating it, so an editor with
     * no range is refused rather than falling back to a name-derived IRI - which would silently
     * put a term outside the project's own identifier scheme.
     */
    @Test
    void anEditorWithNoRangeIsRefusedRatherThanFallingBackToANameDerivedIri(@TempDir Path dir)
            throws Exception {
        TermMinter minter = TermMinter.forOntologyFile(odkProject(dir, "alice"), "bob");

        assertThrows(IdRanges.NoRangeException.class, () -> minter.mintFor(ontology, "Person"));
    }

    /**
     * A released identifier keeps its meaning. A tester released a term as HARDTEST_0001001,
     * deleted it, and the next new term was given HARDTEST_0001001 again - so the next release
     * "relabelled" it, and everybody who used the identifier now meant something else.
     */
    @Test
    void anIdentifierThatWasReleasedIsNotMintedAgain(@TempDir Path dir) throws Exception {
        File edit = odkProject(dir, "alice");
        File release = new File(dir.toFile(), "releases/1.0.0/mwo.owl");
        assertTrue(release.getParentFile().mkdirs());
        Files.write(release.toPath(), ("<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-"
                + "syntax-ns#\" xmlns:owl=\"http://www.w3.org/2002/07/owl#\">\n"
                + "  <owl:Class rdf:about=\"http://purl.obolibrary.org/obo/MWO_0001000\"/>\n"
                + "</rdf:RDF>\n").getBytes(StandardCharsets.UTF_8));
        // A later release written with a prefix rather than the whole IRI.
        File later = new File(dir.toFile(), "releases/1.0.1/mwo.owl");
        assertTrue(later.getParentFile().mkdirs());
        Files.write(later.toPath(), ("Prefix(obo:=<http://purl.obolibrary.org/obo/>)\n"
                + "Ontology(Declaration(Class(obo:MWO_0001001)))\n")
                .getBytes(StandardCharsets.UTF_8));
        TermMinter minter = TermMinter.forOntologyFile(edit, "alice");

        assertEquals("http://purl.obolibrary.org/obo/MWO_0001002",
                minter.mintFor(ontology, "aluminium plate").toString(),
                "the open ontology no longer has the two released terms, and their identifiers "
                        + "are still not free");
    }

    /**
     * The releases are read when the project opens, off the Swing thread, so the first new term
     * finds them read. A code review found the first New subclass... of a session reading every
     * release of a long history on the event thread.
     */
    @Test
    void theReleasesAreReadAheadOnAThreadOfTheirOwn(@TempDir Path dir) throws Exception {
        File edit = odkProject(dir, "alice");
        File release = new File(dir.toFile(), "releases/1.0.0/mwo.owl");
        assertTrue(release.getParentFile().mkdirs());
        Files.write(release.toPath(), ("Prefix(obo:=<http://purl.obolibrary.org/obo/>)\n"
                + "Ontology(Declaration(Class(obo:MWO_0001000)))\n")
                .getBytes(StandardCharsets.UTF_8));
        int before = TermMinter.filesRemembered();

        Thread reader = TermMinter.readReleasesInBackground(edit);
        assertTrue(reader != null && reader.isDaemon()
                && reader != Thread.currentThread(), "a daemon thread of its own");
        reader.join(10_000);

        assertEquals(before + 1, TermMinter.filesRemembered(), "the release was read and kept");
        assertEquals(null, TermMinter.readReleasesInBackground(
                new File(dir.toFile(), "elsewhere/plain.owl")), "nothing to read without ranges");
    }

    /**
     * D17 (1.156.0): New subclass... while the releases are still being read in the background
     * waits for that read, behind a dialog the person can see - not a second read of every
     * release, git included, on the Swing thread behind a window that does not answer.
     */
    @Test
    void releasedIdentifiersAreReadBeforeTheyAreNeeded(@TempDir Path dir) throws Exception {
        File edit = odkProject(dir, "alice");
        File release = new File(dir.toFile(), "releases/1.0.0/mwo.owl");
        assertTrue(release.getParentFile().mkdirs());
        Files.write(release.toPath(), ("Prefix(obo:=<http://purl.obolibrary.org/obo/>)\n"
                + "Ontology(Declaration(Class(obo:MWO_0001000)))\n")
                .getBytes(StandardCharsets.UTF_8));
        TermMinter minter = TermMinter.forOntologyFile(edit, "alice");
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        Thread unfinished = new Thread(() -> {
            try {
                done.await();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
        });
        unfinished.setDaemon(true);
        unfinished.start();
        java.util.List<String> waited = new java.util.ArrayList<String>();
        TermMinter.readingInTheBackground(unfinished);
        TermMinter.waitWith(reading -> {
            waited.add(javax.swing.SwingUtilities.isEventDispatchThread() ? "on the event thread"
                    : "elsewhere");
            done.countDown();
            reading.join();
        });
        try {
            String[] minted = new String[1];
            javax.swing.SwingUtilities.invokeAndWait(() -> minted[0] =
                    minter.mintFor(ontology, "aluminium plate").toString());

            assertEquals(java.util.Arrays.asList("on the event thread"), waited);
            assertEquals("http://purl.obolibrary.org/obo/MWO_0001001", minted[0]);
        } finally {
            TermMinter.waitWith(null);
            TermMinter.readingInTheBackground(null);
            done.countDown();
        }
    }

    /**
     * The wait the person sees: a dialog, up while the reading lasts and gone after it, every
     * word of it shown - plain labels, one a line as in BackgroundRun's window, each at least as
     * wide as its text. The reading lasts until the dialog has been looked at, not a second and a
     * half: a busy event thread, or a watcher that came late, missed a dialog that was up for
     * little more than a second (1.159.0, Task 2's sweep).
     */
    @Test
    void theWaitIsADialogThePersonCanSee() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(java.awt.GraphicsEnvironment.isHeadless(),
                "Swing needs a display");
        java.util.concurrent.CountDownLatch looked = new java.util.concurrent.CountDownLatch(1);
        Thread reading = new Thread(() -> {
            try {
                looked.await(20, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
        });
        reading.setDaemon(true);
        reading.start();
        javax.swing.JDialog[] seen = new javax.swing.JDialog[1];
        java.util.List<String> cut = new java.util.ArrayList<String>();
        Thread watching = new Thread(() -> {
            try {
                for (int look = 0; look < 200 && seen[0] == null; look++) {
                    for (java.awt.Window window : java.awt.Window.getWindows()) {
                        if (window instanceof javax.swing.JDialog && window.isShowing()
                                && ((javax.swing.JDialog) window).getTitle()
                                        .contains("releases")) {
                            seen[0] = (javax.swing.JDialog) window;
                        }
                    }
                    try {
                        Thread.sleep(100);
                    } catch (InterruptedException stopped) {
                        return;
                    }
                }
                if (seen[0] != null) {
                    try {
                        javax.swing.SwingUtilities.invokeAndWait(
                                () -> cut.addAll(labelsCutShort(seen[0].getContentPane())));
                    } catch (Exception failed) {
                        cut.add("could not look: " + failed);
                    }
                }
            } finally {
                // Looked at, or given up on: the reading ends, and the dialog with it.
                looked.countDown();
            }
        });
        watching.start();

        javax.swing.SwingUtilities.invokeAndWait(() -> TermMinter.waitBehindADialog(reading));
        watching.join(10_000);

        assertTrue(seen[0] != null, "a dialog was up while the releases were read");
        assertEquals(java.util.Collections.emptyList(), cut, "every label shown whole");
        assertFalse(reading.isAlive(), "and the wait lasted until the reading was done");
    }

    /**
     * The labels under {@code parent} narrower than their own text, or written in HTML, which
     * this cannot measure.
     */
    private static java.util.List<String> labelsCutShort(java.awt.Container parent) {
        java.util.List<String> cut = new java.util.ArrayList<String>();
        for (java.awt.Component child : parent.getComponents()) {
            if (child instanceof javax.swing.JLabel) {
                javax.swing.JLabel label = (javax.swing.JLabel) child;
                String text = label.getText();
                int needed = label.getFontMetrics(label.getFont()).stringWidth(text)
                        + label.getInsets().left + label.getInsets().right;
                if (text.startsWith("<html>") || label.getWidth() < needed) {
                    cut.add(text + " (" + label.getWidth() + " of " + needed + " px)");
                }
            } else if (child instanceof java.awt.Container) {
                cut.addAll(labelsCutShort((java.awt.Container) child));
            }
        }
        return cut;
    }

    @Test
    void anExhaustedRangeIsRefused(@TempDir Path dir) throws Exception {
        TermMinter minter = TermMinter.forOntologyFile(odkProject(dir, "alice"), "alice");
        for (int i = 0; i < 3; i++) {
            IRI iri = minter.mintFor(ontology, "T" + i);
            manager.applyChanges(minter.declare(ontology, iri, EntityFactory.Kind.CLASS, "T" + i));
        }

        assertThrows(IdRanges.NoRangeException.class, () -> minter.mintFor(ontology, "TooMany"),
                "alice's range holds exactly three identifiers");
    }

    // ---------- telling the user what will happen ----------

    @Test
    void theDescriptionSaysWhichSchemeIsInForceAndWhatTheRangeIs(@TempDir Path dir)
            throws Exception {
        String numeric = TermMinter.forOntologyFile(odkProject(dir, "alice"), "alice").describe();
        assertTrue(numeric.contains("numeric"), numeric);
        assertTrue(numeric.contains("1000"), numeric);
        assertTrue(numeric.contains("label"), numeric);
    }

    @Test
    void theDescriptionExplainsWhyMintingWillFailForAnUnallocatedEditor(@TempDir Path dir)
            throws Exception {
        String described = TermMinter.forOntologyFile(odkProject(dir, "alice"), "bob").describe();

        assertTrue(described.contains("bob"), described);
        assertTrue(described.contains("idranges"), described);
    }

    @Test
    void theDescriptionForANonOdkProjectSaysNamesComeFromWhatIsTyped(@TempDir Path dir)
            throws Exception {
        File ontologyFile = new File(dir.toFile(), "plain.owl");
        Files.write(ontologyFile.toPath(), "<rdf:RDF/>".getBytes(StandardCharsets.UTF_8));

        assertTrue(TermMinter.forOntologyFile(ontologyFile, "alice").describe()
                .contains("what you type"));
    }

    // ---------- ODK's placeholder ranges ----------

    /**
     * ODK's own seeded project, as far as minting sees it: the edit file with its root node
     * EGGBOIL_0000000, and the ranges file allocated to ONTOLOGY-CREATOR and ADDITIONAL EDITOR.
     * From the goldens, so the test is on the file ODK writes.
     */
    private static File seededProject(Path dir) throws Exception {
        File ontologyDirectory = new File(dir.toFile(), "src/ontology");
        assertTrue(ontologyDirectory.mkdirs());
        java.util.Map<String, byte[]> seed = Goldens.seedTree("eggboil");
        for (String name : new String[] {"eggboil-edit.owl", "eggboil-idranges.owl"}) {
            Files.write(new File(ontologyDirectory, name).toPath(),
                    seed.get("src/ontology/" + name));
        }
        return new File(ontologyDirectory, "eggboil-edit.owl");
    }

    /**
     * Nobody mints under a placeholder's name, so a seeded project refused every new term until
     * somebody edited the ranges file by hand. Now it asks which range is yours.
     */
    @Test
    void aSeededProjectAsksBeforeItsFirstTerm(@TempDir Path dir) throws Exception {
        TermMinter minter = TermMinter.forOntologyFile(seededProject(dir), "eno");

        assertTrue(minter.needsClaim());
        assertEquals(Arrays.asList("ONTOLOGY-CREATOR", "ADDITIONAL EDITOR"),
                TermMinter.claimable(minter.getRanges()));
    }

    /** The root node holds 0000000, so the first term minted after the claim is 0000001. */
    @Test
    void afterTheClaimTheFirstTermIsOne(@TempDir Path dir) throws Exception {
        File editFile = seededProject(dir);
        OWLOntology seeded = manager.loadOntologyFromOntologyDocument(editFile);

        TermMinter claimed = TermMinter.forOntologyFile(editFile, "eno").claim("ONTOLOGY-CREATOR");

        assertFalse(claimed.needsClaim());
        assertEquals("https://example.org/eggboil/EGGBOIL_0000001",
                claimed.mintFor(seeded, "boiled egg").toString());
        TermMinter later = TermMinter.forOntologyFile(editFile, "eno");
        assertFalse(later.needsClaim(), "the claim was written to the file");
        assertEquals(0, later.getRanges().rangeFor("eno").getLower());
    }

    /**
     * Ranges that carry names are the project's own allocation; nothing is asked, and an editor
     * without a range is refused as before, by name.
     */
    @Test
    void aProjectWithNamedRangesNeverAsks(@TempDir Path dir) throws Exception {
        File editFile = odkProject(dir, "alice");

        assertFalse(TermMinter.forOntologyFile(editFile, "alice").needsClaim());
        TermMinter bob = TermMinter.forOntologyFile(editFile, "bob");
        assertFalse(bob.needsClaim());
        assertTrue(TermMinter.claimable(bob.getRanges()).isEmpty());
        assertThrows(IdRanges.NoRangeException.class, () -> bob.mintFor(ontology, "Thing"));
    }

    @Test
    void aProjectWithoutIdRangesNeverAsks(@TempDir Path dir) throws Exception {
        File ontologyFile = new File(dir.toFile(), "plain.owl");
        Files.write(ontologyFile.toPath(), "<rdf:RDF/>".getBytes(StandardCharsets.UTF_8));

        TermMinter minter = TermMinter.forOntologyFile(ontologyFile, "alice");

        assertFalse(minter.needsClaim());
        assertTrue(TermMinter.claimable(minter.getRanges()).isEmpty());
        assertEquals("http://purl.obolibrary.org/obo/mwo.owl#Thing",
                minter.mintFor(ontology, "Thing").toString());
    }

    /** What the question offers: each placeholder with the numbers that come with it. */
    @Test
    void eachPlaceholderIsOfferedWithItsBounds(@TempDir Path dir) throws Exception {
        IdRanges ranges = TermMinter.forOntologyFile(seededProject(dir), "eno").getRanges();

        assertEquals("ONTOLOGY-CREATOR: 0 to 999999 (EGGBOIL_0000000 to EGGBOIL_0999999)",
                TermMinter.claimChoice(ranges, "ONTOLOGY-CREATOR"));
        assertEquals("ADDITIONAL EDITOR: 1000000 to 1999999 (EGGBOIL_1000000 to EGGBOIL_1999999)",
                TermMinter.claimChoice(ranges, "ADDITIONAL EDITOR"));
    }

    /** The question says whose name goes where, and what Cancel does: nothing at all. */
    @Test
    void theQuestionSaysWhatIsWrittenAndThatCancellingWritesNothing() {
        String question = TermMinter.claimQuestion("eno", "eggboil-idranges.owl", "class");

        assertTrue(question.contains("Which range is yours?"), question);
        assertTrue(question.contains("\"eno\""), question);
        assertTrue(question.contains("eggboil-idranges.owl"), question);
        assertTrue(question.contains("Cancel writes nothing and makes no class."), question);
    }

    /** Shown in the name prompt, before anything is asked or written. */
    @Test
    void theDescriptionOfASeededProjectSaysItWillAsk(@TempDir Path dir) throws Exception {
        String described = TermMinter.forOntologyFile(seededProject(dir), "eno").describe();

        assertTrue(described.contains("ONTOLOGY-CREATOR"), described);
        assertTrue(described.contains("which one is yours"), described);
    }

    /** ID ranges... says the same, rather than telling the user to allocate a third block. */
    @Test
    void theIdRangesViewSaysThePlaceholdersAreClaimedOnTheBoard(@TempDir Path dir)
            throws Exception {
        String note = TermMinter.unclaimedNote(
                TermMinter.forOntologyFile(seededProject(dir), "eno").getRanges(), "eno");

        assertTrue(note.contains("ONTOLOGY-CREATOR"), note);
        assertTrue(note.contains("ADDITIONAL EDITOR"), note);
        assertTrue(note.contains("\"eno\""), note);
        assertNull(TermMinter.unclaimedNote(TermMinter.forOntologyFile(
                odkProject(dir, "alice"), "alice").getRanges(), "alice"));
    }

    /** Claiming where there is nothing to claim is refused, and the file stays as it was. */
    @Test
    void aMinterThatNeedsNoClaimRefusesOne(@TempDir Path dir) throws Exception {
        File editFile = odkProject(dir, "alice");
        File rangesFile = new File(dir.toFile(), "mwo-idranges.owl");
        byte[] before = Files.readAllBytes(rangesFile.toPath());

        assertThrows(IllegalStateException.class,
                () -> TermMinter.forOntologyFile(editFile, "alice").claim("ONTOLOGY-CREATOR"));
        assertArrayEquals(before, Files.readAllBytes(rangesFile.toPath()));
    }

    /** Written into the file as IdRanges.claim gives it: a CRLF checkout stays CRLF. */
    @Test
    void theClaimIsWrittenIntoTheFileAndNothingElseChanges(@TempDir Path dir) throws Exception {
        File editFile = seededProject(dir);
        File rangesFile = new File(editFile.getParentFile(), "eggboil-idranges.owl");
        String crlf = new String(Files.readAllBytes(rangesFile.toPath()), StandardCharsets.UTF_8)
                .replace("\n", "\r\n");
        Files.write(rangesFile.toPath(), crlf.getBytes(StandardCharsets.UTF_8));

        TermMinter.forOntologyFile(editFile, "eno").claim("ADDITIONAL EDITOR");

        assertEquals(IdRanges.claim(crlf, "ADDITIONAL EDITOR", "eno"), new String(
                Files.readAllBytes(rangesFile.toPath()), StandardCharsets.UTF_8));
    }

    // ---------- a release that is a git tag ----------

    /** A project as ODK lays it out: src/ontology/demo-edit.owl, its ID ranges beside it. */
    private static File demoProject(File root) throws Exception {
        File edit = new File(root, "src/ontology/demo-edit.owl");
        assertTrue(edit.getParentFile().mkdirs());
        Files.write(edit.toPath(), "<rdf:RDF/>".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(edit.getParentFile(), "demo-idranges.owl").toPath(), IdRanges
                .create("https://example.org/demo/demo-idranges.owl", "DEMO",
                        "https://example.org/DEMO_", 7)
                .withRange("alice", 1000, 1002)
                .toManchester().getBytes(StandardCharsets.UTF_8));
        return edit;
    }

    /** demo.owl at the project's root with these classes, committed and tagged v{@code version}. */
    private static void taggedRelease(File root, String version, String... identifiers)
            throws Exception {
        StringBuilder text = new StringBuilder("Prefix(:=<https://example.org/>)\n"
                + "Ontology(<https://example.org/demo.owl>\n");
        for (String identifier : identifiers) {
            text.append("Declaration(Class(:").append(identifier).append("))\n");
        }
        Files.write(new File(root, "demo.owl").toPath(),
                text.append(")\n").toString().getBytes(StandardCharsets.UTF_8));
        ReleaseHistoryTest.git(root, "add", "-f", "demo.owl");
        ReleaseHistoryTest.git(root, "commit", "-q", "-m", "release(" + version + ")");
        ReleaseHistoryTest.git(root, "tag", "-a", "v" + version, "-m", "demo " + version);
    }

    /**
     * An identifier a release carried is not given out again when the release is a git tag, as
     * ODK makes one, and there is no releases/ folder: a class released in v1.0.0 and deleted
     * from the edit file since.
     */
    @Test
    void anIdentifierAReleaseCarriedIsNotMintedAgain(@TempDir Path dir) throws Exception {
        ReleaseHistoryTest.assumeGit();
        File root = dir.toFile();
        File edit = demoProject(root);
        ReleaseHistoryTest.git(root, "init", "-q");
        taggedRelease(root, "1.0.0", "DEMO_0001000");
        Files.write(new File(root, "demo.owl").toPath(),
                "Ontology(<https://example.org/demo.owl>)\n".getBytes(StandardCharsets.UTF_8));
        OWLOntology open = OWLManager.createOWLOntologyManager()
                .createOntology(IRI.create("https://example.org/demo.owl"));

        TermMinter minter = TermMinter.forOntologyFile(edit, "alice");

        assertFalse(new File(root, "releases").exists(), "the tag is the only release");
        assertEquals("https://example.org/DEMO_0001001", minter.mintFor(open, "pan").toString(),
                "DEMO_0001000 was released in v1.0.0");
    }

    /**
     * What a tag holds does not change, so it is read from git once a session. Every new term
     * still asks git which tags there are - a release made since counts - but not for the file
     * of each release again.
     */
    @Test
    void aTaggedReleaseIsReadOnceASession(@TempDir Path dir) throws Exception {
        ReleaseHistoryTest.assumeGit();
        File root = dir.toFile();
        File rangesFile = TermMinter.findRangesFile(demoProject(root));
        IdRanges ranges = IdRanges.parse(new String(Files.readAllBytes(rangesFile.toPath()),
                StandardCharsets.UTF_8));
        ReleaseHistoryTest.git(root, "init", "-q");
        taggedRelease(root, "1.0.0", "DEMO_0001000", "DEMO_0001002");
        int before = TermMinter.tagFilesRead();

        java.util.Set<String> first = TermMinter.releasedIdentifiers(rangesFile, ranges);
        java.util.Set<String> second = TermMinter.releasedIdentifiers(rangesFile, ranges);

        assertEquals(new java.util.TreeSet<String>(Arrays.asList(
                "https://example.org/DEMO_0001000", "https://example.org/DEMO_0001002")),
                new java.util.TreeSet<String>(first));
        assertEquals(first, second);
        assertEquals(before + 1, TermMinter.tagFilesRead(), "read from git once");

        taggedRelease(root, "1.1.0", "DEMO_0001001");
        assertTrue(TermMinter.releasedIdentifiers(rangesFile, ranges)
                .contains("https://example.org/DEMO_0001001"), "a release made since counts");
        assertEquals(before + 2, TermMinter.tagFilesRead(), "and only the new one was read");
    }

    /**
     * N7 (1.159.0): the releases' files are read through one git process when an identifier is
     * minted, as History's are since 1.158.0 (N2). Each started a process of its own, and on a
     * busy machine one took 4 to 17 s to start. Counted as {@code GitTags} counts what it starts,
     * less the one process that lists what the tags hold.
     */
    @Test
    void releasesAreReadThroughOneGitProcess(@TempDir Path dir) throws Exception {
        ReleaseHistoryTest.assumeGit();
        File root = dir.toFile();
        File rangesFile = TermMinter.findRangesFile(demoProject(root));
        IdRanges ranges = IdRanges.parse(new String(Files.readAllBytes(rangesFile.toPath()),
                StandardCharsets.UTF_8));
        ReleaseHistoryTest.git(root, "init", "-q");
        // Numbers no other test releases: what a tag holds is remembered by its blob all session.
        taggedRelease(root, "1.0.0", "DEMO_0009101");
        taggedRelease(root, "1.1.0", "DEMO_0009101", "DEMO_0009102");
        taggedRelease(root, "1.2.0", "DEMO_0009101", "DEMO_0009102", "DEMO_0009103");
        int read = TermMinter.tagFilesRead();
        int started = GitTags.started();
        int listed = GitTags.holdingAsked();

        java.util.Set<String> released = TermMinter.releasedIdentifiers(rangesFile, ranges,
                new File(root, "no-github-cache"));

        assertEquals(new java.util.TreeSet<String>(Arrays.asList(
                "https://example.org/DEMO_0009101", "https://example.org/DEMO_0009102",
                "https://example.org/DEMO_0009103")), new java.util.TreeSet<String>(released));
        assertEquals(read + 3, TermMinter.tagFilesRead(), "each release's file, read from git");
        assertEquals(1, (GitTags.started() - started) - (GitTags.holdingAsked() - listed),
                "the three files through one git process");
    }

    // ---------- a release whose file git does not hold (ODK v1.6.1) ----------

    /**
     * A project released as ODK v1.6.1 releases: its .gitignore keeps the release files out of
     * git, so the tag holds none, and the files are on GitHub. Tagged v{@code version}, with a
     * GitHub remote.
     */
    private static File releasedTheOdkWay(File root, String version) throws Exception {
        File rangesFile = TermMinter.findRangesFile(demoProject(root));
        ReleaseHistoryTest.git(root, "init", "-q");
        ReleaseHistoryTest.git(root, "remote", "add", "origin", "https://github.com/o/demo.git");
        Files.write(new File(root, "README.md").toPath(), "demo\n".getBytes(StandardCharsets.UTF_8));
        ReleaseHistoryTest.git(root, "add", "README.md");
        ReleaseHistoryTest.git(root, "commit", "-q", "-m", "release(" + version + ")");
        ReleaseHistoryTest.git(root, "tag", "-a", "v" + version, "-m", "demo " + version);
        return rangesFile;
    }

    private static IdRanges rangesIn(File rangesFile) throws Exception {
        return IdRanges.parse(new String(Files.readAllBytes(rangesFile.toPath()),
                StandardCharsets.UTF_8));
    }

    private static void ontologyWith(File file, String... identifiers) throws Exception {
        StringBuilder text = new StringBuilder("Prefix(:=<https://example.org/>)\n"
                + "Ontology(<https://example.org/demo.owl>\n");
        for (String identifier : identifiers) {
            text.append("Declaration(Class(:").append(identifier).append("))\n");
        }
        assertTrue(file.getParentFile().isDirectory() || file.getParentFile().mkdirs());
        Files.write(file.toPath(), text.append(")\n").toString().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * A release fetched from GitHub - History's Fetch the whole history - counts: its terms keep
     * their IRIs, and their numbers are not given out again. It was listed and never read, so
     * Readable names from labels renamed a released term (the 1.155.0 review's I2).
     */
    @Test
    void aReleaseFetchedFromGitHubCounts(@TempDir Path dir) throws Exception {
        ReleaseHistoryTest.assumeGit();
        File root = new File(dir.toFile(), "demo");
        File cache = new File(dir.toFile(), "cache");
        File rangesFile = releasedTheOdkWay(root, "1.0.0");
        ontologyWith(new File(cache, "o/demo/v1.0.0/demo.owl"), "DEMO_0001000");

        assertTrue(TermMinter.releasedIdentifiers(rangesFile, rangesIn(rangesFile), cache)
                .contains("https://example.org/DEMO_0001000"));
    }

    /** The release files at the root - what the last release made here, out of git - count. */
    @Test
    void theReleaseFilesAtTheRootCount(@TempDir Path dir) throws Exception {
        File root = dir.toFile();
        File rangesFile = TermMinter.findRangesFile(demoProject(root));
        ontologyWith(new File(root, "demo.owl"), "DEMO_0001001");
        ontologyWith(new File(root, "demo-base.owl"), "DEMO_0001002");

        java.util.Set<String> released = TermMinter.releasedIdentifiers(rangesFile,
                rangesIn(rangesFile), new File(root, "no-cache"));

        assertTrue(released.contains("https://example.org/DEMO_0001001"), String.valueOf(released));
        assertTrue(released.contains("https://example.org/DEMO_0001002"), String.valueOf(released));
    }

    /**
     * A release whose file is on GitHub only, and not fetched, is named: which terms it carried
     * is not known here, so what would rename them is not done on a guess (I2).
     */
    @Test
    void aReleaseWhoseFileIsNotHereIsNamed(@TempDir Path dir) throws Exception {
        ReleaseHistoryTest.assumeGit();
        File root = new File(dir.toFile(), "demo");
        File cache = new File(dir.toFile(), "cache");
        File rangesFile = releasedTheOdkWay(root, "1.0.0");

        assertEquals(Arrays.asList("v1.0.0"), TermMinter.releasesNotRead(rangesFile, cache));

        ontologyWith(new File(cache, "o/demo/v1.0.0/demo.owl"), "DEMO_0001000");
        assertTrue(TermMinter.releasesNotRead(rangesFile, cache).isEmpty());
    }

    /**
     * Seen live (1.153.0): the first New subclass... in a new project showed a dialog 1417
     * pixels wide, wider than the screen. The sentence about ODK's placeholder ranges is
     * long, and the dialog that shows it does not wrap.
     */
    @Test
    void aLongSentenceIsBrokenBetweenWordsForADialog() {
        String sentence = "New terms get numeric identifiers, with what you type as the label. "
                + "This project's ID ranges are still ODK's placeholders - ONTOLOGY-CREATOR and "
                + "ADDITIONAL EDITOR - so OntoBoard first asks which one is yours and writes "
                + "\"someone\" into it.";

        String shown = TermMinter.onLines(sentence, 90);

        for (String line : shown.split("\n")) {
            assertTrue(line.length() <= 90, line.length() + ": " + line);
            assertEquals(line.trim(), line, "no space left at a line's end");
        }
        assertEquals(sentence, shown.replace('\n', ' '), "every word, in its order");
        assertEquals("short", TermMinter.onLines("short", 90));
        // The question about the ranges has paragraphs: each is broken by itself, and the
        // empty line between two stays (the dialog was 1134 pixels wide).
        String question = TermMinter.claimQuestion("someone", "eggboil-idranges.owl", "class");
        String asked = TermMinter.onLines(question, 90);
        for (String line : asked.split("\n")) {
            assertTrue(line.length() <= 90, line.length() + ": " + line);
        }
        assertEquals(3, asked.split("\n\n").length, "three paragraphs, as before");
        assertEquals(question.replace('\n', ' '), asked.replace('\n', ' '));
        assertEquals("averyveryverylongword\nand", TermMinter.onLines("averyveryverylongword and", 5),
                "a word longer than a line stays whole");
    }
}
