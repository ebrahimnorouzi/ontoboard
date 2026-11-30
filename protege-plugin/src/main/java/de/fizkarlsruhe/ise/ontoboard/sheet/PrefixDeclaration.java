package de.fizkarlsruhe.ise.ontoboard.sheet;

import de.fizkarlsruhe.ise.ontoboard.robot.TemplateColumns;
import de.fizkarlsruhe.ise.ontoboard.robot.TemplateSheet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import org.semanticweb.owlapi.model.OWLDocumentFormat;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * A prefix the sheets write, declared on the graph they build (E2, 1.156.0). A knowledge graph's
 * sheets write their rows' identifiers as {@code kg:PB_0000101}; until the graph declares
 * {@code kg:}, each is a name of its own beside the graph's full IRI - 49 findings in guide A
 * (A-K2), 3 once the prefix was declared, by hand, in Protégé's Ontology Prefixes.
 */
public final class PrefixDeclaration {

    /** A prefix's name, as Turtle allows one: a letter or _, then letters, digits, _ . or -. */
    private static final Pattern PREFIX_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_.-]*");

    private PrefixDeclaration() {
    }

    /**
     * The address the prefix likely stands for in this graph: the address of a declared prefix
     * whose last segment is the same name - guide A's ":" for .../pizza-bfo/kg/ - else the
     * graph's IRI up to its last {@code /} or {@code #}, with it; null without either.
     */
    public static String likelyAddress(String prefix, OWLOntology graph) {
        if (prefix == null || graph == null) {
            return null;
        }
        String name = nameOf(prefix);
        for (Map.Entry<String, String> declared : declaredIn(graph).entrySet()) {
            String address = declared.getValue();
            if (address == null) {
                continue;
            }
            String trimmed = address.replaceAll("[/#]+$", "");
            int cut = Math.max(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('#'));
            if ((cut >= 0 ? trimmed.substring(cut + 1) : trimmed).equalsIgnoreCase(name)) {
                return address;
            }
        }
        if (!graph.getOntologyID().getOntologyIRI().isPresent()) {
            return null;
        }
        String iri = graph.getOntologyID().getOntologyIRI().get().toString();
        int cut = Math.max(iri.lastIndexOf('/'), iri.lastIndexOf('#'));
        return cut > 0 ? iri.substring(0, cut + 1) : null;
    }

    /**
     * The prefixes the sheets' identifiers and references are written with that the graph does
     * not declare, and ROBOT does not know by itself, by name, in order.
     */
    public static Set<String> undeclared(SheetBook book, OWLOntology graph) {
        Map<String, String> declared = declaredIn(graph);
        Set<String> builtIn = TemplateSheet.builtInPrefixes().keySet();
        Set<String> found = new TreeSet<String>();
        for (SheetBook.Sheet sheet : book.getSheets()) {
            List<Integer> naming = new ArrayList<Integer>();
            for (TemplateColumns.Column column : sheet.getColumns().getColumns()) {
                if (column.getKind() == TemplateColumns.Kind.ID || column.namesATerm()) {
                    naming.add(column.getNumber() - 1);
                }
            }
            List<List<String>> rows = sheet.getRows();
            for (int at = 2; at < rows.size(); at++) {
                List<String> row = rows.get(at);
                for (int column : naming) {
                    String cell = column < row.size() && row.get(column) != null
                            ? row.get(column) : "";
                    for (String value : cell.split("\\|")) {
                        String text = value.trim();
                        int colon = text.indexOf(':');
                        if (colon > 0 && PREFIX_NAME.matcher(text.substring(0, colon)).matches()
                                && !TemplateSheet.prefixAdvice(text, declared, builtIn)
                                        .isEmpty()) {
                            found.add(text.substring(0, colon));
                        }
                    }
                }
            }
        }
        return found;
    }

    /**
     * Declares the prefix on the graph's format, as Protégé's Ontology Prefixes would. The
     * caller tells Protégé the graph changed, on the event thread; saving it is the person's.
     */
    public static void declare(OWLOntology graph, String prefix, String address) {
        OWLDocumentFormat format = graph.getOWLOntologyManager().getOntologyFormat(graph);
        if (format == null || !format.isPrefixOWLOntologyFormat()) {
            throw new IllegalStateException("The graph has no format that holds prefixes: "
                    + "declare " + nameOf(prefix) + ": in Protégé's Ontology Prefixes.");
        }
        format.asPrefixOWLOntologyFormat().setPrefix(nameOf(prefix) + ":", address);
    }

    /** What is asked before a prefix is declared. */
    public static String question(String prefix, String address, String graphName) {
        String name = nameOf(prefix);
        return "Declare " + name + ": as " + address + " in " + graphName + "?\n\n"
                + "The sheets write identifiers as " + name + ":..., and until " + graphName
                + " declares " + name + ":, each of them is a name of its own beside the term it "
                + "means. This is what Protégé's Active ontology tab, Ontology Prefixes, would "
                + "declare.\n\nSave the graph afterwards - File > Save - to keep it. Nothing "
                + "else is changed, and the sheets are checked again.";
    }

    /** Asks, and declares the prefix on yes; whether it was declared. */
    public static boolean offer(OWLOntology graph, String prefix, Predicate<String> ask) {
        String address = likelyAddress(prefix, graph);
        if (address == null || !ask.test(question(prefix, address, graphNameOf(graph)))) {
            return false;
        }
        declare(graph, prefix, address);
        return true;
    }

    /** The graph's file name, else its IRI. */
    public static String graphNameOf(OWLOntology graph) {
        org.semanticweb.owlapi.model.IRI document =
                graph.getOWLOntologyManager().getOntologyDocumentIRI(graph);
        String shown = document == null ? "" : document.toString();
        int cut = shown.lastIndexOf('/');
        if (shown.startsWith("file:") && cut >= 0 && cut < shown.length() - 1) {
            return shown.substring(cut + 1);
        }
        return graph.getOntologyID().getOntologyIRI().isPresent()
                ? graph.getOntologyID().getOntologyIRI().get().toString() : "the graph";
    }

    /** The graph's declared prefixes, by name with its colon, in name order. */
    private static Map<String, String> declaredIn(OWLOntology graph) {
        OWLDocumentFormat format = graph.getOWLOntologyManager().getOntologyFormat(graph);
        if (format == null || !format.isPrefixOWLOntologyFormat()) {
            return Collections.emptyMap();
        }
        return new TreeMap<String, String>(
                format.asPrefixOWLOntologyFormat().getPrefixName2PrefixMap());
    }

    private static String nameOf(String prefix) {
        return prefix.endsWith(":") ? prefix.substring(0, prefix.length() - 1) : prefix;
    }
}
