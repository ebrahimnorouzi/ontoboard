package de.fizkarlsruhe.ise.ontoboard.sheet;

import de.fizkarlsruhe.ise.ontoboard.robot.TemplateColumns;
import de.fizkarlsruhe.ise.ontoboard.robot.TemplateSheet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassAssertionAxiom;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLObjectPropertyAssertionAxiom;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.model.OWLSubClassOfAxiom;

/**
 * The sheets built into a scratch ontology, for their graph in the sheet editor (F2, 1.157.0,
 * N26 N27).
 *
 * <p>Asked for: "after editing the sheet we can see the KG visualisation for only the sheets and
 * with the option to add the ontology (show or not)". The sheets are built by the code
 * <i>Build from sheets...</i> uses ({@link TemplateSheet#runAll}), against the open ontology and
 * the build's prefixes, from the rows as the editor holds them - unsaved edits included - into
 * an ontology in a manager of its own: nothing is added to the open ontology and no file is
 * written. Two such ontologies are kept: the sheets alone, and the sheets with the ontology's
 * classes above theirs, so that "only the sheets" draws no edge of the ontology's own.
 */
public final class SheetGraph {

    /** A row the build could not make, and why: listed under the graph, not drawn. */
    public static final class NotDrawn {
        private final String sheet;
        private final int row;
        private final String message;

        NotDrawn(String sheet, int row, String message) {
            this.sheet = sheet;
            this.row = row;
            this.message = message;
        }

        public String sheet() {
            return sheet;
        }

        /** As the spreadsheet numbers it; 0 for the sheet as a whole. */
        public int row() {
            return row;
        }

        public String message() {
            return message;
        }

        /** Where it is, for going there from the list. */
        public SheetRow where() {
            return new SheetRow(sheet, row);
        }

        @Override
        public String toString() {
            return "sheet " + sheet + (row > 0 ? ", row " + row : "") + ": " + message;
        }
    }

    /** Where a box's term was made: a sheet and its row. */
    public static final class SheetRow {
        private final String sheet;
        private final int row;

        SheetRow(String sheet, int row) {
            this.sheet = sheet;
            this.row = row;
        }

        public String sheet() {
            return sheet;
        }

        /** As the spreadsheet numbers it: 3 for the first row of terms. */
        public int row() {
            return row;
        }
    }

    private static final String BASE = "http://www.ontoboard.org/sheet-graph/";

    private final OWLOntology sheetsOnly;
    private final OWLOntology withTheOntology;
    private final Map<String, Set<String>> termsBySheet;
    private final Map<String, SheetRow> rows;
    private final List<NotDrawn> notDrawn;
    private final boolean annotationColumns;
    private final Map<String, Set<String>> ancestors;

    private SheetGraph(OWLOntology sheetsOnly, OWLOntology withTheOntology,
            Map<String, Set<String>> termsBySheet, Map<String, SheetRow> rows,
            List<NotDrawn> notDrawn, boolean annotationColumns,
            Map<String, Set<String>> ancestors) {
        this.sheetsOnly = sheetsOnly;
        this.withTheOntology = withTheOntology;
        this.termsBySheet = termsBySheet;
        this.rows = rows;
        this.notDrawn = Collections.unmodifiableList(notDrawn);
        this.annotationColumns = annotationColumns;
        this.ancestors = ancestors;
    }

    /**
     * Builds the sheets as <i>Build from sheets...</i> would, into scratch ontologies.
     *
     * @param sheets the rows as the editor holds them, by sheet
     * @param context the open ontology, whose names the sheets may use
     * @param prefixes the build's, as {@link TemplateSheet#prefixesOf} gives them
     */
    public static SheetGraph build(Map<String, List<List<String>>> sheets, OWLOntology context,
            Map<String, String> prefixes) {
        Map<String, TemplateSheet.Result> results = TemplateSheet.runAll(sheets, context,
                prefixes, BASE);
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology sheetsOnly = create(manager, "sheets");
        List<NotDrawn> notDrawn = new ArrayList<NotDrawn>();
        Map<String, Set<Integer>> failed = new HashMap<String, Set<Integer>>();
        for (Map.Entry<String, TemplateSheet.Result> result : results.entrySet()) {
            if (result.getValue().getOntology() != null) {
                manager.addAxioms(sheetsOnly, result.getValue().getOntology().getAxioms());
            }
            Set<Integer> rowsThatFailed = new HashSet<Integer>();
            for (TemplateSheet.Problem problem : result.getValue().getProblems()) {
                notDrawn.add(new NotDrawn(result.getKey(), problem.getRow(),
                        problem.getMessage()));
                rowsThatFailed.add(problem.getRow());
            }
            failed.put(result.getKey(), rowsThatFailed);
        }
        Map<String, Set<String>> termsBySheet = new LinkedHashMap<String, Set<String>>();
        Map<String, SheetRow> rows = new LinkedHashMap<String, SheetRow>();
        boolean annotationColumns = false;
        for (Map.Entry<String, List<List<String>>> sheet : sheets.entrySet()) {
            Set<String> terms = new LinkedHashSet<String>();
            Set<Integer> rowsThatFailed = failed.get(sheet.getKey());
            for (Map.Entry<IRI, Integer> row
                    : TemplateSheet.rowsByIri(sheet.getValue(), prefixes).entrySet()) {
                if (rowsThatFailed != null && rowsThatFailed.contains(row.getValue())) {
                    continue;
                }
                terms.add(row.getKey().toString());
                if (!rows.containsKey(row.getKey().toString())) {
                    rows.put(row.getKey().toString(), new SheetRow(sheet.getKey(),
                            row.getValue()));
                }
            }
            termsBySheet.put(sheet.getKey(), terms);
            annotationColumns |= annotationColumnsIn(sheet.getValue());
        }
        // The labels of what the sheets name from the ontology, so the boxes read as they do on
        // the board.
        copyLabels(sheetsOnly, sheetsOnly.getSignature(), context);
        // With the ontology: the sheets, and the named classes above theirs, with the edges.
        OWLOntology withTheOntology = create(manager, "sheets-and-ontology");
        manager.addAxioms(withTheOntology, sheetsOnly.getAxioms());
        Map<String, Set<String>> ancestors = new HashMap<String, Set<String>>();
        Set<OWLEntity> above = new HashSet<OWLEntity>();
        for (OWLClass type : sheetsOnly.getClassesInSignature()) {
            Set<String> reached = new LinkedHashSet<String>();
            climb(type, context, sheetsOnly, withTheOntology, reached, above);
            ancestors.put(type.getIRI().toString(), reached);
        }
        copyLabels(withTheOntology, above, context);
        return new SheetGraph(sheetsOnly, withTheOntology, termsBySheet, rows, notDrawn,
                annotationColumns, ancestors);
    }

    /** The scratch ontology to draw: the sheets alone, or with the ontology's classes above. */
    public OWLOntology ontology(boolean showTheOntology) {
        return showTheOntology ? withTheOntology : sheetsOnly;
    }

    /**
     * What to draw (N27): the terms the rows make - of every sheet, or of one - with what they
     * say: their types, the individuals they point at, a class's parents the sheets give; and,
     * with the ontology, the named classes above those classes.
     */
    public Set<String> onCanvas(boolean showTheOntology, String sheetOrNull) {
        Set<String> drawn = new LinkedHashSet<String>();
        for (Map.Entry<String, Set<String>> sheet : termsBySheet.entrySet()) {
            if (sheetOrNull == null || sheetOrNull.equals(sheet.getKey())) {
                drawn.addAll(sheet.getValue());
            }
        }
        OWLDataFactory df = sheetsOnly.getOWLOntologyManager().getOWLDataFactory();
        Set<String> said = new LinkedHashSet<String>();
        for (String term : drawn) {
            IRI iri = IRI.create(term);
            OWLNamedIndividual individual = df.getOWLNamedIndividual(iri);
            for (OWLClassAssertionAxiom type : sheetsOnly.getClassAssertionAxioms(individual)) {
                if (!type.getClassExpression().isAnonymous()) {
                    said.add(type.getClassExpression().asOWLClass().getIRI().toString());
                }
            }
            for (OWLObjectPropertyAssertionAxiom link
                    : sheetsOnly.getObjectPropertyAssertionAxioms(individual)) {
                if (link.getObject().isNamed()) {
                    said.add(link.getObject().asOWLNamedIndividual().getIRI().toString());
                }
            }
            for (OWLSubClassOfAxiom parent
                    : sheetsOnly.getSubClassAxiomsForSubClass(df.getOWLClass(iri))) {
                if (!parent.getSuperClass().isAnonymous()) {
                    said.add(parent.getSuperClass().asOWLClass().getIRI().toString());
                }
            }
        }
        drawn.addAll(said);
        if (showTheOntology) {
            Set<String> above = new LinkedHashSet<String>();
            for (String term : drawn) {
                Set<String> reached = ancestors.get(term);
                if (reached != null) {
                    above.addAll(reached);
                }
            }
            drawn.addAll(above);
        }
        return drawn;
    }

    /** The sheets, by the names the caller gave them, in its order. */
    public Set<String> sheets() {
        return Collections.unmodifiableSet(termsBySheet.keySet());
    }

    /** The rows the build could not make. */
    public List<NotDrawn> notDrawn() {
        return notDrawn;
    }

    /** The sheet and row a box's term was made on; null for a term no row makes. */
    public SheetRow rowOf(String iri) {
        return rows.get(iri);
    }

    /** Whether a sheet has a column of annotations, which the graph does not draw. */
    public boolean hasAnnotationColumns() {
        return annotationColumns;
    }

    // ---------------------------------------------------------------- building

    private static OWLOntology create(OWLOntologyManager manager, String name) {
        try {
            return manager.createOntology(IRI.create(BASE + name));
        } catch (OWLOntologyCreationException cannot) {
            throw new IllegalStateException("Could not start the sheets' graph: "
                    + cannot.getMessage(), cannot);
        }
    }

    /** The named classes above {@code type} in the ontology and its imports, with their edges. */
    private static void climb(OWLClass type, OWLOntology context, OWLOntology sheetsOnly,
            OWLOntology into, Set<String> reached, Set<OWLEntity> above) {
        Deque<OWLClass> next = new ArrayDeque<OWLClass>();
        next.add(type);
        Set<OWLClass> seen = new HashSet<OWLClass>();
        while (!next.isEmpty()) {
            OWLClass at = next.poll();
            if (!seen.add(at)) {
                continue;
            }
            List<OWLOntology> where = new ArrayList<OWLOntology>();
            where.add(sheetsOnly);
            if (context != null) {
                where.addAll(context.getImportsClosure());
            }
            for (OWLOntology part : where) {
                for (OWLSubClassOfAxiom axiom : part.getSubClassAxiomsForSubClass(at)) {
                    if (axiom.getSuperClass().isAnonymous()) {
                        continue;
                    }
                    OWLClass parent = axiom.getSuperClass().asOWLClass();
                    if (parent.isOWLThing()) {
                        continue;
                    }
                    into.getOWLOntologyManager().addAxiom(into, axiom);
                    into.getOWLOntologyManager().addAxiom(into, into.getOWLOntologyManager()
                            .getOWLDataFactory().getOWLDeclarationAxiom(parent));
                    if (reached.add(parent.getIRI().toString())) {
                        above.add(parent);
                        next.add(parent);
                    }
                }
            }
        }
    }

    /** The labels the ontology gives these terms, where the scratch ontology has none. */
    private static void copyLabels(OWLOntology into, Set<? extends OWLEntity> terms,
            OWLOntology context) {
        if (context == null) {
            return;
        }
        List<OWLAxiom> labels = new ArrayList<OWLAxiom>();
        for (OWLEntity term : terms) {
            if (hasLabel(into, term.getIRI())) {
                continue;
            }
            for (OWLOntology part : context.getImportsClosure()) {
                for (OWLAnnotationAssertionAxiom axiom
                        : part.getAnnotationAssertionAxioms(term.getIRI())) {
                    if (axiom.getProperty().isLabel()) {
                        labels.add(axiom);
                    }
                }
            }
        }
        into.getOWLOntologyManager().addAxioms(into, new LinkedHashSet<OWLAxiom>(labels));
    }

    private static boolean hasLabel(OWLOntology ontology, IRI term) {
        for (OWLAnnotationAssertionAxiom axiom : ontology.getAnnotationAssertionAxioms(term)) {
            if (axiom.getProperty().isLabel()) {
                return true;
            }
        }
        return false;
    }

    /** Whether a sheet has an annotation column that is not a label - which is not drawn. */
    private static boolean annotationColumnsIn(List<List<String>> sheet) {
        if (sheet == null || sheet.size() < 2) {
            return false;
        }
        TemplateColumns columns = TemplateColumns.of(sheet);
        List<TemplateColumns.Column> labels = columns.labelColumns();
        for (TemplateColumns.Column column : columns.getColumns()) {
            TemplateColumns.Kind kind = column.getKind();
            boolean annotation = kind == TemplateColumns.Kind.ANNOTATION
                    || kind == TemplateColumns.Kind.ANNOTATION_LANGUAGE
                    || kind == TemplateColumns.Kind.ANNOTATION_TYPED
                    || kind == TemplateColumns.Kind.ANNOTATION_IRI;
            if (annotation && !labels.contains(column)) {
                return true;
            }
        }
        return false;
    }
}
