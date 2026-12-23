package de.fizkarlsruhe.ise.ontoboard.odk;

import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import java.io.File;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which release tags of a project hold its ontology, and the file as git names it - what
 * {@link ReleaseHistory#releasesOf} asks git - remembered while the repository's tags have not
 * changed.
 *
 * <p>Asking took two git processes, about 0.1 s each where it was measured, and every new term on
 * the board, every focus of the guide and every History asked, on the Swing thread. So:
 *
 * <ul>
 *   <li>No {@code .git} in the project's folder or any folder above it: no repository, and no
 *       process - the folders are all there is.
 *   <li>A {@code .git} folder git would take for a repository ({@code HEAD}, {@code objects/},
 *       {@code refs/}) whose refs are files: the answer is kept, per project root and ontology
 *       id, with the state of the tag refs it was given in - every name and modification time
 *       under {@code refs/tags} (that folder's and its sub folders' own times too), and
 *       {@code packed-refs}' time and size. It is used again while that state is the same: a tag
 *       made, deleted or moved writes a ref file or rewrites {@code packed-refs}, and either
 *       changes a name or a time.
 *   <li>Anything else - a {@code .git} file (a linked worktree, a submodule: where its refs are
 *       is for git to say), a {@code .git} folder that is no repository (git looks further up),
 *       refs in a reftable - and git is asked each time, as before.
 * </ul>
 *
 * <p>A time says nothing within the file system's resolution of it: a ref changed in the same
 * tick as one just read keeps that time. So an answer is kept only when every time in its state
 * was at least {@link #SETTLED_MILLIS} old when the state was read - which is before git was
 * asked - as git distrusts an index entry as new as the index. Nor is an answer kept when git
 * could not be asked or did not answer.
 *
 * <p>A commit's files never change, so what a tag holds changes only when the tag does.
 */
final class ReleaseTags {

    /** How old every time of a state must be when it is read for an answer to be kept. */
    static final long SETTLED_MILLIS = 3000;

    /** By project root and ontology id; a few dozen projects in a session at the very most. */
    private static final Map<String, Kept> KEPT = Collections.synchronizedMap(
            new LinkedHashMap<String, Kept>(16, 0.75f, true) {
                private static final long serialVersionUID = 1L;

                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Kept> eldest) {
                    return size() > 64;
                }
            });

    private ReleaseTags() {
    }

    /**
     * The syntaxes a release's ontology is looked for in, in this order: what the OWL API reads
     * without more (1.155.0: nfdicore's tags v1.0.0 to v2.0.0 hold nfdicore.ttl).
     */
    static final List<String> SUFFIXES = java.util.Arrays.asList(".owl", ".ttl", ".obo", ".ofn",
            ".owx");

    /** What a tag holds: the file's blob id, and its path - {@code <id>.owl}, {@code <id>.ttl}. */
    static final class Held {
        final String blob;
        final String path;

        Held(String blob, String path) {
            this.blob = blob;
            this.path = path;
        }
    }

    /**
     * What git says of a project's release tags: those that hold the ontology, each with the file,
     * and the version tags that hold no release of it - which History names (N2, 1.158.0), where
     * it said nothing.
     */
    static final class Answer {
        /** None: no repository, or no release tags. */
        static final Answer NONE = new Answer(new LinkedHashMap<String, Held>(),
                Collections.<String>emptyList(), false, false, Collections.<String>emptyList());

        /**
         * None, as git could not be asked - none installed, say - or did not answer, with what it
         * said (N10, 1.159.0).
         */
        static Answer unanswered(List<String> gitSaid) {
            return new Answer(new LinkedHashMap<String, Held>(), Collections.<String>emptyList(),
                    false, true, gitSaid);
        }

        /** The tags that hold the ontology, each with the file it holds, newest first. */
        final Map<String, Held> held;
        /** The version tags that hold no release of it at the project's root, newest first. */
        final List<String> leftOut;
        /**
         * Whether tags were left out with nothing to know a release by: neither the edit file nor
         * a release under the usual name declares the ontology's IRI.
         */
        final boolean iriUnknown;
        /** Whether git could not be asked, or did not answer (1.158.0's Review Focus 1). */
        final boolean unanswered;
        /**
         * What git said where it could not be asked or did not answer - its own lines, or why it
         * could not be run; empty otherwise (N10, 1.159.0).
         */
        final List<String> gitSaid;

        Answer(Map<String, Held> held, List<String> leftOut, boolean iriUnknown) {
            this(held, leftOut, iriUnknown, false, Collections.<String>emptyList());
        }

        private Answer(Map<String, Held> held, List<String> leftOut, boolean iriUnknown,
                boolean unanswered, List<String> gitSaid) {
            this.held = Collections.unmodifiableMap(new LinkedHashMap<String, Held>(held));
            this.leftOut = Collections.unmodifiableList(new java.util.ArrayList<String>(leftOut));
            this.iriUnknown = iriUnknown;
            this.unanswered = unanswered;
            this.gitSaid = Collections.unmodifiableList(new java.util.ArrayList<String>(gitSaid));
        }
    }

    /** An answer, and the state of the tag refs it was given in. */
    private static final class Kept {
        final String state;
        final Answer answer;

        Kept(String state, Answer answer) {
            this.state = state;
            this.answer = answer;
        }
    }

    /**
     * The release tags that hold the ontology at the project's root - {@code <id>.owl}, else in
     * another syntax ({@link #SUFFIXES}), else under a name of its own - each with the file it
     * holds, in GitTags' order (newest first), and the version tags that hold none; none where
     * there is no repository, and none, said so, where git could not be asked or did not answer.
     */
    static Answer holding(File projectRoot, String id, ProcessRunner.Runner git) {
        File dotGit = dotGitAbove(projectRoot);
        if (dotGit == null) {
            return Answer.NONE;
        }
        String key = projectRoot.getAbsolutePath() + '|' + id;
        long read = System.currentTimeMillis();
        long[] newest = {Long.MIN_VALUE};
        String state = isRepositoryWithRefFiles(dotGit) ? stateOf(dotGit, newest) : null;
        if (state != null) {
            Kept kept = KEPT.get(key);
            if (kept != null && kept.state.equals(state)) {
                return kept.answer;
            }
        }
        List<String> gitSaid = new java.util.ArrayList<String>();
        Answer answer = ask(projectRoot, id, git, gitSaid);
        if (state != null && answer != null && newest[0] <= read - SETTLED_MILLIS) {
            KEPT.put(key, new Kept(state, answer));
        } else {
            KEPT.remove(key);
        }
        return answer == null ? Answer.unanswered(gitSaid) : answer;
    }

    /**
     * What git says, or null when it could not be asked or did not answer - what it said then
     * added to {@code gitSaid}.
     */
    private static Answer ask(File projectRoot, String id, ProcessRunner.Runner git,
            List<String> gitSaid) {
        List<String> named = GitTags.releasesOrNull(projectRoot, git, gitSaid);
        if (named == null) {
            return null;
        }
        Map<String, Held> held = new LinkedHashMap<String, Held>();
        if (named.isEmpty()) {
            return Answer.NONE;
        }
        List<String> paths = new java.util.ArrayList<String>();
        for (String suffix : SUFFIXES) {
            paths.add(id + suffix);
        }
        Map<String, String[]> found = GitTags.heldAnyOrNull(projectRoot, named, paths);
        if (found == null) {
            return null;
        }
        for (Map.Entry<String, String[]> one : found.entrySet()) {
            held.put(one.getKey(), new Held(one.getValue()[0], one.getValue()[1]));
        }
        // The tags' trees and files through one git process (N2, 1.158.0).
        try (GitTags.Reading reading = GitTags.reading(projectRoot)) {
            return underNamesOfTheirOwn(projectRoot, id, named, held);
        }
    }

    /**
     * The release tags that hold none of the usual names, each with the file at its root whose
     * ontology IRI is the release's ({@link #releaseIri}) - nfdicore's v1.0.0 holds nfdico.ttl,
     * declaring http:// where the edit file says https:// (1.155.0); PMDco's v2 tags hold
     * pmd_core.ttl (1.158.0). In the tags' order, and the version tags that hold no such file
     * named apart.
     */
    private static Answer underNamesOfTheirOwn(File projectRoot, String id, List<String> named,
            Map<String, Held> held) {
        String iri = null;
        boolean read = false;
        Map<String, Held> found = new LinkedHashMap<String, Held>();
        List<String> leftOut = new java.util.ArrayList<String>();
        for (String tag : named) {
            if (held.containsKey(tag)) {
                found.put(tag, held.get(tag));
                continue;
            }
            if (GitTags.versionOf(tag) == null) {
                continue;
            }
            if (!read) {
                iri = releaseIri(projectRoot, id, named, held);
                read = true;
            }
            Held own = iri == null ? null : underANameOfItsOwn(projectRoot, tag, iri);
            if (own != null) {
                found.put(tag, own);
            } else {
                leftOut.add(tag);
            }
        }
        return new Answer(found, leftOut, read && iri == null);
    }

    /**
     * The ontology IRI a release is known by: the edit file's - else, for an edit file that
     * declares none, as ODK's build gives the release its IRI (PMDco's edit file is
     * {@code Ontology(Import(...))}), that of the newest release under the usual name that
     * declares one (N2, 1.158.0). Null when nothing declares one: nothing is guessed then.
     */
    private static String releaseIri(File projectRoot, String id, List<String> named,
            Map<String, Held> held) {
        String iri = OntologyIriScan.of(editFileOf(projectRoot, id));
        for (int at = 0; iri == null && at < named.size(); at++) {
            Held usual = held.get(named.get(at));
            if (usual != null) {
                iri = OntologyIriScan.of(GitTags.fileAt(projectRoot, named.get(at), usual.path));
            }
        }
        return iri;
    }

    /**
     * The file at a tag's root that declares {@code iri} - alike but for http and https and a
     * trailing slash or hash ({@link OntologyIriScan#same}) - or null. Of several, the shortest
     * name: the release, not a variant of it ("nfdico_with_mappings.ttl").
     */
    private static Held underANameOfItsOwn(File projectRoot, String tag, String iri) {
        List<String[]> candidates = new java.util.ArrayList<String[]>();
        for (String[] file : GitTags.rootFiles(projectRoot, tag)) {
            for (String suffix : SUFFIXES) {
                if (file[1].toLowerCase(java.util.Locale.ROOT).endsWith(suffix)) {
                    candidates.add(file);
                }
            }
        }
        candidates.sort((a, b) -> a[1].length() != b[1].length()
                ? Integer.compare(a[1].length(), b[1].length()) : a[1].compareTo(b[1]));
        for (String[] candidate : candidates) {
            if (OntologyIriScan.same(iri, OntologyIriScan.of(
                    GitTags.fileAt(projectRoot, tag, candidate[1])))) {
                return new Held(candidate[0], candidate[1]);
            }
        }
        return null;
    }

    /** The project's edit file, {@code src/ontology/<id>-edit.*}, or null. */
    private static File editFileOf(File projectRoot, String id) {
        for (String extension : new String[] {"owl", "obo", "ofn", "ttl", "omn", "owx"}) {
            File edit = new File(projectRoot, "src/ontology/" + id + "-edit." + extension);
            if (edit.isFile()) {
                return edit;
            }
        }
        return null;
    }

    /** The {@code .git} - folder or file - in the project's folder or the nearest above it. */
    static File dotGitAbove(File projectRoot) {
        for (File folder = projectRoot.getAbsoluteFile(); folder != null;
                folder = folder.getParentFile()) {
            File dotGit = new File(folder, ".git");
            if (dotGit.exists()) {
                return dotGit;
            }
        }
        return null;
    }

    /**
     * A folder git takes for a repository - HEAD, objects/ and refs/ in it, as git checks - that
     * keeps its refs in files: not a reftable, whose refs are not files under refs/tags.
     */
    private static boolean isRepositoryWithRefFiles(File dotGit) {
        return dotGit.isDirectory() && new File(dotGit, "HEAD").isFile()
                && new File(dotGit, "objects").isDirectory()
                && new File(dotGit, "refs").isDirectory()
                && !new File(dotGit, "reftable").exists();
    }

    /**
     * The state of a repository's tag refs: every folder and file under {@code refs/tags} by
     * name and modification time, the folder's own included, and {@code packed-refs}' time and
     * size. {@code newest} gets the newest of those times.
     */
    private static String stateOf(File gitDir, long[] newest) {
        StringBuilder state = new StringBuilder(gitDir.getAbsolutePath()).append('\n');
        File tags = new File(new File(gitDir, "refs"), "tags");
        Deque<File> pending = new ArrayDeque<File>();
        pending.push(tags);
        while (!pending.isEmpty()) {
            File file = pending.pop();
            long time = file.lastModified();
            boolean folder = file.isDirectory();
            if (!folder && !file.isFile()) {
                state.append("none ").append(file.getPath()).append('\n');
                continue;
            }
            newest[0] = Math.max(newest[0], time);
            state.append(folder ? "folder " : "file ").append(file.getPath()).append(' ')
                    .append(time).append('\n');
            File[] children = folder ? file.listFiles() : null;
            if (children != null) {
                Arrays.sort(children);
                for (int at = children.length - 1; at >= 0; at--) {
                    pending.push(children[at]);
                }
            }
        }
        File packed = new File(gitDir, "packed-refs");
        if (packed.isFile()) {
            newest[0] = Math.max(newest[0], packed.lastModified());
            state.append("packed-refs ").append(packed.lastModified()).append(' ')
                    .append(packed.length()).append('\n');
        } else {
            state.append("no packed-refs\n");
        }
        return state.toString();
    }
}
