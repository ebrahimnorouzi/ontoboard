package de.fizkarlsruhe.ise.ontoboard.menu;

import com.mxgraph.layout.hierarchical.mxHierarchicalLayout;
import com.mxgraph.swing.mxGraphComponent;
import com.mxgraph.view.mxGraph;
import de.fizkarlsruhe.ise.ontoboard.Counted;
import de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts;
import de.fizkarlsruhe.ise.ontoboard.odk.ImportedTerms;
import de.fizkarlsruhe.ise.ontoboard.odk.ImportsGraph;
import de.fizkarlsruhe.ise.ontoboard.odk.ImportsOverview;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.event.ActionEvent;
import java.io.File;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.SwingConstants;
import org.protege.editor.owl.ui.action.ProtegeOWLAction;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * OntoBoard &gt; Project &gt; Imports graph... - the {@code owl:imports} structure as a picture,
 * and what each import brings.
 *
 * <p>The one genuinely different <em>view</em> OntoGraf has that OntoBoard did not
 * ({@code OntoGrafImportView}). <em>Project &rarr; Imports&hellip;</em> remains the better table
 * of what each import resolved to - but it lists only the active ontology's direct imports, and an
 * ODK project's import structure is a shape. Five modules importing one mirror that imports
 * upstream is one picture and twelve rows, and the rows never say the mirror is shared.
 *
 * <p>F6 (1.157.0), asked for: "import graph, should have more features that just showing the
 * graph of imports, maybe some statistics of what was imported, how (method of import), what is
 * the overlap of the imports". Each module's node now says its terms and its method, and grows
 * with its axioms; imports that bring the same terms are joined by a dashed line with the count,
 * orange where they word some of them differently; beside the picture, a table of the same
 * numbers, sortable and copied as text; and a click on an import, in either, lists its terms.
 *
 * <p>Drawn with the same graph library the canvas uses, laid out hierarchically by the imports
 * alone, and read-only. The models behind it are {@link ImportsGraph} and {@link ImportsOverview}.
 */
public class ImportsGraphAction extends ProtegeOWLAction {

    private static final long serialVersionUID = 1L;

    /** Wide enough for a long module name without the box swallowing it. */
    static final int NODE_WIDTH = 190;
    static final int NODE_HEIGHT = 34;
    /** The size the window opens at, or the screen's usable size when that is smaller. */
    static final Dimension OPENING = new Dimension(1280, 800);
    /** The colour of an overlap whose shared terms two imports word differently (D20). */
    static final String WORDED_DIFFERENTLY = "#E07B00";
    private static final String OVERLAP = "#9AA5B8";

    /** The window's parts, for the dialog, and for a test to measure. */
    static final class Window {
        private final JPanel content;
        private final mxGraphComponent graph;
        private final ImportsOverviewPanel overview;

        Window(JPanel content, mxGraphComponent graph, ImportsOverviewPanel overview) {
            this.content = content;
            this.graph = graph;
            this.overview = overview;
        }

        JPanel content() {
            return content;
        }

        mxGraphComponent graph() {
            return graph;
        }

        ImportsOverviewPanel overview() {
            return overview;
        }
    }

    @Override
    public void initialise() {
    }

    @Override
    public void dispose() {
    }

    @Override
    public void actionPerformed(ActionEvent event) {
        OWLOntology ontology = getOWLModelManager() == null ? null
                : getOWLModelManager().getActiveOntology();
        if (ontology == null) {
            JOptionPane.showMessageDialog(getOWLWorkspace(),
                    "Open an ontology first - the imports graph is drawn from the one you have "
                            + "open.",
                    "Nothing is open", JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        final ImportsGraph imports = ImportsGraph.of(ontology,
                getOWLModelManager().getOWLOntologyManager());
        if (imports.isEmpty()) {
            JOptionPane.showMessageDialog(getOWLWorkspace(),
                    "This ontology imports nothing, so there is no structure to draw.",
                    "No imports", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        show(imports, overviewOf(ontology));
    }

    /** What each import brings, read from the project around the open ontology. */
    private ImportsOverview overviewOf(OWLOntology ontology) {
        File editFile = null;
        try {
            java.net.URI document = getOWLModelManager().getOWLOntologyManager()
                    .getOntologyDocumentIRI(ontology).toURI();
            editFile = "file".equalsIgnoreCase(document.getScheme()) ? new File(document) : null;
        } catch (RuntimeException notAFile) {
            editFile = null;
        }
        File directory = editFile == null ? null : editFile.getAbsoluteFile().getParentFile();
        File root = editFile == null ? null : ReleaseAction.projectRootOf(editFile);
        String config = null;
        File yaml = directory == null ? null
                : de.fizkarlsruhe.ise.ontoboard.odk.OdkBuildSettings.yamlIn(directory);
        if (yaml != null) {
            try {
                config = new String(java.nio.file.Files.readAllBytes(yaml.toPath()),
                        java.nio.charset.StandardCharsets.UTF_8);
            } catch (java.io.IOException unreadable) {
                config = null;
            }
        }
        List<ImportProducts.Product> declared = config == null
                ? Collections.<ImportProducts.Product>emptyList()
                : ImportProducts.declaredIn(config);
        return ImportsOverview.of(ImportedTerms.of(ontology, root, directory), declared, config);
    }

    private void show(final ImportsGraph imports, final ImportsOverview overview) {
        final JDialog dialog = new JDialog(
                javax.swing.SwingUtilities.getWindowAncestor(getOWLWorkspace()),
                "Imports graph", JDialog.ModalityType.APPLICATION_MODAL);
        Window window = window(imports, overview, dialog::dispose);
        dialog.setContentPane(window.content());
        java.awt.Rectangle usable = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getMaximumWindowBounds();
        dialog.setSize(Math.min(OPENING.width, usable.width),
                Math.min(OPENING.height, usable.height));
        dialog.setLocationRelativeTo(getOWLWorkspace());
        dialog.setVisible(true);
    }

    /**
     * The window: the picture beside the table, a module's terms under the table, the summary
     * and the buttons below.
     */
    static Window window(final ImportsGraph imports, final ImportsOverview overview,
            final Runnable close) {
        final Map<String, Object> cellOf = new HashMap<String, Object>();
        final mxGraph graph = drawn(imports, overview, cellOf);
        final mxGraphComponent component = new mxGraphComponent(graph);
        component.setConnectable(false);
        graph.setCellsEditable(false);
        graph.setCellsMovable(true);
        graph.setCellsResizable(false);
        component.setPreferredSize(new Dimension(480, 520));
        component.setMinimumSize(new Dimension(240, 160));
        component.setBorder(BorderFactory.createEmptyBorder());
        // Once, when it is first laid out: a picture a little wider than its pane is shrunk to fit
        // it, down to 70 %, so no module starts cut off at the edge; a larger one scrolls.
        component.addComponentListener(new java.awt.event.ComponentAdapter() {
            private boolean fitted;

            @Override
            public void componentResized(java.awt.event.ComponentEvent event) {
                double room = component.getViewport().getWidth() - 20;
                if (fitted || room <= 0) {
                    return;
                }
                fitted = true;
                double wide = graph.getGraphBounds().getWidth();
                if (wide > room) {
                    graph.getView().setScale(Math.max(0.7, room / wide));
                }
            }
        });

        final ImportsOverviewPanel panel = new ImportsOverviewPanel(overview, name -> {
            Object cell = cellOf.get(name);
            if (cell != null && graph.getSelectionCell() != cell) {
                graph.setSelectionCell(cell);
                component.scrollCellToVisible(cell);
            }
        });
        panel.setMinimumSize(new Dimension(320, 260));
        // A click on a module's node chooses it in the table, which lists its terms.
        component.getGraphControl().addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseReleased(java.awt.event.MouseEvent event) {
                Object cell = component.getCellAt(event.getX(), event.getY());
                for (Map.Entry<String, Object> each : cellOf.entrySet()) {
                    if (each.getValue() == cell) {
                        panel.select(each.getKey());
                    }
                }
            }
        });

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, component, panel);
        split.setResizeWeight(0.4);
        split.setBorder(BorderFactory.createEmptyBorder(6, 6, 0, 6));

        JPanel buttons = new JPanel();
        buttons.setLayout(new BoxLayout(buttons, BoxLayout.LINE_AXIS));
        buttons.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        buttons.add(new JLabel(summarise(imports, overview)));
        buttons.add(javax.swing.Box.createHorizontalGlue());
        JButton copyDot = new JButton("Copy as DOT");
        copyDot.setToolTipText("GraphViz source, for your own layout engine or a LaTeX pipeline");
        copyDot.addActionListener(event -> java.awt.Toolkit.getDefaultToolkit()
                .getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(
                        withOverlaps(imports, overview)), null));
        JButton closing = new JButton("Close");
        closing.addActionListener(event -> close.run());
        buttons.add(copyDot);
        buttons.add(javax.swing.Box.createHorizontalStrut(6));
        buttons.add(closing);

        JPanel content = new JPanel(new BorderLayout());
        content.add(split, BorderLayout.CENTER);
        content.add(buttons, BorderLayout.SOUTH);
        if (!imports.getUnresolved().isEmpty()) {
            JLabel warning = new JLabel(unresolvedSentence(imports), SwingConstants.LEADING);
            warning.setBorder(BorderFactory.createEmptyBorder(8, 10, 4, 10));
            content.add(warning, BorderLayout.NORTH);
        }
        return new Window(content, component, panel);
    }

    /** One line under the picture, naming the things the table of imports cannot show. */
    static String summarise(ImportsGraph imports) {
        StringBuilder text = new StringBuilder(imports.getNodes().size() + " ontologies, "
                + imports.getEdges().size() + " imports");
        if (!imports.shared().isEmpty()) {
            text.append(" · ").append(imports.shared().size())
                .append(imports.shared().size() == 1
                        ? " is imported by more than one" : " are imported by more than one");
        }
        return text.toString();
    }

    /** The same, and how many pairs of imports bring the same terms. */
    static String summarise(ImportsGraph imports, ImportsOverview overview) {
        int pairs = overview.overlaps().size();
        return summarise(imports) + (pairs == 0 ? "" : " · " + Counted.of(pairs,
                "pair of imports shares terms", "pairs of imports share terms"));
    }

    static String unresolvedSentence(ImportsGraph imports) {
        int count = imports.getUnresolved().size();
        return "<html><b>" + count + (count == 1 ? " import did" : " imports did")
                + " not resolve</b>, drawn dashed and red. Reuse → Check imports says why."
                + "</html>";
    }

    /**
     * A node's height (N19): the base for the fewest axioms, three times it for the most, on a
     * square-root scale between - a module of 40,000 axioms beside one of 400 would otherwise
     * fill the picture. The base for a module not built, or when every module is alike.
     */
    static int nodeSize(int axioms, int smallest, int largest) {
        if (axioms < 0 || largest <= smallest) {
            return NODE_HEIGHT;
        }
        double from = Math.sqrt(Math.max(0, smallest));
        double to = Math.sqrt(largest);
        double at = Math.sqrt(Math.max(smallest, Math.min(largest, axioms)));
        return (int) Math.round(NODE_HEIGHT * (1 + 2 * (at - from) / (to - from)));
    }

    /** An overlap's line: dashed, with no arrows; orange where terms are worded differently. */
    static String overlapStyle(ImportsOverview.Overlap overlap) {
        String colour = overlap.wordedDifferently() > 0 ? WORDED_DIFFERENTLY : OVERLAP;
        return "dashed=1;curved=1;endArrow=none;startArrow=none;exitX=0.5;exitY=1;entryX=0.5;"
                + "entryY=1;strokeColor=" + colour + ";fontColor=" + colour + ";";
    }

    /**
     * The graph, laid out by its imports; then the overlaps drawn between the modules, after the
     * layout, so they do not bend the hierarchy. Read-only: this view is for seeing the shape.
     *
     * @param cellOf filled with each module's node, by the import's name
     */
    private static mxGraph drawn(ImportsGraph imports, ImportsOverview overview,
            Map<String, Object> cellOf) {
        Map<IRI, ImportsOverview.Row> rowOf = new HashMap<IRI, ImportsOverview.Row>();
        int smallest = Integer.MAX_VALUE;
        int largest = 0;
        for (ImportsOverview.Row row : overview.rows()) {
            if (row.ontologyIri() != null) {
                rowOf.put(row.ontologyIri(), row);
            }
            if (row.axioms() >= 0) {
                smallest = Math.min(smallest, row.axioms());
                largest = Math.max(largest, row.axioms());
            }
        }
        mxGraph graph = new mxGraph();
        Object parent = graph.getDefaultParent();
        graph.getModel().beginUpdate();
        try {
            Map<IRI, Object> cells = new LinkedHashMap<IRI, Object>();
            for (ImportsGraph.Node node : imports.getNodes()) {
                ImportsOverview.Row row = rowOf.get(node.getIri());
                String label = row == null ? node.getShortName()
                        : node.getShortName() + " · " + Counted.of(row.chosen()
                                + row.broughtAlong(), "term", "terms") + " · " + row.method();
                int height = row == null ? NODE_HEIGHT
                        : nodeSize(row.axioms(), smallest, largest);
                // As wide as its label: "bfo_sdi_import · 4 terms · pattern library" ran past
                // the box's edges at 190.
                int width = Math.max(NODE_WIDTH, 7 * label.length() + 24);
                Object cell = graph.insertVertex(parent, node.getIri().toString(), label, 0, 0,
                        width, height, styleFor(node));
                cells.put(node.getIri(), cell);
                if (row != null) {
                    cellOf.put(row.name(), cell);
                }
            }
            for (ImportsGraph.Edge edge : imports.getEdges()) {
                Object from = cells.get(edge.getFrom());
                Object to = cells.get(edge.getTo());
                if (from != null && to != null) {
                    graph.insertEdge(parent, null, "", from, to,
                            "endArrow=open;strokeColor=#78849A;");
                }
            }
            new mxHierarchicalLayout(graph, SwingConstants.NORTH).execute(parent);
            // Each overlap curves below the two boxes, each a little lower than the one before:
            // drawn straight, a line between two modules of one row ran through the boxes
            // between them, and through their labels.
            int below = 0;
            // Below the lowest box of all: a taller module between two others is passed under.
            double lowest = 0;
            for (Object cell : cells.values()) {
                com.mxgraph.model.mxGeometry box = graph.getModel().getGeometry(cell);
                lowest = Math.max(lowest, box.getY() + box.getHeight());
            }
            for (ImportsOverview.Overlap overlap : overview.overlaps()) {
                Object a = cellOf.get(overlap.a());
                Object b = cellOf.get(overlap.b());
                if (a == null || b == null) {
                    continue;
                }
                Object edge = graph.insertEdge(parent, null, String.valueOf(overlap.shared()), a,
                        b, overlapStyle(overlap));
                com.mxgraph.model.mxGeometry from = graph.getModel().getGeometry(a);
                com.mxgraph.model.mxGeometry to = graph.getModel().getGeometry(b);
                com.mxgraph.model.mxGeometry route =
                        (com.mxgraph.model.mxGeometry) graph.getModel().getGeometry(edge).clone();
                route.setPoints(new java.util.ArrayList<com.mxgraph.util.mxPoint>(
                        Collections.singletonList(new com.mxgraph.util.mxPoint(
                                (from.getCenterX() + to.getCenterX()) / 2,
                                lowest + 28 + 18 * below++))));
                graph.getModel().setGeometry(edge, route);
            }
        } finally {
            graph.getModel().endUpdate();
        }
        return graph;
    }

    /** The graph's DOT, with the overlaps as dashed lines between the modules. */
    static String withOverlaps(ImportsGraph imports, ImportsOverview overview) {
        String dot = imports.toDot();
        Map<IRI, String> nodeName = new HashMap<IRI, String>();
        int at = 0;
        for (ImportsGraph.Node node : imports.getNodes()) {
            nodeName.put(node.getIri(), "n" + at++);
        }
        Map<String, String> moduleNode = new HashMap<String, String>();
        for (ImportsOverview.Row row : overview.rows()) {
            if (row.ontologyIri() != null && nodeName.containsKey(row.ontologyIri())) {
                moduleNode.put(row.name(), nodeName.get(row.ontologyIri()));
            }
        }
        StringBuilder overlaps = new StringBuilder();
        for (ImportsOverview.Overlap overlap : overview.overlaps()) {
            String a = moduleNode.get(overlap.a());
            String b = moduleNode.get(overlap.b());
            if (a != null && b != null) {
                overlaps.append("  ").append(a).append(" -> ").append(b)
                        .append(" [dir=none, style=dashed, label=\"").append(overlap.shared())
                        .append("\", color=\"").append(overlap.wordedDifferently() > 0
                                ? WORDED_DIFFERENTLY : OVERLAP).append("\"];\n");
            }
        }
        int end = dot.lastIndexOf('}');
        return end < 0 ? dot : dot.substring(0, end) + overlaps + dot.substring(end);
    }

    static String styleFor(ImportsGraph.Node node) {
        if (node.isRoot()) {
            return "rounded=1;fillColor=#DCE9F7;strokeColor=#2C5F8E;fontStyle=1;";
        }
        if (!node.isResolved()) {
            return "rounded=1;fillColor=#FDEDED;strokeColor=#B00020;fontColor=#B00020;"
                    + "dashed=1;";
        }
        return "rounded=1;fillColor=#FFFFFF;strokeColor=#78849A;";
    }
}
