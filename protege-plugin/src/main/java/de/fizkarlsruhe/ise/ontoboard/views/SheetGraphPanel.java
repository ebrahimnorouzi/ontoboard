package de.fizkarlsruhe.ise.ontoboard.views;

import com.mxgraph.swing.mxGraphComponent;
import de.fizkarlsruhe.ise.ontoboard.Counted;
import de.fizkarlsruhe.ise.ontoboard.canvas.CanvasLayouts;
import de.fizkarlsruhe.ise.ontoboard.canvas.SchemaGraph;
import de.fizkarlsruhe.ise.ontoboard.canvas.SchemaStyles;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.model.OntologyProjection;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetGraph;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;

/**
 * The sheets' graph, beside the sheets in the sheet editor (F2, 1.157.0, N27 N28 N29).
 *
 * <p>Asked for: "I want to have OntoBoard Sheet equipped with the KG visualisation so that after
 * editing the sheet we can see the KG visualisation for only the sheets and with the option to
 * add the ontology (show or not)". Drawn by the board's own renderer - its boxes, its lines, its
 * literal boxes - from a {@link SheetGraph}: the sheets as the build makes them, in a scratch
 * ontology, built off the event thread because building every sheet takes ROBOT's time.
 *
 * <ul>
 *   <li>Drawn when asked to: the editor asks when the pane is shown, after a save or a check,
 *       and on <i>Redraw</i>. A newer request drops an older one's result.</li>
 *   <li><i>Show the ontology</i> adds the classes above the sheets', without building again.</li>
 *   <li>All the sheets or one; above 500 boxes, the current sheet only, and it says why.</li>
 *   <li>The rows the build could not make are listed under the graph; a click on one, or on a
 *       box, goes to its row.</li>
 * </ul>
 */
public final class SheetGraphPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    /** More boxes than a person reads in one graph. */
    static final int MOST_BOXES = 500;
    private static final String ALL = "All sheets";

    private final transient Supplier<SheetGraph> build;
    private final transient Consumer<SheetGraph.SheetRow> goTo;
    private final transient Supplier<String> currentSheet;
    private final SchemaGraph graph = new SchemaGraph();
    private final mxGraphComponent board;
    private final JCheckBox showTheOntology = new JCheckBox("Show the ontology");
    private final JComboBox<String> which = new JComboBox<String>();
    private final JButton redrawButton = new JButton("Redraw");
    private final JLabel said = new JLabel();
    private final DefaultListModel<SheetGraph.NotDrawn> notDrawnRows =
            new DefaultListModel<SheetGraph.NotDrawn>();
    private final JList<SheetGraph.NotDrawn> notDrawn =
            new JList<SheetGraph.NotDrawn>(notDrawnRows);
    private transient SheetGraph current;
    private int generation;
    private boolean choosing;
    private transient Runnable whenDrawn;

    /**
     * @param build the scratch build of the sheets as the editor holds them; run off the event
     *     thread
     * @param goTo where a click on a box, or on a row not drawn, leads: its sheet and row
     * @param currentSheet the sheet the editor shows, drawn alone above {@link #MOST_BOXES}
     */
    public SheetGraphPanel(Supplier<SheetGraph> build, Consumer<SheetGraph.SheetRow> goTo,
            Supplier<String> currentSheet) {
        super(new BorderLayout(0, 4));
        this.build = build;
        this.goTo = goTo;
        this.currentSheet = currentSheet;
        SchemaStyles.install(graph);
        graph.setCellsEditable(false);
        graph.setCellsDeletable(false);
        graph.setCellsDisconnectable(false);
        board = new mxGraphComponent(graph);
        board.setConnectable(false);
        board.getViewport().setBackground(Color.decode(SchemaStyles.CANVAS_BACKGROUND));
        board.setBorder(BorderFactory.createLineBorder(new Color(0xD8, 0xDD, 0xE3)));
        board.getGraphControl().addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                goToBox(board.getCellAt(event.getX(), event.getY()));
            }
        });

        which.addItem(ALL);
        which.addActionListener(event -> {
            if (!choosing) {
                draw();
            }
        });
        showTheOntology.setToolTipText("Adds the classes above the sheets' types, from the "
                + "ontology and its imports");
        showTheOntology.addActionListener(event -> draw());
        redrawButton.setToolTipText("Builds the sheets again, as they are now, and draws them");
        redrawButton.addActionListener(event -> redraw());
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        top.add(showTheOntology);
        top.add(which);
        top.add(redrawButton);

        notDrawn.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        notDrawn.setVisibleRowCount(3);
        notDrawn.setToolTipText("A row the build could not make: a click goes to it");
        notDrawn.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                int at = notDrawn.locationToIndex(event.getPoint());
                if (at >= 0) {
                    goToNotDrawn(at);
                }
            }
        });
        JScrollPane rows = new JScrollPane(notDrawn);
        rows.setPreferredSize(new Dimension(200, 72));
        JPanel bottom = new JPanel(new BorderLayout(0, 2));
        said.setText("<html>The graph of the sheets is drawn when this pane is shown, after a save "
                + "or a check, and on Redraw.</html>");
        bottom.add(said, BorderLayout.NORTH);
        bottom.add(rows, BorderLayout.CENTER);

        add(top, BorderLayout.NORTH);
        add(board, BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);
    }

    /** Builds the sheets again, off the event thread, and draws them; a newer call wins. */
    public void redraw() {
        final int mine = ++generation;
        said.setText("Building the graph...");
        new SwingWorker<SheetGraph, Void>() {
            @Override
            protected SheetGraph doInBackground() {
                return build.get();
            }

            @Override
            protected void done() {
                if (mine != generation) {
                    // A newer request was made while this one built: its result is dropped.
                    return;
                }
                SheetGraph built;
                try {
                    built = get();
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (ExecutionException failed) {
                    Throwable cause = failed.getCause() == null ? failed : failed.getCause();
                    said.setText("<html>The sheets could not be built: "
                            + escape(String.valueOf(cause.getMessage())) + "</html>");
                    return;
                }
                if (built == null) {
                    said.setText("There are no sheets to draw.");
                    return;
                }
                current = built;
                refillSheets();
                draw();
            }
        }.execute();
    }

    private void refillSheets() {
        choosing = true;
        try {
            Object was = which.getSelectedItem();
            which.removeAllItems();
            which.addItem(ALL);
            for (String sheet : current.sheets()) {
                which.addItem(sheet);
            }
            which.setSelectedItem(was != null && current.sheets().contains(was) ? was : ALL);
        } finally {
            choosing = false;
        }
    }

    /** Draws the last build, as the choices above it say; builds nothing. */
    private void draw() {
        if (current == null) {
            return;
        }
        boolean show = showTheOntology.isSelected();
        Object chosen = which.getSelectedItem();
        String sheet = chosen == null || ALL.equals(chosen) ? null : chosen.toString();
        Set<String> wanted = current.onCanvas(show, sheet);
        StringBuilder status = new StringBuilder();
        if (sheet == null && wanted.size() > MOST_BOXES) {
            String here = currentSheet.get();
            if (here != null && current.sheets().contains(here)) {
                wanted = current.onCanvas(show, here);
                status.append("The sheets make more than " + MOST_BOXES + " boxes, too many "
                        + "to read in one graph: drawing ").append(escape(here))
                        .append(" only. Choose another sheet above.");
            }
        }
        Projection projection = OntologyProjection.project(current.ontology(show), wanted,
                false);
        graph.getView().setScale(1);
        graph.render(projection, new CanvasLayout());
        CanvasLayouts.apply(graph, CanvasLayouts.Algorithm.HIERARCHICAL);
        graph.routeEdges();
        fitToThePane();
        graph.refresh();
        notDrawnRows.clear();
        for (SheetGraph.NotDrawn row : current.notDrawn()) {
            notDrawnRows.addElement(row);
        }
        if (status.length() == 0) {
            status.append(Counted.of(projection.getNodes().size(), "box", "boxes"))
                    .append(" from the sheets").append(show ? " and the ontology" : "")
                    .append('.');
        }
        int failed = current.notDrawn().size();
        if (failed > 0) {
            status.append(' ').append(Counted.of(failed, "row", "rows"))
                    .append(failed == 1 ? " could not be built and is" : " could not be built and are")
                    .append(" not drawn: below.");
        }
        if (current.hasAnnotationColumns()) {
            status.append(" Annotation columns are not drawn.");
        }
        said.setText("<html>" + status + "</html>");
        if (whenDrawn != null) {
            whenDrawn.run();
        }
    }

    /**
     * A graph a little wider than its pane is shrunk to fit it, down to 70 %, as Imports graph
     * is, so that no box starts cut off at the edge; a larger one scrolls.
     */
    private void fitToThePane() {
        double room = board.getViewport().getWidth() - 20;
        // To its right edge, margin and all: a graph's bounds start where its first box does.
        com.mxgraph.util.mxRectangle bounds = graph.getGraphBounds();
        double wide = bounds.getX() + bounds.getWidth();
        if (room > 0 && wide > room) {
            graph.getView().setScale(Math.max(0.7, room / wide));
        }
    }

    /** Goes to the row a box's term was made on, if a row made it. */
    void goToBox(Object cell) {
        String id = cell == null ? null : graph.getIdForCell(cell);
        SheetGraph.SheetRow row = id == null || current == null ? null : current.rowOf(id);
        if (row != null) {
            goTo.accept(row);
        }
    }

    /** Goes to a row the build could not make. */
    void goToNotDrawn(int index) {
        if (index >= 0 && index < notDrawnRows.getSize()) {
            goTo.accept(notDrawnRows.get(index).where());
        }
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // ---------------------------------------------------------------- for the editor and tests

    /** Runs after each drawing. */
    void whenDrawn(Runnable then) {
        whenDrawn = then;
    }

    SchemaGraph graph() {
        return graph;
    }

    mxGraphComponent board() {
        return board;
    }

    JCheckBox showTheOntology() {
        return showTheOntology;
    }

    JList<SheetGraph.NotDrawn> notDrawn() {
        return notDrawn;
    }

    /** What the pane says, as plain text. */
    String said() {
        return said.getText().replaceAll("<[^>]+>", "");
    }
}
