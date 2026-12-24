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
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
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
 * the overlap of the imports". Each module's node says its terms and its method, and grows with
 * its axioms; beside the picture, a table of the same numbers, sortable and copied as text; and a
 * click on an import, in either, lists its terms.
 *
 * <p>N1 (1.158.0), reported: the overlaps' lines "have edge that show a number, what is the
 * number ... and is messy for ontologies that have big imports like pmdco" - 206 dashed curves
 * under PMDco's picture, crossing everything, and nothing said what the numbers were. No line
 * joins two imports now. Choosing one badges, on their own boxes, the imports sharing terms with
 * it and how many, orange where the two word some differently; the line under the picture says
 * what the number is; and Copy as DOT keeps the overlaps as dashed edges.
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
    /** The smallest the picture is shrunk to on opening: its labels are still read at 70 %. */
    static final double SMALLEST = 0.7;
    /** The colour of an overlap whose shared terms two imports word differently (D20). */
    static final String WORDED_DIFFERENTLY = "#E07B00";
    private static final String OVERLAP = "#9AA5B8";
    /** The chosen import's box, outlined (N1.1, 1.158.0). */
    static final String CHOSEN = "strokeWidth=3;strokeColor=#2C5F8E;";
    /** The box of an import sharing terms with the chosen one. */
    static final String SHARING = "fillColor=#EAF2FB;strokeColor=#2C5F8E;";
    /** The same, where the two word some of those terms differently (D20). */
    static final String SHARING_WORDED = "fillColor=#FDF0E1;strokeColor=" + WORDED_DIFFERENTLY
            + ";";

    /** The window's parts, for the dialog, and for a test to measure. */
    static final class Window {
        private final JPanel content;
        private final mxGraphComponent graph;
        private final ImportsOverviewPanel overview;
        private final SharingLine line;

        Window(JPanel content, mxGraphComponent graph, ImportsOverviewPanel overview,
                SharingLine line) {
            this.content = content;
            this.graph = graph;
            this.overview = overview;
            this.line = line;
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

        /** The line under the picture. */
        SharingLine line() {
            return line;
        }
    }

    /**
     * The line under the picture (N1.2, 1.158.0), wrapped at the picture's width and as tall as
     * that makes it. A JTextArea otherwise asks for its longest line's width before it is laid
     * out - which would widen the picture's side of the window - and keeps one line's height.
     */
    static final class SharingLine extends javax.swing.JTextArea {

        private static final long serialVersionUID = 1L;

        SharingLine(String text) {
            super(text);
            setEditable(false);
            setFocusable(false);
            setLineWrap(true);
            setWrapStyleWord(true);
            setOpaque(false);
            java.awt.Font font = javax.swing.UIManager.getFont("Label.font");
            if (font != null) {
                setFont(font.deriveFont(java.awt.Font.PLAIN));
            }
            setBorder(BorderFactory.createEmptyBorder(6, 4, 2, 4));
        }

        @Override
        public Dimension getPreferredSize() {
            java.awt.Insets insets = getInsets();
            int width = getParent() == null ? 0
                    : getParent().getWidth() - insets.left - insets.right;
            int height = getFontMetrics(getFont()).getHeight();
            if (width > 0 && getUI() != null) {
                javax.swing.text.View root = getUI().getRootView(this);
                root.setSize(width, Integer.MAX_VALUE);
                height = Math.max(height,
                        (int) Math.ceil(root.getPreferredSpan(javax.swing.text.View.Y_AXIS)));
            }
            return new Dimension(1, height + insets.top + insets.bottom);
        }

        /** Says {@code text} instead, and is laid out again for its height. */
        void say(String text) {
            setText(text);
            revalidate();
            repaint();
        }
    }

    /**
     * The badges (N1.1, 1.158.0). With an import chosen, each import sharing terms with it says
     * how many on its own box - "14 shared", orange with "1 worded differently" where the two
     * word some of them differently - and the chosen box is outlined. Choosing another puts the
     * boxes back first. Nothing joins two boxes, so nothing can cross anything.
     */
    static final class Badges {
        private final mxGraph graph;
        private final Map<String, Object> cellOf;
        private final ImportsOverview overview;
        /** Each box changed, with its label and its style before. */
        private final Map<Object, String[]> before = new LinkedHashMap<Object, String[]>();

        Badges(mxGraph graph, Map<String, Object> cellOf, ImportsOverview overview) {
            this.graph = graph;
            this.cellOf = cellOf;
            this.overview = overview;
        }

        /** Badges those sharing terms with the import called {@code name}. */
        void choose(String name) {
            com.mxgraph.model.mxIGraphModel model = graph.getModel();
            model.beginUpdate();
            try {
                for (Map.Entry<Object, String[]> each : before.entrySet()) {
                    model.setValue(each.getKey(), each.getValue()[0]);
                    model.setStyle(each.getKey(), each.getValue()[1]);
                }
                before.clear();
                Object chosen = cellOf.get(name);
                if (chosen != null) {
                    keep(model, chosen);
                    model.setStyle(chosen, styleOf(model, chosen) + CHOSEN);
                }
                for (ImportsOverview.Overlap overlap : overview.overlaps()) {
                    String other = name.equals(overlap.a()) ? overlap.b()
                            : name.equals(overlap.b()) ? overlap.a() : null;
                    Object cell = other == null ? null : cellOf.get(other);
                    if (cell == null || cell == chosen) {
                        continue;
                    }
                    keep(model, cell);
                    model.setValue(cell, model.getValue(cell) + "\n" + badge(overlap));
                    model.setStyle(cell, styleOf(model, cell)
                            + (overlap.wordedDifferently() > 0 ? SHARING_WORDED : SHARING));
                }
            } finally {
                model.endUpdate();
            }
        }

        private void keep(com.mxgraph.model.mxIGraphModel model, Object cell) {
            if (!before.containsKey(cell)) {
                before.put(cell, new String[] {String.valueOf(model.getValue(cell)),
                    model.getStyle(cell)});
            }
        }

        private static String styleOf(com.mxgraph.model.mxIGraphModel model, Object cell) {
            String style = model.getStyle(cell);
            return style == null ? "" : style;
        }
    }

    /** A badge's words: "14 shared", and "· 1 worded differently" where that applies. */
    static String badge(ImportsOverview.Overlap overlap) {
        return String.format(Locale.ROOT, "%,d shared", overlap.shared())
                + (overlap.wordedDifferently() == 0 ? "" : String.format(Locale.ROOT,
                        " · %,d worded differently", overlap.wordedDifferently()));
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
        // M34 (1.160.0): as tall as the usable screen and centred on the workspace, its bottom
        // - Close with it - ran under the taskbar.
        Windows.keepInside(dialog, getOWLWorkspace());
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
        // Once, when it is first laid out: a picture that does not fit its pane is laid out
        // sideways, its imports under each other, when that shows it larger - the pane is taller
        // than it is wide. Then it is shrunk to fit, down to 70 %, so no box starts cut off at an
        // edge. Seven imports side by side are three times the pane's width: the picture opened
        // on 2 1/2 of them at 70 %, without the project's own box (R7, 1.159.0). A picture still
        // larger scrolls, from the project's own box.
        component.addComponentListener(new java.awt.event.ComponentAdapter() {
            private boolean fitted;

            @Override
            public void componentResized(java.awt.event.ComponentEvent event) {
                double room = component.getViewport().getWidth() - 20;
                double high = component.getViewport().getHeight() - 20;
                if (fitted || room <= 0 || high <= 0) {
                    return;
                }
                fitted = true;
                double fits = fit(graph, room, high);
                if (fits < 1) {
                    laidOut(graph, SwingConstants.WEST);
                    double sideways = fit(graph, room, high);
                    if (sideways > fits) {
                        fits = sideways;
                    } else {
                        laidOut(graph, SwingConstants.NORTH);
                    }
                }
                if (fits < 1) {
                    graph.getView().setScale(Math.max(SMALLEST, fits));
                }
                Object own = ownBox(graph, imports);
                if (own != null) {
                    component.scrollCellToVisible(own);
                }
            }
        });

        final SharingLine line = new SharingLine(sharingLine(overview, null));
        final Badges badges = new Badges(graph, cellOf, overview);
        final ImportsOverviewPanel panel = new ImportsOverviewPanel(overview, name -> {
            Object cell = cellOf.get(name);
            if (cell != null && graph.getSelectionCell() != cell) {
                graph.setSelectionCell(cell);
                component.scrollCellToVisible(cell);
            }
            badges.choose(name);
            line.say(sharingLine(overview, name));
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

        JPanel picture = new JPanel(new BorderLayout());
        picture.add(component, BorderLayout.CENTER);
        picture.add(line, BorderLayout.SOUTH);
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, picture, panel);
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
        return new Window(content, component, panel, line);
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

    /**
     * The same, and how many of the imports are the project's own components (N1.3, 1.158.0).
     * How many pairs share terms is said under the picture, with what the number is.
     */
    static String summarise(ImportsGraph imports, ImportsOverview overview) {
        int components = 0;
        for (ImportsOverview.Row row : overview.rows()) {
            components += row.isOwnComponent() ? 1 : 0;
        }
        return summarise(imports) + (components == 0 ? "" : " · " + Counted.of(components,
                "is this project's own component", "are this project's own components"));
    }

    /**
     * The line under the picture (N1.2, 1.158.0): what the number is; with an import chosen, the
     * imports sharing terms with it, the most first.
     */
    static String sharingLine(ImportsOverview overview, String chosen) {
        ImportsOverview.Row row = null;
        boolean components = false;
        for (ImportsOverview.Row each : overview.rows()) {
            components |= each.isOwnComponent();
            if (row == null && each.name().equals(chosen)) {
                row = each;
            }
        }
        String imports = components ? "imports from elsewhere" : "imports";
        if (row == null) {
            int pairs = overview.overlaps().size();
            return pairs == 0 ? "No two " + imports + " bring the same terms."
                    : Counted.of(pairs, "pair of " + imports + " shares terms",
                            "pairs of " + imports + " share terms")
                            + ". Choose an import to see which others bring the same terms, and"
                            + " how many.";
        }
        if (row.isOwnComponent()) {
            return chosen + " is one of this project's own components. What it uses of the"
                    + " imports is not counted as shared: the overlaps are between imports from"
                    + " elsewhere.";
        }
        List<ImportsOverview.Overlap> sharing = new ArrayList<ImportsOverview.Overlap>();
        for (ImportsOverview.Overlap overlap : overview.overlaps()) {
            if (chosen.equals(overlap.a()) || chosen.equals(overlap.b())) {
                sharing.add(overlap);
            }
        }
        if (sharing.isEmpty()) {
            return chosen + " brings no term that another import brings too.";
        }
        Collections.sort(sharing, (one, other) -> one.shared() != other.shared()
                ? Integer.compare(other.shared(), one.shared())
                : otherThan(one, chosen).compareToIgnoreCase(otherThan(other, chosen)));
        List<String> named = new ArrayList<String>();
        for (ImportsOverview.Overlap overlap : sharing) {
            named.add(otherThan(overlap, chosen)
                    + String.format(Locale.ROOT, " %,d", overlap.shared())
                    + (overlap.wordedDifferently() == 0 ? "" : String.format(Locale.ROOT,
                            " (%,d worded differently)", overlap.wordedDifferently())));
        }
        return chosen + " shares terms with " + Counted.of(sharing.size(), "other import",
                "other imports") + ": " + String.join(", ", named) + ".";
    }

    private static String otherThan(ImportsOverview.Overlap overlap, String name) {
        return name.equals(overlap.a()) ? overlap.b() : overlap.a();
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

    /**
     * The graph, laid out by its imports alone: no line joins two imports that share terms
     * (N1.1, 1.158.0), and each box has room for the badge it may get. Read-only: this view is
     * for seeing the shape.
     *
     * @param cellOf filled with each module's node, by the import's name
     */
    private static mxGraph drawn(ImportsGraph imports, ImportsOverview overview,
            Map<String, Object> cellOf) {
        // "34 shared · 2 worded differently" under "obi_import · 104 terms · custom".
        Map<String, Integer> badgeRoom = new HashMap<String, Integer>();
        for (ImportsOverview.Overlap overlap : overview.overlaps()) {
            int length = badge(overlap).length();
            for (String name : new String[] {overlap.a(), overlap.b()}) {
                Integer room = badgeRoom.get(name);
                badgeRoom.put(name, room == null ? length : Math.max(room, length));
            }
        }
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
                // the box's edges at 190. And as its widest badge.
                Integer room = row == null ? null : badgeRoom.get(row.name());
                int width = Math.max(NODE_WIDTH,
                        7 * Math.max(label.length(), room == null ? 0 : room) + 24);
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
        } finally {
            graph.getModel().endUpdate();
        }
        laidOut(graph, SwingConstants.NORTH);
        return graph;
    }

    /** The graph laid out by its imports, from the project's own box towards {@code side}. */
    private static void laidOut(mxGraph graph, int side) {
        graph.getModel().beginUpdate();
        try {
            new mxHierarchicalLayout(graph, side).execute(graph.getDefaultParent());
        } finally {
            graph.getModel().endUpdate();
        }
    }

    /** The scale at which the picture, unscaled, fits {@code room} by {@code high}. */
    private static double fit(mxGraph graph, double room, double high) {
        com.mxgraph.util.mxRectangle bounds = graph.getGraphBounds();
        return Math.min(room / bounds.getWidth(), high / bounds.getHeight());
    }

    /** The project's own box: the node of the ontology whose imports are drawn. */
    static Object ownBox(mxGraph graph, ImportsGraph imports) {
        for (ImportsGraph.Node node : imports.getNodes()) {
            if (node.isRoot()) {
                return ((com.mxgraph.model.mxGraphModel) graph.getModel())
                        .getCell(node.getIri().toString());
            }
        }
        return null;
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
