package de.fizkarlsruhe.ise.ontoboard.odk;

import static de.fizkarlsruhe.ise.ontoboard.odk.ReleaseHistoryTest.assumeGit;
import static de.fizkarlsruhe.ise.ontoboard.odk.ReleaseHistoryTest.demo;
import static de.fizkarlsruhe.ise.ontoboard.odk.ReleaseHistoryTest.git;
import static de.fizkarlsruhe.ise.ontoboard.odk.ReleaseHistoryTest.kept;
import static de.fizkarlsruhe.ise.ontoboard.odk.ReleaseHistoryTest.tagged;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.formats.RDFXMLDocumentFormat;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * The releases of a project are listed without asking git again while its tags have not changed.
 *
 * <p>Two git processes per listing - the tags, and which of them hold the ontology - took about
 * 0.2 s on the machine they were measured on, and every new class on the board, every focus of
 * the guide and every History asked them on the Swing thread. So what git said is remembered, and
 * asked again only when the repository's tag refs may have changed: a tag made, deleted or moved,
 * the refs packed. A remembered answer that is wrong would let an identifier a release carried be
 * given out again, so each way a tag can change is tried here.
 */
class ReleaseTagsTest {

    /** The real git, with every call through it counted: the tags are listed through it. */
    private static final class Counting implements ProcessRunner.Runner {
        int calls;

        @Override
        public ProcessRunner.Outcome run(File workingDirectory, List<String> command,
                long timeoutMinutes, ProcessRunner.Sink sink) throws IOException {
            calls++;
            return ProcessRunner.real().run(workingDirectory, command, timeoutMinutes, sink);
        }
    }

    /**
     * Makes the repository's tag refs a minute old, as if nobody had touched them lately - so an
     * answer git gives about them may be kept.
     */
    private static void settle(File root) {
        dateTheRefs(root, System.currentTimeMillis() - 60_000);
    }

    /**
     * Makes the repository's tag refs changed just now - not left to the clock: on a busy
     * machine the git commands that made them can take longer than the three seconds an
     * answer is not kept for, and the whole suite at 6ffacf9 saw it so.
     */
    private static void justChanged(File root) {
        dateTheRefs(root, System.currentTimeMillis());
    }

    private static void dateTheRefs(File root, long past) {
        File git = new File(root, ".git");
        List<File> pending = new ArrayList<File>();
        pending.add(new File(git, "refs/tags"));
        while (!pending.isEmpty()) {
            File file = pending.remove(pending.size() - 1);
            if (!file.exists()) {
                continue;
            }
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    pending.add(child);
                }
            }
            assertTrue(file.setLastModified(past), "could not date " + file);
        }
        File packed = new File(git, "packed-refs");
        if (packed.exists()) {
            assertTrue(packed.setLastModified(past), "could not date " + packed);
        }
    }

    private static List<ReleaseHistory.Entry> list(File root, ProcessRunner.Runner git) {
        return ReleaseHistory.releasesOf(root, "demo", git);
    }

    private static String versionsOf(List<ReleaseHistory.Entry> releases) {
        List<String> versions = new ArrayList<String>();
        for (ReleaseHistory.Entry release : releases) {
            versions.add(release.version());
        }
        return versions.toString();
    }

    /** What a listing says: each release's version, source, tag and blob. */
    private static String said(List<ReleaseHistory.Entry> releases) {
        List<String> said = new ArrayList<String>();
        for (ReleaseHistory.Entry release : releases) {
            said.add(release.version() + " " + release.source() + " " + release.tag() + " "
                    + release.blob());
        }
        return said.toString();
    }

    /** Two listings with nothing in between: git is asked for the first only. */
    @Test
    void twoListingsWithNothingBetweenAskGitOnce(@TempDir File root) throws Exception {
        assumeGit();
        git(root, "init", "-q");
        tagged(root, "1.0.0", demo("Egg"));
        tagged(root, "1.1.0", demo("Egg", "Pan"));
        settle(root);
        Counting counting = new Counting();
        int held = GitTags.holdingAsked();

        String first = said(list(root, counting));
        String second = said(list(root, counting));

        assertEquals(first, second);
        assertTrue(first.startsWith("[1.1.0 TAG v1.1.0 "), first);
        assertEquals(1, counting.calls, "the tags listed once");
        assertEquals(held + 1, GitTags.holdingAsked(), "which hold the ontology asked once");
    }

    /**
     * A tag made after a listing is in the next one - made at once after it, too, within the
     * file system's time resolution of the listing.
     */
    @Test
    void aTagMadeAfterAListingIsInTheNext(@TempDir File root) throws Exception {
        assumeGit();
        git(root, "init", "-q");
        tagged(root, "1.0.0", demo("Egg"));
        settle(root);
        Counting counting = new Counting();
        assertEquals("[1.0.0]", versionsOf(list(root, counting)));

        tagged(root, "1.1.0", demo("Egg", "Pan"));
        assertEquals("[1.1.0, 1.0.0]", versionsOf(list(root, counting)));

        // And where the refs had just changed when git was asked, so its answer was not kept.
        tagged(root, "1.2.0", demo("Egg", "Pan", "Lid"));
        assertEquals("[1.2.0, 1.1.0, 1.0.0]", versionsOf(list(root, counting)));
        tagged(root, "1.3.0", demo("Egg", "Pan", "Lid", "Cup"));
        assertEquals("[1.3.0, 1.2.0, 1.1.0, 1.0.0]", versionsOf(list(root, counting)));
    }

    /** A tag deleted is gone from the next listing. */
    @Test
    void aTagDeletedIsGone(@TempDir File root) throws Exception {
        assumeGit();
        git(root, "init", "-q");
        tagged(root, "1.0.0", demo("Egg"));
        tagged(root, "1.1.0", demo("Egg", "Pan"));
        settle(root);
        Counting counting = new Counting();
        assertEquals("[1.1.0, 1.0.0]", versionsOf(list(root, counting)));

        git(root, "tag", "-d", "v1.1.0");

        assertEquals("[1.0.0]", versionsOf(list(root, counting)));
    }

    /** A tag moved to another commit ({@code git tag -f}) is read where it is now. */
    @Test
    void aTagMovedGivesTheNewBlob(@TempDir File root) throws Exception {
        assumeGit();
        git(root, "init", "-q");
        tagged(root, "1.0.0", demo("Egg"));
        byte[] fixed = demo("Egg", "Pan");
        File file = new File(root, "demo.owl");
        Files.write(file.toPath(), fixed);
        git(root, "add", "-f", "demo.owl");
        git(root, "commit", "-q", "-m", "the release, fixed");
        settle(root);
        Counting counting = new Counting();
        String before = list(root, counting).get(0).blob();

        git(root, "tag", "-f", "-a", "v1.0.0", "-m", "demo 1.0.0, fixed");

        ReleaseHistory.Entry moved = list(root, counting).get(0);
        assertNotEquals(before, moved.blob(), "the blob of the commit the tag is on now");
        assertArrayEquals(fixed, moved.bytes());
    }

    /**
     * Packing the refs changes how git keeps them, not what they say: the answer is the same.
     * A tag deleted from the packed refs is gone, as one deleted from its own file.
     */
    @Test
    void packingTheRefsChangesNothingInTheAnswer(@TempDir File root) throws Exception {
        assumeGit();
        git(root, "init", "-q");
        tagged(root, "1.0.0", demo("Egg"));
        tagged(root, "1.1.0", demo("Egg", "Pan"));
        settle(root);
        Counting counting = new Counting();
        String loose = said(list(root, counting));

        git(root, "pack-refs", "--all");
        assertFalse(new File(root, ".git/refs/tags/v1.0.0").exists(), "packed");
        assertEquals(loose, said(list(root, counting)));

        settle(root);
        assertEquals(loose, said(list(root, counting)));
        git(root, "tag", "-d", "v1.1.0");
        assertEquals("[1.0.0]", versionsOf(list(root, counting)));
    }

    /** No .git in the project's folder or any above it: the folders, and no process at all. */
    @Test
    void aFolderWithoutARepositoryStartsNoProcess(@TempDir File root) throws Exception {
        for (File folder = root.getAbsoluteFile(); folder != null;
                folder = folder.getParentFile()) {
            assumeTrue(!new File(folder, ".git").exists(),
                    "the temporary folder is inside a repository here: " + folder);
        }
        kept(root, "1.0.0", demo("Egg"));
        Counting counting = new Counting();
        int held = GitTags.holdingAsked();

        assertEquals("[1.0.0]", versionsOf(list(root, counting)));
        assertEquals("[1.0.0]", versionsOf(list(root, counting)));

        assertEquals(0, counting.calls, "no tags asked for");
        assertEquals(held, GitTags.holdingAsked(), "nothing else either");
    }

    /**
     * A linked worktree has a .git file, not a folder: where its refs are is git's to say, so git
     * is asked each time.
     */
    @Test
    void aLinkedWorktreeAsksGitEachTime(@TempDir File temp) throws Exception {
        assumeGit();
        File root = new File(temp, "main");
        assertTrue(root.mkdirs());
        git(root, "init", "-q");
        tagged(root, "1.0.0", demo("Egg"));
        File linked = new File(temp, "linked");
        git(root, "worktree", "add", "-q", linked.getAbsolutePath());
        assertTrue(new File(linked, ".git").isFile());
        settle(root);
        Counting counting = new Counting();

        assertEquals("[1.0.0]", versionsOf(list(linked, counting)));
        assertEquals("[1.0.0]", versionsOf(list(linked, counting)));

        assertEquals(2, counting.calls);
    }

    /**
     * Refs that changed under three seconds before git was asked may change again within the
     * same tick of the file system's clock, unseen: that answer is not kept, as git does not
     * trust its index then.
     */
    @Test
    void anAnswerAboutRefsJustChangedIsNotKept(@TempDir File root) throws Exception {
        assumeGit();
        git(root, "init", "-q");
        tagged(root, "1.0.0", demo("Egg"));
        justChanged(root);
        Counting counting = new Counting();

        list(root, counting);
        list(root, counting);

        assertEquals(2, counting.calls);
    }

    /**
     * A .git folder git would not take for a repository - an empty one, say - is not where the
     * tags are: git looks further up, and so the answer is not kept by that folder's refs.
     */
    @Test
    void aGitFolderThatIsNoRepositoryIsNotWhereTheTagsAre(@TempDir File root) throws Exception {
        assumeGit();
        git(root, "init", "-q");
        File project = new File(root, "inner");
        assertTrue(new File(project, ".git").mkdirs());
        Files.write(new File(project, "demo.owl").toPath(), demo("Egg"));
        git(root, "add", "-f", "inner/demo.owl");
        git(root, "commit", "-q", "-m", "release(1.0.0)");
        git(root, "tag", "-a", "v1.0.0", "-m", "demo 1.0.0");
        settle(root);
        Counting counting = new Counting();
        assertEquals("[1.0.0]", versionsOf(list(project, counting)));

        Files.write(new File(project, "demo.owl").toPath(), demo("Egg", "Pan"));
        git(root, "add", "-f", "inner/demo.owl");
        git(root, "commit", "-q", "-m", "release(1.1.0)");
        git(root, "tag", "-a", "v1.1.0", "-m", "demo 1.1.0");

        assertEquals("[1.1.0, 1.0.0]", versionsOf(list(project, counting)));
        assertEquals(2, counting.calls);
    }

    /**
     * PMDco's edit file is anonymous - ODK's build gives the release its IRI - and its v2 tags hold
     * pmd_core.ttl and pmd_tto.ttl, the first declaring https://w3id.org/pmd/co, where v3's
     * pmdco.owl declares https://w3id.org/pmd/co/ (N2, 1.158.0). With no IRI in the edit file, a
     * file of a name of its own is known by the newest release's under the usual name, and a
     * trailing slash is no difference.
     */
    @Test
    void anAnonymousEditFilesOlderReleasesUnderOtherNamesAreFound(@TempDir File root)
            throws Exception {
        assumeGit();
        git(root, "init", "-q");
        anonymousEditFile(root);
        taggedWith(root, "v1.0.0", "demo_core.ttl", turtle("https://example.org/demo", "Egg"),
                "demo_tto.ttl", turtle("https://example.org/demo/tto", "Timer"));
        taggedWith(root, "v1.1.0", "demo_core.ttl", turtle("https://example.org/demo", "Egg",
                "Pan"), "demo_tto.ttl", turtle("https://example.org/demo/tto", "Timer"));
        taggedWith(root, "v2.0.0", "demo.owl", rdfXml("https://example.org/demo/", "Egg", "Pan",
                "Lid"));

        ReleaseHistory.Listing listing = ReleaseHistory.listing(root, "demo",
                ProcessRunner.real());

        assertEquals("[2.0.0 v2.0.0 demo.owl, 1.1.0 v1.1.0 demo_core.ttl, "
                + "1.0.0 v1.0.0 demo_core.ttl]", heldOf(listing.releases()));
        assertEquals("[]", listing.tagsLeftOut().toString());
        assertEquals(2, listing.releases().get(1).load().getClassesInSignature().size(),
                "1.1.0 read from demo_core.ttl");
    }

    /**
     * An anonymous edit file and no release under the usual name: nothing tells which file would
     * be the release, so nothing is guessed - no tag is listed, each is named, and why is said.
     */
    @Test
    void anAnonymousEditFileWithNoReleaseUnderTheUsualNameGuessesNothing(@TempDir File root)
            throws Exception {
        assumeGit();
        git(root, "init", "-q");
        anonymousEditFile(root);
        taggedWith(root, "v1.0.0", "demo_core.ttl", turtle("https://example.org/demo", "Egg"));
        taggedWith(root, "v1.1.0", "demo_core.ttl", turtle("https://example.org/demo", "Egg",
                "Pan"));

        ReleaseHistory.Listing listing = ReleaseHistory.listing(root, "demo",
                ProcessRunner.real());

        assertEquals("[]", heldOf(listing.releases()));
        assertEquals("[v1.1.0, v1.0.0]", listing.tagsLeftOut().toString());
        assertTrue(listing.isIriUnknown(), "no IRI to know the release by");
    }

    /**
     * A version tag that holds no release of the ontology at the project's root is named, where
     * History said nothing (N2, 1.158.0: 14 of PMDco's 24 tags). A tag that names no version is
     * another thing's, and is not named. V1.3.0 is a version's tag (Task 3's ruling).
     */
    @Test
    void tagsHoldingNoReleaseAreNamed(@TempDir File root) throws Exception {
        assumeGit();
        git(root, "init", "-q");
        tagged(root, "1.0.0", demo("Egg"));
        taggedWith(root, "v1.1.0", "README.md",
                "nothing released\n".getBytes(StandardCharsets.UTF_8));
        taggedWith(root, "v1.2.0", "other.ttl", turtle("https://example.org/other", "Cup"));
        git(root, "tag", "nightly");
        taggedWith(root, "V1.3.0", "demo.owl", demo("Egg", "Pan"));

        ReleaseHistory.Listing listing = ReleaseHistory.listing(root, "demo",
                ProcessRunner.real());

        assertEquals("[1.3.0 V1.3.0 demo.owl, 1.0.0 v1.0.0 demo.owl]",
                heldOf(listing.releases()));
        assertEquals("[v1.2.0, v1.1.0]", listing.tagsLeftOut().toString());
        assertFalse(listing.isIriUnknown(), "the release's IRI was known");
    }

    /**
     * A repository whose git could not be asked - none installed, say - or did not answer: the
     * folders under releases/ are listed, and the listing says why the tags are not (1.158.0's
     * Review Focus 1). A folder without a repository says nothing: it has no tags.
     */
    @Test
    void whereGitDoesNotAnswerTheFoldersAreListedAndWhySaid(@TempDir File root)
            throws Exception {
        assumeGit();
        git(root, "init", "-q");
        tagged(root, "1.1.0", demo("Egg", "Pan"));
        kept(root, "1.0.0", demo("Egg"));
        ProcessRunner.Runner noGit = (folder, command, minutes, sink) -> {
            throw new IOException("Cannot run program \"git\"");
        };

        ReleaseHistory.Listing listing = ReleaseHistory.listing(root, "demo", noGit);

        assertEquals("[1.0.0 null demo.owl]", heldOf(listing.releases()));
        assertTrue(listing.isGitUnanswered(), "why the tags are not listed");
        assertEquals("[]", listing.tagsLeftOut().toString());
    }

    /** What a listing holds: each release's version, tag and file. */
    private static String heldOf(List<ReleaseHistory.Entry> releases) {
        List<String> held = new ArrayList<String>();
        for (ReleaseHistory.Entry release : releases) {
            held.add(release.version() + " " + release.tag() + " " + release.path());
        }
        return held.toString();
    }

    /** PMDco's edit file in short: an ontology with no IRI of its own, importing another. */
    private static void anonymousEditFile(File root) throws IOException {
        File edit = new File(root, "src/ontology/demo-edit.owl");
        assertTrue(edit.getParentFile().mkdirs());
        Files.write(edit.toPath(), ("Prefix(:=<https://example.org/demo#>)\n"
                + "Ontology(\nImport(<https://example.org/demo/imports/bfo_import.owl>)\n)\n")
                .getBytes(StandardCharsets.UTF_8));
    }

    /** A release in Turtle declaring this ontology IRI, with these classes. */
    private static byte[] turtle(String iri, String... classes) {
        StringBuilder text = new StringBuilder("@prefix owl: <http://www.w3.org/2002/07/owl#> .\n"
                + "\n<" + iri + "> a owl:Ontology .\n");
        for (String name : classes) {
            text.append("<https://example.org/demo#").append(name).append("> a owl:Class .\n");
        }
        return text.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** A release in RDF/XML declaring this ontology IRI, with these classes. */
    private static byte[] rdfXml(String iri, String... classes) throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        OWLOntology ontology = manager.createOntology(IRI.create(iri));
        for (String name : classes) {
            manager.addAxiom(ontology, df.getOWLDeclarationAxiom(
                    df.getOWLClass(IRI.create("https://example.org/demo#" + name))));
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        manager.saveOntology(ontology, new RDFXMLDocumentFormat(), out);
        return out.toByteArray();
    }

    /**
     * A commit whose root holds just these files - names and contents, in turn - tagged so, as
     * PMDco's tags each hold their own.
     */
    private static void taggedWith(File root, String tag, Object... namesAndContents)
            throws Exception {
        git(root, "rm", "-r", "-q", "--ignore-unmatch", ".");
        List<String> names = new ArrayList<String>();
        for (int at = 0; at < namesAndContents.length; at += 2) {
            String name = (String) namesAndContents[at];
            Files.write(new File(root, name).toPath(), (byte[]) namesAndContents[at + 1]);
            names.add(name);
        }
        List<String> add = new ArrayList<String>(java.util.Arrays.asList("add", "-f"));
        add.addAll(names);
        git(root, add.toArray(new String[0]));
        git(root, "commit", "-q", "-m", "release " + tag);
        git(root, "tag", "-a", tag, "-m", "demo " + tag);
    }

    /** Refs kept in a reftable are not files under refs/tags: git is asked each time. */
    @Test
    void refsInAReftableAreAskedForEachTime(@TempDir File root) throws Exception {
        assumeGit();
        git(root, "init", "-q");
        tagged(root, "1.0.0", demo("Egg"));
        assertTrue(new File(root, ".git/reftable").mkdirs());
        settle(root);
        Counting counting = new Counting();

        list(root, counting);
        list(root, counting);

        assertEquals(2, counting.calls);
    }
}
