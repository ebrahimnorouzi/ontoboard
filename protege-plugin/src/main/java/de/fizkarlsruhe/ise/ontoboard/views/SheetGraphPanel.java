package de.fizkarlsruhe.ise.ontoboard.views;

import com.mxgraph.swing.mxGraphComponent;
import de.fizkarlsruhe.ise.ontoboard.Counted;
import de.fizkarlsruhe.ise.ontoboard.canvas.CanvasLayouts;
import de.fizkarlsruhe.ise.ontoboard.canvas.SchemaGraph;
import de.fizkarlsruhe.ise.ontoboard.canvas.SchemaStyles;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasEdge;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasNode;
import de.fizkarlsruhe.ise.ontoboard.model.OntologyProjection;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetGraph;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Collections;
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
 *   <li>All the sheets or one; above 500 boxes, the current sheet only, and it says why. More
 *       than 500 boxes are never drawn - a sheet that makes them is not drawn at all - and it says
 *       why and what helps (1.157.0's review, finding 2).</li>
 *   <li>The rows the build could not make are listed under the graph; a click on one, or on a
 *       box, goes to its row.</li>
 * </ul>
 */
public final class SheetGraphPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    /**
     * More boxes than a person reads in one graph, and never drawn: a drawing is laid out and
     * routed on the event thread (1.157.0's review, finding 2).
     */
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
    /** The list of rows not drawn: shown only when there are some (Task 23's hand check). */
    private final JScrollPane rows = new JScrollPane(notDrawn);
    private transient SheetGraph current;
    private int generation;
    private boolean choosing;

    /**
     * Whether the last drawing is the sheet in front's, in place of all of them (S8, 1.159.0),
     * and which sheet that was: a sheet shown after it is drawn in its turn.
     */
    private boolean followsTheSheetShown;
    private String drawnFor;
    private transient Runnable whenDrawn;
    private transient Runnable whenDropped;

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
        // Painted as the board is (1.159.0): a plain canvas draws a box on Cards with no shadow.
        board = de.fizkarlsruhe.ise.ontoboard.canvas.BoardCanvas.componentFor(graph);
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
        rows.setPreferredSize(new Dimension(200, 72));
        rows.setVisible(false);
        JPanel bottom = new JPanel(new BorderLayout(0, 2));
        said.setText("<html>The graph of the sheets is drawn when this pane is shown, after a save "
                + "or a check, and on Redraw.</html>");
        bottom.add(said, BorderLayout.NORTH);
        bottom.add(rows, BorderLayout.CENTER);

        add(top, BorderLayout.NORTH);
        add(board, BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);
    }

    /**
     * The editor shows another sheet (S8, 1.159.0; 1.157.0's minor): drawn in place of all the
     * sheets, the one shown before stayed drawn, and "Choose another sheet above" meant this
     * pane's list. The sheet shown now is drawn; a sheet chosen in the list stays, as chosen.
     */
    public void sheetShown() {
        if (current != null && followsTheSheetShown
                && !java.util.Objects.equals(drawnFor, currentSheet.get())) {
            draw();
        }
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
                    if (whenDropped != null) {
                        whenDropped.run();
                    }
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
        boolean inTheirPlace = false;
        // S8 (1.159.0): in place of them all, the drawing is the sheet in front's, and follows it.
        followsTheSheetShown = sheet == null && wanted.size() > MOST_BOXES;
        drawnFor = followsTheSheetShown ? currentSheet.get() : null;
        if (followsTheSheetShown) {
            String here = drawnFor;
            if (here != null && current.sheets().contains(here)) {
                wanted = current.onCanvas(show, here);
                sheet = here;
                inTheirPlace = true;
                status.append("The sheets make more than " + MOST_BOXES + " boxes, too many "
                        + "to read in one graph: drawing ").append(escape(here))
                        .append(" only. Show another sheet's tab to draw that one, or choose a "
                                + "sheet in this pane's list.");
            }
        }
        if (wanted.size() > MOST_BOXES) {
            // 1.157.0's review, finding 2: never more than MOST_BOXES. A sheet chosen above, or
            // the current one in the place of all of them, was drawn whatever its size - projected,
            // laid out and routed here, on the event thread, each time the pane drew - and a
            // sheet of thousands of rows froze Protégé. Nothing is drawn, the graph is emptied so
            // that the drawing before is not taken for this one, and the pane says why.
            status.setLength(0);
            status.append(tooManyBoxes(sheet, inTheirPlace, wanted.size(), show));
            graph.getView().setScale(1);
            render(new Projection(Collections.<CanvasNode>emptyList(),
                    Collections.<CanvasEdge>emptyList()));
            graph.refresh();
        } else {
            Projection projection = OntologyProjection.project(current.ontology(show), wanted,
                    false);
            graph.getView().setScale(1);
            render(projection);
            CanvasLayouts.apply(graph, CanvasLayouts.Algorithm.HIERARCHICAL);
            graph.routeEdges();
            fitToThePane();
            graph.refresh();
            showTheTop();
            if (status.length() == 0) {
                status.append(Counted.of(projection.getNodes().size(), "box", "boxes"))
                        .append(" from the sheets").append(show ? " and the ontology" : "")
                        .append('.');
            }
        }
        notDrawnRows.clear();
        for (SheetGraph.NotDrawn row : current.notDrawn()) {
            notDrawnRows.addElement(row);
        }
        rows.setVisible(!notDrawnRows.isEmpty());
        revalidate();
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
     * Draws {@code projection} in the place of what was drawn. The graph is read-only - its boxes
     * cannot be deleted - and the board's render takes a box no longer wanted away by deleting
     * it: that is allowed while it draws. The boxes of the sheet drawn before stayed, and a box
     * wanted again was drawn twice, the new one under a number its row was not found by
     * (1.157.0's review, finding 2).
     */
    private void render(Projection projection) {
        graph.setCellsDeletable(true);
        try {
            graph.render(projection, new CanvasLayout());
        } finally {
            graph.setCellsDeletable(false);
        }
    }

    /**
     * What the pane says when what is wanted is more than {@link #MOST_BOXES}: the sheet, or the
     * sheets, how many boxes, and what helps (1.157.0's review, finding 2).
     *
     * @param sheet the sheet wanted; null for all of them
     * @param inTheirPlace whether {@code sheet} is the current one, wanted in the place of all
     *     the sheets, which make more than {@link #MOST_BOXES} too
     */
    private static String tooManyBoxes(String sheet, boolean inTheirPlace, int boxes,
            boolean ontologyShown) {
        StringBuilder said = new StringBuilder();
        if (sheet == null) {
            said.append("The sheets make ").append(Counted.of(boxes, "box", "boxes"))
                    .append(", more than ").append(MOST_BOXES);
        } else if (inTheirPlace) {
            said.append("The sheets make more than ").append(MOST_BOXES)
                    .append(" boxes, and the sheet ").append(escape(sheet)).append(" alone makes ")
                    .append(Counted.of(boxes, "box", "boxes"));
        } else {
            said.append("The sheet ").append(escape(sheet)).append(" makes ")
                    .append(Counted.of(boxes, "box", "boxes")).append(", more than ")
                    .append(MOST_BOXES);
        }
        // Show the ontology adds the classes above the sheets' types: boxes of their own.
        // "Above" was this pane's list, and read as the editor's tabs (S8, 1.159.0).
        return said.append(" - too many to read in one graph - so ")
                .append(sheet == null ? "they are" : "it is").append(" not drawn. ")
                .append(sheet == null ? "Choose a sheet in this pane's list"
                        : inTheirPlace ? "Show another sheet's tab, or choose a sheet in this "
                                + "pane's list"
                        : "Choose another sheet in this pane's list")
                .append(ontologyShown ? ", or turn off Show the ontology, which adds boxes." : ".")
                .toString();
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

    /**
     * The first view of a drawing: its topmost box - a root of the hierarchy - at the top of the
     * pane, centred. A large graph's top left corner can hold no box at all (Task 23's hand
     * check, pizza-bfo's knowledge graph with its ontology).
     */
    private void showTheTop() {
        com.mxgraph.view.mxCellState top = null;
        for (Object cell : graph.getChildVertices(graph.getDefaultParent())) {
            com.mxgraph.view.mxCellState state = graph.getView().getState(cell);
            if (state != null && (top == null || state.getY() < top.getY()
                    || (state.getY() == top.getY() && state.getX() < top.getX()))) {
                top = state;
            }
        }
        if (top == null) {
            return;
        }
        board.validate();
        java.awt.Rectangle view = board.getViewport().getViewRect();
        int x = (int) Math.max(0, top.getCenterX() - view.width / 2.0);
        int y = (int) Math.max(0, top.getY() - 10);
        board.getGraphControl().scrollRectToVisible(new java.awt.Rectangle(x, y, view.width,
                view.height));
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

    /**
     * For a test: runs when a build's result is dropped because a newer one was asked for while
     * it built. Waited for, it shows the drop happened, where a sleep could end before the older
     * build's result came back (1.159.0, Task 2's sweep).
     */
    void whenDropped(Runnable then) {
        whenDropped = then;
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
