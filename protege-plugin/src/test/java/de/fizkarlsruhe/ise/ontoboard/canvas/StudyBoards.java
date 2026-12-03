package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.mxgraph.model.mxGeometry;
import de.fizkarlsruhe.ise.ontoboard.layout.BoardSections;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasEdge;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasNode;
import de.fizkarlsruhe.ise.ontoboard.model.NodeKind;
import de.fizkarlsruhe.ise.ontoboard.model.OntologyProjection;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import de.fizkarlsruhe.ise.ontoboard.model.UmlBoard;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.io.FileDocumentSource;
import org.semanticweb.owlapi.model.MissingImportHandlingStrategy;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyLoaderConfiguration;

/**
 * The two boards of the studies, drawn as the board draws them (1.157.0, H7): the egg-boiling
 * board as the study left it after a task, and the pizzeria of pizza-bfo's release, as a new board
 * opens it. Each with what it was drawn from, so that it can be drawn again as the board draws
 * itself after an arrangement.
 */
final class StudyBoards {

    /** The board's own words for the most terms a board shows: {@code SchemaCanvasView}'s. */
    private static final int EVERYTHING_LIMIT = 1500;

    /** A drawn board, and what it was drawn from. */
    static final class Board {
        final String name;
        final SchemaGraph graph;
        final Projection projection;
        final CanvasLayout layout;
        /** What it was drawn from, when it was drawn from an ontology; null for the egg board. */
        final OWLOntology ontology;

        Board(String name, SchemaGraph graph, Projection projection, CanvasLayout layout) {
            this(name, graph, projection, layout, null);
        }

        Board(String name, SchemaGraph graph, Projection projection, CanvasLayout layout,
                OWLOntology ontology) {
            this.name = name;
            this.graph = graph;
            this.projection = projection;
            this.layout = layout;
            this.ontology = ontology;
        }
    }

    private StudyBoards() {
    }

    /**
     * The egg-boiling study board after that task, from {@code fixture-egg-board-after-<task>.tsv}:
     * frames, notes and boxes where they stood, in the order the projection had them - routes
     * break ties by it - and the lines drawn. Not routed.
     */
    static Board egg(String task) throws Exception {
        String resource = "/fixture-egg-board-after-" + task + ".tsv";
        Map<String, String> prefixes = new LinkedHashMap<String, String>();
        List<CanvasNode> nodes = new ArrayList<CanvasNode>();
        List<CanvasEdge> edges = new ArrayList<CanvasEdge>();
        CanvasLayout layout = new CanvasLayout();
        InputStream in = StudyBoards.class.getResourceAsStream(resource);
        assertNotNull(in, resource);
        BufferedReader rows = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        try {
            for (String row = rows.readLine(); row != null; row = rows.readLine()) {
                String[] f = row.split("\t", -1);
                if (f[0].equals("prefix")) {
                    prefixes.put(f[1], f[2]);
                } else if (f[0].equals("frame")) {
                    CanvasLayout.FrameLayout frame = new CanvasLayout.FrameLayout();
                    frame.id = f[1];
                    frame.x = Double.parseDouble(f[2]);
                    frame.y = Double.parseDouble(f[3]);
                    frame.w = Double.parseDouble(f[4]);
                    frame.h = Double.parseDouble(f[5]);
                    frame.label = f[6];
                    frame.pattern = f[7].isEmpty() ? null : f[7];
                    layout.frames.add(frame);
                } else if (f[0].equals("note")) {
                    CanvasLayout.NoteLayout note = new CanvasLayout.NoteLayout();
                    note.id = f[1];
                    note.x = Double.parseDouble(f[2]);
                    note.y = Double.parseDouble(f[3]);
                    note.w = Double.parseDouble(f[4]);
                    note.h = Double.parseDouble(f[5]);
                    note.text = f[6].replace("\\n", "\n");
                    layout.notes.add(note);
                } else if (f[0].equals("box")) {
                    String id = full(f[1], prefixes);
                    CanvasNode node = new CanvasNode(id, NodeKind.valueOf(f[2]),
                            f[8].replace("\\n", "\n"));
                    node = f[9].isEmpty() ? node : node.withCurie(f[9]);
                    nodes.add(f[3].equals("imported") ? node.asImported() : node);
                    CanvasLayout.NodeLayout at = new CanvasLayout.NodeLayout(
                            Double.parseDouble(f[4]), Double.parseDouble(f[5]));
                    at.w = Double.parseDouble(f[6]);
                    at.h = Double.parseDouble(f[7]);
                    layout.nodes.put(id, at);
                    layout.onCanvas.add(id);
                } else if (f[0].equals("line")) {
                    edges.add(new CanvasEdge(full(f[1], prefixes), full(f[3], prefixes),
                            full(f[4], prefixes), f[5].replace("\\n", "\n"),
                            CanvasEdge.Kind.valueOf(f[2])));
                }
            }
        } finally {
            rows.close();
        }
        SchemaGraph graph = new SchemaGraph();
        Projection projection = new Projection(nodes, edges);
        graph.render(projection, layout);
        return new Board("the egg board after " + task, graph, projection, layout);
    }

    /**
     * The pizzeria: pizza-bfo's release, {@code kg-pizzabfo/releases/1.0.0/pizzabfo.owl}, every term
     * a new board shows drawn UML-like, as a board opens it with the default look. Not arranged.
     */
    static Board pizzeria() throws Exception {
        File file = new File("src/test/resources/kg-pizzabfo/releases/1.0.0/pizzabfo.owl");
        OWLOntology ontology = OWLManager.createOWLOntologyManager().loadOntologyFromOntologyDocument(
                new FileDocumentSource(file), new OWLOntologyLoaderConfiguration()
                        .setMissingImportHandlingStrategy(MissingImportHandlingStrategy.SILENT));
        List<String> terms = OntologyProjection.termsToShow(ontology,
                Collections.<String>emptySet());
        Projection projection = UmlBoard.draw(ontology, new HashSet<String>(
                terms.subList(0, Math.min(terms.size(), EVERYTHING_LIMIT))), false, false);
        CanvasLayout layout = new CanvasLayout();
        layout.onCanvas.addAll(terms.subList(0, Math.min(terms.size(), EVERYTHING_LIMIT)));
        SchemaGraph graph = new SchemaGraph();
        graph.render(projection, layout);
        return new Board("the pizzeria", graph, projection, layout, ontology);
    }

    /**
     * Arranges the board as Arrange does. The Outline: its plan, routed; its sections framed as
     * {@code SchemaCanvasView.frameSections} frames them; the board drawn again and routed, as the
     * view's refresh does. Any other: {@link CanvasLayouts#apply}, and nothing more - what it leaves
     * is what Arrange shows.
     */
    static void arrange(Board board, CanvasLayouts.Algorithm algorithm) {
        if (algorithm != CanvasLayouts.Algorithm.SECTIONS) {
            CanvasLayouts.apply(board.graph, algorithm, BoardLook.defaults());
            return;
        }
        List<BoardSections.Section> sections = CanvasLayouts.applySections(board.graph);
        capture(board);
        for (java.util.Iterator<CanvasLayout.FrameLayout> frames = board.layout.frames.iterator();
                frames.hasNext();) {
            CanvasLayout.FrameLayout frame = frames.next();
            if (frame.id != null && frame.id.startsWith(CanvasLayouts.SECTION_PREFIX)) {
                frames.remove();
            }
        }
        for (BoardSections.Section section : sections) {
            CanvasLayout.FrameLayout frame = new CanvasLayout.FrameLayout();
            frame.id = CanvasLayouts.SECTION_PREFIX
                    + section.label.toLowerCase(Locale.ROOT).replace(' ', '-');
            frame.label = section.label;
            frame.x = section.x;
            frame.y = section.y;
            frame.w = section.w;
            frame.h = section.h;
            frame.stroke = "#B35C00";
            board.layout.frames.add(frame);
        }
        board.graph.render(board.projection, board.layout);
        board.graph.routeEdges();
    }

    /** Where every box, frame and note stands now, into the layout, as the view captures them. */
    private static void capture(Board board) {
        SchemaGraph graph = board.graph;
        for (Object vertex : graph.getChildVertices(graph.getDefaultParent())) {
            String id = graph.getIdForCell(vertex);
            mxGeometry at = graph.getModel().getGeometry(vertex);
            if (id == null || at == null) {
                continue;
            }
            if (!SchemaGraph.isAnnotationId(id)) {
                CanvasLayout.NodeLayout node = new CanvasLayout.NodeLayout(at.getX(), at.getY());
                node.w = at.getWidth();
                node.h = at.getHeight();
                board.layout.nodes.put(id, node);
                continue;
            }
            for (CanvasLayout.FrameLayout frame : board.layout.frames) {
                if (id.equals(frame.id)) {
                    frame.x = at.getX();
                    frame.y = at.getY();
                    frame.w = at.getWidth();
                    frame.h = at.getHeight();
                }
            }
            for (CanvasLayout.NoteLayout note : board.layout.notes) {
                if (id.equals(note.id)) {
                    note.x = at.getX();
                    note.y = at.getY();
                    note.w = at.getWidth();
                    note.h = at.getHeight();
                }
            }
        }
    }

    private static String full(String text, Map<String, String> prefixes) {
        String full = text;
        for (Map.Entry<String, String> prefix : prefixes.entrySet()) {
            full = full.replace(prefix.getKey(), prefix.getValue());
        }
        return full;
    }
}
