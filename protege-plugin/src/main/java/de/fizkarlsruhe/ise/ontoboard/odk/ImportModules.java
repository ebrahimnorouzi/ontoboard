package de.fizkarlsruhe.ise.ontoboard.odk;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;
import org.semanticweb.owlapi.model.IRI;

/**
 * The term lists that make an import module rebuildable.
 *
 * <p>An ODK project does not commit an import module as a finished artefact. It commits the
 * <em>list of terms</em> it wants - {@code imports/iao_terms.txt} - and the build extracts the
 * module from an upstream ontology every time. That is what makes {@code make refresh-imports}
 * meaningful, and it is the difference between a repository somebody else can build and one
 * carrying a binary blob nobody dares regenerate.
 *
 * <p>Until now this plugin wrote the module and not the list. {@code ROBOT > Import terms...} would
 * extract {@code imports/iao_import.owl}, add the import statement and the catalog entry - and the
 * next person to open the repository had a module they could not reproduce, could not extend, and
 * could not tell had gone stale against its source. Writing the list beside the module costs one
 * file and restores the property the whole ODK layout is built around.
 *
 * <p>The format is ODK's: one term per line, {@code #} for comments, blank lines ignored. Written
 * sorted, because a list whose order changes with the extraction produces a diff on every refresh
 * and nobody can see what really moved.
 *
 * <p>No Protege types and no Swing.
 */
public final class ImportModules {

    /** Where an ODK project keeps its import modules and their term lists. */
    public static final String IMPORTS_DIRECTORY = "src/ontology/imports";

    /** Where an ODK project keeps downloaded copies of the ontologies it imports from. */
    public static final String MIRROR_DIRECTORY = "src/ontology/mirror";

    /** What ODK calls the list for an import named {@code x}. */
    private static final String TERMS_SUFFIX = "_terms.txt";

    /** What ODK calls the module for an import named {@code x}. */
    private static final String MODULE_SUFFIX = "_import.owl";

    private ImportModules() {
    }

    /** One import: its name, its module, and the term list that rebuilds it. */
    public static final class Module {
        private final String name;
        private final File moduleFile;
        private final File termsFile;

        Module(String name, File moduleFile, File termsFile) {
            this.name = name;
            this.moduleFile = moduleFile;
            this.termsFile = termsFile;
        }

        /** The short name ODK uses - {@code iao} for {@code iao_import.owl}. */
        public String getName() {
            return name;
        }

        public File getModuleFile() {
            return moduleFile;
        }

        public File getTermsFile() {
            return termsFile;
        }

        public boolean hasModule() {
            return moduleFile.isFile();
        }

        /**
         * Whether this module can be rebuilt from what the repository contains.
         *
         * <p>The question that matters for a clone: a module with no term list is one nobody can
         * regenerate, extend or check for staleness.
         */
        public boolean isRebuildable() {
            return termsFile.isFile();
        }
    }

    /**
     * Where a project keeps downloaded copies of the ontologies it imports from.
     *
     * <p>ODK's {@code mirror/}. The point is that a refresh does not have to go back to the
     * network: the upstream ontology is downloaded once, and every extraction after that reads the
     * local copy. It also pins what a module was built from, which is the difference between "we
     * extracted these terms from CHEBI" and "we extracted these terms from whatever CHEBI was that
     * afternoon".
     */
    public static File mirrorDirectoryIn(File projectRoot) {
        return new File(projectRoot, MIRROR_DIRECTORY);
    }

    /** Whether this project has anything mirrored, and so can refresh without the network. */
    public static boolean hasMirror(File projectRoot) {
        if (projectRoot == null) {
            return false;
        }
        File[] mirrored = mirrorDirectoryIn(projectRoot).listFiles();
        if (mirrored == null) {
            return false;
        }
        for (File file : mirrored) {
            if (file.isFile() && file.getName().toLowerCase().endsWith(".owl")) {
                return true;
            }
        }
        return false;
    }

    /** The imports directory of a project, whether or not it exists yet. */
    public static File importsDirectoryIn(File projectRoot) {
        return new File(projectRoot, IMPORTS_DIRECTORY);
    }

    /**
     * The imports folder of an edit file (1.160.0, F2): {@code imports} beside it, where Import
     * terms writes the module - in ODK's layout {@code src/ontology/imports}, ODK's own.
     *
     * <p>Outside an ODK project the module went beside the edit file and its term list under the
     * project root's {@code src/ontology/imports}, a folder a plain file does not have; every
     * reader looked in the second, so Imported terms... listed one import twice.
     */
    public static File importsDirectoryFor(File editFile) {
        return new File(editFile.getAbsoluteFile().getParentFile(), "imports");
    }

    /**
     * Every folder the imports of an edit file in {@code ontologyDirectory} can be in, first the
     * one that wins (1.160.0, F2): {@code imports} beside the edit file; then, for a plain file,
     * the project root's {@code src/ontology/imports}, where 1.159.0 and earlier wrote its term
     * lists, when that folder is there. In ODK's layout both are one folder.
     *
     * @param ontologyDirectory the edit file's folder, or null for only the project root's
     * @param projectRoot the project around it, or null
     */
    public static List<File> importsDirectoriesFor(File ontologyDirectory, File projectRoot) {
        List<File> folders = new ArrayList<File>();
        if (ontologyDirectory != null) {
            folders.add(new File(ontologyDirectory.getAbsoluteFile(), "imports"));
        }
        if (projectRoot != null) {
            File odk = importsDirectoryIn(projectRoot).getAbsoluteFile();
            if (folders.isEmpty() || !sameFile(odk, folders.get(0)) && odk.isDirectory()) {
                folders.add(odk);
            }
        }
        return Collections.unmodifiableList(folders);
    }

    /** Compared as canonical paths: one side may be in its short (8.3) form on Windows. */
    private static boolean sameFile(File a, File b) {
        try {
            return a.getCanonicalFile().equals(b.getCanonicalFile());
        } catch (IOException unresolvable) {
            return a.getAbsoluteFile().equals(b.getAbsoluteFile());
        }
    }

    /** The project root's imports directory as a list of one, or none without a project. */
    private static List<File> foldersOf(File projectRoot) {
        return projectRoot == null ? Collections.<File>emptyList()
                : Collections.singletonList(importsDirectoryIn(projectRoot));
    }

    /** The first file called {@code name + suffix} in the folders, or null. */
    private static File firstIn(List<File> folders, String name, String suffix) {
        for (File folder : folders) {
            File file = new File(folder, name + suffix);
            if (file.isFile()) {
                return file;
            }
        }
        return null;
    }

    /** Every term list in the folders, sorted in each, a name in an earlier folder winning. */
    private static List<File> listsIn(List<File> folders) {
        List<File> lists = new ArrayList<File>();
        java.util.Set<String> seen = new java.util.HashSet<String>();
        for (File folder : folders) {
            File[] found = folder.listFiles();
            if (found == null) {
                continue;
            }
            java.util.Arrays.sort(found);
            for (File list : found) {
                if (list.isFile() && list.getName().endsWith(TERMS_SUFFIX)
                        && seen.add(list.getName())) {
                    lists.add(list);
                }
            }
        }
        return lists;
    }

    /**
     * What the module of a source is called in this project (1.135.2): what the project already
     * calls it, or {@code recognisable} for a source new to it.
     *
     * <p>Already called: the term list whose {@code # Source:} is one of {@code sources}; or the
     * list called {@code before} - the name a module was given until 1.135.2 - when it says
     * nothing of its source, as lists from before they did; or a module called that with no list.
     * Existing modules keep their names, so their import statements, catalog entries and products
     * stay as they are: a project that has {@code co_import.owl} for PMDco keeps it.
     *
     * <p>A name another import has - its list a pattern's, or naming another source - is not
     * given to this one: the first name nothing has is, {@code time-2} and on (1.135.2 review).
     * Its terms were spliced into that list and the module cut again from this source. A list
     * that says nothing of its source, as ODK's own do, is taken as this source's.
     *
     * @param before the name a module of this source was given until 1.135.2
     * @param recognisable the name a new module gets
     * @param sources what the source is known by: where it is read from, its ontology IRI and its
     *     version IRI
     */
    public static String nameFor(File projectRoot, String before, String recognisable,
            java.util.Collection<String> sources) {
        return nameFor(projectRoot, before, recognisable, sources, null);
    }

    /**
     * The same, with what the source declares (1.135.2 review): a list that names no pattern and
     * holds terms most of which {@code fromSource} accepts is this source's, whatever address it
     * recorded - the same ontology read from a local copy first and its address later, or over
     * http and then https, keeps its module - and a list that records no source but holds another
     * vocabulary's terms, as an ODK project's may, is not.
     *
     * @param fromSource whether the source declares a term; null to judge by addresses alone
     */
    public static String nameFor(File projectRoot, String before, String recognisable,
            java.util.Collection<String> sources, java.util.function.Predicate<IRI> fromSource) {
        return nameFor(projectRoot, before, recognisable, sources, fromSource, fromSource);
    }

    /**
     * The same, with what is the source's own (1.157.0's hand check on Windows, Task 51): a list
     * named for neither this source nor its old name is taken by its terms only when most of them
     * are the source's own. A source declares the terms of what it is built on - IAO declares
     * BFO's - and took BFO's list, and NFDIcore's, as its own: its term went into a module ODK then
     * built from BFO, without it.
     *
     * @param ownTerm whether a term is the source's own; null to judge by {@code fromSource}
     */
    public static String nameFor(File projectRoot, String before, String recognisable,
            java.util.Collection<String> sources, java.util.function.Predicate<IRI> fromSource,
            java.util.function.Predicate<IRI> ownTerm) {
        return nameFor(foldersOf(projectRoot), before, recognisable, sources, fromSource,
                ownTerm);
    }

    /**
     * The same, looking in every folder the imports may be in (1.160.0, F2): see
     * {@link #importsDirectoriesFor}. No folder means no project: {@code recognisable}.
     */
    public static String nameFor(List<File> importsDirectories, String before,
            String recognisable, java.util.Collection<String> sources,
            java.util.function.Predicate<IRI> fromSource,
            java.util.function.Predicate<IRI> ownTerm) {
        java.util.function.Predicate<IRI> byTerms = ownTerm != null ? ownTerm : fromSource;
        String fresh = recognisable == null || recognisable.isEmpty() ? before : recognisable;
        if (importsDirectories.isEmpty()) {
            return fresh;
        }
        java.util.Set<String> known = new java.util.HashSet<String>();
        for (String source : sources) {
            if (source != null && !source.trim().isEmpty()) {
                known.add(withoutDelimiter(source.trim()));
            }
        }
        List<File> lists = listsIn(importsDirectories);
        for (File list : lists) {
            try {
                String source = sourceIn(list);
                if (source != null && patternIn(list) == null
                        && known.contains(withoutDelimiter(source))) {
                    return nameOfList(list);
                }
            } catch (IOException unreadable) {
                // A list that cannot be read names no source.
            }
        }
        // The list named for the source, where it holds the source's terms, before any other that
        // does: IAO's signature holds BFO's terms too, and nfdicore's lists, as ODK's own, record
        // no source - a term imported from IAO went into the BFO module, the first list
        // alphabetically whose terms IAO declares (Phase 7, 2026-11-20).
        for (File list : lists) {
            String name = nameOfList(list);
            try {
                if ((name.equals(before) || name.equals(recognisable)) && patternIn(list) == null
                        && Boolean.TRUE.equals(holdsTermsOf(list, fromSource))) {
                    return name;
                }
            } catch (IOException unreadable) {
                // Read again below, and as unreadable there.
            }
        }
        for (File list : lists) {
            try {
                if (patternIn(list) == null
                        && Boolean.TRUE.equals(holdsTermsOf(list, byTerms))) {
                    return nameOfList(list);
                }
            } catch (IOException unreadable) {
                // Nor does it hold anything.
            }
        }
        File old = firstIn(importsDirectories, before, TERMS_SUFFIX);
        try {
            if (old != null ? sourceIn(old) == null && patternIn(old) == null
                    && !Boolean.FALSE.equals(holdsTermsOf(old, fromSource))
                    : firstIn(importsDirectories, before, MODULE_SUFFIX) != null) {
                return before;
            }
        } catch (IOException unreadable) {
            return before;
        }
        return takenByAnother(importsDirectories, fresh, fromSource)
                ? freeName(importsDirectories, fresh) : fresh;
    }

    private static String nameOfList(File list) {
        String name = list.getName();
        return name.substring(0, name.length() - TERMS_SUFFIX.length());
    }

    /**
     * Whether most of the terms a list holds are the source's: null when nothing can tell - no
     * way to ask the source, or no term in the list.
     */
    private static Boolean holdsTermsOf(File list, java.util.function.Predicate<IRI> fromSource)
            throws IOException {
        if (fromSource == null) {
            return null;
        }
        List<IRI> terms = readTerms(list);
        if (terms.isEmpty()) {
            return null;
        }
        int theirs = 0;
        for (IRI term : terms) {
            if (fromSource.test(term)) {
                theirs++;
            }
        }
        return 2 * theirs > terms.size();
    }

    /**
     * Whether the library pattern {@code patternId} was ever imported into the project whose
     * imports are in {@code importsDirectory} (1.135.2 review): a term list there says so on its
     * {@code # Pattern:} line, whatever its module is called, or a module is named after the
     * pattern and no list beside it says it is another pattern's.
     *
     * <p>A pattern's module is named after the IRI the pattern declares, not after its id: 48 of
     * the library's patterns have a module named otherwise, Agent Role's {@code agentrole}, and
     * "agentrole" is another pattern's id. Files an undone import left behind count: the question
     * is whether it was imported once, not whether it is now.
     */
    public static boolean patternImportedOnce(File importsDirectory, String patternId) {
        return patternImportedOnceIn(java.util.Collections.singletonList(importsDirectory),
                patternId);
    }

    /**
     * The same, looking in each of {@code directories}: where modules are written beside an edit
     * file outside {@code src/ontology}, the term lists are in the project's own imports
     * directory. A list written before 1.133.0 names no pattern, and its source - the pattern's
     * copy in {@code mirror/} - names it; a list beside a module named after the pattern that
     * names another source is a plain import's, not the pattern's (1.135.2 review).
     */
    public static boolean patternImportedOnceIn(java.util.Collection<File> directories,
            String patternId) {
        if (directories == null || patternId == null) {
            return false;
        }
        boolean module = false;
        File list = null;
        for (File directory : directories) {
            File[] files = directory == null ? null : directory.listFiles();
            if (files == null) {
                continue;
            }
            for (File file : files) {
                String name = file.getName();
                if (!file.isFile()) {
                    continue;
                }
                module |= name.equals(patternId + MODULE_SUFFIX);
                if (!name.endsWith(TERMS_SUFFIX)) {
                    continue;
                }
                if (list == null && name.equals(patternId + TERMS_SUFFIX)) {
                    list = file;
                }
                try {
                    String pattern = patternIn(file);
                    if (patternId.equals(pattern)
                            || pattern == null && isCopyOf(sourceIn(file), patternId)) {
                        return true;
                    }
                } catch (IOException unreadable) {
                    // A list that cannot be read says nothing of a pattern.
                }
            }
        }
        if (!module) {
            return false;
        }
        if (list == null) {
            return true;
        }
        try {
            String claimed = patternIn(list);
            String source = sourceIn(list);
            return claimed != null ? claimed.equals(patternId)
                    : source == null || isCopyOf(source, patternId);
        } catch (IOException unreadable) {
            return true;
        }
    }

    /** Whether an address is the library's copy of this pattern: .../mirror/{@code id}.owl. */
    private static boolean isCopyOf(String source, String patternId) {
        String path = source == null ? "" : withoutDelimiter(source.trim()).replace('\\', '/');
        int slash = path.lastIndexOf('/');
        if (slash <= 0) {
            return false;
        }
        String file = path.substring(slash + 1);
        int dot = file.lastIndexOf('.');
        String parent = path.substring(path.lastIndexOf('/', slash - 1) + 1, slash);
        return dot > 0 && file.substring(0, dot).equals(patternId) && "mirror".equals(parent);
    }

    /**
     * An address from {@code mirror/} on, so the same copy is known in a clone at another path;
     * the whole address when it is not in a {@code mirror/}.
     */
    private static String fromMirror(String address) {
        String path = withoutDelimiter(address.trim()).replace('\\', '/');
        int at = path.lastIndexOf("/mirror/");
        return at < 0 ? path : path.substring(at + 1);
    }

    /**
     * What the module of the library pattern {@code patternId} is called in this project (1.135.2
     * review): the module the project has for it - its term list's {@code # Pattern:} line names
     * the pattern - or {@code named}, the name the library gives it, when no other import has that
     * name; otherwise the first name nothing has, {@code named-2} and on. A pattern cut from a file
     * called time.owl and OWL-Time are both "time", and whichever came second overwrote the
     * other's module and spliced its terms into the other's list.
     */
    public static String nameForPattern(File projectRoot, String named, String patternId) {
        return nameForPattern(projectRoot, named, patternId, null);
    }

    /**
     * The same, a list that names no pattern taken as this one's when its source is
     * {@code copiedFrom}, the pattern's copy beside the project: what a list recorded for a pattern
     * until 1.133.0 wrote the {@code # Pattern:} line. The copy is compared from {@code mirror/}
     * on, so a clone at another path still knows it.
     */
    public static String nameForPattern(File projectRoot, String named, String patternId,
            String copiedFrom) {
        return nameForPattern(foldersOf(projectRoot), named, patternId, copiedFrom);
    }

    /** The same, looking in every folder the imports may be in (1.160.0, F2). */
    public static String nameForPattern(List<File> importsDirectories, String named,
            String patternId, String copiedFrom) {
        if (importsDirectories.isEmpty()) {
            return named;
        }
        String copy = copiedFrom == null || copiedFrom.trim().isEmpty() ? null
                : fromMirror(copiedFrom);
        if (patternId != null) {
            for (File list : listsIn(importsDirectories)) {
                String name = list.getName();
                try {
                    if (!list.isFile() || !name.endsWith(TERMS_SUFFIX)) {
                        continue;
                    }
                    String pattern = patternIn(list);
                    String source = sourceIn(list);
                    if (patternId.equals(pattern) || pattern == null && copy != null
                            && source != null && copy.equals(fromMirror(source))) {
                        return nameOfList(list);
                    }
                } catch (IOException unreadable) {
                    // A list that cannot be read names no pattern.
                }
            }
        }
        // Any list or module under that name is another import's: this pattern's would have been
        // found, and a module with no list cannot say whose it is (1.135.2 review).
        return firstIn(importsDirectories, named, TERMS_SUFFIX) != null
                || firstIn(importsDirectories, named, MODULE_SUFFIX) != null
                ? freeName(importsDirectories, named) : named;
    }

    /**
     * Whether the name is another import's, once the lists of the source being imported have been
     * looked through: its list is a pattern's, names a source, or holds another source's terms;
     * or a module has the name and no list says whose it is (1.135.2 review).
     */
    private static boolean takenByAnother(List<File> folders, String name,
            java.util.function.Predicate<IRI> fromSource) {
        File list = firstIn(folders, name, TERMS_SUFFIX);
        if (list == null) {
            return firstIn(folders, name, MODULE_SUFFIX) != null;
        }
        try {
            return patternIn(list) != null || sourceIn(list) != null
                    || Boolean.FALSE.equals(holdsTermsOf(list, fromSource));
        } catch (IOException unreadable) {
            return true;
        }
    }

    /** {@code name-2}, {@code name-3}... the first that has neither a term list nor a module. */
    private static String freeName(List<File> folders, String name) {
        for (int number = 2;; number++) {
            String candidate = name + "-" + number;
            if (firstIn(folders, candidate, TERMS_SUFFIX) == null
                    && firstIn(folders, candidate, MODULE_SUFFIX) == null) {
                return candidate;
            }
        }
    }

    /** An address without the / or # it ends in: https://w3id.org/pmd/co/ is .../pmd/co. */
    private static String withoutDelimiter(String address) {
        return address.endsWith("/") || address.endsWith("#")
                ? address.substring(0, address.length() - 1) : address;
    }

    /** Where the term list for {@code name} belongs. */
    public static File termsFileFor(File projectRoot, String name) {
        return new File(importsDirectoryIn(projectRoot), name + TERMS_SUFFIX);
    }

    /** Where the module for {@code name} belongs. */
    public static File moduleFileFor(File projectRoot, String name) {
        return new File(importsDirectoryIn(projectRoot), name + MODULE_SUFFIX);
    }

    /** The term list for {@code name} in an imports folder (1.160.0, F2). */
    public static File termsFileIn(File importsDirectory, String name) {
        return new File(importsDirectory, name + TERMS_SUFFIX);
    }

    /** The module for {@code name} in an imports folder (1.160.0, F2). */
    public static File moduleFileIn(File importsDirectory, String name) {
        return new File(importsDirectory, name + MODULE_SUFFIX);
    }

    /**
     * The term list for {@code name} where it is: the first of the folders that holds one, or
     * else where it belongs, in the first (1.160.0, F2).
     */
    public static File termsFileIn(List<File> importsDirectories, String name) {
        File there = firstIn(importsDirectories, name, TERMS_SUFFIX);
        return there != null ? there : termsFileIn(importsDirectories.get(0), name);
    }

    /**
     * The import named {@code name}, whether or not either of its files exists yet.
     *
     * <p>{@link #modulesIn} can only report what is on disk, which is why this exists: a product
     * declared in {@code import_group.products} with nothing built for it yet is precisely the
     * state a user is left in after adding one to the list, and the state a directory scan cannot
     * see. {@link Module#hasModule()} and {@link Module#isRebuildable()} answer for themselves.
     */
    public static Module moduleFor(File projectRoot, String name) {
        return new Module(name, moduleFileFor(projectRoot, name),
                termsFileFor(projectRoot, name));
    }

    /**
     * Every import this project has, by name, sorted.
     *
     * <p>Found from both the modules and the term lists, so an import whose module has not been
     * built yet - a fresh clone, before {@code make} has run - is still listed. That is the state
     * this class exists to make possible, so it must not be the state that makes it invisible.
     */
    public static List<Module> modulesIn(File projectRoot) {
        List<Module> modules = new ArrayList<Module>();
        if (projectRoot == null) {
            return modules;
        }
        File directory = importsDirectoryIn(projectRoot);
        File[] children = directory.listFiles();
        if (children == null) {
            return modules;
        }
        TreeSet<String> names = new TreeSet<String>();
        for (File child : children) {
            String file = child.getName();
            if (file.endsWith(MODULE_SUFFIX)) {
                names.add(file.substring(0, file.length() - MODULE_SUFFIX.length()));
            } else if (file.endsWith(TERMS_SUFFIX)) {
                names.add(file.substring(0, file.length() - TERMS_SUFFIX.length()));
            }
        }
        for (String name : names) {
            modules.add(new Module(name, moduleFileFor(projectRoot, name),
                    termsFileFor(projectRoot, name)));
        }
        return Collections.unmodifiableList(modules);
    }

    /**
     * Every import in the folders, by name, sorted (1.160.0, F2): each one's module from the
     * first folder that holds it, its list likewise, so a module beside a plain edit file and the
     * list 1.159.0 wrote under {@code src/ontology/imports} are one import, not two.
     */
    public static List<Module> modulesAcross(List<File> importsDirectories) {
        java.util.TreeMap<String, File[]> found = new java.util.TreeMap<String, File[]>();
        for (File folder : importsDirectories) {
            File[] children = folder.listFiles();
            if (children == null) {
                continue;
            }
            for (File child : children) {
                String file = child.getName();
                boolean module = file.endsWith(MODULE_SUFFIX);
                boolean list = file.endsWith(TERMS_SUFFIX);
                if (!module && !list) {
                    continue;
                }
                String name = file.substring(0, file.length()
                        - (module ? MODULE_SUFFIX : TERMS_SUFFIX).length());
                File[] pair = found.get(name);
                if (pair == null) {
                    pair = new File[2];
                    found.put(name, pair);
                }
                int at = module ? 0 : 1;
                if (pair[at] == null) {
                    pair[at] = child;
                }
            }
        }
        List<Module> modules = new ArrayList<Module>();
        for (java.util.Map.Entry<String, File[]> each : found.entrySet()) {
            File first = importsDirectories.get(0);
            File[] pair = each.getValue();
            modules.add(new Module(each.getKey(),
                    pair[0] != null ? pair[0] : moduleFileIn(first, each.getKey()),
                    pair[1] != null ? pair[1] : termsFileIn(first, each.getKey())));
        }
        return Collections.unmodifiableList(modules);
    }

    /** The comment that marks a term list as a pattern's, followed by the library's id for it. */
    public static final String PATTERN_LINE = "# Pattern:";

    /**
     * Writes the term list for an import.
     *
     * <p>Sorted and deduplicated. A list whose order follows whatever the extraction happened to
     * produce makes a diff on every refresh, and then nobody reads the diffs.
     *
     * @return the file written
     * @throws IOException if the list cannot be written
     */
    public static File writeTerms(File projectRoot, String name, List<IRI> terms, String source)
            throws IOException {
        return writeTerms(projectRoot, name, terms, source, null);
    }

    /**
     * Writes the term list for an import, marked as a pattern's when {@code pattern} is the id of
     * one in OntoBoard's library.
     *
     * <p><b>Why a pattern is marked.</b> A pattern's module is not declared in
     * {@code import_group.products} and is not refreshed: it changes when the pattern is imported
     * again from the library, which ships the copy it was cut from. The first version recorded
     * the library's working copy - {@code file:/Users/...} - as the source and declared that as
     * a product's {@code mirror_from}, so two committed files carried the importer's home
     * directory and resolved on no other machine. The source is now the pattern's own IRI, and
     * this line is what tells a refresh not to go and download it.
     */
    public static File writeTerms(File projectRoot, String name, List<IRI> terms, String source,
            String pattern) throws IOException {
        return writeTerms(projectRoot, name, terms, source, pattern,
                java.util.Collections.<IRI, String>emptyMap());
    }

    /**
     * The same, each term followed by what it is called, as a comment - what a person editing the
     * list reads, and what ROBOT's term file format skips.
     */
    public static File writeTerms(File projectRoot, String name, List<IRI> terms, String source,
            String pattern, java.util.Map<IRI, String> labels) throws IOException {
        return writeTerms(projectRoot, name, terms, source, pattern, labels, null);
    }

    /** The comment that records the source's repository, followed by its address (I1). */
    public static final String REPOSITORY_LINE = "# Repository:";

    /**
     * The same, with the source's repository recorded beside its source (I1, 1.157.0): checked
     * to exist when it was found, and kept here so the import says where its source is kept. A
     * list rewritten without one keeps the one it had.
     */
    public static File writeTerms(File projectRoot, String name, List<IRI> terms, String source,
            String pattern, java.util.Map<IRI, String> labels, String repository)
            throws IOException {
        return writeTermsIn(importsDirectoryIn(projectRoot), name, terms, source, pattern, labels,
                repository);
    }

    /**
     * The same, into an imports folder (1.160.0, F2): for a plain edit file, the one beside it,
     * where its module is.
     */
    public static File writeTermsIn(File importsDirectory, String name, List<IRI> terms,
            String source, String pattern, java.util.Map<IRI, String> labels, String repository)
            throws IOException {
        File file = termsFileIn(importsDirectory, name);
        String kept = repository != null && !repository.trim().isEmpty() ? repository.trim()
                : file.isFile() ? repositoryIn(file) : null;
        File directory = file.getParentFile();
        if (directory != null && !directory.isDirectory() && !directory.mkdirs()) {
            throw new IOException("Could not create " + directory.getAbsolutePath());
        }

        StringBuilder text = new StringBuilder();
        text.append("# Terms extracted into ").append(name).append(MODULE_SUFFIX).append('\n');
        if (source != null && !source.trim().isEmpty()) {
            text.append("# Source: ").append(source.trim()).append('\n');
        }
        if (kept != null) {
            text.append(REPOSITORY_LINE).append(' ').append(kept).append('\n');
        }
        if (pattern != null && !pattern.trim().isEmpty()) {
            text.append(PATTERN_LINE).append(' ').append(pattern.trim()).append('\n');
            text.append("# From OntoBoard's pattern library, so nothing downloads it and Refresh\n");
            text.append("# imports leaves it alone. To change what the module contains, use\n");
            text.append("# OntoBoard > Reuse > Pattern library... and import the pattern again.\n");
            text.append("# One term per line.\n");
        } else {
            text.append("# One term per line. This file is what makes the module rebuildable:\n");
            text.append("# edit it and re-run the import to change what the module contains.\n");
        }
        for (String iri : sortedUnique(terms)) {
            String label = labels.get(IRI.create(iri));
            text.append(iri);
            if (label != null && !label.trim().isEmpty()) {
                text.append(" # ").append(label.trim().replace('\n', ' '));
            }
            text.append('\n');
        }
        Files.write(file.toPath(), text.toString().getBytes(StandardCharsets.UTF_8));
        return file;
    }

    /**
     * Reads a term list.
     *
     * <p>Lines that are not IRIs are skipped rather than fatal - the file is one a human edits, and
     * losing the other forty terms over one bad line would be the wrong trade. {@link #malformedIn}
     * reports them, so nothing is silently dropped.
     */
    public static List<IRI> readTerms(File termsFile) throws IOException {
        List<String> written = new ArrayList<String>();
        for (String line : linesOf(termsFile)) {
            String term = termOn(line);
            if (term != null) {
                written.add(term);
            }
        }
        // A CURIE - IAO:0000088 - is a term too, as ROBOT reads the list for make: read as an IRI
        // it named nothing, and a review found every rebuild here dropped that term from the
        // module, label and parents with it.
        List<String> curies = new ArrayList<String>();
        for (String term : written) {
            if (!term.contains("//") && term.matches("[A-Za-z][A-Za-z0-9_.-]*:\\S+")) {
                curies.add(term);
            }
        }
        java.util.Map<String, IRI> expanded = curies.isEmpty() ? Collections.<String, IRI>emptyMap()
                : de.fizkarlsruhe.ise.ontoboard.robot.TermList.resolve(curies, null);
        List<IRI> terms = new ArrayList<IRI>();
        for (String term : written) {
            IRI iri = expanded.get(term);
            terms.add(iri != null ? iri : IRI.create(term));
        }
        return terms;
    }

    /** Lines of a term list that are neither blank, comments, nor usable IRIs. */
    public static List<String> malformedIn(File termsFile) throws IOException {
        List<String> malformed = new ArrayList<String>();
        for (String line : linesOf(termsFile)) {
            if (termOn(line) == null) {
                malformed.add(line);
            }
        }
        return malformed;
    }

    /**
     * The term IRI a line carries, or null when it carries none.
     *
     * <p><b>A trailing comment is part of the format, not a malformation.</b> ODK and ROBOT both
     * write term lists that annotate each IRI with the label it stood for, because a bare column
     * of {@code IAO_0000109} is unreviewable in a pull request:
     *
     * <pre>
     *   http://purl.obolibrary.org/obo/IAO_0000109 # measurement datum
     * </pre>
     *
     * <p>Until 1.77.0 this was rejected, because the test for "is this an IRI" included "contains
     * no space" and was applied to the whole line. The effect on a real ODK project was total:
     * five import term lists, 49 terms between them, <em>none</em> readable - while the Imports
     * table went on reporting all five as having a term list, so the refusal to rebuild looked
     * like nothing happening rather than like a refusal. ROBOT's own {@code --term-file} accepts
     * these lines, which is the point: the file is written for ROBOT and was being read by
     * something stricter than ROBOT.
     *
     * <p>The IRI is the first whitespace-delimited token. That is not a shortcut around the
     * comment character: an IRI may legitimately contain {@code #} as a fragment separator, so
     * splitting on the first {@code #} would truncate {@code http://example.org/o#Thing} to
     * {@code http://example.org/o}. Splitting on whitespace cannot, because an IRI contains none.
     */
    static String termOn(String line) {
        if (line == null) {
            return null;
        }
        String trimmed = line.trim();
        if (trimmed.isEmpty() || trimmed.startsWith("#")) {
            return null;
        }
        String candidate = trimmed.split("\\s+")[0];
        return looksLikeIri(candidate) ? candidate : null;
    }

    /**
     * The upstream ontology a term list was extracted from, or null.
     *
     * <p>Recorded as a {@code # Source:} comment when the list is written, because a term list
     * without it is only half a recipe: it says which terms to take and not where from, and the
     * next person has to guess which of forty OBO ontologies owns them.
     */
    public static String sourceIn(File termsFile) throws IOException {
        if (termsFile == null || !termsFile.isFile()) {
            return null;
        }
        String text = new String(Files.readAllBytes(termsFile.toPath()), StandardCharsets.UTF_8);
        for (String line : text.split("\r?\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("# Source:")) {
                String source = trimmed.substring("# Source:".length()).trim();
                return source.isEmpty() ? null : source;
            }
        }
        return null;
    }

    /** The repository a term list records for its source, or null when it records none (I1). */
    public static String repositoryIn(File termsFile) throws IOException {
        if (termsFile == null || !termsFile.isFile()) {
            return null;
        }
        String text = new String(Files.readAllBytes(termsFile.toPath()), StandardCharsets.UTF_8);
        for (String line : text.split("\r?\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith(REPOSITORY_LINE)) {
                String repository = trimmed.substring(REPOSITORY_LINE.length()).trim();
                return repository.isEmpty() ? null : repository;
            }
        }
        return null;
    }

    /**
     * A term list's text with its repository line set (I1, 1.157.0): replaced where it has one,
     * added after its {@code # Source:} line - or its first line - where it has none, and every
     * other line as it was, for a list a person edited. Unchanged for null.
     */
    public static String withRepository(String listText, String repository) {
        if (repository == null || repository.trim().isEmpty()) {
            return listText;
        }
        String newline = listText.contains("\r\n") ? "\r\n" : "\n";
        String line = REPOSITORY_LINE + " " + repository.trim();
        List<String> lines = new ArrayList<String>(
                java.util.Arrays.asList(listText.split("\r?\n", -1)));
        int after = -1;
        for (int at = 0; at < lines.size(); at++) {
            String trimmed = lines.get(at).trim();
            if (trimmed.startsWith(REPOSITORY_LINE)) {
                lines.set(at, line);
                return String.join(newline, lines);
            }
            if (trimmed.startsWith("# Source:")) {
                after = at;
            }
        }
        if (after < 0) {
            after = !lines.isEmpty() && lines.get(0).trim().startsWith("#") ? 0 : -1;
        }
        lines.add(after + 1, line);
        return String.join(newline, lines);
    }

    /**
     * The library id of the pattern a term list was written for, or null when it is not a
     * pattern's. See {@link #writeTerms(File, String, List, String, String)}.
     */
    public static String patternIn(File termsFile) throws IOException {
        if (termsFile == null || !termsFile.isFile()) {
            return null;
        }
        String text = new String(Files.readAllBytes(termsFile.toPath()), StandardCharsets.UTF_8);
        for (String line : text.split("\r?\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith(PATTERN_LINE)) {
                String rest = trimmed.substring(PATTERN_LINE.length()).trim();
                String id = rest.split("\\s+")[0];
                return id.isEmpty() ? null : id;
            }
        }
        return null;
    }

    private static List<String> linesOf(File termsFile) throws IOException {
        List<String> lines = new ArrayList<String>();
        if (termsFile == null || !termsFile.isFile()) {
            return lines;
        }
        String text = new String(Files.readAllBytes(termsFile.toPath()), StandardCharsets.UTF_8);
        for (String line : text.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                lines.add(trimmed);
            }
        }
        return lines;
    }

    /**
     * Whether a line is a term IRI.
     *
     * <p>Deliberately loose: any absolute IRI with a scheme. OBO terms are http, but a project may
     * legitimately use another scheme, and rejecting one on a guess would be worse than accepting a
     * line that then extracts nothing - which the extraction itself reports.
     */
    private static boolean looksLikeIri(String candidate) {
        // No space test here any more: the caller has already taken a single whitespace-delimited
        // token, so a space is impossible - and testing the whole line for one is exactly what
        // made every commented term list unreadable. See termOn.
        int colon = candidate.indexOf(':');
        return colon > 0 && colon < candidate.length() - 1;
    }

    private static List<String> sortedUnique(List<IRI> terms) {
        TreeSet<String> sorted = new TreeSet<String>();
        if (terms != null) {
            for (IRI term : terms) {
                if (term != null) {
                    sorted.add(term.toString());
                }
            }
        }
        return new ArrayList<String>(sorted);
    }
}
