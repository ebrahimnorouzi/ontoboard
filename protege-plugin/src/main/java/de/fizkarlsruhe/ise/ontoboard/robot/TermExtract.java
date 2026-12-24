package de.fizkarlsruhe.ise.ontoboard.robot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.obolibrary.robot.ExtractOperation;
import org.obolibrary.robot.MireotOperation;
import org.semanticweb.owlapi.model.AddAxiom;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom;
import org.semanticweb.owlapi.model.OWLAnnotationProperty;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.OWLOntologyID;
import org.semanticweb.owlapi.model.SetOntologyID;
import org.semanticweb.owlapi.model.parameters.Imports;
import uk.ac.manchester.cs.owlapi.modularity.ModuleType;

/**
 * {@code robot extract} - taking a usable piece of somebody else's ontology.
 *
 * <p>This is how an OBO project reuses a term. You do not import all of ChEBI to say that your
 * material is a polymer; you extract a module containing that class and the handful of axioms that
 * give it meaning, and import that. Doing it by hand means copying a class and losing its
 * hierarchy; doing it with ROBOT means the result is still logically sound, which is the whole
 * point of the extraction methods below.
 *
 * <p>The addition here is that terms the source ontology does not contain are <b>reported</b>. A
 * term list is hand-maintained against an ontology that keeps moving: a class gets obsoleted and
 * its IRI stops resolving, and an extraction quietly returns a smaller module. Nothing about the
 * result looks wrong - it is a valid module, it just no longer has the term you were relying on.
 *
 * <p>Pure OWL API and robot-core; no Protege types and no Swing.
 */
public final class TermExtract {

    /**
     * How to decide which axioms come with the terms.
     *
     * <p>The descriptions below were checked against what the operations actually return, not
     * taken from their names: BOT walks <em>up</em> and TOP walks <em>down</em>, which is the
     * opposite of what both names suggest to anyone who has not read the modularity papers. A
     * plugin that offered "BOT - takes the subclasses" would hand people the wrong module and be
     * believed, because the module it produces is perfectly valid.
     */
    public enum Method {
        /**
         * The bottom module: the terms and everything above them. The ODK default.
         */
        BOT("BOT",
                "Brings each term together with its ancestors, up to the root - so an imported "
                        + "class arrives with the hierarchy that gives it a place to hang. This is "
                        + "what an ODK import module uses by default and what you almost certainly "
                        + "want. Despite the name it walks upwards, not down."),

        /**
         * The top module: the terms and everything below them.
         */
        TOP("TOP",
                "Brings each term together with everything beneath it - importing a chemical "
                        + "class and getting the specific chemicals under it as well. Despite the "
                        + "name it walks downwards. The module can be enormous for a term high in "
                        + "a large ontology, so check the size before importing."),

        /**
         * The nested (fixpoint) module: minimal, and often startlingly so.
         */
        STAR("STAR",
                "The smallest module that keeps the terms meaning exactly what they meant. For an "
                        + "ontology with real logical definitions that is the right answer. For a "
                        + "plain OBO hierarchy it is often nearly empty - a class whose only axiom "
                        + "is 'is a subclass of X' has no logical content that has to travel with "
                        + "it, so you can get back the labels and nothing else. Surprising, and "
                        + "correct."),

        /**
         * MIREOT: the ancestors with their labels, and no logic.
         */
        MIREOT("MIREOT",
                "Brings each term and the chain of parents above it, with labels and definitions "
                        + "but without the logical axioms. The result is a readable hierarchy "
                        + "rather than a logically complete module, which is what an OBO project "
                        + "wants when it only needs somewhere sensible to hang its own terms. "
                        + "Smaller than BOT and easier to read. Upper terms stop the chain where "
                        + "you say; branches bring a term with everything under it."),

        /**
         * ROBOT's subset: only the terms asked for, with what holds between them (1.155.0).
         */
        SUBSET("subset",
                "Only the terms you chose, with the 'is a' and other links between them made "
                        + "direct - a term between two you chose is left out, and the two are "
                        + "linked. Nothing else of the source comes with them.");

        private final String label;
        private final String help;

        Method(String label, String help) {
            this.label = label;
            this.help = help;
        }

        /** ROBOT's own spelling, so a result can be compared with a Makefile. */
        public String getLabel() {
            return label;
        }

        /** Whether it is one of SLME's - BOT, TOP, STAR - which ODK's module_type_slme names. */
        public boolean isSlme() {
            return this == BOT || this == TOP || this == STAR;
        }

        /**
         * What a dialog offers it as: what it brings, then ROBOT's name in brackets. The bare
         * names were the whole choice, and their explanation began "the names are misleading".
         */
        public String getDisplayName() {
            switch (this) {
                case BOT:
                    return "Terms and everything above them (BOT)";
                case TOP:
                    return "Terms and everything below them (TOP)";
                case STAR:
                    return "Smallest piece that keeps their meaning (STAR)";
                case SUBSET:
                    return "Only the terms chosen and what links them (subset)";
                case MIREOT:
                default:
                    return "Terms and their parents, labels only (MIREOT)";
            }
        }

        /**
         * What it brings with one term, in words, as a reuse card says it (1.160.0, M14): its
         * size is known only once it is extracted, so the card says what it often is.
         */
        public String getBrings() {
            switch (this) {
                case BOT:
                    return "the term with everything it says about its ancestors, up to the root"
                            + " - from a large ontology often hundreds of axioms";
                case TOP:
                    return "the term with everything beneath it - for a term high in a large"
                            + " ontology often thousands of axioms";
                case STAR:
                    return "the smallest piece that keeps the term's meaning - from a plain"
                            + " hierarchy often only its labels";
                case SUBSET:
                    return "only the terms chosen, with the links between them";
                case MIREOT:
                default:
                    return "the term and its parents, with their labels and definitions but no"
                            + " logic";
            }
        }

        /** What this method does differently, for the parameter dialog's "?". */
        public String getHelp() {
            return help;
        }
    }

    /** What an ODK import module uses, and the right answer for nearly every import. */
    public static final Method DEFAULT_METHOD = Method.BOT;

    /**
     * ROBOT extract's own options, each for the methods it is for (1.155.0: "each may have some
     * unique parameters and fields"): {@code --individuals} for BOT, TOP and STAR;
     * {@code --imports} for those and subset; {@code --intermediates} for those and MIREOT (a
     * subset never has them); upper terms and branches for MIREOT; {@code --annotate-with-source}
     * and {@code --copy-ontology-annotations} for every method - the header copied here for
     * MIREOT and subset, which ROBOT 1.9.8 leaves without it. The defaults are ROBOT's own.
     */
    public static final class Options {
        static final List<String> INDIVIDUALS =
                Collections.unmodifiableList(java.util.Arrays.asList("include", "minimal",
                        "definitions", "exclude"));
        static final List<String> IMPORTS =
                Collections.unmodifiableList(java.util.Arrays.asList("include", "exclude"));
        static final List<String> INTERMEDIATES =
                Collections.unmodifiableList(java.util.Arrays.asList("all", "minimal", "none"));

        private final String individuals;
        private final String imports;
        private final String intermediates;
        private final boolean annotateWithSource;
        private final boolean copyOntologyAnnotations;
        private final List<IRI> upperTerms;
        private final List<IRI> branchTerms;

        private Options(String individuals, String imports, String intermediates,
                boolean annotateWithSource, boolean copyOntologyAnnotations,
                List<IRI> upperTerms, List<IRI> branchTerms) {
            this.individuals = individuals;
            this.imports = imports;
            this.intermediates = intermediates;
            this.annotateWithSource = annotateWithSource;
            this.copyOntologyAnnotations = copyOntologyAnnotations;
            this.upperTerms = Collections.unmodifiableList(new ArrayList<IRI>(upperTerms));
            this.branchTerms = Collections.unmodifiableList(new ArrayList<IRI>(branchTerms));
        }

        /** ROBOT's own: individuals and imports included, all intermediates, nothing marked. */
        public static Options defaults() {
            return new Options("include", "include", "all", false, false,
                    Collections.<IRI>emptyList(), Collections.<IRI>emptyList());
        }

        private static String oneOf(String value, List<String> allowed, String option) {
            String given = value == null ? "" : value.trim().toLowerCase(java.util.Locale.ROOT);
            if (!allowed.contains(given)) {
                StringBuilder words = new StringBuilder();
                for (int i = 0; i < allowed.size(); i++) {
                    words.append(i == 0 ? "" : i == allowed.size() - 1 ? " or " : ", ")
                            .append(allowed.get(i));
                }
                throw new IllegalArgumentException("'" + value + "' is not what ROBOT's " + option
                        + " takes: " + words + ".");
            }
            return given;
        }

        /** {@code --individuals}: include, minimal, definitions or exclude (BOT, TOP, STAR). */
        public Options withIndividuals(String value) {
            return new Options(oneOf(value, INDIVIDUALS, "--individuals"), imports,
                    intermediates, annotateWithSource, copyOntologyAnnotations, upperTerms,
                    branchTerms);
        }

        /** {@code --imports}: include or exclude the source's own imports (BOT, TOP, STAR). */
        public Options withImports(String value) {
            return new Options(individuals, oneOf(value, IMPORTS, "--imports"), intermediates,
                    annotateWithSource, copyOntologyAnnotations, upperTerms, branchTerms);
        }

        /** {@code --intermediates}: all, minimal or none (MIREOT). */
        public Options withIntermediates(String value) {
            return new Options(individuals, imports,
                    oneOf(value, INTERMEDIATES, "--intermediates"), annotateWithSource,
                    copyOntologyAnnotations, upperTerms, branchTerms);
        }

        /** {@code --annotate-with-source}: each term marked with where it came from. */
        public Options annotatingWithSource(boolean mark) {
            return new Options(individuals, imports, intermediates, mark,
                    copyOntologyAnnotations, upperTerms, branchTerms);
        }

        /** {@code --copy-ontology-annotations}: the source's own header comes along. */
        public Options copyingOntologyAnnotations(boolean copy) {
            return new Options(individuals, imports, intermediates, annotateWithSource, copy,
                    upperTerms, branchTerms);
        }

        /** MIREOT's upper terms: the chain of parents stops at them. */
        public Options withUpperTerms(List<IRI> terms) {
            return new Options(individuals, imports, intermediates, annotateWithSource,
                    copyOntologyAnnotations, terms == null ? Collections.<IRI>emptyList() : terms,
                    branchTerms);
        }

        /** MIREOT's branches: each of these with everything under it. */
        public Options withBranchTerms(List<IRI> terms) {
            return new Options(individuals, imports, intermediates, annotateWithSource,
                    copyOntologyAnnotations, upperTerms,
                    terms == null ? Collections.<IRI>emptyList() : terms);
        }

        public String individuals() {
            return individuals;
        }

        public String imports() {
            return imports;
        }

        public String intermediates() {
            return intermediates;
        }

        public boolean annotatesWithSource() {
            return annotateWithSource;
        }

        public boolean copiesOntologyAnnotations() {
            return copyOntologyAnnotations;
        }

        public List<IRI> upperTerms() {
            return upperTerms;
        }

        public List<IRI> branchTerms() {
            return branchTerms;
        }

        /**
         * As ROBOT's ExtractOperation and MireotOperation take them. MIREOT reads its own
         * spelling of the mark, {@code annotate-with-sources} (ROBOT 1.9.8): both are given.
         */
        java.util.Map<String, String> forRobot() {
            java.util.Map<String, String> options = new java.util.HashMap<String, String>(
                    ExtractOperation.getDefaultOptions());
            options.put("individuals", individuals);
            options.put("imports", imports);
            options.put("intermediates", intermediates);
            options.put("annotate-with-source", String.valueOf(annotateWithSource));
            options.put("annotate-with-sources", String.valueOf(annotateWithSource));
            options.put("copy-ontology-annotations", String.valueOf(copyOntologyAnnotations));
            return options;
        }

        /**
         * What differs from ROBOT's own and the method takes, in words for a result; empty when
         * nothing does. ROBOT 1.9.8 takes the individuals for BOT, TOP and STAR; the source's
         * imports for those and subset; the terms between for those and MIREOT; upper terms and
         * branches for MIREOT; the mark and the header for every method (the header copied here
         * for MIREOT and subset, which ROBOT leaves without it).
         */
        public List<String> said(Method method) {
            boolean slme = method != null && method.isSlme();
            boolean mireot = method == Method.MIREOT;
            List<String> said = new ArrayList<String>();
            if (slme && !"include".equals(individuals)) {
                said.add("individuals: " + individuals);
            }
            if ((slme || method == Method.SUBSET) && !"include".equals(imports)) {
                said.add("the source's imports: " + imports);
            }
            if ((slme || mireot) && !"all".equals(intermediates)) {
                said.add("intermediates: " + intermediates);
            }
            if (annotateWithSource) {
                said.add("each term marked with its source");
            }
            if (copyOntologyAnnotations) {
                said.add("the source's ontology annotations copied");
            }
            if (mireot && !upperTerms.isEmpty()) {
                said.add("upper terms: " + upperTerms.size());
            }
            if (mireot && !branchTerms.isEmpty()) {
                said.add("branches: " + branchTerms.size());
            }
            return said;
        }
    }

    /** An extracted module, and what could not be extracted. */
    public static final class Result {
        private final OWLOntology module;
        private final List<IRI> missing;
        private final int requested;

        Result(OWLOntology module, List<IRI> missing, int requested) {
            this.module = module;
            this.missing = Collections.unmodifiableList(missing);
            this.requested = requested;
        }

        public OWLOntology getModule() {
            return module;
        }

        /**
         * Terms the source ontology does not contain.
         *
         * <p>The reason this class exists rather than a direct call to ROBOT. A term list is
         * maintained by hand against an ontology that keeps changing; when a class is obsoleted
         * the extraction simply returns a smaller module, and nothing about it looks wrong.
         */
        public List<IRI> getMissing() {
            return missing;
        }

        /** How many terms were asked for, including the missing ones. */
        public int getRequested() {
            return requested;
        }

        public int getAxiomCount() {
            return module.getAxiomCount();
        }

        @Override
        public String toString() {
            return getAxiomCount() + " axioms for " + (requested - missing.size()) + " of "
                    + requested + " terms";
        }
    }

    private TermExtract() {
    }

    /**
     * Extracts a module.
     *
     * @param source the ontology to take from, with its imports already loaded
     * @param terms what to take, normally from a {@link TermList}
     * @param method how much context to bring with them
     * @param moduleIri the IRI to give the module, or null for one derived from the source
     * @throws RobotException if ROBOT cannot do it, with the same failure
     *     shape as every other ROBOT operation here so one handler covers them all
     */
    public static Result run(OWLOntology source, List<IRI> terms, Method method, IRI moduleIri) {
        return run(source, terms, method, moduleIri, Options.defaults());
    }

    /** The same, with ROBOT extract's own options (1.155.0). */
    public static Result run(OWLOntology source, List<IRI> terms, Method method, IRI moduleIri,
            Options options) {
        if (options == null) {
            options = Options.defaults();
        }
        if (source == null) {
            throw new IllegalArgumentException("no source ontology to extract from");
        }
        if (terms == null || terms.isEmpty()) {
            throw new IllegalArgumentException("no terms to extract");
        }

        // Checked before extracting rather than inferred afterwards: a term missing from the
        // source produces a module that is simply smaller, with nothing to distinguish it from a
        // correct one.
        List<IRI> missing = new ArrayList<IRI>();
        Set<IRI> present = new LinkedHashSet<IRI>();
        for (IRI term : terms) {
            if (source.containsEntityInSignature(term, Imports.INCLUDED)) {
                present.add(term);
            } else {
                missing.add(term);
            }
        }
        if (present.isEmpty()) {
            throw new RobotException("None of the " + terms.size()
                    + " terms are in that ontology. Either it is not the one they came from, or "
                    + "its imports are not loaded.");
        }

        IRI iri = moduleIri != null ? moduleIri : moduleIriFor(source);
        // ROBOT's extract builds its locality extractor on the source's own manager, and that
        // leaves an anonymous copy of the source there - one per extraction, in Protégé's manager
        // when the source is open in Protégé (1.156.0, found by Task 15's trial extractions).
        // Whatever an extraction adds there, apart from the module, is taken out again.
        org.semanticweb.owlapi.model.OWLOntologyManager sourceManager =
                source.getOWLOntologyManager();
        Set<OWLOntology> held = new java.util.HashSet<OWLOntology>(sourceManager.getOntologies());
        OWLOntology module = null;
        try {
            if (method == Method.MIREOT) {
                java.util.Map<IRI, IRI> sources = new java.util.HashMap<IRI, IRI>();
                module = MireotOperation.getAncestors(source,
                        options.upperTerms().isEmpty() ? null
                                : new LinkedHashSet<IRI>(options.upperTerms()),
                        present, MireotOperation.getDefaultAnnotationProperties(),
                        options.forRobot(), sources);
                if (!options.branchTerms().isEmpty()) {
                    OWLOntology branches = MireotOperation.getDescendants(source,
                            new LinkedHashSet<IRI>(options.branchTerms()),
                            MireotOperation.getDefaultAnnotationProperties(), options.forRobot(),
                            sources);
                    module.getOWLOntologyManager().addAxioms(module, branches.getAxioms());
                }
                // MireotOperation takes no output IRI, so the module comes back carrying the
                // SOURCE ontology's identity. Saved and imported under that IRI it claims to be
                // the whole of the ontology it was cut from - the import IRI the catalog maps
                // then belongs to no ontology at all, so the import never resolves, and any tool
                // that loads both has two different ontologies under one name and keeps whichever
                // it saw first. Every other method takes the IRI as an argument; this one has to
                // be told afterwards.
                module.getOWLOntologyManager().applyChange(new SetOntologyID(module,
                        new OWLOntologyID(com.google.common.base.Optional.of(iri),
                                com.google.common.base.Optional.<IRI>absent())));
            } else if (method == Method.SUBSET) {
                module = ExtractOperation.extractSubset(source, present, iri, options.forRobot(),
                        new java.util.HashMap<IRI, IRI>(),
                        "exclude".equals(options.imports()) ? Imports.EXCLUDED
                                : Imports.INCLUDED);
            } else {
                module = ExtractOperation.extract(source, present, iri, moduleTypeOf(method),
                        options.forRobot());
            }
            if (options.copiesOntologyAnnotations()
                    && (method == Method.MIREOT || method == Method.SUBSET)) {
                // ROBOT 1.9.8 copies the source's header for BOT, TOP and STAR alone; asked for,
                // a MIREOT or subset module came without it (the 1.155.0 review's I6).
                for (org.semanticweb.owlapi.model.OWLAnnotation header : source.getAnnotations()) {
                    module.getOWLOntologyManager().applyChange(
                            new org.semanticweb.owlapi.model.AddOntologyAnnotation(module, header));
                }
            }
            module.getOWLOntologyManager().applyChanges(annotationPropertyLabels(source, module));
            return new Result(module, missing, terms.size());
        } catch (LinkageError incompatible) {
            throw new RobotException(
                    "Extract could not run against this Protege's OWL API. Protege 5.6 or newer "
                            + "is expected to work.", incompatible);
        } catch (Exception failed) {
            throw new RobotException(
                    "Extract failed: " + failed.getMessage(), failed);
        } finally {
            for (OWLOntology added : new ArrayList<OWLOntology>(sourceManager.getOntologies())) {
                if (added != module && !held.contains(added)) {
                    sourceManager.removeOntology(added);
                }
            }
        }
    }

    /**
     * The source's {@code rdfs:label} for each annotation property the module mentions and does
     * not name, so the module names it.
     *
     * <p>An extracted module declared the annotation properties its terms use and named none of
     * them. A tester's IAO import had 22 such declarations and no label, so Imported terms listed
     * 17 of its 80 rows by identifier - BFO_0000179, IAO_0000111 to IAO_0000119 and the rest -
     * where the guide promised names, and the quality report showed the IRI of IAO_0000115 with
     * Show labels ticked. Extraction keeps the annotations of the terms it brings; a property
     * used to annotate them is not one of those terms, so its own label stayed in the source.
     * The label only, from the source and its imports: what else it says is the source's.
     */
    static List<OWLOntologyChange> annotationPropertyLabels(OWLOntology source,
            OWLOntology module) {
        Set<OWLAxiom> labels = new LinkedHashSet<OWLAxiom>();
        for (OWLAnnotationProperty property : module.getAnnotationPropertiesInSignature()) {
            if (property.isBuiltIn() || hasLabel(module, property.getIRI())) {
                continue;
            }
            for (OWLOntology part : source.getImportsClosure()) {
                for (OWLAnnotationAssertionAxiom axiom
                        : part.getAnnotationAssertionAxioms(property.getIRI())) {
                    if (axiom.getProperty().isLabel()) {
                        labels.add(axiom);
                    }
                }
            }
        }
        List<OWLOntologyChange> changes = new ArrayList<OWLOntologyChange>();
        for (OWLAxiom label : labels) {
            changes.add(new AddAxiom(module, label));
        }
        return changes;
    }

    private static boolean hasLabel(OWLOntology ontology, IRI subject) {
        for (OWLAnnotationAssertionAxiom axiom : ontology.getAnnotationAssertionAxioms(subject)) {
            if (axiom.getProperty().isLabel()) {
                return true;
            }
        }
        return false;
    }

    private static ModuleType moduleTypeOf(Method method) {
        switch (method) {
            case BOT:
                return ModuleType.BOT;
            case TOP:
                return ModuleType.TOP;
            case STAR:
            default:
                return ModuleType.STAR;
        }
    }

    /**
     * An IRI for the module inside the importing project's own namespace.
     *
     * <p>ODK puts an import module under the <em>project's</em> IRI, not the source's:
     * {@code http://purl.obolibrary.org/obo/mwo/imports/iao_import.owl}, not something under
     * {@code obo/iao}. That is not decoration. The module is not IAO - it is a few dozen axioms
     * this project chose to copy - and publishing it under IAO's namespace claims otherwise, so a
     * tool that resolves it gets this project's fragment where it expected the real ontology.
     *
     * @param projectIri the importing ontology's own IRI, or null to fall back to the source's
     */
    public static IRI moduleIriIn(IRI projectIri, OWLOntology source) {
        return moduleIriIn(projectIri, source, shortNameOf(source));
    }

    /**
     * The same, for a module called {@code name} - see {@link #recognisableNameOf}. Without the
     * project's IRI the module goes under the source's, still called {@code name} (1.135.2
     * review): named after the source alone, an import statement named another module than the
     * file it was given.
     */
    public static IRI moduleIriIn(IRI projectIri, OWLOntology source, String name) {
        if (projectIri == null) {
            return moduleIriFor(source, name);
        }
        // The project's namespace, which is its IRI minus any .owl - not its parent. Cutting
        // at the last slash published the module one level up: for .../obo/mwo.owl it produced
        // .../obo/imports/iao_import.owl, in OBO's shared root, which belongs to no project and
        // which every ODK project extracting from IAO would mint identically. That is the exact
        // collision the javadoc above says this naming exists to prevent.
        String stem = de.fizkarlsruhe.ise.ontoboard.odk.ProjectIri.stemOf(projectIri.toString());
        if (stem == null) {
            return moduleIriFor(source, name);
        }
        return IRI.create(stem + "/imports/" + name + "_import.owl");
    }

    /** {@link #moduleIriFor(OWLOntology)}, the module called {@code name} when there is one. */
    private static IRI moduleIriFor(OWLOntology source, String name) {
        if (name == null || name.trim().isEmpty()) {
            return moduleIriFor(source);
        }
        String base = source.getOntologyID().getOntologyIRI().isPresent()
                ? source.getOntologyID().getOntologyIRI().get().toString()
                : "http://www.ontoboard.org/extract";
        String stem = de.fizkarlsruhe.ise.ontoboard.odk.ProjectIri.stemOf(base);
        return IRI.create((stem == null ? base : stem) + "/imports/" + name + "_import.owl");
    }

    /**
     * Why this module IRI will cause trouble later, or null when it is fine.
     *
     * <p>A module IRI is derived from the importing ontology's own IRI, so an ontology whose IRI
     * is a {@code file:} URL - which is what Protege gives an ontology created without one, and
     * what older versions of this plugin's own scaffold produced - yields a module IRI naming a
     * path on one machine. Everything works for the person who made it. The import statement and
     * the catalog entry both go into version control pointing at
     * {@code file:/C:/Users/someone/...}, and for everybody else the import does not resolve.
     *
     * <p>Found by running the whole thing against a real project, whose ontology IRI was exactly
     * that. Nothing failed; the module was simply unusable anywhere else.
     */
    public static String warningFor(IRI moduleIri) {
        if (moduleIri == null) {
            return null;
        }
        String iri = moduleIri.toString().toLowerCase(Locale.ROOT);
        if (iri.startsWith("http://") || iri.startsWith("https://")) {
            return null;
        }
        return "The module's IRI is " + moduleIri + ", which names a location on this machine "
                + "rather than a published address. The import statement and the catalog entry "
                + "will both contain it, so the import will resolve here and nowhere else. This "
                + "comes from the ontology's own IRI - give it an http IRI in the ontology header "
                + "and extract again.";
    }

    /**
     * The source's short name, for naming a module file.
     *
     * <p>Delegates to {@link DisplayLabels#shortNameOf}, which strips a single trailing {@code /}
     * or {@code #} before taking the last segment. This had its own last-slash cut without that,
     * and the result is not display text - it becomes a file name and part of a published module
     * IRI, so a source IRI ending in {@code /} produced a module called after the whole IRI.
     */
    public static String shortNameOf(OWLOntology source) {
        if (source == null) {
            return "extract";
        }
        if (!source.getOntologyID().getOntologyIRI().isPresent()) {
            String fromFile = nameOfDocument(source);
            return fromFile == null ? "extract" : fromFile;
        }
        // ProjectIri.nameOf strips a trailing / or # and then the .owl, which is what this did by
        // hand for the extension and not at all for the delimiters.
        String name = de.fizkarlsruhe.ise.ontoboard.odk.ProjectIri.nameOf(
                source.getOntologyID().getOntologyIRI().get().toString());
        return name == null || name.isEmpty() ? "extract" : name;
    }

    /** The annotation an ontology states the prefix it is to be known by with. */
    private static final String PREFERRED_PREFIX =
            "http://purl.org/vocab/vann/preferredNamespacePrefix";

    /**
     * A name for a new module from {@code source} that a reader recognises (1.135.2): the prefix
     * the ontology asks to be known by, {@code vann:preferredNamespacePrefix}; otherwise
     * {@link #shortNameOf} - unless that is two letters or fewer and the ontology's IRI is a
     * namespace, {@code https://w3id.org/pmd/co/}, when the part of the IRI before it comes first:
     * {@code pmdco}.
     *
     * <p>Found building an application ontology on PMDco: terms found in it went into
     * {@code co_import.owl}, and Find terms offered to "Add 1 term from co". An OBO id is short by
     * design and its IRI names a file, {@code .../obo/ro.owl}: it stays {@code ro}. A module the
     * project has keeps its name - see {@code ImportModules.nameFor}.
     */
    public static String recognisableNameOf(OWLOntology source) {
        String before = shortNameOf(source);
        if (source == null) {
            return before;
        }
        for (org.semanticweb.owlapi.model.OWLAnnotation annotation : source.getAnnotations()) {
            if (PREFERRED_PREFIX.equals(annotation.getProperty().getIRI().toString())
                    && annotation.getValue().asLiteral().isPresent()) {
                String prefix = asName(annotation.getValue().asLiteral().get().getLiteral());
                if (!prefix.isEmpty()) {
                    return prefix;
                }
            }
        }
        if (GENERIC_NAMES.contains(before) && source.getOntologyID().getOntologyIRI().isPresent()) {
            // NFDIcore is https://nfdi.fiz-karlsruhe.de/ontology, and its module was listed as
            // "ontology" (1.160.0, M12): a one-word title names it, else the part of the IRI
            // before, else the host's first label.
            String titled = oneWordTitleOf(source);
            if (titled != null) {
                return titled;
            }
            String named = nameAroundGeneric(source.getOntologyID().getOntologyIRI().get()
                    .toString());
            if (named != null) {
                return named;
            }
        }
        if (before.length() <= 2 && source.getOntologyID().getOntologyIRI().isPresent()) {
            String iri = source.getOntologyID().getOntologyIRI().get().toString();
            if (iri.endsWith("/") || iri.endsWith("#")) {
                // https://w3id.org/pmd/co -> "https:", "", "w3id.org", "pmd", "co": a part before
                // the name that is not the host.
                String[] parts = iri.substring(0, iri.length() - 1).split("/");
                String parent = parts.length >= 5 ? asName(parts[parts.length - 2]) : "";
                if (!parent.isEmpty()) {
                    return parent + asName(before);
                }
            }
        }
        return before;
    }

    /** Last parts of an IRI that say nothing of the ontology (1.160.0, M12). */
    private static final java.util.Set<String> GENERIC_NAMES = new java.util.HashSet<String>(
            java.util.Arrays.asList("ontology", "onto", "core", "schema", "vocab", "vocabulary"));

    /** The title properties an ontology names itself with, in the order they are asked. */
    private static final List<String> TITLES = java.util.Arrays.asList(
            "http://purl.org/dc/terms/title", "http://purl.org/dc/elements/1.1/title",
            "http://www.w3.org/2000/01/rdf-schema#label");

    /** The ontology's title as a name when it is one word of three letters or more, else null. */
    private static String oneWordTitleOf(OWLOntology source) {
        for (String property : TITLES) {
            for (org.semanticweb.owlapi.model.OWLAnnotation annotation : source.getAnnotations()) {
                if (!property.equals(annotation.getProperty().getIRI().toString())
                        || !annotation.getValue().asLiteral().isPresent()) {
                    continue;
                }
                String title = annotation.getValue().asLiteral().get().getLiteral().trim();
                if (title.isEmpty() || title.matches(".*\\s.*")) {
                    continue;
                }
                String name = asName(title);
                if (name.length() > 2 && !GENERIC_NAMES.contains(name)) {
                    return name;
                }
            }
        }
        return null;
    }

    /**
     * For an IRI whose last part is generic: the nearest part of its path before it that is not,
     * {@code https://example.org/materials/ontology} gives {@code materials}; with none, the
     * host's first label, {@code https://nfdi.fiz-karlsruhe.de/ontology} gives {@code nfdi}.
     */
    private static String nameAroundGeneric(String iri) {
        String trimmed = iri.endsWith("/") || iri.endsWith("#")
                ? iri.substring(0, iri.length() - 1) : iri;
        String[] parts = trimmed.split("/");
        // "https:", "", the host, then the path: the last part is the generic one.
        for (int at = parts.length - 2; at >= 3; at--) {
            String name = asName(parts[at]);
            if (name.length() > 2 && !GENERIC_NAMES.contains(name)) {
                return name;
            }
        }
        if (parts.length < 3) {
            return null;
        }
        String[] labels = parts[2].split("\\.");
        for (String label : labels) {
            String name = asName(label);
            if (!name.isEmpty() && !"www".equals(name)) {
                return name;
            }
        }
        return null;
    }

    /** Text as a module name: lower case, letters, digits, - and _ only. */
    private static String asName(String text) {
        return text.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "_")
                .replaceAll("^_+|_+$", "");
    }

    /**
     * For a source with no ontology IRI, the name of the file it was read from, as a name ODK
     * accepts: {@code bfo-specific-dependence-and-inherence.owl} gives
     * {@code bfo_specific_dependence_and_inherence}. Null when it was not read from a file.
     *
     * <p>Every such source used to be called {@code extract}. Two of them - two patterns from the
     * library whose files carry no ontology IRI, imported one after the other - then shared
     * {@code imports/extract_import.owl} and its term list, and the second silently replaced the
     * first.
     */
    static String nameOfDocument(OWLOntology source) {
        try {
            IRI document = source.getOWLOntologyManager().getOntologyDocumentIRI(source);
            String path = document == null ? null : document.toURI().getPath();
            if (path == null || path.isEmpty()) {
                return null;
            }
            String file = path.substring(path.lastIndexOf('/') + 1);
            int dot = file.lastIndexOf('.');
            String stem = (dot > 0 ? file.substring(0, dot) : file).toLowerCase(Locale.ROOT)
                    .replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
            return stem.isEmpty() ? null : stem;
        } catch (RuntimeException noDocument) {
            return null;
        }
    }

    /**
     * An IRI for the module, derived from the source.
     *
     * <p>ODK names these {@code .../imports/<name>_import.owl} and so does this, because a module
     * with the same IRI as the ontology it came from is a trap: loading both puts two different
     * ontologies under one name and OWL API takes whichever it saw first.
     */
    static IRI moduleIriFor(OWLOntology source) {
        String base = source.getOntologyID().getOntologyIRI().isPresent()
                ? source.getOntologyID().getOntologyIRI().get().toString()
                : "http://www.ontoboard.org/extract";
        String name = base;
        int lastSlash = name.lastIndexOf('/');
        if (lastSlash >= 0 && lastSlash < name.length() - 1) {
            name = name.substring(lastSlash + 1);
        }
        if (name.toLowerCase().endsWith(".owl")) {
            name = name.substring(0, name.length() - ".owl".length());
        }
        if (!source.getOntologyID().getOntologyIRI().isPresent()) {
            name = shortNameOf(source);
        }
        if (name.isEmpty()) {
            name = "extract";
        }
        // ProjectIri.stemOf, not a cut at the last slash. This is the fallback moduleIriIn
        // delegates to on both of its null paths, so fixing moduleIriIn alone left the defect one
        // branch deeper: a source of .../obo/iao.owl minted .../obo/imports/iao_import.owl, the
        // OBO shared root that this class's own comments say must never be minted.
        String stem = de.fizkarlsruhe.ise.ontoboard.odk.ProjectIri.stemOf(base);
        if (stem == null) {
            stem = base;
        }
        return IRI.create(stem + "/imports/" + name + "_import.owl");
    }
}
