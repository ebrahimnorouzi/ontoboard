package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.odk.ImportFailure;
import de.fizkarlsruhe.ise.ontoboard.odk.ImportModules;
import de.fizkarlsruhe.ise.ontoboard.odk.ModuleRebuild;
import de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts;
import de.fizkarlsruhe.ise.ontoboard.robot.OntologySource;
import de.fizkarlsruhe.ise.ontoboard.robot.TermExtract;
import java.io.File;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * Project &gt; Refresh imports - are this project's import modules rebuildable, and rebuild them.
 *
 * <p>ODK's {@code all_imports} and {@code refresh-imports} targets exist because an import module is
 * not a thing you keep - it is a thing you regenerate from a committed list of terms whenever the
 * upstream ontology moves. A repository whose {@code imports/} holds modules and no term lists is
 * one nobody else can build: the modules cannot be extended, cannot be refreshed, and cannot be
 * checked for staleness against their source.
 *
 * <p>This answers both halves. By default it only reports - which imports the project declares,
 * which have a term list, which have a module, where each comes from - because that audit is what
 * tells somebody whether the repository they just cloned is reproducible, and it needs no network.
 * Turning on the rebuild re-extracts each module from its declared source, which does need the
 * network, and is the in-Protege equivalent of {@code make refresh-imports}.
 *
 * <p><b>The list comes from the project, not from the directory.</b> This scanned
 * {@code imports/} and read each module's upstream from a {@code # Source:} comment at the top of
 * the term list - a comment that only {@link ImportModules#writeTerms} ever writes. Across
 * NFDIcore, MWO, PMDCO and ECTO there are 39 term lists and not one carries it, so the rebuild
 * worked on projects OntoBoard had made and on no real one. {@link ImportProducts} reads
 * {@code import_group.products} instead, which is where ODK itself gets the answer, and that gives
 * all 35 products those four projects declare a source.
 *
 * <p>Two things only the declaration can tell you, and both turned up in real repositories. An
 * import can be <b>declared and absent</b> - exactly the state adding one to the list leaves you
 * in. And an import can be <b>on disk and undeclared</b>, which means ODK's {@code IMPORTS} list
 * does not contain it, {@code make refresh-imports} never touches it, and nothing regenerates it;
 * three of the four projects have one.
 *
 * <p><b>An ODK project's modules are built by ODK's own targets</b> (1.153.0):
 * {@code refresh-imports}, {@code refresh-<id>} and their {@code no-mirror-} kin, run by ODK's
 * tools on the machine, in ODK's container, or by OntoBoard itself with ODK's Makefile
 * ({@link OdkImportsForm}) - not by the extraction below, which comes close to ODK's and is
 * kept for projects of the older layout. What the run changed is read again by Protege.
 *
 * <p>This plugin wrote modules without term lists until 1.38.0, so a project built with an earlier
 * version will report imports that cannot be rebuilt. Re-running <em>ROBOT &gt; Import terms...</em>
 * for those writes the missing list.
 */
public class RefreshImportsAction extends OntoBoardAction {

    private static final long serialVersionUID = 1L;

    private static final String OPTION_REBUILD = "rebuild";
    private static final String OPTION_MIRROR = "mirror";

    private volatile boolean rebuild;
    private volatile boolean updateMirror;

    /** Set in {@link #configure()} for an ODK project: ODK's own targets build its modules. */
    private volatile boolean odkProject;
    /** Every import, or the id of one. */
    private volatile String which = OdkImportsForm.ALL;
    /** Who runs ODK's targets, decided with the form so that the run does not ask again. */
    private volatile OdkImportsForm.Way odkWay;
    /** The same, with what a run needs of it: found once, with the form. */
    private volatile OdkImportsRoute route;

    /** How much of a run's log is shown, as for Build. */
    private static final int MAX_LINES = 4000;

    /** Writes the project, or runs make or git in it: waits for a run kept behind. */
    @Override
    protected boolean writesTheProject() {
        return true;
    }

    @Override
    protected String operationName() {
        return "Refresh imports";
    }

    /** Refreshing writes the modules beside the open file again. */
    @Override
    protected String worksBesideTheFile() {
        return "the refreshed imports";
    }

    @Override
    protected boolean runsInBackground() {
        return true;
    }

    @Override
    protected boolean configure() {
        OWLOntology active = getOWLModelManager() == null ? null
                : getOWLModelManager().getActiveOntology();
        File editFile = active == null ? null : fileOf(active);
        List<ImportProducts.Product> declared = editFile == null
                ? java.util.Collections.<ImportProducts.Product>emptyList()
                : ImportProducts.declaredIn(editFile.getAbsoluteFile().getParentFile());
        int canRebuild = 0;
        for (ImportProducts.Product product : declared) {
            if (product.isRebuildable()) {
                canRebuild++;
            }
        }
        // Counted from the declaration, not from the directory, because that is what decides
        // whether a rebuild is possible - and because "6 imports found" followed by six refusals
        // is a worse thing to read before pressing the button than the honest number.
        String found = declared.isEmpty()
                ? "This project declares no imports in import_group.products."
                : declared.size() + " import" + (declared.size() == 1 ? "" : "s") + " declared, "
                        + canRebuild + " of them a kind this can rebuild.";

        odkProject = editFile != null
                && de.fizkarlsruhe.ise.ontoboard.odk.OdkRelease.isOdkProject(editFile);
        if (odkProject) {
            return configureOdk(editFile, declared);
        }

        Map<String, String> chosen = ParameterDialog.show(getOWLWorkspace(), "Refresh imports",
                "An import module is meant to be regenerated from a committed list of terms, not "
                        + "kept as a file. " + found,
                Arrays.asList(
                        Parameter.of(OPTION_REBUILD, "Rebuild the modules", Parameter.Kind.FLAG)
                                .defaultValue("false")
                                .help("Off by default, so this reports without touching anything "
                                        + "and without needing the network - which is the question "
                                        + "worth asking about a repository you have just cloned: "
                                        + "can it be rebuilt at all?\n\nTurning it on re-extracts "
                                        + "each module from the source recorded in its term list, "
                                        + "which downloads that source unless it is mirrored. It "
                                        + "is the same job as `make refresh-imports`.")
                                .build(),
                        Parameter.of(OPTION_MIRROR, "Download fresh copies first (update the "
                                + "mirror)", Parameter.Kind.FLAG)
                                .defaultValue("false")
                                .help("ODK keeps a downloaded copy of each upstream ontology under "
                                        + "src/ontology/mirror/, and extracts modules from that "
                                        + "rather than from the network. Two things follow: a "
                                        + "rebuild works offline once the mirror exists, and a "
                                        + "module records what it was actually built from rather "
                                        + "than whatever the upstream was that afternoon.\n\n"
                                        + "With this off, a rebuild uses the mirror when there is "
                                        + "one and downloads when there is not. With it on, every "
                                        + "source is downloaded again and the mirror is replaced - "
                                        + "which is what you want when upstream has released.")
                                .build()));
        if (chosen == null) {
            return false;
        }
        rebuild = "true".equalsIgnoreCase(chosen.get(OPTION_REBUILD));
        updateMirror = "true".equalsIgnoreCase(chosen.get(OPTION_MIRROR));
        return true;
    }

    /**
     * The form for an ODK project: who would run ODK's targets is found out first and said
     * on the form; what cannot work is said before anything runs.
     */
    private boolean configureOdk(File editFile, List<ImportProducts.Product> declared) {
        OdkImportsRoute found = OdkImportsRoute.detect(editFile);
        OdkImportsForm.Way way = found.way();

        String declares = declared.isEmpty()
                ? "This project declares no imports in import_group.products."
                : declared.size() + " import" + (declared.size() == 1 ? "" : "s")
                        + " declared.";
        Map<String, String> chosen = ParameterDialog.show(getOWLWorkspace(), "Refresh imports",
                OdkImportsForm.explanation(declares, way),
                OdkImportsForm.parameters(declared, way));
        if (chosen == null) {
            return false;
        }
        rebuild = "true".equalsIgnoreCase(chosen.get(OdkImportsForm.REBUILD));
        updateMirror = "true".equalsIgnoreCase(chosen.get(OdkImportsForm.FETCH));
        which = chosen.get(OdkImportsForm.WHICH) == null ? OdkImportsForm.ALL
                : chosen.get(OdkImportsForm.WHICH);
        odkWay = way;
        route = found;
        if (!rebuild) {
            return true;
        }
        if (way.refusal() != null) {
            ResultDialog.say(getOWLWorkspace(), CANNOT_REFRESH, cannotRefresh(way.refusal(),
                    ResultDialog.asker(getOWLWorkspace()), ResultContext::knownKeys));
            return false;
        }
        // ODK's targets read the file, not the window: the terms the edit file uses decide
        // what the modules hold.
        if (SaveFirst.isNeeded(getOWLModelManager()) && SaveFirst.ask(getOWLWorkspace(),
                getOWLModelManager(), "The ontology has changes that are not saved yet. The "
                        + "refresh reads the file on disk - the terms it uses decide what "
                        + "the modules hold - so it would not see them.",
                "Save and refresh", "Refresh from the saved file",
                CANNOT_REFRESH) == SaveFirst.Answer.CANCELLED) {
            return false;
        }
        return true;
    }

    /** The title of a refusal before the refresh runs, and its chip's name (1.159.0, Task 9). */
    static final String CANNOT_REFRESH = "Cannot refresh the imports";

    /** "Cannot refresh the imports": nothing here can rebuild the modules, and what would. */
    static javax.swing.JOptionPane cannotRefresh(String refusal, ResultDialog.Asking asking,
            java.util.function.Supplier<java.util.Collection<String>> keys) {
        return ResultDialog.refusal(CANNOT_REFRESH, ReleaseAction.commandsShown(refusal), refusal,
                asking, keys);
    }

    /** Who runs make for the imports, as decided with the form. */
    private de.fizkarlsruhe.ise.ontoboard.odk.OdkRelease.Odk odk(File editFile) {
        return route.odk(editFile, new java.util.function.BooleanSupplier() {
            @Override
            public boolean getAsBoolean() {
                return BackgroundRun.abandoned();
            }
        });
    }

    @Override
    protected OperationResult run(OWLOntology ontology) {
        File root = projectRootOf(ontology);
        OperationResult.Builder result = OperationResult.of(operationName())
                .columns("Import", "Declared as", "Module", "Term list", "Source");

        if (root == null) {
            return result.failed("This ontology has not been saved, so there is no project to look "
                    + "in.").build();
        }

        // What the project says, which is the thing this used to not read. An import's upstream
        // source lives in import_group.products - mirror_from, or the OBO PURL by default - and
        // not in the term list, where only OntoBoard ever wrote one.
        File editFile = fileOf(ontology);
        List<ImportProducts.Product> declared = editFile == null
                ? java.util.Collections.<ImportProducts.Product>emptyList()
                : ImportProducts.declaredIn(editFile.getAbsoluteFile().getParentFile());

        // An ODK project: ODK's own targets build the modules, before the table is made,
        // so that the table shows the project as it is afterwards.
        boolean odk = odkProject && odkWay != null && editFile != null;
        OdkImportsForm.Asked asked = odk ? OdkImportsForm.asked(declared, which,
                updateMirror, editFile.getAbsoluteFile().getParentFile()) : null;
        OdkImportsForm.Ran ran = odk && rebuild ? OdkImportsForm.refresh(editFile, asked,
                java.util.Collections.<String>emptyList(), odk(editFile), protegeReadsAgain())
                : null;
        // A source that could not be fetched, and the copy of it the project has: ODK builds
        // the module from that copy (no-mirror-refresh-<id>), which is offered - a person at
        // the terminal would choose it, or wait for the server.
        ImportFailure fetch = ran == null || ran.isOk() ? null
                : ImportFailure.of(ran.transcript());
        ImportFailure builtFromTheCopy = null;
        if (fetch != null) {
            String offer = fetch.offer(editFile.getAbsoluteFile().getParentFile());
            if (offer != null && buildsFromTheCopy(fetch, offer)) {
                ran = OdkImportsForm.fromTheCopy(editFile, ran, fetch, odk(editFile),
                        protegeReadsAgain());
                builtFromTheCopy = fetch;
            }
        }
        Set<String> rebuiltByOdk = new LinkedHashSet<String>();
        Set<String> changedByOdk = new LinkedHashSet<String>();
        for (File written : ran == null ? java.util.Collections.<File>emptyList()
                : ran.written()) {
            rebuiltByOdk.add(written.getName());
        }
        for (File changed : ran == null ? java.util.Collections.<File>emptyList()
                : ran.changed()) {
            changedByOdk.add(changed.getName());
        }

        // Every folder this file's imports can be in (1.160.0, F2; the final review's finding 2):
        // beside the edit file first, then, for a plain file, the root's src/ontology/imports
        // where 1.159.0 wrote its term lists. In ODK's layout both are one folder, which reads
        // as it always did.
        List<File> folders = ImportModules.importsDirectoriesFor(editFile == null ? null
                : editFile.getAbsoluteFile().getParentFile(), root);
        List<ImportModules.Module> onDisk = ImportModules.modulesAcross(folders);

        if (declared.isEmpty() && onDisk.isEmpty()) {
            return result.summary("No imports. This project declares none in "
                    + "import_group.products, and there is nothing under "
                    + shown(folders, root) + " in " + root.getAbsolutePath()
                    + ".").build();
        }

        // The merge of the two is ImportProducts.audit: pure, and tested, because that is where
        // the judgement lives. A declared import can be absent and an import on disk can be
        // undeclared, and only one of the two sources of truth knows about each.
        List<ImportProducts.Row> rows = ImportProducts.audit(declared, onDisk, root);

        int rebuilt = 0;
        int rebuildable = 0;
        int noTermList = 0;
        int undeclared = 0;
        int patterns = 0;
        for (ImportProducts.Row row : rows) {
            ImportModules.Module module = row.getModule();
            result.row(row.getName(),
                    row.describeDeclaration(),
                    !module.hasModule() || module.getModuleFile() == null ? "not built"
                            : changedByOdk.contains(module.getModuleFile().getName())
                                    ? "rebuilt"
                            : rebuiltByOdk.contains(module.getModuleFile().getName())
                                    ? "rebuilt, the same" : "present",
                    module.isRebuildable() ? "present"
                            : (row.termListIsRead() ? "MISSING" : "not used"),
                    row.getSource() == null ? "unrecorded" : row.getSource());

            switch (row.getVerdict()) {
                case NO_TERM_LIST:
                    noTermList++;
                    result.warn(row.getName() + " is declared as " + row.describeDeclaration()
                            + " but has no term list, so neither this nor "
                            + "`make refresh-imports` can build it. Run "
                            + "Reuse > Import terms from a list... for it to write one.");
                    break;
                case REFUSED:
                    // Named rather than rebuilt approximately. Each reason is ODK's own rule for
                    // that module_type said in words, and the worst outcome here would be a module
                    // that looks right, differs from the repository's, and says nothing about it.
                    // Not for an ODK project: there ODK's own rule builds it.
                    if (!odk) {
                        result.note(row.getName() + ": " + row.getProduct().getRefusal());
                    }
                    break;
                case FROZEN:
                    result.note(row.getName() + " is declared to be kept as it is "
                            + "(module_type custom, mirror_type no_mirror): nothing fetches "
                            + "it, and a refresh leaves it alone.");
                    break;
                case NO_SOURCE:
                    result.warn(row.getName() + " declares mirror_type: no_mirror, so there is no "
                            + "upstream to extract from. Its module is produced some other way.");
                    break;
                case UNDECLARED:
                    undeclared++;
                    result.warn(row.getName() + " is in " + folderOf(module, folders, root)
                            + " but the project settings do not list it (import_group.products),"
                            + " so a build made with ODK itself would never update it. To list"
                            + " it, run Reuse > Import terms from a list... once more for the same"
                            + " source and terms - that records it. If the module is no longer"
                            + " used, delete the file.");
                    break;
                case PATTERN:
                    patterns++;
                    result.note(row.getName() + " is a pattern from OntoBoard's library, so it is "
                            + "left as it is: nothing downloads it. To change it, use "
                            + "OntoBoard > Reuse > Pattern library... and import the pattern "
                            + "again.");
                    break;
                default:
                    break;
            }
            if (row.willRebuild()) {
                rebuildable++;
                if (rebuild && !odk) {
                    rebuilt += rebuildOne(ontology, module, row.getSource(), row.getMethod(),
                            root, result) ? 1 : 0;
                }
            }
        }

        if (noTermList > 0) {
            result.warn(noTermList + " of " + declared.size() + " declared imports cannot be "
                    + "rebuilt from what this repository contains. That is the property ODK's "
                    + "imports/ layout exists to provide, and it is what makes a clone "
                    + "buildable.");
        }
        // Undeclared modules only: a pattern's is undeclared on purpose, and a project whose
        // imports are all patterns has nothing missing from import_group.products.
        if (declared.isEmpty() && undeclared > 0) {
            // Said plainly because OntoBoard causes it. Its scaffold writes `products: []` into
            // every project it generates, and ROBOT > Import terms... writes the module, the term
            // list and the catalog entry without adding the product - so a repository built
            // entirely with this plugin has imports that ODK's own build does not know about.
            result.warn("The project settings list no imports (import_group.products is "
                    + "empty), so a build made with ODK itself would update none of the modules "
                    + "in " + shown(folders, root) + ". Modules made by earlier "
                    + "versions of OntoBoard were not listed; running "
                    + "Reuse > Import terms from a list... "
                    + "again for each one lists it, which is what makes the project "
                    + "build for anyone else.");
        }

        String counted = declared.size() + " declared" + (undeclared == 0 ? ""
                : ", " + undeclared + " on disk and undeclared")
                + (patterns == 0 ? "" : ", " + patterns + " from the pattern library");
        if (odk) {
            return withOdk(result, counted, asked, ran, editFile, fetch, builtFromTheCopy);
        }
        if (!rebuild) {
            result.note(ImportModules.hasMirror(root)
                    ? "This project has a mirror, so a rebuild would work offline."
                    : "This project has no mirror, so a rebuild would download each source. "
                            + "Turn on the mirror option to keep local copies.");
            result.note("Nothing was changed - 'Rebuild the modules' was off.");
            return result.summary(counted + ", " + rebuildable + " rebuildable here.").build();
        }
        result.note("OntoBoard runs the extraction ODK runs - same term list, same method, same "
                + "handling of individuals. It does not run the normalisation and annotation "
                + "stripping ODK wraps around it, so a module rebuilt here is not byte-identical "
                + "to one `make refresh-imports` produces.");
        return result.summary("Rebuilt " + rebuilt + " of " + rebuildable + " rebuildable, out of "
                + counted + ".").build();
    }

    /**
     * What the result says for an ODK project: what would be asked of ODK's Makefile, or
     * what was - with the run's log - and what changed.
     */
    private OperationResult withOdk(OperationResult.Builder result, String counted,
            OdkImportsForm.Asked asked, OdkImportsForm.Ran ran, File editFile,
            ImportFailure fetch, ImportFailure builtFromTheCopy) {
        String targets = "make " + String.join(", then make ", asked.targets());
        for (String note : asked.notes()) {
            result.note(note);
        }
        if (ran == null) {
            result.note(odkWay.refusal() == null
                    ? "With 'Rebuild the modules' on, this runs " + targets + " - ODK's own, "
                            + odkWay.who() + "."
                    : "With 'Rebuild the modules' on, this would run " + targets
                            + " - but as things are: "
                            + odkWay.refusal().replace("\n\n", " "));
            result.note("Nothing was changed - 'Rebuild the modules' was off.");
            return result.summary(counted + ".").build();
        }
        if (route.imageNote() != null) {
            // Not the ODK that wrote this project's Makefile: said, as Build says it.
            result.warn(route.imageNote());
        }
        if (odkWay.kind() == OdkImportsForm.Way.Kind.ITSELF && editFile != null) {
            // ROBOT runs inside Protégé then, with Protégé's memory: said, as Build says it.
            String memory = de.fizkarlsruhe.ise.ontoboard.odk.RobotMemory.noteHere(
                    editFile.getAbsoluteFile().getParentFile());
            if (memory != null) {
                result.warn(memory);
            }
        }
        if (builtFromTheCopy != null) {
            String id = builtFromTheCopy.importId();
            result.warn(builtFromTheCopy.sentence());
            result.note("The module of " + id + " was built from the copy you have instead "
                    + "(mirror/" + id + ".owl), by ODK's own no-mirror-refresh-" + id + ".");
        }
        String noCopy = OdkImportsForm.noCopyLeft(asked, fetch,
                editFile.getAbsoluteFile().getParentFile());
        if (noCopy != null) {
            result.warn(noCopy);
        }
        int shown = 0;
        for (String line : ran.transcript()) {
            if (shown++ >= MAX_LINES) {
                break;
            }
            result.note(line);
        }
        if (ran.transcript().size() > MAX_LINES) {
            result.warn("Transcript cut after " + MAX_LINES + " of " + ran.transcript().size()
                    + " lines.");
        }
        for (File written : ran.written()) {
            result.wrote(written);
        }
        for (String why : ran.readAgain().notRead()) {
            result.warn(why);
        }
        if (!ran.isOk()) {
            return result.failed(ran.failure()).build();
        }
        int changed = ran.changed().size();
        int written = ran.written().size();
        return result.summary("Refreshed the imports with ODK's own "
                + OdkImportsForm.ranWith(asked, builtFromTheCopy) + ", " + odkWay.who() + ": "
                + (written == 0 ? "no module was built again."
                        : written + " module" + (written == 1 ? "" : "s") + " built again, "
                                + (changed == 0 ? (written == 1 ? "and it did not change"
                                        : "none of them changed")
                                        : changed == written ? (written == 1 ? "and it "
                                                + "changed" : "all of them changed")
                                        : changed + " of them changed")
                                + (ran.readAgain().read().size() == written
                                        ? "; Protege has read " + (written == 1 ? "it"
                                                : "them") + " again."
                                        : ran.readAgain().read().isEmpty() ? "."
                                        : "; Protege has read " + ran.readAgain().read().size()
                                                + " of them again."))).build();
    }

    /**
     * Says why the source could not be fetched and offers the copy the project has; true when
     * the module is to be built from it. Asked on the dispatch thread, while the refresh waits.
     */
    private boolean buildsFromTheCopy(final ImportFailure fetch, final String offer) {
        final boolean[] yes = new boolean[1];
        String failed = onDispatchThread(() -> {
            Object[] options = {offer, "Not now"};
            yes[0] = javax.swing.JOptionPane.showOptionDialog(getOWLWorkspace(),
                    ReleaseAction.wrapped(fetch.sentence() + "\n\nODK builds a module from the "
                            + "copy of its source the project keeps, as it does without the "
                            + "network (no-mirror-refresh-" + fetch.importId() + "). The module "
                            + "then holds what that copy holds."),
                    "Refresh imports", javax.swing.JOptionPane.DEFAULT_OPTION,
                    javax.swing.JOptionPane.QUESTION_MESSAGE, null, options, options[0]) == 0;
        });
        return failed == null && yes[0];
    }

    /**
     * The folders the imports were looked for in, as a person reads them: from the project's
     * root, so {@code src/ontology/imports} in ODK's layout and {@code imports} beside a plain
     * file; two are joined by "or".
     */
    private static String shown(List<File> folders, File root) {
        StringBuilder shown = new StringBuilder();
        for (File folder : folders) {
            shown.append(shown.length() == 0 ? "" : " or ")
                    .append(ImportTermsAction.relativePath(root, folder));
        }
        return shown.toString();
    }

    /** The folder an import was found in: its module's, or its list's when it has no module. */
    private static String folderOf(ImportModules.Module module, List<File> folders, File root) {
        File found = module.getModuleFile() != null && module.hasModule()
                ? module.getModuleFile() : module.getTermsFile();
        return found == null ? shown(folders, root)
                : ImportTermsAction.relativePath(root, found.getAbsoluteFile().getParentFile());
    }

    /**
     * Re-extracts one module from its declared source, by its declared method.
     *
     * <p>The method is the project's, not this plugin's default. A project declaring
     * {@code module_type_slme: STAR} and getting BOT back would have its module quietly replaced
     * by a larger one that no longer matches what its own CI builds.
     */
    private boolean rebuildOne(OWLOntology ontology, ImportModules.Module module, String source,
            TermExtract.Method method, File root, OperationResult.Builder result) {
        try {
            List<IRI> terms = ImportModules.readTerms(module.getTermsFile());
            for (String malformed : ImportModules.malformedIn(module.getTermsFile())) {
                result.warn(module.getName() + ": '" + malformed + "' is not an IRI, so it was "
                        + "left out of the rebuild.");
            }
            if (terms.isEmpty()) {
                result.warn(module.getName() + " has an empty term list, so rebuilding it would "
                        + "produce an empty module. Left alone.");
                return false;
            }

            OWLOntology upstream = upstreamFor(module, source, root, result);
            // The IRI the module already declares, which its import statement and catalog entry
            // use. This was the module file's own address, file:/..., so a refresh left the edit
            // file importing an IRI no module answered to, and put a path on this machine into
            // the next release.
            IRI moduleIri = ModuleRebuild.declaredIriOf(module.getModuleFile());
            if (moduleIri == null) {
                // Called what its file is: pmdco, not the source's own short name, co (1.135.2
                // review).
                moduleIri = TermExtract.moduleIriIn(
                        ontology.getOntologyID().getOntologyIRI().isPresent()
                                ? ontology.getOntologyID().getOntologyIRI().get() : null,
                        upstream, module.getName());
            }
            TermExtract.Result extracted = ModuleRebuild.extract(upstream, terms, method,
                    moduleIri, de.fizkarlsruhe.ise.ontoboard.prov.Provenance.today());

            extracted.getModule().getOWLOntologyManager().saveOntology(extracted.getModule(),
                    IRI.create(module.getModuleFile().toURI()));
            result.wrote(module.getModuleFile());
            // And the copy Protege has open, so the session sees the rebuilt module now rather
            // than after the project is reopened.
            final OWLOntology open = ModuleRebuild.openFrom(ontology, module.getModuleFile());
            if (open != null) {
                List<org.semanticweb.owlapi.model.OWLOntologyChange> changes =
                        ModuleRebuild.changesToMatch(open, extracted.getModule());
                final boolean patched = !changes.isEmpty();
                if (patched) {
                    applyOnEventThread(changes);
                }
                // What Protege holds is what the file holds now - patched, or the same - and
                // the file is newer than Protege's record of it, which would make Protege ask
                // about a module that changed outside of it.
                javax.swing.SwingUtilities.invokeLater(() -> {
                    if (patched) {
                        getOWLModelManager().setClean(open);
                    }
                    noteItsFileTime(open);
                });
            }
            for (IRI missing : extracted.getMissing()) {
                result.warn(module.getName() + ": " + missing + " is in the term list but not in "
                        + source + " any more. The upstream ontology may have obsoleted it.");
            }
            return true;
        } catch (Exception cannotRebuild) {
            result.warn("Could not rebuild " + module.getName() + " from " + source + ": "
                    + cannotRebuild.getMessage());
            return false;
        }
    }

    /**
     * The upstream ontology, from the mirror where possible.
     *
     * <p>Reading the mirror is what makes a refresh repeatable and offline. Downloading replaces
     * it, which is what "upstream has released" calls for - and writing the mirror is
     * {@code MirrorOperation}'s job, so it brings the whole imports closure and a catalog with it
     * rather than one file that then cannot resolve its own imports.
     */
    private OWLOntology upstreamFor(ImportModules.Module module, String source, File root,
            OperationResult.Builder result) throws Exception {
        File mirrorDirectory = ImportModules.mirrorDirectoryIn(root);
        boolean mirrored = ImportModules.hasMirror(root);

        if (!updateMirror && mirrored) {
            try {
                // AutoIRIMapper scans the directory and maps each ontology's own IRI to its file,
                // so loading the source IRI resolves locally with no network at all.
                OWLOntologyManager offline = OWLManager.createOWLOntologyManager();
                org.semanticweb.owlapi.util.AutoIRIMapper mirror =
                        new org.semanticweb.owlapi.util.AutoIRIMapper(mirrorDirectory, true);
                if (mirror.getDocumentIRI(IRI.create(source)) == null) {
                    // Asked first: loading an address the mirror lacks falls through to the OWL
                    // API's own download, which waits minutes on a server that does not answer.
                    throw new IllegalStateException("the mirror has no copy of it");
                }
                offline.getIRIMappers().add(mirror);
                OWLOntology fromMirror = offline.loadOntology(IRI.create(source));
                result.note(module.getName() + ": read " + source + " from the mirror.");
                return fromMirror;
            } catch (Exception notInMirror) {
                result.note(module.getName() + ": not in the mirror (" + notInMirror.getMessage()
                        + "), downloading instead.");
            }
        }

        OWLOntology downloaded = OntologySource.loadLeavingOutMissingImports(
                OWLManager.createOWLOntologyManager(), IRI.create(source));
        String missing = OntologySource.describeMissingImports(
                OntologySource.missingImportsOf(downloaded));
        if (missing != null) {
            result.warn(module.getName() + ": " + source + " - " + missing + ".");
        }
        try {
            if (!mirrorDirectory.isDirectory() && !mirrorDirectory.mkdirs()) {
                throw new java.io.IOException("could not create " + mirrorDirectory);
            }
            org.obolibrary.robot.MirrorOperation.mirror(downloaded, mirrorDirectory,
                    new File(mirrorDirectory, "catalog-v001.xml"));
            result.note(module.getName() + ": mirrored " + source + " into "
                    + ImportModules.MIRROR_DIRECTORY + ".");
        } catch (Exception cannotMirror) {
            // The extraction can still go ahead from the copy in memory; only the repeatability is
            // lost, and saying so is better than failing a refresh that otherwise worked.
            result.warn(module.getName() + ": downloaded " + source + " but could not mirror it ("
                    + cannotMirror.getMessage() + "), so the next refresh will download again.");
        }
        return downloaded;
    }

}
