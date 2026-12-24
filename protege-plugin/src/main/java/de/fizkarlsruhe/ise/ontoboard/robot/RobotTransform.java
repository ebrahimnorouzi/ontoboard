package de.fizkarlsruhe.ise.ontoboard.robot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.obolibrary.robot.IOHelper;
import org.obolibrary.robot.MaterializeOperation;
import org.obolibrary.robot.MergeOperation;
import org.obolibrary.robot.ReasonOperation;
import org.obolibrary.robot.ReduceOperation;
import org.obolibrary.robot.RelaxOperation;
import org.obolibrary.robot.RepairOperation;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.AddAxiom;
import org.semanticweb.owlapi.model.AddImport;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLImportsDeclaration;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.model.RemoveAxiom;
import org.semanticweb.owlapi.model.RemoveImport;
import org.semanticweb.owlapi.model.parameters.Imports;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;
import org.semanticweb.owlapi.reasoner.structural.StructuralReasonerFactory;

/**
 * ROBOT's ontology-modifying operations, made safe to run inside Protege.
 *
 * <p>Every one of these mutates the ontology <em>in place</em>: {@code RelaxOperation.relax} takes
 * an {@code OWLOntology} and returns void. Calling them on Protege's live ontology would rewrite
 * it behind the model manager's back - no change events, so the class hierarchy and every open view
 * would still be showing the old axioms, and <b>no undo</b>. A user who ran relax on a large
 * ontology and disliked the result would have no way back short of reloading and losing everything
 * else they had done.
 *
 * <p>So each operation runs on a throwaway copy and the difference is returned as
 * {@link OWLOntologyChange} objects for the caller to apply through {@code OWLModelManager}. That
 * costs one copy of the axiom set and buys correct events, correct views, and one undo that
 * reverses the whole operation.
 *
 * <p>Pure OWL API and robot-core; no Protege types and no Swing, so the diffing - the part that
 * would silently corrupt an ontology if it were wrong - is unit-testable.
 */
public final class RobotTransform {

    /** The operations offered, and what each one actually does to an ontology. */
    public enum Kind {
        /**
         * {@code robot relax}: rewrites equivalence axioms into subclass axioms.
         *
         * <p>An OBO ontology defines a term with an equivalent-class expression, which most
         * consumers cannot use. Relax adds the weaker subclass form alongside, so a simple tool
         * still sees the hierarchy. Nothing is lost - it only adds.
         */
        RELAX("Relax",
                "Rewrites equivalent-class definitions into the weaker subclass form, adding "
                        + "them alongside the originals. OBO release pipelines do this so that "
                        + "consumers which cannot handle equivalence still see the hierarchy. It "
                        + "only adds axioms; nothing is removed.",
                false),

        /**
         * {@code robot materialize}: writes down the existential relations the reasoner infers.
         *
         * <p>Different from {@code reason}, which asserts inferred <em>subclass</em> axioms.
         * Materialize asserts inferred relations - that every pizza with a mozzarella topping
         * <em>has topping</em> some cheese topping - which a plain reasoner leaves implicit and
         * which most downstream consumers cannot compute for themselves.
         */
        MATERIALIZE("Materialize relations",
                "Asserts the existential relations the reasoner infers, over every object property "
                        + "in the ontology. Where 'Reason' writes down inferred subclass axioms, "
                        + "this writes down inferred relations - so a consumer that cannot reason "
                        + "still sees them.\n\nIt uses an expression-materializing reasoner over "
                        + "the reasoner you choose, so it costs more than the others and grows the "
                        + "ontology. Release pipelines run it; an editing session usually should "
                        + "not.",
                true),

        /**
         * {@code robot reason}: writes down what the reasoner works out.
         *
         * <p>The operation an OBO release is built on, and the one people mean by "classify".
         */
        REASON("Reason",
                "Runs the reasoner and writes its conclusions into the ontology as ordinary "
                        + "subclass axioms, so a consumer who never runs a reasoner still sees the "
                        + "full hierarchy. This is what 'make reason' does and what turns an edit "
                        + "file into a release - with the same two options ODK's Makefile "
                        + "passes, so what you see here is what the build will write. It only adds "
                        + "- but it adds what the reasoner "
                        + "believes, so an ontology with a modelling mistake gets the mistake "
                        + "written down as fact. Look at the result before applying it.",
                true),

        /**
         * {@code robot reduce}: removes subclass axioms a reasoner can already infer.
         *
         * <p>The only one here that removes axioms, which is why the result is worth reviewing
         * before it is applied.
         */
        REDUCE("Reduce",
                "Removes redundant subclass axioms - the ones a reasoner can already derive from "
                        + "the others. It makes the asserted hierarchy smaller without changing "
                        + "what the ontology entails. This is the only operation here that "
                        + "removes axioms, so read the result before applying it.",
                true),

        /**
         * {@code robot repair}: fixes annotation assertions that point at the wrong thing.
         */
        REPAIR("Repair",
                "Fixes annotation assertions whose subject is a term that has been merged into "
                        + "another, following the replacement so the annotation lands on the term "
                        + "that survived. Useful after importing from an ontology that has "
                        + "obsoleted terms.",
                false),

        /**
         * {@code robot merge}: brings every imported axiom into the ontology itself.
         *
         * <p>A large and irreversible-feeling change even though undo covers it, so it is
         * described as such.
         */
        MERGE_IMPORTS("Merge imports",
                "Copies every axiom from the imported ontologies into this one and drops the "
                        + "import statements, producing a single self-contained file. This is "
                        + "what a release build does. It can add tens of thousands of axioms, so "
                        + "the result is usually saved as a release artefact rather than kept in "
                        + "the edit file.",
                false);

        private final String label;
        private final String help;
        private final boolean needsReasoner;

        Kind(String label, String help, boolean needsReasoner) {
            this.label = label;
            this.help = help;
            this.needsReasoner = needsReasoner;
        }

        public String getLabel() {
            return label;
        }

        /** A sentence for the parameter dialog's "?", explaining what it does to the ontology. */
        public String getHelp() {
            return help;
        }

        public boolean needsReasoner() {
            return needsReasoner;
        }
    }

    /** What an operation would do, without having done it. */
    /**
     * The two options ODK's Makefile passes when it reasons, and their values.
     *
     * <p>Said here once, because the preview in this plugin and the build that produces the
     * release have to be the same question (a test holds ODK's Makefile to them; the Makefile
     * OntoBoard wrote up to 1.135 took them from here). Until 1.49.0 they were not the same:
     * this called {@code ReasonOperation.reason(ontology,
     * factory)}, ROBOT's bare defaults, while the Makefile passed both of these. On pizza v2 the
     * preview therefore showed seven new axioms where {@code make reason} writes two - the other
     * five being {@code SubClassOf owl:Thing} tautologies the build drops. A curator reviewing
     * inferences before a release was reading five lines that were never going to ship.
     *
     * <p>{@code equivalent-classes-allowed=asserted-only}: ROBOT defaults to allowing a reasoner to
     * conclude that two <em>named</em> classes are equivalent, which is almost always a modelling
     * mistake rather than a discovery. {@code exclude-tautologies=structural}: drops what is true of
     * any ontology whatsoever. Real ODK passes both.
     */
    public static final String OPTION_EQUIVALENT_CLASSES_ALLOWED = "equivalent-classes-allowed";

    /** @see #OPTION_EQUIVALENT_CLASSES_ALLOWED */
    public static final String EQUIVALENT_CLASSES_ALLOWED = "asserted-only";

    /** @see #OPTION_EQUIVALENT_CLASSES_ALLOWED */
    public static final String OPTION_EXCLUDE_TAUTOLOGIES = "exclude-tautologies";

    /** @see #OPTION_EQUIVALENT_CLASSES_ALLOWED */
    public static final String EXCLUDE_TAUTOLOGIES = "structural";

    /**
     * ROBOT's own reason defaults with the two ODK's build overrides.
     *
     * @see #OPTION_EQUIVALENT_CLASSES_ALLOWED
     */
    public static Map<String, String> reasonOptions() {
        Map<String, String> options =
                new LinkedHashMap<String, String>(ReasonOperation.getDefaultOptions());
        options.put(OPTION_EQUIVALENT_CLASSES_ALLOWED, EQUIVALENT_CLASSES_ALLOWED);
        options.put(OPTION_EXCLUDE_TAUTOLOGIES, EXCLUDE_TAUTOLOGIES);
        return options;
    }

    public static final class Diff {
        private final List<OWLOntologyChange> changes;
        private final int added;
        private final int removed;
        private final int importsDropped;

        Diff(List<OWLOntologyChange> changes, int added, int removed, int importsDropped) {
            this.changes = Collections.unmodifiableList(changes);
            this.added = added;
            this.removed = removed;
            this.importsDropped = importsDropped;
        }

        /** Apply through {@code OWLModelManager}; never straight into the ontology. */
        public List<OWLOntologyChange> getChanges() {
            return changes;
        }

        public int getAdded() {
            return added;
        }

        public int getRemoved() {
            return removed;
        }

        /**
         * How many import statements would be dropped.
         *
         * <p>Counted apart from the axioms because it is a different kind of change with a
         * different consequence: an ontology that no longer imports anything is self-contained,
         * and saving the edit file in that state loses the import structure the project is
         * maintained in.
         */
        public int getImportsDropped() {
            return importsDropped;
        }

        public boolean isEmpty() {
            return changes.isEmpty();
        }

        @Override
        public String toString() {
            return "+" + added + " / -" + removed
                    + (importsDropped == 0 ? "" : " / -" + importsDropped + " imports");
        }
    }

    private RobotTransform() {
    }

    /**
     * What {@code kind} would change, as changes to apply.
     *
     * @param reasonerFactory needed by {@link Kind#REDUCE}; null falls back to OWL API's
     *     structural reasoner, which computes told subsumptions and is enough to find the
     *     obviously redundant axioms
     * @throws RobotException if ROBOT cannot run here, with the same
     *     contract as the report so a caller handles one failure shape
     */
    public static Diff preview(OWLOntology ontology, Kind kind,
            OWLReasonerFactory reasonerFactory) {
        if (ontology == null) {
            throw new IllegalArgumentException("no ontology to transform");
        }
        if (kind == Kind.MERGE_IMPORTS) {
            // Every axiom merge brings across comes from getAxioms(Imports.INCLUDED), and OWL API
            // builds that closure by skipping declarations whose ontology is not in the manager -
            // silently, because an unresolved import is a normal state for an ontology to be in.
            // Dropping such a declaration afterwards would delete the only record that the import
            // ever existed while merging nothing in its place: the result is smaller than the
            // input, is reported as "0 axioms added, 1 import statements dropped", and is
            // described to the user as self-contained. Saving that loses the import for good.
            // The state is not exotic - it is what a freshly cloned ODK project looks like before
            // make has built its import modules, which this plugin can produce itself from
            // Project > Open from GitHub.
            List<String> unresolved = unresolvedImportsOf(ontology);
            if (!unresolved.isEmpty()) {
                throw new RobotException("Merge cannot run: " + unresolved.size()
                        + (unresolved.size() == 1 ? " import is" : " imports are")
                        + " declared but not loaded, so their axioms are not here to merge - "
                        + unresolved
                        + ". Merging now would delete the import statements without bringing "
                        + "anything in. Resolve them first - for an ODK project that usually "
                        + "means running make imports, or fixing catalog-v001.xml - and try "
                        + "again.");
            }
        }
        Set<OWLAxiom> before = new HashSet<OWLAxiom>(ontology.getAxioms());
        OWLOntology copy;
        try {
            copy = copyOf(ontology, kind == Kind.MERGE_IMPORTS);
        } catch (OWLOntologyCreationException cannotCopy) {
            throw new RobotException(
                    "Could not copy the ontology to preview the change: "
                            + cannotCopy.getMessage(), cannotCopy);
        }
        try {
            run(copy, kind, reasonerFactory);
        } catch (LinkageError incompatible) {
            throw new RobotException(
                    kind.getLabel() + " could not run against this Protege's OWL API. Protege 5.6 "
                            + "or newer is expected to work.", incompatible);
        } catch (RuntimeException failed) {
            String why = whyItFailed(ontology, copy, failed, reasonerFactory);
            throw new RobotException(isAboutTheModel(failed) ? why
                    : kind.getLabel() + " failed: " + why, failed);
        } catch (Exception failed) {
            String why = whyItFailed(ontology, copy, failed, reasonerFactory);
            throw new RobotException(isAboutTheModel(failed) ? why
                    : kind.getLabel() + " failed: " + why, failed);
        }

        // getAxioms(), not INCLUDED: the shadow import holds the closure, and a change aimed at
        // an axiom that lives in an import would apply to nothing.
        Set<OWLAxiom> after = new HashSet<OWLAxiom>(copy.getAxioms());
        List<OWLOntologyChange> changes = new ArrayList<OWLOntologyChange>();
        int added = 0;
        int removed = 0;
        for (OWLAxiom axiom : after) {
            if (!before.contains(axiom)) {
                changes.add(new AddAxiom(ontology, axiom));
                added++;
            }
        }
        for (OWLAxiom axiom : before) {
            if (!after.contains(axiom)) {
                changes.add(new RemoveAxiom(ontology, axiom));
                removed++;
            }
        }

        // An import declaration is not an axiom, so the diff above cannot see it. Merge is
        // defined as producing a single self-contained ontology: leaving the imports in place
        // after copying their axioms in would give a file that both contains the imported
        // axioms and re-imports them, which is not what "merge" means anywhere else and not
        // what the description of the operation promises.
        int importsDropped = 0;
        if (kind == Kind.MERGE_IMPORTS) {
            for (OWLImportsDeclaration declaration : ontology.getImportsDeclarations()) {
                changes.add(new RemoveImport(ontology, declaration));
                importsDropped++;
            }
        }
        return new Diff(changes, added, removed, importsDropped);
    }

    private static void run(OWLOntology copy, Kind kind, OWLReasonerFactory reasonerFactory)
            throws Exception {
        switch (kind) {
            case RELAX:
                RelaxOperation.relax(copy);
                return;
            case REASON:
                ReasonOperation.reason(copy, reasonerFactory == null
                        ? new StructuralReasonerFactory() : reasonerFactory, reasonOptions());
                return;
            case REDUCE:
                ReduceOperation.reduce(copy, reasonerFactory == null
                        ? new StructuralReasonerFactory() : reasonerFactory);
                return;
            case REPAIR:
                RepairOperation.repair(copy, new IOHelper());
                return;
            case MATERIALIZE:
                // Every object property in the signature, not an empty set: ROBOT's CLI selects
                // properties with --term, and handing the operation nothing selects nothing, which
                // would report "no change" on an ontology it could have said plenty about.
                MaterializeOperation.materialize(copy, reasonerFactory == null
                                ? new StructuralReasonerFactory() : reasonerFactory,
                        new java.util.HashSet<org.semanticweb.owlapi.model.OWLObjectProperty>(
                                copy.getObjectPropertiesInSignature(
                                        org.semanticweb.owlapi.model.parameters.Imports.INCLUDED)),
                        MaterializeOperation.getDefaultOptions());
                return;
            case MERGE_IMPORTS:
            default:
                // merge returns the merged ontology rather than mutating, so the axioms are moved
                // across explicitly to keep one diffing path for every operation.
                OWLOntology merged = MergeOperation.merge(copy);
                Set<OWLAxiom> mergedAxioms = new HashSet<OWLAxiom>(merged.getAxioms());
                copy.getOWLOntologyManager().addAxioms(copy, mergedAxioms);
        }
    }

    /** Imports the ontology declares but the manager never loaded, as readable IRIs. */
    static List<String> unresolvedImportsOf(OWLOntology ontology) {
        List<String> unresolved = new ArrayList<String>();
        OWLOntologyManager manager = ontology.getOWLOntologyManager();
        for (OWLImportsDeclaration declaration : ontology.getImportsDeclarations()) {
            if (manager.getImportedOntology(declaration) == null) {
                unresolved.add(declaration.getIRI().toString());
            }
        }
        return unresolved;
    }

    /**
     * What to say when an operation failed. ROBOT's {@code IncoherentTBoxException} has no message,
     * so a reasoner that found a class that can have no members said "Reason failed: null" - a
     * dead end found by a tester, one step before a release. The classes are named instead, by
     * label, from the copy the operation ran on.
     */
    /**
     * Whether a failure is something the reasoner found in the ontology - a class or property that
     * can have no members, an inconsistency - rather than the operation going wrong. Its message is
     * then a whole sentence for the user, and "could not finish" would be untrue: it finished.
     */
    public static boolean isAboutTheModel(Throwable failed) {
        for (Throwable at = failed; at != null; at = at.getCause()) {
            if (at instanceof org.obolibrary.robot.exceptions.IncoherentTBoxException
                    || at instanceof org.obolibrary.robot.exceptions.IncoherentRBoxException
                    || at instanceof org.obolibrary.robot.exceptions.InconsistentOntologyException) {
                return true;
            }
        }
        return false;
    }

    /**
     * How to take out what a failed reasoning step found, said once. Never Undo alone (1.135.1,
     * Windows study rehearsal): Undo takes back the last change, and a tester whose wrong relation
     * was not the last one pressed it six times, losing their latest work each time.
     */
    public static final String TAKE_IT_OUT = " right-click it on the board and choose Delete axiom"
            + " from ontology… to take it out; Edit > Undo takes back only the last change.";

    /** The same, after "Take out the one that is wrong". */
    private static final String WHICH_ONE = " right-click it on the board and choose Delete axiom"
            + " from ontology…; Edit > Undo takes back only the last change.";

    /** How long a failed build looks for what makes a class empty before it says less. */
    static final long CAUSES_MILLIS = 4_000;

    static String whyItFailed(OWLOntology ontology, OWLOntology copy, Exception failed,
            org.semanticweb.owlapi.reasoner.OWLReasonerFactory reasonerFactory) {
        String usual = " A relation or parent added to it is the usual cause:" + TAKE_IT_OUT;
        if (failed instanceof org.obolibrary.robot.exceptions.InconsistentOntologyException) {
            return "The ontology is inconsistent: an individual belongs to a class that can have"
                    + " no members. A type or relation added to it is the usual cause:"
                    + TAKE_IT_OUT;
        }
        if (failed instanceof org.obolibrary.robot.exceptions.IncoherentTBoxException
                && reasonerFactory != null && copy != null) {
            java.util.Map<String, org.semanticweb.owlapi.model.OWLClass> byName =
                    new java.util.TreeMap<String, org.semanticweb.owlapi.model.OWLClass>(
                            String.CASE_INSENSITIVE_ORDER);
            org.semanticweb.owlapi.reasoner.OWLReasoner reasoner = null;
            try {
                reasoner = reasonerFactory.createReasoner(copy);
                for (org.semanticweb.owlapi.model.OWLClass unsatisfiable
                        : reasoner.getUnsatisfiableClasses().getEntitiesMinusBottom()) {
                    byName.put(de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels.forEntity(ontology,
                            unsatisfiable), unsatisfiable);
                }
            } catch (RuntimeException cannotTell) {
                byName.clear();
            } finally {
                disposeOf(reasoner);
            }
            List<String> names = new ArrayList<String>(byName.keySet());
            if (names.size() > 5) {
                int more = names.size() - 4;
                names = new ArrayList<String>(names.subList(0, 4));
                names.add(more + " more");
            }
            String said = names.isEmpty() ? "A class can have no members."
                    : names.size() == 1 ? names.get(0) + " can have no members."
                    : "These classes can have no members: " + String.join(", ", names) + ".";
            String cause;
            try {
                cause = causeOf(ontology, copy, byName, reasonerFactory,
                        de.fizkarlsruhe.ise.ontoboard.AddedSinceSave.of(ontology));
            } catch (RuntimeException cannotTell) {
                // A failure while the cause is sought costs the cause, not the diagnosis (1.135.1
                // review): it escaped from preview's own failure handling, and the build said the
                // reasoner could not finish about a class it had found empty.
                cause = null;
            }
            if (cause == null && names.size() > 1) {
                return said + " A relation or parent added to one of them is the usual cause:"
                        + TAKE_IT_OUT;
            }
            return said + (cause != null ? cause : usual);
        }
        if (failed instanceof org.obolibrary.robot.exceptions.IncoherentRBoxException) {
            return "An object property can have no members. A property axiom added to it is the"
                    + " usual cause:" + TAKE_IT_OUT;
        }
        return failed.getMessage() != null ? failed.getMessage()
                : failed.getClass().getSimpleName();
    }

    /**
     * What makes an empty class empty, in the board's words, and how to take it out; null when
     * that cannot be told. The first class, by name, with a cause among its own parents or arrows
     * is the one explained - one of them, taken out, gives it members again; its subclasses are
     * empty because it is. What is named is the project's own part of a justification of its
     * emptiness (1.159.0, N4): only its parents were named, so the build never named the axiom
     * that had emptied it - another class's parent, where two classes are disjoint.
     */
    static String causeOf(OWLOntology ontology, OWLOntology copy,
            java.util.Map<String, org.semanticweb.owlapi.model.OWLClass> empty,
            org.semanticweb.owlapi.reasoner.OWLReasonerFactory reasonerFactory) {
        return causeOf(ontology, copy, empty, reasonerFactory,
                Collections.<OWLAxiom>emptySet());
    }

    /**
     * {@link #causeOf}, naming first what of the cause was added since the last save (1.160.0,
     * M3): the change made a moment before is the likeliest slip. {@code addedSinceSave} as
     * {@link de.fizkarlsruhe.ise.ontoboard.AddedSinceSave#of} gives it, axioms matched without
     * their annotations.
     */
    static String causeOf(OWLOntology ontology, OWLOntology copy,
            java.util.Map<String, org.semanticweb.owlapi.model.OWLClass> empty,
            org.semanticweb.owlapi.reasoner.OWLReasonerFactory reasonerFactory,
            Set<? extends OWLAxiom> addedSinceSave) {
        return causeOf(ontology, copy, empty, reasonerFactory, addedSinceSave,
                System.nanoTime() + CAUSES_MILLIS * 1_000_000L);
    }

    /** {@link #causeOf}, looking until {@code deadline}, a {@link System#nanoTime} reading. */
    static String causeOf(OWLOntology ontology, OWLOntology copy,
            java.util.Map<String, org.semanticweb.owlapi.model.OWLClass> empty,
            org.semanticweb.owlapi.reasoner.OWLReasonerFactory reasonerFactory, long deadline) {
        return causeOf(ontology, copy, empty, reasonerFactory, Collections.<OWLAxiom>emptySet(),
                deadline);
    }

    /** {@link #causeOf} with what was added since the last save, looking until {@code deadline}. */
    static String causeOf(OWLOntology ontology, OWLOntology copy,
            java.util.Map<String, org.semanticweb.owlapi.model.OWLClass> empty,
            org.semanticweb.owlapi.reasoner.OWLReasonerFactory reasonerFactory,
            Set<? extends OWLAxiom> addedSinceSave, long deadline) {
        Set<OWLAxiom> added = new HashSet<OWLAxiom>();
        for (OWLAxiom axiom : addedSinceSave) {
            added.add(axiom.getAxiomWithoutAnnotations());
        }
        java.util.Set<org.semanticweb.owlapi.model.OWLClass> all =
                new HashSet<org.semanticweb.owlapi.model.OWLClass>(empty.values());
        for (java.util.Map.Entry<String, org.semanticweb.owlapi.model.OWLClass> named
                : empty.entrySet()) {
            List<OWLAxiom> found = causes(copy, named.getValue(), all, reasonerFactory, deadline);
            if (found == null) {
                // The deadline came before every one was tried. What was found may be one cause
                // of several, and named alone it is the one people take out: a correct parent, as
                // often as not (1.135.1 review).
                return null;
            }
            if (found.isEmpty()) {
                continue;
            }
            List<OWLAxiom> why = justificationOf(copy, named.getValue(), reasonerFactory, deadline);
            if (why == null) {
                // Cut short, or none found: an axiom kept only because the search stopped is not
                // part of the reason, as one cause of several is not the cause.
                return null;
            }
            // Only the project's own axioms: one an import holds cannot be taken out here.
            List<String[]> said = new ArrayList<String[]>();
            for (OWLAxiom axiom : why) {
                if (!copy.containsAxiom(axiom, Imports.EXCLUDED,
                        org.semanticweb.owlapi.model.parameters.AxiomAnnotations
                                .CONSIDER_AXIOM_ANNOTATIONS)) {
                    continue;
                }
                String words = inBoardWords(ontology, axiom);
                if (words == null || words.isEmpty()) {
                    return null;
                }
                said.add(new String[] {
                    added.contains(axiom.getAxiomWithoutAnnotations()) ? "0" : "1",
                    String.valueOf(placeOf(axiom, named.getValue())), words});
            }
            if (said.isEmpty()) {
                // Every own cause is in every justification; none here means the answers
                // disagree, and no cause is better than a wrong one.
                return null;
            }
            // What was added since the last save first (1.160.0, M3); then the class's own parents
            // and sameness, then other parents and arrows, then the rest, each in the order of its
            // words: fixed, so the same ontology reads the same.
            java.util.Collections.sort(said, (a, b) -> {
                int byNew = a[0].compareTo(b[0]);
                if (byNew != 0) {
                    return byNew;
                }
                int byPlace = a[1].compareTo(b[1]);
                if (byPlace != 0) {
                    return byPlace;
                }
                int byWords = String.CASE_INSENSITIVE_ORDER.compare(a[2], b[2]);
                return byWords != 0 ? byWords : a[2].compareTo(b[2]);
            });
            List<String> causes = new ArrayList<String>();
            List<String> newOnes = new ArrayList<String>();
            List<String> others = new ArrayList<String>();
            boolean arrows = true;
            for (String[] one : said) {
                causes.add(one[2]);
                ("0".equals(one[0]) ? newOnes : others).add(one[2]);
                arrows &= one[2].startsWith("the arrow");
            }
            String which = empty.size() == 1 ? "it" : named.getKey();
            if (causes.size() == 1) {
                return " What makes " + which + " so: " + causes.get(0) + ". Right-click that "
                        + (arrows ? "arrow" : "line") + " on the board and choose Delete axiom from"
                        + " ontology… to take it out; Edit > Undo takes back only the last"
                        + " change.";
            }
            if (!newOnes.isEmpty() && !others.isEmpty()) {
                // Only when it tells something apart: all of it new, or none, says nothing.
                String howMany = newOnes.size() == 1 ? "" : newOnes.size() == 2 ? " both" : " all";
                return " What makes " + which + " so: " + String.join("; ", newOnes) + ","
                        + howMany + " added since your last save, together with "
                        + String.join("; ", others) + ". Take out the one that is wrong:"
                        + WHICH_ONE;
            }
            return " What makes " + which + " so, together: " + String.join("; ", causes)
                    + ". Take out the one that is wrong:" + WHICH_ONE;
        }
        return null;
    }

    /**
     * The class's own parents and arrows without which it can have members, each tried alone on
     * the throwaway copy; null when the deadline came before all of them were tried. A parent that
     * is empty itself is left out: what makes it empty is that class's own cause. So is an arrow to
     * a class that is empty itself, unless taking it out gives that class members too (1.135.1
     * review): egg boiling, which has specified input some raw egg, is empty because raw egg is,
     * and the build told people to delete that correct arrow.
     *
     * <p>A failure while trying one is thrown, not passed over: passed over, the others were named
     * as if they were all. The caller then names no cause.
     */
    static List<OWLAxiom> causes(OWLOntology copy, org.semanticweb.owlapi.model.OWLClass cls,
            java.util.Set<org.semanticweb.owlapi.model.OWLClass> empty,
            org.semanticweb.owlapi.reasoner.OWLReasonerFactory reasonerFactory, long deadline) {
        List<OWLAxiom> found = new ArrayList<OWLAxiom>();
        OWLOntologyManager manager = copy.getOWLOntologyManager();
        for (org.semanticweb.owlapi.model.OWLSubClassOfAxiom axiom
                : copy.getSubClassAxiomsForSubClass(cls)) {
            org.semanticweb.owlapi.model.OWLClassExpression above = axiom.getSuperClass();
            if (!above.isAnonymous() && empty.contains(above.asOWLClass())) {
                continue;
            }
            if (System.nanoTime() > deadline) {
                return null;
            }
            org.semanticweb.owlapi.model.OWLClass emptyFiller = null;
            if (above instanceof org.semanticweb.owlapi.model.OWLObjectSomeValuesFrom) {
                org.semanticweb.owlapi.model.OWLClassExpression filler =
                        ((org.semanticweb.owlapi.model.OWLObjectSomeValuesFrom) above).getFiller();
                if (!filler.isAnonymous() && empty.contains(filler.asOWLClass())) {
                    emptyFiller = filler.asOWLClass();
                }
            }
            manager.removeAxiom(copy, axiom);
            org.semanticweb.owlapi.reasoner.OWLReasoner reasoner = null;
            try {
                reasoner = reasonerFactory.createReasoner(copy);
                if (reasoner.isSatisfiable(cls)
                        && (emptyFiller == null || reasoner.isSatisfiable(emptyFiller))) {
                    found.add(axiom);
                }
            } finally {
                // Put back before the reasoner is put away, so a failure there leaves the copy
                // whole.
                try {
                    manager.addAxiom(copy, axiom);
                } finally {
                    if (reasoner != null) {
                        reasoner.dispose();
                    }
                }
            }
        }
        return found;
    }

    /**
     * The axioms of one justification of {@code cls}'s emptiness (1.159.0, N4): axioms of the copy
     * and of its imports from which the emptiness follows, none of which can be left out; null
     * when the deadline came first. Sought among the class's module, which holds every reason the
     * class has, by halves (Junker's QuickXplain): four axioms among two hundred take a few dozen
     * reasonings, where one at a time takes two hundred. Each reasoning is on an ontology of its
     * own, so the copy is never changed.
     *
     * <p>A failure while one is tried is thrown, as {@link #causes} throws it: the caller then
     * names no cause.
     */
    static List<OWLAxiom> justificationOf(OWLOntology copy, org.semanticweb.owlapi.model.OWLClass cls,
            org.semanticweb.owlapi.reasoner.OWLReasonerFactory reasonerFactory, long deadline) {
        if (System.nanoTime() > deadline) {
            return null;
        }
        Set<OWLAxiom> module = new uk.ac.manchester.cs.owlapi.modularity
                .SyntacticLocalityModuleExtractor(copy.getOWLOntologyManager(), copy,
                        copy.getAxioms(Imports.INCLUDED),
                        uk.ac.manchester.cs.owlapi.modularity.ModuleType.STAR)
                .extract(java.util.Collections.<org.semanticweb.owlapi.model.OWLEntity>singleton(
                        cls));
        List<OWLAxiom> candidates = new ArrayList<OWLAxiom>();
        for (OWLAxiom axiom : module) {
            if (axiom.isLogicalAxiom()) {
                candidates.add(axiom);
            }
        }
        // In a fixed order, so the same ontology gives the same justification.
        java.util.Collections.sort(candidates);
        Emptiness emptiness = new Emptiness(cls, reasonerFactory, deadline);
        try {
            if (candidates.isEmpty() || !emptiness.follows(candidates)) {
                return null;
            }
            return fewest(emptiness, new ArrayList<OWLAxiom>(), false, candidates);
        } catch (OutOfTime late) {
            return null;
        }
    }

    /**
     * The fewest of {@code candidates} that, with {@code background}, keep the class empty, where
     * {@code background} and all of them do (QuickXplain). {@code grew}: whether the background
     * gained axioms since it was last asked about.
     */
    private static List<OWLAxiom> fewest(Emptiness emptiness, List<OWLAxiom> background,
            boolean grew, List<OWLAxiom> candidates) {
        if (grew && emptiness.follows(background)) {
            return new ArrayList<OWLAxiom>();
        }
        if (candidates.size() == 1) {
            return new ArrayList<OWLAxiom>(candidates);
        }
        int half = candidates.size() / 2;
        List<OWLAxiom> first = candidates.subList(0, half);
        List<OWLAxiom> second = candidates.subList(half, candidates.size());
        List<OWLAxiom> fromSecond = fewest(emptiness, together(background, first), true, second);
        List<OWLAxiom> fromFirst = fewest(emptiness, together(background, fromSecond),
                !fromSecond.isEmpty(), first);
        return together(fromFirst, fromSecond);
    }

    private static List<OWLAxiom> together(List<OWLAxiom> one, List<OWLAxiom> other) {
        List<OWLAxiom> both = new ArrayList<OWLAxiom>(one);
        both.addAll(other);
        return both;
    }

    /** Thrown when the deadline comes while a justification is sought. */
    private static final class OutOfTime extends RuntimeException {
        private static final long serialVersionUID = 1L;

        OutOfTime() {
            super(null, null, false, false);
        }
    }

    /** Whether a class is empty given only some axioms: each asked of a reasoner of its own. */
    private static final class Emptiness {
        private final org.semanticweb.owlapi.model.OWLClass cls;
        private final org.semanticweb.owlapi.reasoner.OWLReasonerFactory factory;
        private final long deadline;
        private final OWLOntologyManager manager = OWLManager.createOWLOntologyManager();

        Emptiness(org.semanticweb.owlapi.model.OWLClass cls,
                org.semanticweb.owlapi.reasoner.OWLReasonerFactory factory, long deadline) {
            this.cls = cls;
            this.factory = factory;
            this.deadline = deadline;
        }

        boolean follows(java.util.Collection<OWLAxiom> axioms) {
            if (System.nanoTime() > deadline) {
                throw new OutOfTime();
            }
            Set<OWLAxiom> held = new HashSet<OWLAxiom>(axioms);
            // Declared, so a reasoner asked about a class none of the axioms names knows it.
            held.add(manager.getOWLDataFactory().getOWLDeclarationAxiom(cls));
            OWLOntology alone;
            try {
                alone = manager.createOntology(held);
            } catch (OWLOntologyCreationException cannotMake) {
                throw new IllegalStateException(cannotMake);
            }
            org.semanticweb.owlapi.reasoner.OWLReasoner reasoner = null;
            try {
                reasoner = factory.createReasoner(alone);
                return !reasoner.isSatisfiable(cls);
            } finally {
                try {
                    if (reasoner != null) {
                        reasoner.dispose();
                    }
                } finally {
                    manager.removeOntology(alone);
                }
            }
        }
    }

    /**
     * Where an axiom comes in what is named: the class's own parents, arrows and sameness first,
     * then those of other classes, then the rest.
     */
    private static int placeOf(OWLAxiom axiom, org.semanticweb.owlapi.model.OWLClass cls) {
        if (axiom instanceof org.semanticweb.owlapi.model.OWLSubClassOfAxiom) {
            return ((org.semanticweb.owlapi.model.OWLSubClassOfAxiom) axiom).getSubClass()
                    .equals(cls) ? 0 : 1;
        }
        if (axiom instanceof org.semanticweb.owlapi.model.OWLEquivalentClassesAxiom) {
            return ((org.semanticweb.owlapi.model.OWLEquivalentClassesAxiom) axiom).contains(cls)
                    ? 0 : 1;
        }
        return 2;
    }

    /** Puts a reasoner away; one that fails to has still answered what it was asked. */
    private static void disposeOf(org.semanticweb.owlapi.reasoner.OWLReasoner reasoner) {
        if (reasoner == null) {
            return;
        }
        try {
            reasoner.dispose();
        } catch (RuntimeException cannotPutAway) {
            // Its answers were read before this; the reasoner is the throwaway copy's.
        }
    }

    /**
     * An axiom as the board shows it: a parent, an arrow, a disjointness, a domain, a range or a
     * sameness (1.159.0, N4). Any other kind is written as the assistant writes it, rather than
     * the whole cause being dropped: the explanation gave up at the first axiom it could not say,
     * so a justification holding a disjointness named nothing.
     */
    static String inBoardWords(OWLOntology ontology, OWLAxiom axiom) {
        if (axiom == null) {
            return null;
        }
        String drawn = asTheBoardDrawsIt(ontology, axiom);
        return drawn != null ? drawn
                : de.fizkarlsruhe.ise.ontoboard.assistant.context.AssistantRendering.render(
                        ontology, axiom);
    }

    /** A parent, an arrow, a disjointness, a domain, a range or a sameness; null for the rest. */
    private static String asTheBoardDrawsIt(OWLOntology ontology, OWLAxiom axiom) {
        if (axiom instanceof org.semanticweb.owlapi.model.OWLDisjointClassesAxiom) {
            String named = namesOf(ontology,
                    ((org.semanticweb.owlapi.model.OWLDisjointClassesAxiom) axiom)
                            .getClassExpressions());
            return named == null ? null : named + " are disjoint";
        }
        if (axiom instanceof org.semanticweb.owlapi.model.OWLEquivalentClassesAxiom) {
            String named = namesOf(ontology,
                    ((org.semanticweb.owlapi.model.OWLEquivalentClassesAxiom) axiom)
                            .getClassExpressions());
            return named == null ? null : named + " are the same class";
        }
        if (axiom instanceof org.semanticweb.owlapi.model.OWLPropertyDomainAxiom
                || axiom instanceof org.semanticweb.owlapi.model.OWLPropertyRangeAxiom) {
            boolean domain = axiom instanceof org.semanticweb.owlapi.model.OWLPropertyDomainAxiom;
            org.semanticweb.owlapi.model.OWLPropertyExpression property = domain
                    ? ((org.semanticweb.owlapi.model.OWLPropertyDomainAxiom<?>) axiom).getProperty()
                    : ((org.semanticweb.owlapi.model.OWLPropertyRangeAxiom<?, ?>) axiom)
                            .getProperty();
            org.semanticweb.owlapi.model.OWLObject scope = domain
                    ? ((org.semanticweb.owlapi.model.OWLPropertyDomainAxiom<?>) axiom).getDomain()
                    : ((org.semanticweb.owlapi.model.OWLPropertyRangeAxiom<?, ?>) axiom).getRange();
            if (property.isAnonymous() || !(scope instanceof org.semanticweb.owlapi.model.OWLEntity)
                    || (scope instanceof org.semanticweb.owlapi.model.OWLClass
                            && ((org.semanticweb.owlapi.model.OWLClass) scope).isOWLThing())) {
                return null;
            }
            return "the " + (domain ? "domain" : "range") + " of "
                    + de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels.forEntity(ontology,
                            (org.semanticweb.owlapi.model.OWLEntity) property)
                    + " is " + de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels.forEntity(ontology,
                            (org.semanticweb.owlapi.model.OWLEntity) scope);
        }
        if (!(axiom instanceof org.semanticweb.owlapi.model.OWLSubClassOfAxiom)) {
            return null;
        }
        org.semanticweb.owlapi.model.OWLSubClassOfAxiom sub =
                (org.semanticweb.owlapi.model.OWLSubClassOfAxiom) axiom;
        if (sub.getSubClass().isAnonymous()) {
            return null;
        }
        String below = de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels.forEntity(ontology,
                sub.getSubClass().asOWLClass());
        org.semanticweb.owlapi.model.OWLClassExpression above = sub.getSuperClass();
        if (!above.isAnonymous()) {
            return below + " is a kind of " + de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels
                    .forEntity(ontology, above.asOWLClass());
        }
        if (above instanceof org.semanticweb.owlapi.model.OWLQuantifiedObjectRestriction) {
            org.semanticweb.owlapi.model.OWLQuantifiedObjectRestriction restriction =
                    (org.semanticweb.owlapi.model.OWLQuantifiedObjectRestriction) above;
            boolean some = above instanceof org.semanticweb.owlapi.model.OWLObjectSomeValuesFrom;
            boolean only = above instanceof org.semanticweb.owlapi.model.OWLObjectAllValuesFrom;
            if ((some || only) && !restriction.getProperty().isAnonymous()
                    && !restriction.getFiller().isAnonymous()) {
                return "the arrow " + (some ? "∃ " : "∀ ")
                        + de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels.forEntity(ontology,
                                restriction.getProperty().asOWLObjectProperty())
                        + " from " + below + " to "
                        + de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels.forEntity(ontology,
                                restriction.getFiller().asOWLClass());
            }
        }
        return null;
    }

    /**
     * Named classes by their names, in the order of those names: "A and B", "A, B and C"; null
     * when one of them is not a named class.
     */
    private static String namesOf(OWLOntology ontology,
            Set<org.semanticweb.owlapi.model.OWLClassExpression> classes) {
        List<String> names = new ArrayList<String>();
        for (org.semanticweb.owlapi.model.OWLClassExpression one : classes) {
            if (one.isAnonymous()) {
                return null;
            }
            names.add(de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels.forEntity(ontology,
                    one.asOWLClass()));
        }
        if (names.size() < 2) {
            return null;
        }
        java.util.Collections.sort(names, (a, b) -> {
            int byName = String.CASE_INSENSITIVE_ORDER.compare(a, b);
            return byName != 0 ? byName : a.compareTo(b);
        });
        return String.join(", ", names.subList(0, names.size() - 1)) + " and "
                + names.get(names.size() - 1);
    }

    /**
     * A throwaway ontology with the same axioms, in a manager of its own.
     *
     * <p>A fresh manager rather than {@code copyOntology}, so nothing that happens to the copy can
     * reach Protege's own manager - the entire point of the exercise.
     *
     * <p>The imports are the subtle part. Reduce and repair both consult the imports closure -
     * ROBOT's deprecation check queries with {@code Imports.INCLUDED}, and reduce cannot know an
     * axiom is redundant when the axiom that makes it redundant lives in an import. Handed a copy
     * with no closure at all, repair reports "nothing to change" on exactly the case its own help
     * text describes, and reduce misses every redundancy that spans an import. Both answers are
     * wrong and neither looks it.
     *
     * <p>But the closure must not become the copy's <em>own</em> axioms either, or the diff turns
     * every imported axiom into a change to the edit file - a repair of an imported annotation
     * would be written into the file that imports it. So the closure goes behind an import
     * declaration on the copy, exactly where it sits on the original: the operation sees it, and
     * a diff of own axioms against own axioms stays about the edit file.
     *
     * @param flatten true for merge alone, which is defined as making the closure the ontology's
     *     own axioms
     */
    private static OWLOntology copyOf(OWLOntology ontology, boolean flatten)
            throws OWLOntologyCreationException {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        IRI iri = ontology.getOntologyID().getOntologyIRI().isPresent()
                ? ontology.getOntologyID().getOntologyIRI().get()
                : IRI.create("http://www.ontoboard.org/transform-preview");
        if (flatten) {
            return manager.createOntology(
                    new HashSet<OWLAxiom>(ontology.getAxioms(Imports.INCLUDED)), iri);
        }
        OWLOntology copy = manager.createOntology(
                new HashSet<OWLAxiom>(ontology.getAxioms()), iri);
        Set<OWLAxiom> imported = new HashSet<OWLAxiom>(ontology.getAxioms(Imports.INCLUDED));
        imported.removeAll(ontology.getAxioms());
        if (!imported.isEmpty()) {
            IRI shadow = IRI.create(iri + "#ontoboard-imports-closure");
            manager.createOntology(imported, shadow);
            manager.applyChange(new AddImport(copy, manager.getOWLDataFactory()
                    .getOWLImportsDeclaration(shadow)));
        }
        return copy;
    }
}
