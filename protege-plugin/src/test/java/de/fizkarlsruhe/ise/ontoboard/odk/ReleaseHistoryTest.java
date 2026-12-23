package de.fizkarlsruhe.ise.ontoboard.odk;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.formats.RDFXMLDocumentFormat;
import org.semanticweb.owlapi.model.AddImport;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.reasoner.OWLReasonerConfiguration;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;

class ReleaseHistoryTest {

    private static final String NS = "http://example.org/menu#";
    private static final OWLDataFactory DF = OWLManager.getOWLDataFactory();

    /**
     * D9 (1.156.0): History said 277 logical axioms for pizza 1.1.0 and its RELEASE.md 273. The
     * four were SWRL rules RO brings, which the OWL API counts as logical axioms and ROBOT's
     * metric does not. A release is now counted one way, ROBOT's - the rules said apart - by
     * History, by the record and by Compare.
     */
    @Test
    void historyAndTheRecordCountTheSameLogicalAxioms(@TempDir File root) throws Exception {
        File release = new File(root, "demo.owl");
        Files.write(release.toPath(), ("Prefix(:=<https://example.org/demo/>)\n"
                + "Ontology(<https://example.org/demo.owl>\n"
                + "Declaration(Class(:A))\nDeclaration(Class(:B))\n"
                + "Declaration(ObjectProperty(:p))\nDeclaration(ObjectProperty(:q))\n"
                + "SubClassOf(:A :B)\nObjectPropertyDomain(:p :A)\n"
                + "DLSafeRule(Body(ClassAtom(:A Variable(<urn:swrl:var#x>)) ObjectPropertyAtom(:p "
                + "Variable(<urn:swrl:var#y>) Variable(<urn:swrl:var#x>))) Head(ObjectPropertyAtom("
                + ":q Variable(<urn:swrl:var#y>) Variable(<urn:swrl:var#x>))))\n)\n")
                .getBytes(StandardCharsets.UTF_8));
        org.semanticweb.owlapi.model.OWLOntology ontology =
                OWLManager.createOWLOntologyManager().loadOntologyFromOntologyDocument(release);
        String robot = null;
        for (de.fizkarlsruhe.ise.ontoboard.robot.OntologyMeasurements.Measurement measured
                : de.fizkarlsruhe.ise.ontoboard.robot.OntologyMeasurements.run(ontology,
                        de.fizkarlsruhe.ise.ontoboard.robot.OntologyMeasurements.Depth.EXTENDED)) {
            if (org.obolibrary.robot.metrics.MetricsLabels.LOGICAL_AXIOM_COUNT_INCL
                    .equals(measured.getKey())) {
                robot = measured.getValue();
            }
        }

        assertEquals("2", robot, "ROBOT's own count: the rule is not one");
        assertEquals(2, ReleaseHistory.countsOf(ontology).getLogicalAxioms());
        assertEquals(1, ReleaseHistory.countsOf(ontology).getRules());
        String record = ReleaseRecord.markdown(ReleaseRecord.collect(root, "demo", "1.0.0",
                "2026-11-27", "a test", null, null, null));
        assertTrue(record.contains("| Logical axioms, imports included | 2 |"), record);
        assertTrue(record.contains("| SWRL rules, imports included | 1 |"), record);
    }

    /**
     * Every release, newest first, with what each holds and what changed since the one before.
     *
     * <p>Asked for: "go through the evolution of the ontology... the statistics of what was
     * changed: added, deleted, obsoleted".
     */
    @Test
    void eachReleaseSaysWhatChangedSinceTheOneBefore(@TempDir File project) throws Exception {
        release(project, "0.1.0", declare("Pizza"), label("Pizza", "pizza"));
        release(project, "0.2.0", declare("Pizza"), label("Pizza", "a pizza"), declare("Base"),
                DF.getOWLDeclarationAxiom(DF.getOWLObjectProperty(IRI.create(NS + "hasBase"))));
        release(project, "0.10.0", declare("Pizza"), label("Pizza", "a pizza"), declare("Base"),
                DF.getOWLDeclarationAxiom(DF.getOWLObjectProperty(IRI.create(NS + "hasBase"))),
                DF.getOWLAnnotationAssertionAxiom(DF.getOWLDeprecated(), IRI.create(NS + "Base"),
                        DF.getOWLLiteral(true)),
                DF.getOWLDeclarationAxiom(DF.getOWLNamedIndividual(IRI.create(NS + "margherita"))));

        List<ReleaseHistory.Version> history = ReleaseHistory.of(project, "menu",
                Arrays.asList("0.10.0", "0.2.0", "0.1.0"), null, null, null);

        assertEquals("[0.10.0, 0.2.0, 0.1.0]", names(history), "newest first, by version");
        assertEquals("First release", history.get(2).describeChange());
        assertNull(history.get(2).getSincePrevious());
        assertEquals("+1 class, 1 relabelled, +1 property", history.get(1).describeChange());
        assertEquals("1 obsoleted, +1 individual", history.get(0).describeChange());
        assertEquals(2, history.get(0).getCounts().getClasses());
        assertEquals(1, history.get(0).getCounts().getObsolete());
        assertEquals(4, history.get(0).getCounts().getTerms());
    }

    /**
     * N2 (1.158.0): each release is handed over as soon as it is read - History shows it then -
     * compared with the one read before it, and the newest's ontology is kept for the working copy
     * to be compared with. PMDco's ten releases took 33 s, and nothing showed until the last of
     * them and the working copy were done.
     */
    @Test
    void eachReleaseIsHandedOverAsItIsRead(@TempDir File root) throws Exception {
        kept(root, "1.0.0", demo("A"));
        kept(root, "1.1.0", demo("A", "B"));
        kept(root, "1.2.0", demo("A", "B", "C"));
        List<ReleaseHistory.Entry> found = ReleaseHistory.releasesOf(root, "demo", NO_GIT);
        List<String> happened = new ArrayList<String>();

        ReleaseHistory.Releases read = ReleaseHistory.releases(found, null,
                version -> happened.add("handed " + version.getName() + ": "
                        + version.describeChange()),
                entry -> {
                    happened.add("read " + entry.version());
                    return entry.load();
                });

        assertEquals(Arrays.asList("read 1.0.0", "handed 1.0.0: First release",
                "read 1.1.0", "handed 1.1.0: +1 class", "read 1.2.0", "handed 1.2.0: +1 class"),
                happened, "each handed over before the next is read");
        assertEquals("[1.2.0, 1.1.0, 1.0.0]", names(read.newestFirst()));
        assertEquals(set("A", "B", "C"), classesOf(read.newest()));
    }

    /**
     * N2 (1.158.0): History's "Compare without reasoning" ends the working copy's reasoning at
     * once - not at Release's 3-minute limit, which on PMDco's closure HermiT used whole - and
     * leaves no thread reasoning behind it.
     */
    @Test
    void stopEndsTheWorkingCopysReasoningWithinASecond() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology copy = manager.createOntology(IRI.create("https://example.org/demo.owl"));
        manager.addAxiom(copy, DF.getOWLDeclarationAxiom(DF.getOWLClass(IRI.create(DEMO + "A"))));
        Set<Thread> before = reasoningThreads();
        ReleaseHistory.Stop stop = new ReleaseHistory.Stop();
        CountDownLatch entered = new CountDownLatch(1);
        java.util.concurrent.atomic.AtomicReference<ReleaseHistory.AsReleased> answered =
                new java.util.concurrent.atomic.AtomicReference<ReleaseHistory.AsReleased>();
        Thread asking = new Thread(() -> {
            try {
                answered.set(ReleaseHistory.asReleased(copy, "HermiT",
                        SlowReasoner.factory(entered), 60_000, stop));
            } catch (Exception failed) {
                throw new IllegalStateException(failed);
            }
        });
        asking.start();
        // Stopped where it reasons (1.159.0, Task 2's sweep): half a second's wait stopped it,
        // on a slow machine, while HermiT was still being made - which heeds no stop.
        assertTrue(entered.await(20, TimeUnit.SECONDS), "HermiT reasons");

        long stopped = System.nanoTime();
        stop.stop();
        asking.join(5_000);

        assertTrue(System.nanoTime() - stopped < 1_000_000_000L, "it ended within a second");
        assertEquals("the working copy compared without reasoning: stopped",
                answered.get().said());
        long end = System.nanoTime() + 2_000_000_000L;
        Set<Thread> left = reasoningThreads();
        left.removeAll(before);
        while (!left.isEmpty() && System.nanoTime() < end) {
            Thread.sleep(50);
            left = reasoningThreads();
            left.removeAll(before);
        }
        assertEquals(new java.util.HashSet<Thread>(), left, "no thread is left reasoning");
    }

    /**
     * A reasoner that does not stop when asked (1.158.0's Review Focus 3): Stop still frees History
     * at once, and what goes on is said - its thread is left to end by itself, using the machine
     * meanwhile - never hidden.
     */
    @Test
    void aReasonerThatDoesNotStopWhenAskedIsSaidToRunOn() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology copy = manager.createOntology(IRI.create("https://example.org/demo.owl"));
        manager.addAxiom(copy, DF.getOWLDeclarationAxiom(DF.getOWLClass(IRI.create(DEMO + "A"))));
        Set<Thread> before = reasoningThreads();
        ReleaseHistory.Stop stop = new ReleaseHistory.Stop();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        java.util.concurrent.atomic.AtomicReference<ReleaseHistory.AsReleased> answered =
                new java.util.concurrent.atomic.AtomicReference<ReleaseHistory.AsReleased>();
        Thread asking = new Thread(() -> {
            try {
                answered.set(ReleaseHistory.asReleased(copy, "HermiT",
                        SlowReasoner.deafUntil(entered, release), 60_000, stop));
            } catch (Exception failed) {
                throw new IllegalStateException(failed);
            }
        });
        asking.start();
        try {
            // Stopped where it reasons, and held there until History has answered (1.159.0, Task
            // 2's sweep): a stop that came before the check had begun cancelled it unbegun, and a
            // reasoner that had ended by itself was not one that ran on.
            assertTrue(entered.await(20, TimeUnit.SECONDS), "HermiT reasons");
            stop.stop();
            asking.join(5_000);

            assertFalse(asking.isAlive(), "History is free at once, while the reasoner runs on");
            assertEquals("the working copy compared without reasoning: stopped - HermiT did not "
                    + "stop when asked, and runs on in the background until it ends",
                    answered.get().said());
        } finally {
            release.countDown();
        }
        long end = System.nanoTime() + 10_000_000_000L;
        Set<Thread> left = reasoningThreads();
        left.removeAll(before);
        while (!left.isEmpty() && System.nanoTime() < end) {
            Thread.sleep(50);
            left = reasoningThreads();
            left.removeAll(before);
        }
        assertEquals(new java.util.HashSet<Thread>(), left, "let go, it ended");
    }

    /**
     * A reasoner made after the stop is asked to stop as it is made (1.159.0, N2): a stop reached
     * only the reasoners made before it, and HermiT, still being made when "Compare without
     * reasoning" was pressed, would reason on unasked once made.
     */
    @Test
    @org.junit.jupiter.api.Timeout(60)
    void aReasonerMadeAfterTheStopIsAskedToStopAsItIsMade() throws Exception {
        OWLOntology working = dogUnderAnimalOnlyThroughAnInverse();
        MadeLate late = new MadeLate();
        ReleaseHistory.Stop stop = new ReleaseHistory.Stop();
        java.util.concurrent.atomic.AtomicReference<ReleaseHistory.AsReleased> answered =
                new java.util.concurrent.atomic.AtomicReference<ReleaseHistory.AsReleased>();
        Thread asking = new Thread(() -> {
            try {
                answered.set(ReleaseHistory.asReleased(working, "Late", late, 60_000, stop));
            } catch (Exception failed) {
                throw new IllegalStateException(failed);
            }
        });
        asking.start();
        try {
            assertTrue(late.making.await(20, TimeUnit.SECONDS), "its reasoner being made");
            stop.stop();
            asking.join(20_000);
            assertFalse(asking.isAlive(), "History is free while the reasoner is made");
            assertEquals("the working copy compared without reasoning: stopped - Late did not "
                    + "stop when asked, and runs on in the background until it ends",
                    answered.get().said());
        } finally {
            late.made.countDown();
        }
        assertTrue(late.interrupted.await(20, TimeUnit.SECONDS),
                "the reasoner made after the stop, asked to stop as it is made");
    }

    private static Set<Thread> reasoningThreads() {
        Set<Thread> alive = new java.util.HashSet<Thread>();
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (thread.isAlive() && thread.getName().startsWith("OntoBoard history reasoning")) {
                alive.add(thread);
            }
        }
        return alive;
    }

    /**
     * The working copy is compared as a release would be, its imports folded in.
     *
     * <p>A release is merged; the edit file is not. Compared as they are, every term an import
     * brings in would be reported as removed since the last release - the warning that matters
     * most, raised falsely.
     */
    @Test
    void theWorkingCopyIsComparedWithItsImportsIn(@TempDir File project) throws Exception {
        release(project, "1.0.0", declare("Pizza"), declare("Object"));

        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology module = manager.createOntology(IRI.create("http://example.org/module.owl"));
        manager.addAxiom(module, declare("Object"));
        OWLOntology edit = manager.createOntology(IRI.create("http://example.org/menu.owl"));
        manager.addAxiom(edit, declare("Pizza"));
        manager.addAxiom(edit, declare("Topping"));
        manager.applyChange(new AddImport(edit,
                DF.getOWLImportsDeclaration(IRI.create("http://example.org/module.owl"))));

        List<ReleaseHistory.Version> history = ReleaseHistory.of(project, "menu",
                Arrays.asList("1.0.0"), edit, new File(project, "menu-edit.owl"), null);

        assertEquals("[Working copy, 1.0.0]", names(history));
        assertEquals("+1 class", history.get(0).describeChange(), "Object was not removed");
    }

    /**
     * A release is reasoned and the working copy is not, so the working copy is reasoned before
     * they are compared.
     *
     * <p>Seen on the pizza walkthrough: its working copy, identical to its 1.0.0 release, came
     * back "7 moved" - the parents ELK had added to the release, such as Diavola under
     * SpicyPizza, read as terms the user had moved.
     */
    @Test
    void whatTheReasonerAddedIsNotAChange(@TempDir File project) throws Exception {
        OWLAxiom spicyIsDefined = DF.getOWLEquivalentClassesAxiom(cls("Spicy"),
                DF.getOWLObjectIntersectionOf(cls("Pizza"), DF.getOWLObjectSomeValuesFrom(
                        DF.getOWLObjectProperty(IRI.create(NS + "hasTopping")), cls("Hot"))));
        OWLAxiom[] asserted = {declare("Pizza"), declare("Spicy"), declare("Hot"),
            declare("Diavola"), spicyIsDefined, DF.getOWLSubClassOfAxiom(cls("Diavola"),
                    cls("Pizza")),
            DF.getOWLSubClassOfAxiom(cls("Diavola"), DF.getOWLObjectSomeValuesFrom(
                    DF.getOWLObjectProperty(IRI.create(NS + "hasTopping")), cls("Hot")))};
        // Released as Release releases: the asserted axioms, reasoned with ELK through ROBOT.
        OWLOntologyManager releaser = OWLManager.createOWLOntologyManager();
        OWLOntology released = releaser.createOntology(IRI.create("http://example.org/menu.owl"));
        releaser.addAxioms(released, new java.util.HashSet<OWLAxiom>(Arrays.asList(asserted)));
        releaser.applyChanges(de.fizkarlsruhe.ise.ontoboard.robot.RobotTransform.preview(released,
                de.fizkarlsruhe.ise.ontoboard.robot.RobotTransform.Kind.REASON,
                de.fizkarlsruhe.ise.ontoboard.robot.Reasoners.DEFAULT.newFactory()).getChanges());
        org.junit.jupiter.api.Assertions.assertTrue(released.containsAxiom(
                DF.getOWLSubClassOfAxiom(cls("Diavola"), cls("Spicy"))), "the reasoner placed it");
        release(project, "1.0.0", released.getAxioms().toArray(new OWLAxiom[0]));

        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology edit = manager.createOntology(IRI.create("http://example.org/menu.owl"));
        manager.addAxioms(edit, new java.util.HashSet<OWLAxiom>(Arrays.asList(asserted)));

        List<ReleaseHistory.Version> history = ReleaseHistory.of(project, "menu",
                Arrays.asList("1.0.0"), edit, new File(project, "menu-edit.owl"), null);

        assertEquals("No change to any term", history.get(0).describeChange());
        assertEquals(asserted.length, edit.getAxiomCount(),
                "the working copy itself was not touched - it was reasoned as a copy");
    }

    /** Any two versions can be compared, not only neighbours, and in either order of picking. */
    @Test
    void anyTwoVersionsCanBeCompared(@TempDir File project) throws Exception {
        release(project, "0.1.0", declare("Pizza"));
        release(project, "0.2.0", declare("Pizza"), declare("Base"));
        release(project, "0.3.0", declare("Pizza"), declare("Base"), declare("Topping"));
        List<ReleaseHistory.Version> history = ReleaseHistory.of(project, "menu",
                Arrays.asList("0.3.0", "0.2.0", "0.1.0"), null, null, null);

        ReleaseHistory.Version since = ReleaseHistory.compare(history.get(2), history.get(0),
                null);

        assertEquals("+2 classes", since.describeChange());
    }

    // ---------- the releases of a project: its git tags and its releases/ folder ----------

    private static final String DEMO = "https://example.org/demo#";

    /** A machine without git: no git command starts. */
    private static final ProcessRunner.Runner NO_GIT = new ProcessRunner.Runner() {
        @Override
        public ProcessRunner.Outcome run(File workingDirectory, List<String> command,
                long timeoutMinutes, ProcessRunner.Sink sink) throws IOException {
            throw new IOException("Cannot run program \"git\"");
        }
    };

    static boolean gitIsThere() {
        return ProcessRunner.isAvailable(ProcessRunner.real(), "git", "--version");
    }

    static void assumeGit() {
        assumeTrue(gitIsThere(), "git is not installed");
    }

    /** git in {@code root}, as nobody in particular, leaving the bytes of files alone. */
    static void git(File root, String... arguments) throws IOException {
        List<String> command = new ArrayList<String>(Arrays.asList("git", "-c",
                "user.name=Test", "-c", "user.email=test@example.org", "-c",
                "core.autocrlf=false"));
        command.addAll(Arrays.asList(arguments));
        ProcessRunner.Outcome outcome = ProcessRunner.real().run(root, command, 1, null);
        assertTrue(outcome.isSuccess(), command + ": " + outcome.getOutput());
    }

    /** The demo ontology with these classes, as RDF/XML. */
    static byte[] demo(String... classes) throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology ontology = manager.createOntology(IRI.create("https://example.org/demo.owl"));
        for (String name : classes) {
            manager.addAxiom(ontology,
                    DF.getOWLDeclarationAxiom(DF.getOWLClass(IRI.create(DEMO + name))));
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        manager.saveOntology(ontology, new RDFXMLDocumentFormat(), out);
        return out.toByteArray();
    }

    /** ODK's way: demo.owl at the project's root, committed, and the commit tagged. */
    static void tagged(File root, String version, byte[] ontology) throws Exception {
        Files.write(new File(root, "demo.owl").toPath(), ontology);
        git(root, "add", "-f", "demo.owl");
        git(root, "commit", "-q", "-m", "release(" + version + ")");
        git(root, "tag", "-a", "v" + version, "-m", "demo " + version);
    }

    /** OntoBoard's older way: a copy kept in {@code releases/<folder>/}. */
    static File kept(File root, String folder, byte[] ontology) throws Exception {
        File file = new File(new File(new File(root, "releases"), folder), "demo.owl");
        assertTrue(file.getParentFile().mkdirs());
        Files.write(file.toPath(), ontology);
        return file;
    }

    private static Set<String> classesOf(OWLOntology ontology) {
        Set<String> names = new TreeSet<String>();
        for (OWLClass owlClass : ontology.getClassesInSignature()) {
            String iri = owlClass.getIRI().toString();
            if (iri.startsWith(DEMO)) {
                names.add(iri.substring(DEMO.length()));
            }
        }
        return names;
    }

    private static Set<String> set(String... names) {
        return new TreeSet<String>(Arrays.asList(names));
    }

    private static String versionsOf(List<ReleaseHistory.Entry> releases) {
        List<String> versions = new ArrayList<String>();
        for (ReleaseHistory.Entry release : releases) {
            versions.add(release.version());
        }
        return versions.toString();
    }

    private static String sourcesOf(List<ReleaseHistory.Entry> releases) {
        List<String> sources = new ArrayList<String>();
        for (ReleaseHistory.Entry release : releases) {
            sources.add(String.valueOf(release.source()));
        }
        return sources.toString();
    }

    /**
     * ODK releases with a commit and a tag {@code v<version>}, the files at the project's root,
     * and keeps no releases/ folder. The tag is the release, and what it holds is what was
     * committed - whatever the file at the root holds now.
     */
    @Test
    void aTagIsARelease(@TempDir File root) throws Exception {
        assumeGit();
        git(root, "init", "-q");
        byte[] released = demo("Egg");
        tagged(root, "1.0.0", released);
        Files.write(new File(root, "demo.owl").toPath(), demo("Egg", "Pan"));

        List<ReleaseHistory.Entry> releases = ReleaseHistory.releasesOf(root, "demo");

        assertEquals("[1.0.0]", versionsOf(releases));
        ReleaseHistory.Entry release = releases.get(0);
        assertEquals(ReleaseHistory.Source.TAG, release.source());
        assertEquals("v1.0.0", release.tag());
        assertNull(release.file(), "no file on disk is this release");
        assertFalse(new File(root, "releases").exists());
        assertArrayEquals(released, release.bytes(), "what was committed at the tag");
        assertEquals(set("Egg"), classesOf(release.load()),
                "not the working copy's demo.owl, which has Pan now");
    }

    /** A project that is no git repository, on a machine without git: its folders, no error. */
    @Test
    void aFolderIsStillARelease(@TempDir File root) throws Exception {
        byte[] released = demo("Egg");
        File file = kept(root, "1.0.0", released);

        List<ReleaseHistory.Entry> releases = ReleaseHistory.releasesOf(root, "demo", NO_GIT);

        assertEquals("[1.0.0]", versionsOf(releases));
        ReleaseHistory.Entry release = releases.get(0);
        assertEquals(ReleaseHistory.Source.FOLDER, release.source());
        assertNull(release.tag());
        assertEquals(file.getAbsolutePath(), release.file().getAbsolutePath());
        assertArrayEquals(released, release.bytes());
        assertEquals(set("Egg"), classesOf(release.load()));
        if (gitIsThere()) {
            assertEquals("[1.0.0]", versionsOf(ReleaseHistory.releasesOf(root, "demo")),
                    "with git, in a folder that is no repository: the same, and no error");
        }
    }

    /**
     * A version with a tag and a folder is one release. The folder's file is read when it is
     * there - on disk, and OntoBoard's copy of what was tagged; a folder without it leaves the
     * tag's.
     */
    @Test
    void bothForOneVersionAreOneRelease(@TempDir File root) throws Exception {
        assumeGit();
        git(root, "init", "-q");
        tagged(root, "1.0.0", demo("Egg"));
        File copy = kept(root, "1.0.0", demo("Egg", "Copy"));
        tagged(root, "1.1.0", demo("Egg", "Pan"));
        assertTrue(new File(root, "releases/1.1.0").mkdirs());

        List<ReleaseHistory.Entry> releases = ReleaseHistory.releasesOf(root, "demo");

        assertEquals("[1.1.0, 1.0.0]", versionsOf(releases), "each version once");
        assertEquals("[BOTH, BOTH]", sourcesOf(releases));
        assertEquals("v1.0.0", releases.get(1).tag());
        assertEquals(copy.getAbsolutePath(), releases.get(1).file().getAbsolutePath());
        assertEquals(set("Copy", "Egg"), classesOf(releases.get(1).load()), "the folder's file");
        assertNull(releases.get(0).file(), "an empty folder");
        assertEquals(set("Egg", "Pan"), classesOf(releases.get(0).load()), "so the tag's");
    }

    /**
     * A repository holds tags of other things too. A tag whose commit has no demo.owl at the
     * project's root is not a release of this ontology - not even one listed without a file.
     */
    @Test
    void aTagWithoutTheOntologyIsNotARelease(@TempDir File root) throws Exception {
        assumeGit();
        git(root, "init", "-q");
        Files.write(new File(root, "tool.txt").toPath(),
                "a tool\n".getBytes(StandardCharsets.UTF_8));
        git(root, "add", "-f", "tool.txt");
        git(root, "commit", "-q", "-m", "a tool");
        git(root, "tag", "v3.0.0");
        tagged(root, "1.0.0", demo("Egg"));
        git(root, "rm", "-q", "demo.owl");
        File elsewhere = new File(root, "other/demo.owl");
        assertTrue(elsewhere.getParentFile().mkdirs());
        Files.write(elsewhere.toPath(), demo("Egg"));
        git(root, "add", "-f", "other/demo.owl");
        git(root, "commit", "-q", "-m", "demo.owl moved");
        git(root, "tag", "-a", "v2.0.0", "-m", "demo.owl not at the root");

        assertEquals("[v3.0.0, v2.0.0, v1.0.0]",
                GitTags.releases(root, ProcessRunner.real()).toString(),
                "three release tags by their names");
        assertEquals("[1.0.0]", versionsOf(ReleaseHistory.releasesOf(root, "demo")));
        assertEquals("[2.0.0]", versionsOf(ReleaseHistory.releasesOf(
                new File(root, "other"), "demo")), "a project in a folder of the repository");
    }

    /**
     * Tags and folders in one order, newest first, by version: 1.10.0 after 1.2.0, whenever
     * each tag was made. Dated releases come after numbered ones - OntologyVersion's order
     * across the two conventions, the one the tags and the folders were each sorted by before.
     */
    @Test
    void aMixedListIsNewestFirst(@TempDir File root) throws Exception {
        assumeGit();
        git(root, "init", "-q");
        tagged(root, "2.0.0", demo("Egg", "Pan"));
        tagged(root, "1.2.0", demo("Egg"));
        kept(root, "1.10.0", demo("Egg"));
        kept(root, "0.9.0", demo("Egg"));
        File writtenWithAV = kept(root, "v1.0.0", demo("Egg"));
        kept(root, "2026-10-12", demo("Egg"));

        List<ReleaseHistory.Entry> releases = ReleaseHistory.releasesOf(root, "demo");

        assertEquals("[2.0.0, 1.10.0, 1.2.0, 1.0.0, 0.9.0, 2026-10-12]", versionsOf(releases));
        assertEquals("[TAG, FOLDER, TAG, FOLDER, FOLDER, FOLDER]", sourcesOf(releases));
        assertEquals(writtenWithAV.getAbsolutePath(),
                releases.get(3).file().getAbsolutePath(), "read where it is");
    }

    /** The demo ontology with these classes, as Turtle. */
    static byte[] demoTurtle(String... classes) throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology ontology = manager.loadOntologyFromOntologyDocument(
                new java.io.ByteArrayInputStream(demo(classes)));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        manager.saveOntology(ontology, new org.semanticweb.owlapi.formats.TurtleDocumentFormat(),
                out);
        return out.toByteArray();
    }

    /**
     * nfdicore's tags v1.0.0 to v2.0.0 hold nfdicore.ttl at the root, not nfdicore.owl, and
     * History found 7 of its 13 releases (1.155.0). A tag is a release when its root holds the
     * ontology in a syntax the OWL API reads: .owl, .ttl, .obo, .ofn, .owx - in that order.
     */
    @Test
    void aTagHoldingTheOntologyInAnotherSyntaxIsARelease(@TempDir File root) throws Exception {
        assumeGit();
        git(root, "init", "-q");
        byte[] turtle = demoTurtle("Egg");
        Files.write(new File(root, "demo.ttl").toPath(), turtle);
        git(root, "add", "-f", "demo.ttl");
        git(root, "commit", "-q", "-m", "release(1.0.0) as Turtle");
        git(root, "tag", "-a", "v1.0.0", "-m", "demo 1.0.0");
        tagged(root, "2.0.0", demo("Egg", "Pan"));

        List<ReleaseHistory.Entry> releases = ReleaseHistory.releasesOf(root, "demo");

        assertEquals("[2.0.0, 1.0.0]", versionsOf(releases));
        assertArrayEquals(turtle, releases.get(1).bytes(), "the Turtle the tag holds");
        assertEquals(set("Egg"), classesOf(releases.get(1).load()));
        List<ReleaseHistory.Version> history = ReleaseHistory.of(releases, null, null, null);
        assertEquals("+1 class", history.get(0).describeChange());
    }

    /**
     * nfdicore's tag v1.0.0 holds its release as nfdico.ttl - a name of its own. A tag that holds
     * none of the usual names is a release when its root holds an ontology file whose ontology IRI
     * is the edit file's; a tag whose root holds another ontology is not (1.155.0).
     */
    @Test
    void aReleaseUnderANameOfItsOwnIsFoundByItsOntologyIri(@TempDir File root) throws Exception {
        assumeGit();
        git(root, "init", "-q");
        File edit = new File(root, "src/ontology/demo-edit.owl");
        assertTrue(edit.getParentFile().mkdirs());
        Files.write(edit.toPath(), demo("Egg"));
        byte[] early = demoTurtle("Egg");
        Files.write(new File(root, "demo-early.ttl").toPath(), early);
        git(root, "add", "-f", "demo-early.ttl");
        git(root, "commit", "-q", "-m", "release(1.0.0) under a name of its own");
        git(root, "tag", "-a", "v1.0.0", "-m", "demo 1.0.0");
        git(root, "rm", "-q", "demo-early.ttl");
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        ByteArrayOutputStream other = new ByteArrayOutputStream();
        manager.saveOntology(manager.createOntology(IRI.create("https://example.org/other.owl")),
                new RDFXMLDocumentFormat(), other);
        Files.write(new File(root, "other.owl").toPath(), other.toByteArray());
        git(root, "add", "-f", "other.owl");
        git(root, "commit", "-q", "-m", "another ontology, tagged");
        git(root, "tag", "-a", "v1.5.0", "-m", "demo 1.5.0");
        tagged(root, "2.0.0", demo("Egg", "Pan"));

        List<ReleaseHistory.Entry> releases = ReleaseHistory.releasesOf(root, "demo");

        assertEquals("[2.0.0, 1.0.0]", versionsOf(releases), "1.5.0 holds another ontology");
        assertArrayEquals(early, releases.get(1).bytes(), "what demo-early.ttl holds");
        assertEquals(set("Egg"), classesOf(releases.get(1).load()));
    }

    /**
     * One release that cannot be read is shown as such, with why; the others are read and
     * compared with each other - before, History stopped at the first it could not read.
     */
    @Test
    void aReleaseThatCannotBeReadStopsNothing(@TempDir File root) throws Exception {
        assumeGit();
        git(root, "init", "-q");
        tagged(root, "1.0.0", demo("Egg"));
        tagged(root, "1.1.0", "this is no ontology".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        tagged(root, "1.2.0", demo("Egg", "Pan"));

        List<ReleaseHistory.Version> history = ReleaseHistory.of(
                ReleaseHistory.releasesOf(root, "demo"), null, null, null);

        assertEquals("[1.2.0, 1.1.0, 1.0.0]", names(history));
        assertTrue(history.get(0).isReadable());
        assertEquals("+1 class", history.get(0).describeChange(),
                "compared with 1.0.0, the release before it that could be read");
        assertFalse(history.get(1).isReadable());
        assertTrue(history.get(1).describeChange().startsWith("Could not be read"),
                history.get(1).describeChange());
        assertEquals("First release", history.get(2).describeChange());
    }

    /**
     * A release fetched from GitHub earlier - ODK v1.6.1 keeps release files out of git and puts
     * them on the GitHub release - is read from where it was kept, without the network; a version
     * git or releases/ has already is not taken from there.
     */
    @Test
    void aReleaseFetchedFromGitHubIsRead(@TempDir File top) throws Exception {
        File root = new File(top, "project");
        File dotGit = new File(root, ".git");
        assertTrue(dotGit.mkdirs());
        Files.write(new File(dotGit, "config").toPath(), ("[remote \"origin\"]\n"
                + "\turl = https://github.com/o/demo.git\n").getBytes(
                        java.nio.charset.StandardCharsets.UTF_8));
        File cache = new File(top, "cache");
        File fetched = new File(cache, "o/demo/v1.0.0/demo.owl");
        assertTrue(fetched.getParentFile().mkdirs());
        Files.write(fetched.toPath(), demo("Egg"));
        File other = new File(cache, "o/demo/v1.1.0/demo.owl");
        assertTrue(other.getParentFile().mkdirs());
        Files.write(other.toPath(), demo("Egg", "Lid"));
        kept(root, "1.1.0", demo("Egg", "Pan"));

        List<ReleaseHistory.Entry> releases = ReleaseHistory.releasesOf(root, "demo", NO_GIT,
                cache);

        assertEquals("[1.1.0, 1.0.0]", versionsOf(releases));
        assertEquals("[FOLDER, GITHUB]", sourcesOf(releases));
        assertEquals(fetched.getAbsoluteFile(), releases.get(1).file().getAbsoluteFile());
        List<ReleaseHistory.Version> history = ReleaseHistory.of(releases, null, null, null);
        assertEquals("+1 class", history.get(0).describeChange(), "Pan, the folder's");
    }

    /**
     * What a release recorded of itself (1.155.0): its RELEASE.md beside the kept copy, else its
     * tag's message when that is a record; a tag that says only "demo 1.0.0" has none.
     */
    @Test
    void aReleasesRecordIsRead(@TempDir File root) throws Exception {
        assumeGit();
        git(root, "init", "-q");
        tagged(root, "1.0.0", demo("Egg"));
        Files.write(new File(root, "demo.owl").toPath(), demo("Egg", "Pan"));
        git(root, "add", "-f", "demo.owl");
        git(root, "commit", "-q", "-m", "release(1.1.0)");
        File message = new File(root, "message.md");
        Files.write(message.toPath(), "# demo 1.1.0\n\nReleased on 2026-11-19 with OntoBoard.\n"
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        git(root, "tag", "-a", "v1.1.0", "--cleanup=verbatim", "-F", "message.md");
        File kept = kept(root, "1.2.0", demo("Egg", "Pan", "Lid"));
        Files.write(new File(kept.getParentFile(), "RELEASE.md").toPath(),
                "# demo 1.2.0\n\nKept beside the copy.\n".getBytes(
                        java.nio.charset.StandardCharsets.UTF_8));

        List<ReleaseHistory.Entry> releases = ReleaseHistory.releasesOf(root, "demo");

        assertEquals("[1.2.0, 1.1.0, 1.0.0]", versionsOf(releases));
        assertEquals("# demo 1.2.0\n\nKept beside the copy.\n", releases.get(0).record());
        assertTrue(releases.get(1).record().startsWith("# demo 1.1.0\n"),
                releases.get(1).record());
        assertNull(releases.get(2).record(), "demo 1.0.0 is a tag's name, no record");
    }

    /** History reads a release that is only a tag, beside one that is only a folder. */
    @Test
    void theHistoryReadsTaggedReleases(@TempDir File root) throws Exception {
        assumeGit();
        git(root, "init", "-q");
        tagged(root, "1.0.0", demo("Egg"));
        kept(root, "1.1.0", demo("Egg", "Pan"));
        tagged(root, "1.2.0", demo("Egg", "Pan", "Lid"));

        List<ReleaseHistory.Version> history = ReleaseHistory.of(
                ReleaseHistory.releasesOf(root, "demo"), null, null, null);

        assertEquals("[1.2.0, 1.1.0, 1.0.0]", names(history));
        assertEquals("+1 class", history.get(0).describeChange());
        assertEquals("+1 class", history.get(1).describeChange());
        assertEquals("First release", history.get(2).describeChange());
        assertNull(history.get(0).getFile(), "a tag is no file");
        assertEquals("v1.2.0", history.get(0).getRelease().tag());
        assertEquals("+2 classes",
                ReleaseHistory.compare(history.get(2), history.get(0), null).describeChange());
    }

    /**
     * Protege opens a file. A release that is only a tag is written out for it: outside the
     * project, under a name that says whose release and which, read-only. A folder's own file
     * opens as it is.
     */
    @Test
    void aTaggedReleaseOpensAsACopyOutsideTheProject(@TempDir File root) throws Exception {
        assumeGit();
        git(root, "init", "-q");
        byte[] released = demo("Egg");
        tagged(root, "1.0.0", released);
        File folders = kept(root, "0.9.0", demo());

        List<ReleaseHistory.Entry> releases = ReleaseHistory.releasesOf(root, "demo");
        File copy = releases.get(0).openable();
        try {
            assertArrayEquals(released, Files.readAllBytes(copy.toPath()));
            assertFalse(copy.toPath().toAbsolutePath().startsWith(root.toPath().toAbsolutePath()),
                    copy + " is in the project");
            assertTrue(copy.toPath().toAbsolutePath().startsWith(
                    new File(System.getProperty("java.io.tmpdir")).toPath().toAbsolutePath()),
                    copy + " is not in the temporary folder");
            assertTrue(copy.getName().startsWith("demo-1.0.0-")
                    && copy.getName().contains("copy"), copy.getName());
            assertFalse(copy.canWrite(), "a copy of a release is not to be edited");
            assertEquals(folders.getAbsolutePath(),
                    releases.get(1).openable().getAbsolutePath());
        } finally {
            copy.setWritable(true);
            copy.delete();
        }
    }

    /**
     * A1 (1.156.0): History and Compare reasoned the working copy with ELK, while Release reasons
     * with the project's reasoner, else HermiT. A parent only HermiT infers - here through q, the
     * inverse of p, which ELK ignores - showed the working copy's class as moved since a release
     * that holds it.
     */
    @Test
    void aParentOnlyHermitInfersIsNoMoveWithTheProjectsReasoner(@TempDir File project)
            throws Exception {
        release(project, "1.0.0", declare("Dog"), declare("Animal"), declare("Bone"),
                DF.getOWLSubClassOfAxiom(cls("Dog"), cls("Animal")));
        OWLOntology working = dogUnderAnimalOnlyThroughAnInverse();
        File edit = editFileReasonedWith(project, null);

        ReleaseHistory.Version hermit = ReleaseHistory.of(
                ReleaseHistory.releasesOf(project, "menu"), working, edit, null).get(0);
        editFileReasonedWith(project, "ELK");
        ReleaseHistory.Version elk = ReleaseHistory.of(
                ReleaseHistory.releasesOf(project, "menu"), working, edit, null).get(0);

        assertTrue(hermit.getSincePrevious().of(ReleaseDiff.Change.MOVED).isEmpty(),
                String.valueOf(hermit.getSincePrevious().of(ReleaseDiff.Change.MOVED)));
        assertFalse(elk.getSincePrevious().of(ReleaseDiff.Change.MOVED).isEmpty(),
                "with ELK, today's behaviour, Dog moves");
    }

    /** The view says which reasoner the working copy was reasoned with. */
    @Test
    void theViewSaysWhichReasoner(@TempDir File project) throws Exception {
        release(project, "1.0.0", declare("Dog"));
        File edit = editFileReasonedWith(project, null);

        ReleaseHistory.Version working = ReleaseHistory.of(
                ReleaseHistory.releasesOf(project, "menu"), dogUnderAnimalOnlyThroughAnInverse(),
                edit, null).get(0);

        assertEquals("the working copy reasoned with HermiT, as Release would",
                working.getReasoning());
        assertNull(ReleaseHistory.of(ReleaseHistory.releasesOf(project, "menu"), null, null,
                null).get(0).getReasoning(), "a release is not reasoned again");
    }

    /** An inconsistent working copy is compared unreasoned, and that is said, not kept quiet. */
    @Test
    void aWorkingCopyThatCannotBeReasonedIsSaid(@TempDir File project) throws Exception {
        release(project, "1.0.0", declare("Dog"));
        File edit = editFileReasonedWith(project, null);
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology inconsistent = manager.createOntology(IRI.create("http://example.org/menu.owl"));
        manager.addAxiom(inconsistent, declare("Dog"));
        manager.addAxiom(inconsistent, DF.getOWLSubClassOfAxiom(cls("Dog"),
                DF.getOWLObjectComplementOf(cls("Dog"))));
        manager.addAxiom(inconsistent, DF.getOWLClassAssertionAxiom(cls("Dog"),
                DF.getOWLNamedIndividual(IRI.create(NS + "rex"))));

        ReleaseHistory.Version working = ReleaseHistory.of(
                ReleaseHistory.releasesOf(project, "menu"), inconsistent, edit, null).get(0);

        assertEquals("the working copy compared without reasoning: HermiT finds it inconsistent",
                working.getReasoning());
    }

    /**
     * The 1.156.0 review: History reasoned the working copy with HermiT, Release's reasoner, but
     * with no limit and no way to stop it - where ELK had taken seconds. A reasoner that does not
     * finish within Release's limit is left, and the copy is compared without reasoning, said.
     */
    @Test
    @org.junit.jupiter.api.Timeout(30)
    void aReasonerThatDoesNotFinishInTimeIsLeftAndSaid() throws Exception {
        OWLOntology working = dogUnderAnimalOnlyThroughAnInverse();
        NeverFinishes slow = new NeverFinishes();

        // Its limit looked at once it reasons (1.159.0, Task 2's sweep): a check not begun within
        // the limit was cancelled unbegun, and nothing was left to stop.
        ReleaseHistory.AsReleased done = ReleaseHistory.asReleased(working, "Slow", slow, 2000,
                () -> {
                    awaitQuietly(slow.entered);
                    return false;
                });

        assertEquals("the working copy compared without reasoning: Slow did not finish within "
                + "2 seconds", done.said());
        assertEquals(ReleaseHistory.merged(working).getAxioms(), done.ontology().getAxioms(),
                "the copy as it is, with its imports, and nothing the reasoner began");
        assertTrue(slow.left.await(10, java.util.concurrent.TimeUnit.SECONDS),
                "and the reasoner is not left running");
    }

    /**
     * An Error from the reasoner - a StackOverflowError, an OutOfMemoryError - failed the whole
     * history: "Could not read the history", no release listed. Now the copy is compared without
     * reasoning, and that is said.
     */
    @Test
    void aReasonerThatFailsWithAnErrorLeavesTheCopyUnreasoned() throws Exception {
        OWLOntology working = dogUnderAnimalOnlyThroughAnInverse();

        ReleaseHistory.AsReleased done = ReleaseHistory.asReleased(working, "Broken",
                new FailsWith(new StackOverflowError()), 60_000);

        assertEquals("the working copy compared without reasoning: Broken could not reason it "
                + "(StackOverflowError)", done.said());
        assertEquals(ReleaseHistory.merged(working).getAxioms(), done.ontology().getAxioms());
    }

    /** Waits for {@code latch}, twenty seconds at most. */
    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(20, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * A reasoner that takes until the test lets it go to be made - deaf meanwhile, as HermiT is
     * while it is made - and says when it is asked to stop.
     */
    private static final class MadeLate implements OWLReasonerFactory {
        final CountDownLatch making = new CountDownLatch(1);
        final CountDownLatch made = new CountDownLatch(1);
        final CountDownLatch interrupted = new CountDownLatch(1);

        @Override
        public String getReasonerName() {
            return "Late";
        }

        private OWLReasoner reasoner() {
            making.countDown();
            long end = System.nanoTime() + 30_000_000_000L;
            boolean asked = false;
            while (made.getCount() > 0 && System.nanoTime() < end) {
                try {
                    made.await(20, TimeUnit.MILLISECONDS);
                } catch (InterruptedException deaf) {
                    asked = true;
                }
            }
            if (asked) {
                Thread.currentThread().interrupt();
            }
            return (OWLReasoner) java.lang.reflect.Proxy.newProxyInstance(
                    OWLReasoner.class.getClassLoader(), new Class<?>[] {OWLReasoner.class},
                    (proxy, method, args) -> {
                        if (method.getDeclaringClass() == Object.class) {
                            return "equals".equals(method.getName()) ? proxy == args[0]
                                    : "hashCode".equals(method.getName())
                                    ? System.identityHashCode(proxy) : "a reasoner made late";
                        }
                        if ("interrupt".equals(method.getName())) {
                            interrupted.countDown();
                        }
                        Class<?> type = method.getReturnType();
                        return type == boolean.class ? Boolean.FALSE
                                : type == int.class ? Integer.valueOf(0)
                                : type == long.class ? Long.valueOf(0) : null;
                    });
        }

        @Override
        public OWLReasoner createNonBufferingReasoner(OWLOntology ontology) {
            return reasoner();
        }

        @Override
        public OWLReasoner createReasoner(OWLOntology ontology) {
            return reasoner();
        }

        @Override
        public OWLReasoner createNonBufferingReasoner(OWLOntology ontology,
                OWLReasonerConfiguration config) {
            return reasoner();
        }

        @Override
        public OWLReasoner createReasoner(OWLOntology ontology, OWLReasonerConfiguration config) {
            return reasoner();
        }
    }

    /** A reasoner that does not answer until it is interrupted, and then says it was left. */
    private static final class NeverFinishes implements OWLReasonerFactory {
        final java.util.concurrent.CountDownLatch left = new java.util.concurrent.CountDownLatch(1);
        /** Told as it begins to wait (1.159.0, Task 2's sweep). */
        final CountDownLatch entered = new CountDownLatch(1);

        @Override
        public String getReasonerName() {
            return "Slow";
        }

        private OWLReasoner waiting() {
            entered.countDown();
            try {
                while (true) {
                    Thread.sleep(20);
                }
            } catch (InterruptedException interrupted) {
                left.countDown();
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted");
            }
        }

        @Override
        public OWLReasoner createNonBufferingReasoner(OWLOntology ontology) {
            return waiting();
        }

        @Override
        public OWLReasoner createReasoner(OWLOntology ontology) {
            return waiting();
        }

        @Override
        public OWLReasoner createNonBufferingReasoner(OWLOntology ontology,
                OWLReasonerConfiguration config) {
            return waiting();
        }

        @Override
        public OWLReasoner createReasoner(OWLOntology ontology, OWLReasonerConfiguration config) {
            return waiting();
        }
    }

    /** A reasoner that cannot even be made: it throws the error it was given. */
    private static final class FailsWith implements OWLReasonerFactory {
        private final Error error;

        FailsWith(Error error) {
            this.error = error;
        }

        @Override
        public String getReasonerName() {
            return "Broken";
        }

        @Override
        public OWLReasoner createNonBufferingReasoner(OWLOntology ontology) {
            throw error;
        }

        @Override
        public OWLReasoner createReasoner(OWLOntology ontology) {
            throw error;
        }

        @Override
        public OWLReasoner createNonBufferingReasoner(OWLOntology ontology,
                OWLReasonerConfiguration config) {
            throw error;
        }

        @Override
        public OWLReasoner createReasoner(OWLOntology ontology, OWLReasonerConfiguration config) {
            throw error;
        }
    }

    /** Dog under Animal only through q, the inverse of p: HermiT sees it, ELK does not. */
    private static OWLOntology dogUnderAnimalOnlyThroughAnInverse() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology working = manager.createOntology(IRI.create("http://example.org/menu.owl"));
        org.semanticweb.owlapi.model.OWLObjectProperty p =
                DF.getOWLObjectProperty(IRI.create(NS + "p"));
        org.semanticweb.owlapi.model.OWLObjectProperty q =
                DF.getOWLObjectProperty(IRI.create(NS + "q"));
        for (String name : new String[] {"Dog", "Animal", "Bone"}) {
            manager.addAxiom(working, declare(name));
        }
        manager.addAxiom(working, DF.getOWLInverseObjectPropertiesAxiom(p, q));
        manager.addAxiom(working, DF.getOWLSubClassOfAxiom(cls("Dog"),
                DF.getOWLObjectSomeValuesFrom(q, cls("Bone"))));
        manager.addAxiom(working, DF.getOWLEquivalentClassesAxiom(cls("Animal"),
                DF.getOWLObjectSomeValuesFrom(DF.getOWLObjectInverseOf(p), cls("Bone"))));
        return working;
    }

    /** The project's edit file, its ODK configuration naming {@code reasoner}, or none. */
    private static File editFileReasonedWith(File project, String reasoner) throws Exception {
        File folder = new File(project, "src/ontology");
        folder.mkdirs();
        Files.write(new File(folder, "menu-odk.yaml").toPath(), ("id: menu\n"
                + (reasoner == null ? "" : "reasoner: " + reasoner + "\n"))
                .getBytes(StandardCharsets.UTF_8));
        return new File(folder, "menu-edit.owl");
    }

    private static void release(File project, String version, OWLAxiom... axioms)
            throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology ontology = manager.createOntology(IRI.create("http://example.org/menu.owl"));
        manager.addAxioms(ontology, new java.util.HashSet<OWLAxiom>(Arrays.asList(axioms)));
        File file = Release.releaseFile(project, "menu", version);
        file.getParentFile().mkdirs();
        manager.saveOntology(ontology, IRI.create(file.toURI()));
    }

    private static OWLAxiom declare(String name) {
        return DF.getOWLDeclarationAxiom(cls(name));
    }

    private static OWLAxiom label(String name, String text) {
        return DF.getOWLAnnotationAssertionAxiom(DF.getRDFSLabel(), cls(name).getIRI(),
                DF.getOWLLiteral(text));
    }

    private static OWLClass cls(String name) {
        return DF.getOWLClass(IRI.create(NS + name));
    }

    private static String names(List<ReleaseHistory.Version> history) {
        StringBuilder names = new StringBuilder("[");
        for (ReleaseHistory.Version version : history) {
            names.append(names.length() == 1 ? "" : ", ").append(version.getName());
        }
        return names.append(']').toString();
    }
}
