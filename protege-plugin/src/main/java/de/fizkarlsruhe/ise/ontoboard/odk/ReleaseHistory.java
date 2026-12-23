package de.fizkarlsruhe.ise.ontoboard.odk;

import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.io.OWLOntologyCreationIOException;
import org.semanticweb.owlapi.io.StreamDocumentSource;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotation;
import org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLLiteral;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.model.parameters.Imports;
import org.semanticweb.owlapi.vocab.OWLRDFVocabulary;

/**
 * How an ontology got to where it is: each release it kept, what each holds, and what changed from
 * one to the next.
 *
 * <p>Asked for: "go through the evolution of an ontology - all the available versions, open any of
 * them, and the statistics of what was changed: added, deleted, obsoleted". Project &gt; Compare
 * releases answered one pair at a time, chosen from two drop-downs; this reads every release once,
 * in order, so the whole path is one table.
 *
 * <p>And it says what the releases are ({@link #releasesOf}): the git tags {@code v<version>} that
 * ODK's release makes, and the copies under {@code releases/<version>/} that OntoBoard keeps -
 * History, Compare releases, the identifiers minting must not give out again and the guide all
 * ask here. Read from the folder alone, a project ODK released looked as if it had never been.
 *
 * <p>Pure OWL API and files, so it is testable without Protege. One release is held in memory at a
 * time beside the one before it, because the question is what changed between neighbours, and an
 * ontology with forty releases would otherwise be forty ontologies.
 */
public final class ReleaseHistory {

    /** The name the edit file is listed under, newest of all. */
    public static final String WORKING_COPY = "Working copy";

    private ReleaseHistory() {
    }

    /** What one version holds. */
    public static final class Counts {
        private final int classes;
        private final int objectProperties;
        private final int dataProperties;
        private final int individuals;
        private final int logicalAxioms;
        private final int obsolete;
        private final int rules;

        Counts(int classes, int objectProperties, int dataProperties, int individuals,
                int logicalAxioms, int obsolete) {
            this(classes, objectProperties, dataProperties, individuals, logicalAxioms, obsolete,
                    0);
        }

        Counts(int classes, int objectProperties, int dataProperties, int individuals,
                int logicalAxioms, int obsolete, int rules) {
            this.classes = classes;
            this.objectProperties = objectProperties;
            this.dataProperties = dataProperties;
            this.individuals = individuals;
            this.logicalAxioms = logicalAxioms;
            this.obsolete = obsolete;
            this.rules = rules;
        }

        /** The SWRL rules, imports included, which are not counted as logical axioms (D9). */
        public int getRules() {
            return rules;
        }

        public int getClasses() {
            return classes;
        }

        public int getObjectProperties() {
            return objectProperties;
        }

        public int getDataProperties() {
            return dataProperties;
        }

        /** Object and data properties together. */
        public int getProperties() {
            return objectProperties + dataProperties;
        }

        public int getIndividuals() {
            return individuals;
        }

        /** Every class, property and individual. */
        public int getTerms() {
            return classes + getProperties() + individuals;
        }

        /**
         * Axioms that say something about the domain - not declarations or annotations - with the
         * imports', as ROBOT counts them: SWRL rules apart ({@link #getRules}).
         */
        public int getLogicalAxioms() {
            return logicalAxioms;
        }

        /** Terms marked {@code owl:deprecated}. */
        public int getObsolete() {
            return obsolete;
        }
    }

    /** Where a release was found. */
    public enum Source {
        /** A git tag {@code v<version>} whose commit holds the ontology: ODK's release. */
        TAG,
        /** A folder {@code releases/<version>/}: the copy OntoBoard keeps. */
        FOLDER,
        /** A tag and a folder for one version: one release. */
        BOTH,
        /**
         * The ontology file of a GitHub release, fetched when the person asked and kept outside
         * the project (GitHubReleases): ODK v1.6.1 keeps release files out of git.
         */
        GITHUB
    }

    /**
     * One release of a project: its version, where it was found, and the ontology it released -
     * {@code <id>.owl} in its folder, or at the project's root in its tag's commit.
     */
    public static final class Entry {
        private final OntologyVersion version;
        private final String id;
        private final File projectRoot;
        private final File folder;
        private final String tag;
        private final String blob;
        /** What the tag holds the ontology as: {@code <id>.owl}, {@code <id>.ttl}, ... */
        private final String path;
        /** The ontology file fetched from the GitHub release, or null. */
        private File fetched;

        Entry(OntologyVersion version, String id, File projectRoot, File folder, String tag,
                String blob) {
            this(version, id, projectRoot, folder, tag, blob, id + ".owl");
        }

        Entry(OntologyVersion version, String id, File projectRoot, File folder, String tag,
                String blob, String path) {
            this.version = version;
            this.id = id;
            this.projectRoot = projectRoot;
            this.folder = folder;
            this.tag = tag;
            this.blob = blob;
            this.path = path == null ? id + ".owl" : path;
        }

        /** The version - {@code 1.2.0}, {@code 2026-10-31} - without a tag's {@code v}. */
        public String version() {
            return version.getText();
        }

        public Source source() {
            if (fetched != null && tag == null && folder == null) {
                return Source.GITHUB;
            }
            return tag == null ? Source.FOLDER : folder == null ? Source.TAG : Source.BOTH;
        }

        /** The tag, {@code v1.2.0}, or null when the release is a folder only. */
        public String tag() {
            return tag;
        }

        /** The folder under {@code releases/}, or null when the release is a tag only. */
        public File folder() {
            return folder;
        }

        /** The ontology's id: the released file is {@code <id>.owl}. */
        public String id() {
            return id;
        }

        /** The tag's {@code <id>.owl} as git names it - its blob's id - or null without a tag. */
        String blob() {
            return blob;
        }

        /**
         * What the tag holds the release as, from the project's root: {@code <id>.owl},
         * {@code <id>.ttl}, or a name of its own ({@code pmd_core.ttl}).
         */
        String path() {
            return path;
        }

        /**
         * The released file on disk - {@code <folder>/<id>.owl} - or null when there is none: a
         * release that is only a tag, or a folder without the file.
         */
        public File file() {
            File file = folder == null ? null : new File(folder, id + ".owl");
            if (file != null && file.isFile()) {
                return file;
            }
            return fetched != null && fetched.isFile() ? fetched : null;
        }

        /**
         * The released file, byte for byte: the folder's when it is there - on disk, and the copy
         * OntoBoard made of what it tagged - else what the tag holds ({@code git show}).
         */
        public byte[] bytes() throws IOException {
            File file = file();
            if (file != null) {
                return Files.readAllBytes(file.toPath());
            }
            if (tag != null) {
                byte[] held = GitTags.fileAt(projectRoot, tag, path);
                if (held != null) {
                    return held;
                }
                throw new IOException("Could not read " + path + " from the git tag " + tag
                        + ".");
            }
            throw new IOException("There is no " + id + ".owl in " + folder.getAbsolutePath()
                    + ".");
        }

        /**
         * What the release recorded of itself (1.155.0): its RELEASE.md beside the kept copy,
         * else its tag's message when that is a record - it starts "# &lt;id&gt; &lt;version&gt;";
         * null when it has none.
         */
        public String record() {
            File kept = folder == null ? null : new File(folder, "RELEASE.md");
            if (kept != null && kept.isFile()) {
                try {
                    return new String(Files.readAllBytes(kept.toPath()),
                            java.nio.charset.StandardCharsets.UTF_8);
                } catch (IOException unreadable) {
                    return null;
                }
            }
            if (tag == null) {
                return null;
            }
            String message = GitTags.messageOf(projectRoot, tag);
            return message != null && message.startsWith("# " + id + " ") ? message : null;
        }

        /** The released ontology, in a manager of its own: it declares the edit file's IRI. */
        public OWLOntology load() throws OWLOntologyCreationException {
            OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
            File file = file();
            if (file != null) {
                return manager.loadOntologyFromOntologyDocument(file);
            }
            try {
                return manager.loadOntologyFromOntologyDocument(
                        new StreamDocumentSource(new ByteArrayInputStream(bytes())));
            } catch (IOException unreadable) {
                throw new OWLOntologyCreationIOException(unreadable);
            }
        }

        /**
         * A file Protege can open this release from: the folder's own, or - for a release that is
         * only a tag - a copy of what the tag holds, written for the purpose.
         *
         * <p>The copy goes to the system's temporary folder, not into the project, so it is never
         * taken for part of it or committed with it. Its name says whose release it is a copy of
         * and where from - {@code ontoboard-release-copies/demo-1.0.0-copy-of-tag-v1.0.0.owl} -
         * and it is read-only, so that saving it in Protege fails instead of changing a file that
         * looks like the release. It is written again each time.
         */
        public File openable() throws IOException {
            File file = file();
            if (file != null) {
                return file;
            }
            byte[] held = bytes();
            File copies = new File(System.getProperty("java.io.tmpdir"), COPIES);
            Files.createDirectories(copies.toPath());
            File copy = new File(copies, id + "-" + version() + "-copy-of-tag-" + tag
                    + path.substring(path.lastIndexOf('.')));
            if (copy.exists() && !copy.setWritable(true)) {
                throw new IOException("Could not replace the earlier copy "
                        + copy.getAbsolutePath() + ".");
            }
            Files.write(copy.toPath(), held);
            copy.setReadOnly();
            return copy;
        }

        @Override
        public String toString() {
            return version();
        }
    }

    /** The folder, in the system's temporary folder, that copies of tagged releases go to. */
    static final String COPIES = "ontoboard-release-copies";

    /**
     * The releases of a project, newest first: the git tags {@code v<version>} whose commit holds
     * {@code <id>.owl} at the project's root - ODK's releases - and the folders
     * {@code releases/<version>/} OntoBoard keeps. A version with both is one release.
     *
     * <p>A tag without that file - in another syntax, or under a name of its own that declares
     * the release's IRI ({@link ReleaseTags}) - is no release of this ontology, as a repository
     * holds tags of other things too, and is left out; {@link #listing} names those. A folder is
     * a release by its name, as it always was here, whether the file is in it or not. Where there
     * is no repository, or no git, the folders are all there is: no error and no message, which is
     * an older project's normal case.
     *
     * <p>Newest first in {@link OntologyVersion}'s order, the one the tags and the folders were
     * each sorted by before: by number, so 1.10.0 is after 1.2.0, and dated releases after
     * numbered ones.
     *
     * <p>At most three git processes, however many releases there are: the tags, one question for
     * all of them whether they hold the file, and one for the files of those that do not
     * (1.158.0) - and none while the repository's tag refs are as they were when git last
     * answered, or where there is no repository ({@link ReleaseTags}).
     *
     * @param id the ontology's id: a release holds {@code <id>.owl}
     */
    public static List<Entry> releasesOf(File projectRoot, String id) {
        return releasesOf(projectRoot, id, ProcessRunner.real());
    }

    /**
     * A project's releases, and the version tags left out because they hold no release of its
     * ontology at the project's root - which History names (N2, 1.158.0), where it said nothing.
     */
    public static final class Listing {
        private final List<Entry> releases;
        private final List<String> tagsLeftOut;
        private final boolean iriUnknown;
        private final boolean gitUnanswered;
        private final List<String> gitSaid;

        public Listing(List<Entry> releases, List<String> tagsLeftOut, boolean iriUnknown) {
            this(releases, tagsLeftOut, iriUnknown, false);
        }

        public Listing(List<Entry> releases, List<String> tagsLeftOut, boolean iriUnknown,
                boolean gitUnanswered) {
            this(releases, tagsLeftOut, iriUnknown, gitUnanswered,
                    Collections.<String>emptyList());
        }

        public Listing(List<Entry> releases, List<String> tagsLeftOut, boolean iriUnknown,
                boolean gitUnanswered, List<String> gitSaid) {
            this.releases = Collections.unmodifiableList(new ArrayList<Entry>(releases));
            this.tagsLeftOut = Collections.unmodifiableList(new ArrayList<String>(tagsLeftOut));
            this.iriUnknown = iriUnknown;
            this.gitUnanswered = gitUnanswered;
            this.gitSaid = Collections.unmodifiableList(new ArrayList<String>(gitSaid));
        }

        /**
         * What git said where it could not be asked or did not answer: its own lines - in a
         * folder that belongs to another account, its refusal and its fix - or why it could not
         * be run. Empty where it answered, or said nothing (N10, 1.159.0).
         */
        public List<String> gitSaid() {
            return gitSaid;
        }

        /**
         * Whether the project is in a git repository whose git could not be asked - none
         * installed, say - or did not answer: releases kept only as tags are not listed then
         * (1.158.0's Review Focus 1).
         */
        public boolean isGitUnanswered() {
            return gitUnanswered;
        }

        /** The releases, newest first. */
        public List<Entry> releases() {
            return releases;
        }

        /** The version tags that hold no release of the ontology, newest first. */
        public List<String> tagsLeftOut() {
            return tagsLeftOut;
        }

        /**
         * Whether the tags were left out with nothing to know a release by: neither the edit file
         * nor a release under the usual name declares the ontology's IRI.
         */
        public boolean isIriUnknown() {
            return iriUnknown;
        }
    }

    /** {@link #releasesOf(File, String)}, and the tags left out. */
    public static Listing listing(File projectRoot, String id) {
        return listing(projectRoot, id, ProcessRunner.real());
    }

    /** {@link #listing(File, String)}, with the tags listed by {@code git}. */
    public static Listing listing(File projectRoot, String id, ProcessRunner.Runner git) {
        return listing(projectRoot, id, git, GitHubReleases.cacheFolder());
    }

    /**
     * {@link #listing(File, String, ProcessRunner.Runner)}, and the GitHub releases fetched
     * earlier into {@code cache} for a version neither git nor releases/ has (1.155.0).
     *
     * <p>A tag left out whose version is listed all the same - a folder of it, or another tag of
     * it - is not named: nothing of that version is missing.
     */
    public static Listing listing(File projectRoot, String id, ProcessRunner.Runner git,
            File cache) {
        List<Entry> releases = new ArrayList<Entry>();
        if (projectRoot == null || id == null) {
            return new Listing(releases, Collections.<String>emptyList(), false);
        }
        Map<String, OntologyVersion> versions = new HashMap<String, OntologyVersion>();
        Map<String, File> folders = new HashMap<String, File>();
        File[] directories = new File(projectRoot, "releases").listFiles();
        if (directories != null) {
            // In name order, so which of releases/1.0.0 and releases/v1.0.0 is the release does
            // not depend on the disk's order: the one named as the version, else the first.
            Arrays.sort(directories);
            for (File directory : directories) {
                OntologyVersion version = directory.isDirectory()
                        ? OntologyVersion.parseOrNull(directory.getName()) : null;
                if (version != null && (!folders.containsKey(version.getText())
                        || directory.getName().equals(version.getText()))) {
                    folders.put(version.getText(), directory);
                    versions.put(version.getText(), version);
                }
            }
        }
        Map<String, String> tags = new HashMap<String, String>();
        Map<String, ReleaseTags.Held> held = new HashMap<String, ReleaseTags.Held>();
        ReleaseTags.Answer answer = ReleaseTags.holding(projectRoot, id, git);
        for (Map.Entry<String, ReleaseTags.Held> one : answer.held.entrySet()) {
            OntologyVersion version = OntologyVersion.of(GitTags.versionOf(one.getKey()));
            if (!tags.containsKey(version.getText())
                    || one.getKey().equals(GitTags.tagFor(version.getText()))) {
                tags.put(version.getText(), one.getKey());
                held.put(version.getText(), one.getValue());
                versions.put(version.getText(), version);
            }
        }
        Map<String, File> fetched = new HashMap<String, File>();
        for (GitHubReleases.Cached cached : GitHubReleases.cachedAssets(cache,
                GitHubReleases.repositoryOf(projectRoot), id)) {
            OntologyVersion version = OntologyVersion.parseOrNull(cached.version());
            if (version != null && !versions.containsKey(version.getText())) {
                fetched.put(version.getText(), cached.file());
                versions.put(version.getText(), version);
            }
        }
        List<OntologyVersion> newestFirst = new ArrayList<OntologyVersion>(versions.values());
        Collections.sort(newestFirst, NEWEST_FIRST);
        for (OntologyVersion version : newestFirst) {
            String text = version.getText();
            ReleaseTags.Held tagged = held.get(text);
            Entry entry = new Entry(version, id, projectRoot, folders.get(text), tags.get(text),
                    tagged == null ? null : tagged.blob, tagged == null ? null : tagged.path);
            entry.fetched = fetched.get(text);
            releases.add(entry);
        }
        List<String> leftOut = new ArrayList<String>();
        for (String tag : answer.leftOut) {
            String version = GitTags.versionOf(tag);
            if (version != null && !versions.containsKey(version)) {
                leftOut.add(tag);
            }
        }
        return new Listing(releases, leftOut, answer.iriUnknown && !leftOut.isEmpty(),
                answer.unanswered, answer.gitSaid);
    }

    /** {@link #releasesOf(File, String)}, with the tags listed by {@code git}. */
    public static List<Entry> releasesOf(File projectRoot, String id,
            ProcessRunner.Runner git) {
        return releasesOf(projectRoot, id, git, GitHubReleases.cacheFolder());
    }

    /**
     * {@link #releasesOf(File, String, ProcessRunner.Runner)}, and the GitHub releases fetched
     * earlier into {@code cache} for a version neither git nor releases/ has (1.155.0).
     */
    public static List<Entry> releasesOf(File projectRoot, String id,
            ProcessRunner.Runner git, File cache) {
        return new ArrayList<Entry>(listing(projectRoot, id, git, cache).releases());
    }

    /** By version, newest first; two that are one version written two ways (1.0, 1.0.0) by text. */
    private static final Comparator<OntologyVersion> NEWEST_FIRST =
            new Comparator<OntologyVersion>() {
                @Override
                public int compare(OntologyVersion one, OntologyVersion other) {
                    int byVersion = other.compareTo(one);
                    return byVersion != 0 ? byVersion : other.getText().compareTo(one.getText());
                }
            };

    /** One version: a kept release, or the working copy. */
    public static final class Version {
        private final String name;
        private final File file;
        private final Entry release;
        private final String versionInfo;
        private final Counts counts;
        private final ReleaseDiff sincePrevious;
        private final List<String> propertiesAdded;
        private final List<String> propertiesRemoved;
        private final List<String> individualsAdded;
        private final List<String> individualsRemoved;
        /** Why it could not be read, or null when it was. */
        private String whyUnreadable;
        /** For the working copy: how it was reasoned, as the views say it; null for a release. */
        private String reasoning;

        /** A release that could not be read: shown, with why, and compared with nothing. */
        static Version unreadable(String name, File file, Entry release, String why) {
            List<String> none = Collections.<String>emptyList();
            Version version = new Version(name, file, release, "", new Counts(0, 0, 0, 0, 0, 0),
                    null, none, none, none, none);
            version.whyUnreadable = why;
            return version;
        }

        /**
         * For the working copy, how it was reasoned (A1, 1.156.0): "the working copy reasoned with
         * HermiT, as Release would", or why it was compared without reasoning; null for a release.
         */
        public String getReasoning() {
            return reasoning;
        }

        /** Whether it could be read; when not, {@link #describeChange} says why. */
        public boolean isReadable() {
            return whyUnreadable == null;
        }

        Version(String name, File file, Entry release, String versionInfo, Counts counts,
                ReleaseDiff sincePrevious, List<String> propertiesAdded,
                List<String> propertiesRemoved, List<String> individualsAdded,
                List<String> individualsRemoved) {
            this.name = name;
            this.file = file;
            this.release = release;
            this.versionInfo = versionInfo;
            this.counts = counts;
            this.sincePrevious = sincePrevious;
            this.propertiesAdded = propertiesAdded;
            this.propertiesRemoved = propertiesRemoved;
            this.individualsAdded = individualsAdded;
            this.individualsRemoved = individualsRemoved;
        }

        /** The release's version - {@code 1.2.0}, {@code 2026-10-31} - or {@link #WORKING_COPY}. */
        public String getName() {
            return name;
        }

        /**
         * The file it was read from: the release's copy, or the edit file - null for a release
         * that is only a git tag, which {@link #getRelease} reads.
         */
        public File getFile() {
            return file;
        }

        /** The release it is, or null for the working copy. */
        public Entry getRelease() {
            return release;
        }

        /** Its {@code owl:versionInfo}, or "" when it has none. */
        public String getVersionInfo() {
            return versionInfo;
        }

        public Counts getCounts() {
            return counts;
        }

        /** The classes that changed since the version before, or null for the first. */
        public ReleaseDiff getSincePrevious() {
            return sincePrevious;
        }

        public List<String> getPropertiesAdded() {
            return propertiesAdded;
        }

        public List<String> getPropertiesRemoved() {
            return propertiesRemoved;
        }

        public List<String> getIndividualsAdded() {
            return individualsAdded;
        }

        public List<String> getIndividualsRemoved() {
            return individualsRemoved;
        }

        public boolean isWorkingCopy() {
            return WORKING_COPY.equals(name);
        }

        /**
         * What changed since the version before, in a line: "+12 classes, 1 obsoleted, 2 moved,
         * +3 properties". "First release" for the first, "No change" when nothing did.
         */
        public String describeChange() {
            if (whyUnreadable != null) {
                return "Could not be read: " + whyUnreadable;
            }
            if (sincePrevious == null) {
                return "First release";
            }
            List<String> parts = new ArrayList<String>();
            add(parts, sincePrevious.count(ReleaseDiff.Change.ADDED), "+", "class", "classes");
            add(parts, sincePrevious.count(ReleaseDiff.Change.REMOVED), "-", "class REMOVED",
                    "classes REMOVED");
            add(parts, sincePrevious.count(ReleaseDiff.Change.OBSOLETED), "", "obsoleted",
                    "obsoleted");
            add(parts, sincePrevious.count(ReleaseDiff.Change.RELABELLED), "", "relabelled",
                    "relabelled");
            add(parts, sincePrevious.count(ReleaseDiff.Change.REDEFINED), "", "redefined",
                    "redefined");
            add(parts, sincePrevious.count(ReleaseDiff.Change.MOVED), "", "moved", "moved");
            add(parts, propertiesAdded.size(), "+", "property", "properties");
            add(parts, propertiesRemoved.size(), "-", "property", "properties");
            add(parts, individualsAdded.size(), "+", "individual", "individuals");
            add(parts, individualsRemoved.size(), "-", "individual", "individuals");
            if (parts.isEmpty()) {
                return "No change to any term";
            }
            StringBuilder line = new StringBuilder();
            for (String part : parts) {
                line.append(line.length() == 0 ? "" : ", ").append(part);
            }
            return line.toString();
        }

        private static void add(List<String> parts, int count, String sign, String one,
                String many) {
            if (count > 0) {
                parts.add(sign + count + " " + (count == 1 ? one : many));
            }
        }
    }

    /** Told as each version is read, so a long history can say how far it has got. */
    public interface Progress {
        void reading(String version, int index, int of);
    }

    /**
     * Every kept release of the project, newest first, and the working copy above them.
     *
     * @param versionsNewestFirst the releases to read, as {@code releases/<version>/} names them
     * @param workingCopy the ontology being edited, or null to leave it out
     */
    public static List<Version> of(File projectRoot, String ontologyId,
            List<String> versionsNewestFirst, OWLOntology workingCopy, File workingCopyFile,
            Progress progress) throws OWLOntologyCreationException {
        List<Entry> releases = new ArrayList<Entry>();
        for (String name : versionsNewestFirst) {
            releases.add(new Entry(OntologyVersion.of(name), ontologyId, projectRoot,
                    Release.releaseFile(projectRoot, ontologyId, name).getParentFile(), null,
                    null));
        }
        return of(releases, workingCopy, workingCopyFile, progress);
    }

    /**
     * Every release given, newest first, and the working copy above them.
     *
     * @param releasesNewestFirst the releases to read, as {@link #releasesOf} lists them
     * @param workingCopy the ontology being edited, or null to leave it out
     */
    public static List<Version> of(List<Entry> releasesNewestFirst, OWLOntology workingCopy,
            File workingCopyFile, Progress progress) throws OWLOntologyCreationException {
        final int total = releasesNewestFirst.size() + (workingCopy == null ? 0 : 1);
        Releases read = releases(releasesNewestFirst, progress == null ? null
                : (version, index, of) -> progress.reading(version, index, total), null,
                Entry::load);
        List<Version> versions = new ArrayList<Version>(read.newestFirst());
        if (workingCopy != null) {
            if (progress != null) {
                progress.reading(WORKING_COPY, total, total);
            }
            versions.add(0, workingCopyVersion(workingCopy, workingCopyFile, read.newest()));
        }
        return versions;
    }

    /** Reads one release's ontology: {@link Entry#load}, or a test's. */
    public interface Loader {
        OWLOntology load(Entry entry) throws OWLOntologyCreationException;
    }

    /** The releases read, newest first, and the ontology of the newest that could be read. */
    public static final class Releases {
        private final List<Version> newestFirst;
        private final OWLOntology newest;

        Releases(List<Version> newestFirst, OWLOntology newest) {
            this.newestFirst = Collections.unmodifiableList(newestFirst);
            this.newest = newest;
        }

        public List<Version> newestFirst() {
            return newestFirst;
        }

        /** What the working copy is compared with: the newest release read, or null. */
        public OWLOntology newest() {
            return newest;
        }
    }

    /**
     * Every release given, read oldest first, each handed to {@code each} as soon as it is read,
     * compared with the one read before it (N2, 1.158.0: History shows each then - PMDco's ten
     * took 33 s, and nothing showed until the last and the working copy were done).
     *
     * @param each   given each release as it is read; null for none
     * @param loader what reads a release's ontology: {@code Entry::load}
     */
    public static Releases releases(List<Entry> releasesNewestFirst, Progress progress,
            java.util.function.Consumer<Version> each, Loader loader) {
        return releases(releasesNewestFirst, progress, each, loader, null);
    }

    /**
     * The same, until {@code stop} is set: the release being read is the last (1.158.0's review;
     * a History closed while it read went on to the end of them). Null for no stop.
     */
    public static Releases releases(List<Entry> releasesNewestFirst, Progress progress,
            java.util.function.Consumer<Version> each, Loader loader, Stop stop) {
        List<Entry> oldestFirst = new ArrayList<Entry>(releasesNewestFirst);
        Collections.reverse(oldestFirst);
        List<Version> versions = new ArrayList<Version>();
        OWLOntology previous = null;
        // What the tags hold, through one git process however many there are (N2, 1.158.0).
        try (GitTags.Reading reading = GitTags.reading(oldestFirst.isEmpty() ? null
                : oldestFirst.get(0).projectRoot)) {
            for (int at = 0; at < oldestFirst.size(); at++) {
                if (stop != null && stop.isStopped()) {
                    break;
                }
                Entry entry = oldestFirst.get(at);
                if (progress != null) {
                    progress.reading(entry.version(), at + 1, oldestFirst.size());
                }
                // One that cannot be read is shown as such, and the next is compared with the
                // last one that could (1.155.0: History stopped at the first it could not read).
                Version version;
                try {
                    OWLOntology release = loader.load(entry);
                    version = versionOf(entry.version(), entry.file(), entry, release, previous);
                    previous = release;
                } catch (OWLOntologyCreationException | RuntimeException unreadable) {
                    version = Version.unreadable(entry.version(), entry.file(), entry,
                            firstLineOf(unreadable));
                }
                versions.add(version);
                if (each != null) {
                    each.accept(version);
                }
            }
        }
        Collections.reverse(versions);
        return new Releases(versions, previous);
    }

    /**
     * The working copy as a release would hold it, reasoned as Release would (A1, 1.156.0), and
     * compared with {@code newestRelease}.
     */
    public static Version workingCopyVersion(OWLOntology workingCopy, File workingCopyFile,
            OWLOntology newestRelease) throws OWLOntologyCreationException {
        return workingCopyVersion(workingCopy, workingCopyFile, newestRelease, null);
    }

    /** The same, its reasoning ended at once when {@code stop} is set (N2, 1.158.0). */
    public static Version workingCopyVersion(OWLOntology workingCopy, File workingCopyFile,
            OWLOntology newestRelease, Stop stop) throws OWLOntologyCreationException {
        AsReleased working = asReleasedFor(workingCopy, workingCopyFile, stop);
        Version version = versionOf(WORKING_COPY, workingCopyFile, null, working.ontology(),
                newestRelease);
        version.reasoning = working.said();
        return version;
    }

    /** What went wrong, in its first line - a parser's message runs on for a page. */
    private static String firstLineOf(Throwable unreadable) {
        String said = unreadable.getMessage();
        if (said == null || said.trim().isEmpty()) {
            said = unreadable.getClass().getSimpleName();
        }
        said = said.trim();
        int end = said.indexOf('\n');
        said = end < 0 ? said : said.substring(0, end).trim();
        return said.length() > 240 ? said.substring(0, 240) + "..." : said;
    }

    /**
     * {@code later} against {@code earlier}, which need not be neighbours: "what changed since
     * 0.2.0", from any version.
     */
    public static Version compare(Version earlier, Version later, OWLOntology workingCopy)
            throws OWLOntologyCreationException {
        return compare(earlier, later, workingCopy, null);
    }

    /**
     * The same, the working copy reasoned as Release would for {@code editFile}'s project, and
     * how, in {@link Version#getReasoning} (A1, 1.156.0).
     */
    public static Version compare(Version earlier, Version later, OWLOntology workingCopy,
            File editFile) throws OWLOntologyCreationException {
        String[] reasoning = new String[1];
        OWLOntology laterOntology = read(later, workingCopy, editFile, reasoning);
        OWLOntology earlierOntology = read(earlier, workingCopy, editFile, reasoning);
        Version compared = versionOf(later.getName(), later.getFile(), later.getRelease(),
                laterOntology, earlierOntology);
        compared.reasoning = reasoning[0];
        return compared;
    }

    private static OWLOntology read(Version version, OWLOntology workingCopy, File editFile,
            String[] reasoning) throws OWLOntologyCreationException {
        if (version.isWorkingCopy()) {
            AsReleased working = asReleasedFor(workingCopy, editFile);
            reasoning[0] = working.said();
            return working.ontology();
        }
        if (version.getRelease() != null) {
            return version.getRelease().load();
        }
        return OWLManager.createOWLOntologyManager()
                .loadOntologyFromOntologyDocument(version.getFile());
    }

    private static Version versionOf(String name, File file, Entry release, OWLOntology ontology,
            OWLOntology previous) {
        // Classes only. Properties and individuals are compared below, and since 1.135.1 the
        // diff covers properties as well, which would count each new one twice.
        ReleaseDiff diff = previous == null ? null : ReleaseDiff.between(previous, ontology)
                .restrictedTo(org.semanticweb.owlapi.model.EntityType.CLASS);
        Set<String> properties = propertiesOf(ontology);
        Set<String> individuals = individualsOf(ontology);
        Set<String> propertiesBefore = previous == null ? properties : propertiesOf(previous);
        Set<String> individualsBefore = previous == null ? individuals : individualsOf(previous);
        return new Version(name, file, release, versionInfoOf(ontology), countsOf(ontology),
                diff,
                minus(properties, propertiesBefore), minus(propertiesBefore, properties),
                minus(individuals, individualsBefore), minus(individualsBefore, individuals));
    }

    /** What an ontology holds, its imports included. */
    public static Counts countsOf(OWLOntology ontology) {
        int classes = 0;
        for (OWLEntity entity : ontology.getClassesInSignature(Imports.INCLUDED)) {
            if (!entity.isBuiltIn()) {
                classes++;
            }
        }
        int objectProperties = 0;
        for (OWLEntity entity : ontology.getObjectPropertiesInSignature(Imports.INCLUDED)) {
            if (!entity.isBuiltIn()) {
                objectProperties++;
            }
        }
        int dataProperties = 0;
        for (OWLEntity entity : ontology.getDataPropertiesInSignature(Imports.INCLUDED)) {
            if (!entity.isBuiltIn()) {
                dataProperties++;
            }
        }
        int obsolete = 0;
        for (OWLAnnotationAssertionAxiom axiom
                : ontology.getAxioms(org.semanticweb.owlapi.model.AxiomType.ANNOTATION_ASSERTION,
                        Imports.INCLUDED)) {
            if (OWLRDFVocabulary.OWL_DEPRECATED.getIRI().equals(axiom.getProperty().getIRI())
                    && axiom.getValue() instanceof OWLLiteral
                    && de.fizkarlsruhe.ise.ontoboard.robot.DeprecatedValue.isTrue(
                            (OWLLiteral) axiom.getValue())) {
                obsolete++;
            }
        }
        // D9 (1.156.0): counted as a release's record and Compare count it, ROBOT's way.
        return new Counts(classes, objectProperties, dataProperties,
                ontology.getIndividualsInSignature(Imports.INCLUDED).size(),
                de.fizkarlsruhe.ise.ontoboard.robot.OntologyMeasurements
                        .logicalAxiomsIncludingImports(ontology), obsolete,
                de.fizkarlsruhe.ise.ontoboard.robot.OntologyMeasurements
                        .rulesIncludingImports(ontology));
    }

    /**
     * The working copy as a release would hold it: its imports folded in, then reasoned with
     * {@code reasoner}, relaxed and reduced - what ODK's full release, the one {@code <id>.owl}
     * is, does.
     *
     * <p>Because a release is all of these and the edit file is none. Compared as they are, every
     * term an import brings in was reported as removed since the last release, and every parent
     * the reasoner had added to it as a term moved: the pizza walkthrough's working copy,
     * identical to its 1.0.0 release, came back "7 moved". Reasoned only, a class under an
     * intersection gained a named parent the release does not hold, and nfdicore's sources as they
     * were at 3.0.5 came back "27 moved" against 3.0.5 (Phase 7, 2026-11-20); reasoned, relaxed
     * and reduced, they match it. As far as it got, if the reasoner cannot finish - which is still
     * right about everything but inferred parents.
     *
     * <p>With the reasoner Release would use since 1.156.0 (A1): History and Compare reasoned with
     * ELK whatever the project said, so a parent only HermiT infers showed as a move.
     */
    public static OWLOntology asReleased(OWLOntology workingCopy,
            org.semanticweb.owlapi.reasoner.OWLReasonerFactory reasoner)
            throws OWLOntologyCreationException {
        return reasoned(workingCopy, reasoner).ontology;
    }

    /**
     * The working copy as a release holds it, and how it was reasoned, as the views say it
     * (A1, 1.156.0).
     */
    public static final class AsReleased {
        private final OWLOntology ontology;
        private final String said;

        AsReleased(OWLOntology ontology, String said) {
            this.ontology = ontology;
            this.said = said;
        }

        public OWLOntology ontology() {
            return ontology;
        }

        /**
         * "the working copy reasoned with HermiT, as Release would", or "the working copy
         * compared without reasoning: HermiT finds it inconsistent".
         */
        public String said() {
            return said;
        }
    }

    /**
     * The working copy as a release would hold it, reasoned with the reasoner Release would use
     * for {@code editFile}'s project ({@link ReleaseReasoners#preselected}): its own, else HermiT.
     */
    public static AsReleased asReleasedFor(OWLOntology workingCopy, File editFile)
            throws OWLOntologyCreationException {
        return asReleasedFor(workingCopy, editFile, null);
    }

    /** The same, ended at once when {@code stop} is set (N2, 1.158.0); null for no stop. */
    public static AsReleased asReleasedFor(OWLOntology workingCopy, File editFile, Stop stop)
            throws OWLOntologyCreationException {
        String name = ReleaseReasoners.preselected(editFile);
        return asReleased(workingCopy, name, ReleaseReasoners.factory(name),
                ReleaseVerdict.DEFAULT_LIMIT_MILLIS, stop);
    }

    /**
     * A stop that History's "Compare without reasoning" sets (N2, 1.158.0): the working copy's
     * reasoning ends at once, its reasoners interrupted, and the copy is compared as it is. On
     * PMDco's closure HermiT used Release's whole 3-minute limit, with nothing to stop it. Closing
     * History sets one too, for the reading as well.
     */
    public static final class Stop {
        private volatile boolean stopped;

        public void stop() {
            stopped = true;
        }

        public boolean isStopped() {
            return stopped;
        }
    }

    /**
     * The working copy as a release would hold it, reasoned with the reasoner called
     * {@code name} for no longer than {@code limitMillis} - Release's own limit, from History and
     * Compare (the 1.156.0 review: they waited on HermiT with no limit and no Stop).
     */
    static AsReleased asReleased(OWLOntology workingCopy, String name,
            org.semanticweb.owlapi.reasoner.OWLReasonerFactory reasoner, long limitMillis)
            throws OWLOntologyCreationException {
        return asReleased(workingCopy, name, reasoner, limitMillis, null);
    }

    /** The same, ended at once when {@code stop} is set; null for no stop. */
    static AsReleased asReleased(OWLOntology workingCopy, String name,
            org.semanticweb.owlapi.reasoner.OWLReasonerFactory reasoner, long limitMillis,
            Stop stop) throws OWLOntologyCreationException {
        Reasoned done = reasonedWithin(workingCopy, reasoner, limitMillis, stop);
        if (done.failure == null) {
            return new AsReleased(done.ontology, "the working copy reasoned with " + name
                    + ", as Release would");
        }
        String why = done.stopped ? "stopped"
                : done.timedOut
                ? name + " did not finish within " + ReleaseVerdict.seconds(limitMillis)
                : inconsistent(done.failure) ? name + " finds it inconsistent"
                : name + " could not reason it (" + firstLineOf(done.failure) + ")";
        if (done.runsOn) {
            // Its thread is left to end by itself, using the machine meanwhile: said, never
            // hidden (1.158.0's Review Focus 3).
            why += " - " + name + " did not stop when asked, and runs on in the background until "
                    + "it ends";
        }
        return new AsReleased(done.ontology, done.reasonedAtAll
                ? "the working copy reasoned with " + name + " but not relaxed and reduced: "
                        + why
                : "the working copy compared without reasoning: " + why);
    }

    /** What reasoning, relaxing and reducing made, and where it stopped. */
    private static final class Reasoned {
        OWLOntology ontology;
        Throwable failure;
        boolean reasonedAtAll;
        boolean timedOut;
        boolean stopped;
        /** Asked to stop - stopped, or past its limit - it went on. */
        boolean runsOn;
    }

    /** How often a reasoning that runs looks at its stop, in milliseconds. */
    private static final long STOP_LOOKED_AT_MILLIS = 200;

    /** How long a reasoning asked to stop is given to end before it is said to run on. */
    private static final long ENDS_WITHIN_MILLIS = 500;

    /** Whether the reasoning, asked to stop, has not ended within {@link #ENDS_WITHIN_MILLIS}. */
    private static boolean runsOn(java.util.concurrent.ExecutorService worker) {
        try {
            return !worker.awaitTermination(ENDS_WITHIN_MILLIS,
                    java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return !worker.isTerminated();
        }
    }

    /**
     * {@link #reasoned} on a worker thread, for no longer than {@code limitMillis}. On the limit
     * the reasoner is interrupted and left - said to run on when it has not ended half a second
     * later (1.158.0's Review Focus 3); on an Error from it - a StackOverflowError, an
     * OutOfMemoryError, which failed the whole history - the working copy is compared without
     * reasoning, which the views say. Never the copy the worker was given: it may still be
     * changing it. A {@code stop} set meanwhile ends it the same way at once (N2, 1.158.0).
     */
    private static Reasoned reasonedWithin(final OWLOntology workingCopy,
            org.semanticweb.owlapi.reasoner.OWLReasonerFactory reasoner, long limitMillis,
            Stop stop) throws OWLOntologyCreationException {
        final Interruptible watched = new Interruptible(reasoner);
        java.util.concurrent.ExecutorService worker =
                java.util.concurrent.Executors.newSingleThreadExecutor(runnable -> {
                    Thread thread = new Thread(runnable, "OntoBoard history reasoning ("
                            + reasoner.getReasonerName() + ")");
                    thread.setDaemon(true);
                    return thread;
                });
        java.util.concurrent.Future<Reasoned> asked =
                worker.submit(() -> reasoned(workingCopy, watched));
        worker.shutdown();
        Reasoned unreasoned = new Reasoned();
        long deadline = System.nanoTime()
                + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(limitMillis);
        try {
            while (true) {
                if (stop != null && stop.isStopped()) {
                    watched.interrupt();
                    asked.cancel(true);
                    unreasoned.stopped = true;
                    unreasoned.failure = new java.util.concurrent.CancellationException("stopped");
                    unreasoned.runsOn = runsOn(worker);
                    break;
                }
                long left = deadline - System.nanoTime();
                if (left <= 0) {
                    watched.interrupt();
                    asked.cancel(true);
                    unreasoned.timedOut = true;
                    unreasoned.failure = new java.util.concurrent.TimeoutException();
                    unreasoned.runsOn = runsOn(worker);
                    break;
                }
                try {
                    return asked.get(Math.min(left, java.util.concurrent.TimeUnit.MILLISECONDS
                            .toNanos(STOP_LOOKED_AT_MILLIS)),
                            java.util.concurrent.TimeUnit.NANOSECONDS);
                } catch (java.util.concurrent.TimeoutException notYet) {
                    // The stop and the limit, looked at again.
                }
            }
        } catch (java.util.concurrent.ExecutionException failed) {
            unreasoned.failure = failed.getCause() == null ? failed : failed.getCause();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            watched.interrupt();
            asked.cancel(true);
            unreasoned.failure = interrupted;
        }
        unreasoned.ontology = merged(workingCopy);
        return unreasoned;
    }

    /** The reasoner's factory, keeping each reasoner it makes, so that they can be stopped. */
    private static final class Interruptible
            implements org.semanticweb.owlapi.reasoner.OWLReasonerFactory {
        private final org.semanticweb.owlapi.reasoner.OWLReasonerFactory made;
        private final List<org.semanticweb.owlapi.reasoner.OWLReasoner> reasoners =
                java.util.Collections.synchronizedList(
                        new ArrayList<org.semanticweb.owlapi.reasoner.OWLReasoner>());

        Interruptible(org.semanticweb.owlapi.reasoner.OWLReasonerFactory made) {
            this.made = made;
        }

        private org.semanticweb.owlapi.reasoner.OWLReasoner kept(
                org.semanticweb.owlapi.reasoner.OWLReasoner reasoner) {
            reasoners.add(reasoner);
            return reasoner;
        }

        /** Asks every reasoner made to stop; one that cannot is left on its daemon thread. */
        void interrupt() {
            synchronized (reasoners) {
                for (org.semanticweb.owlapi.reasoner.OWLReasoner reasoner : reasoners) {
                    try {
                        reasoner.interrupt();
                    } catch (RuntimeException | LinkageError cannot) {
                        // Not every reasoner can be interrupted.
                    }
                }
            }
        }

        @Override
        public String getReasonerName() {
            return made.getReasonerName();
        }

        @Override
        public org.semanticweb.owlapi.reasoner.OWLReasoner createNonBufferingReasoner(
                OWLOntology ontology) {
            return kept(made.createNonBufferingReasoner(ontology));
        }

        @Override
        public org.semanticweb.owlapi.reasoner.OWLReasoner createReasoner(OWLOntology ontology) {
            return kept(made.createReasoner(ontology));
        }

        @Override
        public org.semanticweb.owlapi.reasoner.OWLReasoner createNonBufferingReasoner(
                OWLOntology ontology,
                org.semanticweb.owlapi.reasoner.OWLReasonerConfiguration config) {
            return kept(made.createNonBufferingReasoner(ontology, config));
        }

        @Override
        public org.semanticweb.owlapi.reasoner.OWLReasoner createReasoner(OWLOntology ontology,
                org.semanticweb.owlapi.reasoner.OWLReasonerConfiguration config) {
            return kept(made.createReasoner(ontology, config));
        }
    }

    private static Reasoned reasoned(OWLOntology workingCopy,
            org.semanticweb.owlapi.reasoner.OWLReasonerFactory reasoner)
            throws OWLOntologyCreationException {
        Reasoned done = new Reasoned();
        done.ontology = merged(workingCopy);
        try {
            for (de.fizkarlsruhe.ise.ontoboard.robot.RobotTransform.Kind step
                    : new de.fizkarlsruhe.ise.ontoboard.robot.RobotTransform.Kind[] {
                        de.fizkarlsruhe.ise.ontoboard.robot.RobotTransform.Kind.REASON,
                        de.fizkarlsruhe.ise.ontoboard.robot.RobotTransform.Kind.RELAX,
                        de.fizkarlsruhe.ise.ontoboard.robot.RobotTransform.Kind.REDUCE}) {
                de.fizkarlsruhe.ise.ontoboard.robot.RobotTransform.Diff made =
                        de.fizkarlsruhe.ise.ontoboard.robot.RobotTransform.preview(done.ontology,
                                step, reasoner);
                done.ontology.getOWLOntologyManager().applyChanges(made.getChanges());
                done.reasonedAtAll = true;
            }
        } catch (RuntimeException cannotReason) {
            // Compared as far as it got - and said, since 1.156.0 (A1): HermiT throws on an
            // inconsistent copy, where the comparison went on in silence.
            done.failure = cannotReason;
        }
        return done;
    }

    /** Whether the reasoner stopped because the ontology is inconsistent. */
    private static boolean inconsistent(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            String said = cause.getMessage() == null ? "" : cause.getMessage();
            if (cause.getClass().getSimpleName().contains("Inconsistent")
                    || said.toLowerCase(java.util.Locale.ROOT).contains("inconsistent")) {
                return true;
            }
            if (cause.getCause() == cause) {
                break;
            }
        }
        return false;
    }

    /** A copy of the ontology with its imports folded in, as a release has them. */
    static OWLOntology merged(OWLOntology ontology) throws OWLOntologyCreationException {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology merged = manager.createOntology();
        for (OWLOntology part : ontology.getImportsClosure()) {
            manager.addAxioms(merged, part.getAxioms());
        }
        for (OWLAnnotation annotation : ontology.getAnnotations()) {
            manager.applyChange(new org.semanticweb.owlapi.model.AddOntologyAnnotation(merged,
                    annotation));
        }
        return merged;
    }

    private static String versionInfoOf(OWLOntology ontology) {
        for (OWLAnnotation annotation : ontology.getAnnotations()) {
            if (OWLRDFVocabulary.OWL_VERSION_INFO.getIRI().equals(annotation.getProperty().getIRI())
                    && annotation.getValue() instanceof OWLLiteral) {
                return ((OWLLiteral) annotation.getValue()).getLiteral();
            }
        }
        return "";
    }

    private static Set<String> propertiesOf(OWLOntology ontology) {
        Set<String> iris = new LinkedHashSet<String>();
        for (OWLEntity entity : ontology.getObjectPropertiesInSignature(Imports.INCLUDED)) {
            if (!entity.isBuiltIn()) {
                iris.add(entity.getIRI().toString());
            }
        }
        for (OWLEntity entity : ontology.getDataPropertiesInSignature(Imports.INCLUDED)) {
            if (!entity.isBuiltIn()) {
                iris.add(entity.getIRI().toString());
            }
        }
        return iris;
    }

    /** The named individuals, imports included, by IRI: what History and Compare list (D9). */
    public static Set<String> individualsOf(OWLOntology ontology) {
        Set<String> iris = new LinkedHashSet<String>();
        for (OWLEntity entity : ontology.getIndividualsInSignature(Imports.INCLUDED)) {
            iris.add(entity.getIRI().toString());
        }
        return iris;
    }

    private static List<String> minus(Set<String> these, Set<String> those) {
        List<String> left = new ArrayList<String>();
        for (String iri : these) {
            if (!those.contains(iri)) {
                left.add(iri);
            }
        }
        return Collections.unmodifiableList(left);
    }

    /** A term's short form, for a list: its fragment or last path segment. */
    public static String shortForm(String iri) {
        return ReleaseDiff.shortForm(IRI.create(iri));
    }
}
