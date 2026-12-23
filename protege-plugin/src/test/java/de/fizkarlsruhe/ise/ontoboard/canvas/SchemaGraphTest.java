package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mxgraph.model.mxCell;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasEdge;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasNode;
import de.fizkarlsruhe.ise.ontoboard.model.NodeKind;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;

class SchemaGraphTest {

    private static final String PERSON = "http://example.org/tiny#Person";
    private static final String AGENT = "http://example.org/tiny#Agent";

    private static Projection twoClassesWithSubClassEdge() {
        return new Projection(
                Arrays.asList(
                        new CanvasNode(PERSON, NodeKind.CLASS, "Person"),
                        new CanvasNode(AGENT, NodeKind.CLASS, "Agent")),
                Collections.singletonList(
                        new CanvasEdge("sub|1", PERSON, AGENT, "", CanvasEdge.Kind.SUBCLASS)));
    }

    @Test
    void rendersOneCellPerNodeAndEdge() {
        SchemaGraph graph = new SchemaGraph();
        graph.render(twoClassesWithSubClassEdge(), new CanvasLayout());

        assertNotNull(graph.getCellForId(PERSON));
        assertNotNull(graph.getCellForId(AGENT));
        assertNotNull(graph.getCellForId("sub|1"));
        assertEquals("Person", ((mxCell) graph.getCellForId(PERSON)).getValue());
    }

    @Test
    void placesNodesAtTheirStoredLayoutPosition() {
        CanvasLayout layout = new CanvasLayout();
        layout.nodes.put(PERSON, new CanvasLayout.NodeLayout(310, 190));

        SchemaGraph graph = new SchemaGraph();
        graph.render(twoClassesWithSubClassEdge(), layout);

        mxCell person = (mxCell) graph.getCellForId(PERSON);
        assertEquals(310.0, person.getGeometry().getX());
        assertEquals(190.0, person.getGeometry().getY());
    }

    @Test
    void mapsCellsBackToTheirEntityIri() {
        SchemaGraph graph = new SchemaGraph();
        graph.render(twoClassesWithSubClassEdge(), new CanvasLayout());

        assertEquals(PERSON, graph.getIdForCell(graph.getCellForId(PERSON)));
        assertNull(graph.getIdForCell(null));
    }

    @Test
    void reRenderingReplacesRatherThanAccumulatesCells() {
        SchemaGraph graph = new SchemaGraph();
        graph.render(twoClassesWithSubClassEdge(), new CanvasLayout());
        graph.render(twoClassesWithSubClassEdge(), new CanvasLayout());

        Object[] children = com.mxgraph.model.mxGraphModel
                .getChildren(graph.getModel(), graph.getDefaultParent());
        assertEquals(3, children.length, "expected 2 vertices + 1 edge, not duplicates");
    }

    @Test
    void graphIsConfiguredForDirectManipulation() {
        SchemaGraph graph = new SchemaGraph();
        assertTrue(graph.isCellsMovable(), "nodes must be draggable");
        assertFalse(graph.isAllowDanglingEdges(), "an edge with one end is not an axiom");
        assertFalse(graph.isCellsDisconnectable(),
                "detaching an edge endpoint would silently orphan an axiom");
        // Editable since 1.66.0, and the refusal this used to express now lives in the predicate
        // rather than in the flag - see onlyNotesAndFramesCanBeEditedInPlace. The concern was never
        // sticky notes: it was that renaming a TERM in place would change what the board says
        // without changing the ontology.
        assertTrue(graph.isCellsEditable(), "a sticky note is retyped by double-clicking it");
        assertFalse(graph.isCellsCloneable(),
                "mxCell.clone copies the id, so a Ctrl+drag would forge a second node for one IRI");
        assertFalse(graph.isDropEnabled(), "drag-and-drop cell splitting is not part of this task");
        assertFalse(graph.isSplitEnabled(), "edge splitting is not part of this task");
    }

    /**
     * A tooltip still carries the full IRI, and now carries more.
     *
     * <p>This asserted equality with the IRI until 1.53.0, when the tooltip became a description -
     * label, kind, markers, IRI - because returning the id meant an edge hovered as
     * {@code rest|some|http://…} and a sticky note as {@code ontoboard-note-3f2a1b9c}. The
     * requirement the old assertion existed to protect is unchanged and still checked: the short
     * visible label must not be the only thing a user can get at. {@code CanvasTooltipsTest} covers
     * the wording itself.
     */
    @Test
    void tooltipCarriesTheFullIriAsWellAsTheShortLabel() {
        SchemaGraph graph = new SchemaGraph();
        graph.render(twoClassesWithSubClassEdge(), new CanvasLayout());

        String tooltip = graph.getToolTipForCell(graph.getCellForId(PERSON));

        assertTrue(tooltip.contains(PERSON),
                "tooltip must show the full IRI even though the visible label is short: " + tooltip);
        assertTrue(tooltip.contains("Class"), tooltip);
    }

    /** An edge hovers as the axiom it stands for, not as the internal id it is keyed by. */
    @Test
    void anEdgeTooltipIsNotItsInternalId() {
        SchemaGraph graph = new SchemaGraph();
        graph.render(twoClassesWithSubClassEdge(), new CanvasLayout());

        for (Object cell : graph.getChildCells(graph.getDefaultParent(), false, true)) {
            String id = graph.getIdForCell(cell);
            String tooltip = graph.getToolTipForCell(cell);
            assertFalse(tooltip.equals(id),
                    "an edge still hovers as its own id: " + tooltip);
            assertTrue(tooltip.contains("subClassOf"), tooltip);
        }
    }
    // ---------- markers ----------

    /**
     * An unsatisfiable class takes the namespace colour's channel. Which vocabulary a term came
     * from stops mattering the moment a reasoner says it can have no instances, and an error
     * visible only to somebody who knows which shade of blue to look for is not visible.
     */
    @Test
    void anUnsatisfiableClassIsDrawnInRedRatherThanItsNamespaceColour() {
        CanvasNode broken = new CanvasNode("http://example.org/o#Impossible", NodeKind.CLASS,
                "Impossible", null, true);
        CanvasNode ordinary = new CanvasNode("http://example.org/o#Fine", NodeKind.CLASS, "Fine");

        String brokenStyle = SchemaGraph.styleForTesting(broken);
        String ordinaryStyle = SchemaGraph.styleForTesting(ordinary);

        assertTrue(brokenStyle.contains(SchemaStyles.UNSATISFIABLE_STROKE), brokenStyle);
        assertFalse(ordinaryStyle.contains(SchemaStyles.UNSATISFIABLE_STROKE), ordinaryStyle);
    }

    /**
     * An imported term is drawn faded, and keeps everything else it was saying.
     *
     * <p>Opacity is the only free channel on a node: the shape says what kind of thing it is, the
     * stroke colour says which namespace, the border weight says there is a note, and a dash would read
     * as "inferred". A fade that took one of those with it would trade one piece of information for
     * another.
     */
    @Test
    void anImportedTermIsDrawnFaded() {
        CanvasNode imported = new CanvasNode("http://purl.obolibrary.org/obo/BFO_0000002",
                NodeKind.CLASS, "continuant").asImported();

        String style = SchemaGraph.styleForTesting(imported);

        assertTrue(style.contains("opacity=" + SchemaStyles.IMPORTED_OPACITY), style);
        assertFalse(style.contains("dashed"), "a dash on a node would read as inferred: " + style);
    }

    /** Imported and noted at once is an ordinary state, and both marks have to survive. */
    @Test
    void anImportedTermWithANoteKeepsBothMarks() {
        CanvasNode both = new CanvasNode("http://purl.obolibrary.org/obo/BFO_0000002",
                NodeKind.CLASS, "continuant",
                java.util.Collections.singletonList("we use this as our root")).asImported();

        String style = SchemaGraph.styleForTesting(both);

        assertTrue(style.contains("opacity=" + SchemaStyles.IMPORTED_OPACITY), style);
        assertTrue(style.contains("strokeWidth=" + SchemaStyles.NOTED_STROKE_WIDTH), style);
    }

    @Test
    void aLocalTermIsNotFaded() {
        String style = SchemaGraph.styleForTesting(
                new CanvasNode("http://example.org/o#Mine", NodeKind.CLASS, "Mine"));

        assertFalse(style.contains("opacity"), style);
    }

    /**
     * Only board furniture can be renamed by double-clicking it.
     *
     * <p>The predicate is the whole of the safety here. {@code setCellsEditable} was false outright,
     * which refused the ordinary gesture of retyping a sticky note in order to prevent a much worse
     * one: a term's label is its {@code rdfs:label}, so letting a double click rewrite it would let
     * somebody change what the board displays without changing the ontology - the canvas showing one
     * thing and the file saying another, which is the single lie this projection must never tell.
     */
    @Test
    void onlyNotesAndFramesCanBeEditedInPlace() {
        SchemaGraph graph = new SchemaGraph();
        CanvasLayout layout = new CanvasLayout();
        String term = "http://example.org/o#Pizza";
        layout.nodes.put(term, new CanvasLayout.NodeLayout(0, 0));

        CanvasLayout.NoteLayout note = new CanvasLayout.NoteLayout();
        note.id = SchemaGraph.NOTE_ID_PREFIX + "1";
        note.text = "check this";
        layout.notes.add(note);

        CanvasLayout.FrameLayout frame = new CanvasLayout.FrameLayout();
        frame.id = SchemaGraph.FRAME_ID_PREFIX + "1";
        frame.label = "Toppings";
        frame.w = 200;
        frame.h = 120;
        layout.frames.add(frame);

        graph.render(new Projection(
                java.util.Collections.singletonList(
                        new CanvasNode(term, NodeKind.CLASS, "Pizza")),
                java.util.Collections.<CanvasEdge>emptyList()), layout);

        assertTrue(graph.isCellEditable(graph.getCellForId(note.id)), "a sticky note");
        assertTrue(graph.isCellEditable(graph.getCellForId(frame.id)), "a frame");
        assertFalse(graph.isCellEditable(graph.getCellForId(term)),
                "a term's label is its rdfs:label and is not editable by double click");
        assertFalse(graph.isCellEditable(null), "null");
    }

    /** An edge is an axiom too, and its label is the property it stands for. */
    @Test
    void anEdgeCannotBeEditedInPlace() {
        SchemaGraph graph = new SchemaGraph();
        CanvasLayout layout = new CanvasLayout();
        String a = "http://example.org/o#A";
        String b = "http://example.org/o#B";
        layout.nodes.put(a, new CanvasLayout.NodeLayout(0, 0));
        layout.nodes.put(b, new CanvasLayout.NodeLayout(0, 200));
        graph.render(new Projection(
                java.util.Arrays.asList(new CanvasNode(a, NodeKind.CLASS, "A"),
                        new CanvasNode(b, NodeKind.CLASS, "B")),
                java.util.Collections.singletonList(
                        new CanvasEdge("sub|1", a, b, "", CanvasEdge.Kind.SUBCLASS))), layout);

        assertFalse(graph.isCellEditable(graph.getCellForId("sub|1")));
    }

    /** A Ctrl+drag must not be able to forge a second cell claiming to be the same term. */
    @Test
    void cellsCannotBeCloned() {
        assertFalse(new SchemaGraph().isCellsCloneable(),
                "mxCell.clone copies the id, so a clone would be a second node with one IRI");
    }

    @Test
    void aNotedTermGetsTheHeavierBorderAndKeepsItsNamespaceColour() {
        CanvasNode noted = new CanvasNode("http://example.org/o#Noted", NodeKind.CLASS,
                "Noted", java.util.Collections.singletonList("the parent is provisional"));

        String style = SchemaGraph.styleForTesting(noted);

        assertTrue(style.contains("strokeWidth=" + SchemaStyles.NOTED_STROKE_WIDTH), style);
        assertFalse(style.contains(SchemaStyles.UNSATISFIABLE_STROKE), style);
    }

    /** Both at once is an ordinary state, and the error has to win the colour. */
    @Test
    void anUnsatisfiableTermThatAlsoHasANoteIsStillDrawnAsAnError() {
        CanvasNode both = new CanvasNode("http://example.org/o#Both", NodeKind.CLASS,
                "Both", java.util.Collections.singletonList("needs review"), true);

        String style = SchemaGraph.styleForTesting(both);

        assertTrue(style.contains(SchemaStyles.UNSATISFIABLE_STROKE), style);
        assertTrue(style.contains("strokeWidth=" + SchemaStyles.NOTED_STROKE_WIDTH), style);
    }

    @Test
    void anOrdinaryTermGetsNeitherMarker() {
        String style = SchemaGraph.styleForTesting(
                new CanvasNode("http://example.org/o#Plain", NodeKind.CLASS, "Plain"));

        assertFalse(style.contains("strokeWidth="), style);
        assertFalse(style.contains(SchemaStyles.UNSATISFIABLE_STROKE), style);
    }

    // ---------- sticky notes and frames ----------

    /**
     * The canvas keys everything by id, and a note's id is generated rather than an IRI. Anything
     * that treats a cell as a term - selection, axiom removal, expanding neighbours - has to be
     * able to tell them apart, and asking the ontology would answer "not found" both for a note
     * and for a term somebody has just deleted.
     */
    @Test
    void notesAndFramesAreRecognisableByTheirIdAlone() {
        assertTrue(SchemaGraph.isAnnotationId(SchemaGraph.NOTE_ID_PREFIX + "abc123"));
        assertTrue(SchemaGraph.isAnnotationId(SchemaGraph.FRAME_ID_PREFIX + "abc123"));
    }

    @Test
    void anIriIsNotAnAnnotation() {
        assertFalse(SchemaGraph.isAnnotationId("http://example.org/o#Person"));
        assertFalse(SchemaGraph.isAnnotationId("http://purl.obolibrary.org/obo/IAO_0000116"));
        assertFalse(SchemaGraph.isAnnotationId(null));
        assertFalse(SchemaGraph.isAnnotationId(""));
    }

    /** The two prefixes must not be confusable with each other or with anything else. */
    @Test
    void theTwoPrefixesAreDistinct() {
        assertFalse(SchemaGraph.NOTE_ID_PREFIX.equals(SchemaGraph.FRAME_ID_PREFIX));
        assertFalse(SchemaGraph.NOTE_ID_PREFIX.startsWith(SchemaGraph.FRAME_ID_PREFIX));
        assertFalse(SchemaGraph.FRAME_ID_PREFIX.startsWith(SchemaGraph.NOTE_ID_PREFIX));
    }

    /**
     * An unpositioned box must not land on a frame. Only node boxes counted as taken, so the first
     * free slot on a board holding an imported pattern's frame at (60,60) was (40,40) - across the
     * frame's label band - and every derived node of the pattern piled on top of it.
     */
    @Test
    void anUnpositionedNodeIsNotPlacedOnAFrame() {
        CanvasLayout layout = new CanvasLayout();
        CanvasLayout.FrameLayout frame = new CanvasLayout.FrameLayout();
        frame.id = SchemaGraph.FRAME_ID_PREFIX + "1";
        frame.label = "Imported pattern";
        frame.x = 60;
        frame.y = 60;
        frame.w = 640;
        frame.h = 280;
        layout.frames.add(frame);
        layout.nodes.put(AGENT, new CanvasLayout.NodeLayout(100, 140));

        SchemaGraph graph = new SchemaGraph();
        graph.render(twoClassesWithSubClassEdge(), layout);

        mxCell person = (mxCell) graph.getCellForId(PERSON);
        java.awt.geom.Rectangle2D box = new java.awt.geom.Rectangle2D.Double(
                person.getGeometry().getX(), person.getGeometry().getY(),
                person.getGeometry().getWidth(), person.getGeometry().getHeight());
        assertFalse(box.intersects(frame.x, frame.y, frame.w, frame.h),
                "an unpositioned node was put on the frame at " + box);
    }

    // ---------- drawing again changes only what changed (1.131.0) ----------

    /**
     * Every cell was removed and inserted again on every drawing: 1.2 seconds after each edit on
     * a board of 660 terms. What did not change keeps its cell now.
     */
    @Test
    void drawingTheSameAgainKeepsEveryCell() {
        SchemaGraph graph = new SchemaGraph();
        graph.render(twoClassesWithSubClassEdge(), new CanvasLayout());
        Object person = graph.getCellForId(PERSON);
        Object edge = graph.getCellForId("sub|1");

        graph.render(twoClassesWithSubClassEdge(), new CanvasLayout());

        assertTrue(person == graph.getCellForId(PERSON), "the same cell, not a new one");
        assertTrue(edge == graph.getCellForId("sub|1"));
        assertEquals(3, graph.getModel().getChildCount(graph.getDefaultParent()));
    }

    @Test
    void aRenamedTermKeepsItsCellAndShowsTheNewLabel() {
        SchemaGraph graph = new SchemaGraph();
        graph.render(twoClassesWithSubClassEdge(), new CanvasLayout());
        Object person = graph.getCellForId(PERSON);

        graph.render(new Projection(
                Arrays.asList(new CanvasNode(PERSON, NodeKind.CLASS, "Human"),
                        new CanvasNode(AGENT, NodeKind.CLASS, "Agent")),
                Collections.singletonList(
                        new CanvasEdge("sub|1", PERSON, AGENT, "", CanvasEdge.Kind.SUBCLASS))),
                new CanvasLayout());

        assertTrue(person == graph.getCellForId(PERSON));
        assertEquals("Human\nPerson", ((mxCell) person).getValue(),
                "what it is called, then the name in its IRI, which now says something else");
    }

    @Test
    void aTermThatIsGoneTakesItsLinesWithIt() {
        SchemaGraph graph = new SchemaGraph();
        graph.render(twoClassesWithSubClassEdge(), new CanvasLayout());

        graph.render(new Projection(
                Collections.singletonList(new CanvasNode(PERSON, NodeKind.CLASS, "Person")),
                Collections.<CanvasEdge>emptyList()), new CanvasLayout());

        assertNull(graph.getCellForId(AGENT));
        assertNull(graph.getCellForId("sub|1"));
        assertEquals(1, graph.getModel().getChildCount(graph.getDefaultParent()));
    }

    /** A box nothing placed was given a new free slot on every drawing, so it wandered. */
    @Test
    void aBoxNothingPlacedKeepsThePlaceItWasGiven() {
        SchemaGraph graph = new SchemaGraph();
        graph.render(twoClassesWithSubClassEdge(), new CanvasLayout());
        com.mxgraph.model.mxGeometry first =
                ((mxCell) graph.getCellForId(AGENT)).getGeometry();
        graph.getModel().setGeometry(graph.getCellForId(AGENT),
                new com.mxgraph.model.mxGeometry(900, 700, first.getWidth(), first.getHeight()));

        graph.render(twoClassesWithSubClassEdge(), new CanvasLayout());

        assertEquals(900.0, ((mxCell) graph.getCellForId(AGENT)).getGeometry().getX());
        assertEquals(700.0, ((mxCell) graph.getCellForId(AGENT)).getGeometry().getY());
    }

    /**
     * A box the assistant proposes stays where it is drawn once accepted, and a fold over it opens
     * then (N11, 1.158.0). Placed where a box the fold hid stands, the barbecue sauce of Task 19's
     * hand check was kept on top of pesto: what the board hides keeps its place, so a proposed box
     * is placed clear of it too.
     */
    @Test
    void aProposedBoxIsPlacedClearOfTheBoxesTheBoardHides() {
        String proposed = "urn:ontoboard:proposed:1";
        CanvasLayout layout = new CanvasLayout();
        layout.nodes.put(AGENT, new CanvasLayout.NodeLayout(100, 100));
        // Person, under Agent, folded away: not drawn, its place kept where a subclass goes.
        layout.nodes.put(PERSON, new CanvasLayout.NodeLayout(140, 180));
        SchemaGraph graph = new SchemaGraph();
        graph.placeUnder(Collections.singletonMap(proposed, AGENT));

        graph.render(new Projection(
                Arrays.asList(new CanvasNode(AGENT, NodeKind.CLASS, "Agent"),
                        new CanvasNode(proposed, NodeKind.CLASS, "pizza base").asProposed()),
                Collections.singletonList(new CanvasEdge("sub|" + proposed + "|" + AGENT,
                        proposed, AGENT, "", CanvasEdge.Kind.SUBCLASS).asProposed())), layout);

        com.mxgraph.model.mxGeometry box = ((mxCell) graph.getCellForId(proposed)).getGeometry();
        assertTrue(CanvasPlacement.isFree(
                Collections.singletonList(new java.awt.Rectangle(140, 180, 160, 40)),
                box.getRectangle()), "drawn where Person stands, folded away: " + box);
    }

    /**
     * Task 19: a box the board hides and has no size for - one just accepted, folded away - counts
     * as a name with its identifier under it, as it does where a class made by hand is placed.
     */
    @Test
    void aHiddenBoxWithoutASizeCountsWithItsIdentifier() {
        String proposed = "urn:ontoboard:proposed:1";
        CanvasLayout layout = new CanvasLayout();
        layout.nodes.put(AGENT, new CanvasLayout.NodeLayout(100, 100));
        CanvasLayout.NodeLayout hidden = new CanvasLayout.NodeLayout(140, 180);
        hidden.w = 0;
        hidden.h = 0;
        layout.nodes.put(PERSON, hidden);
        SchemaGraph graph = new SchemaGraph();
        graph.placeUnder(Collections.singletonMap(proposed, AGENT));

        graph.render(new Projection(
                Arrays.asList(new CanvasNode(AGENT, NodeKind.CLASS, "Agent"),
                        new CanvasNode(proposed, NodeKind.CLASS, "pizza base").asProposed()),
                Collections.<CanvasEdge>emptyList()), layout);

        com.mxgraph.model.mxGeometry box = ((mxCell) graph.getCellForId(proposed)).getGeometry();
        assertTrue(CanvasPlacement.isFree(
                Collections.singletonList(new java.awt.Rectangle(140, 180, 160, 60)),
                box.getRectangle()), "too near Person, folded away: " + box);
    }

    /**
     * Task 19: a new class has only its name while it is proposed, and its identifier under that
     * once it is made, where it was drawn (N11). Placed by the smaller size, pesto topping and white
     * sauce topping touched the moment they were accepted. Each is placed with room for that line,
     * whether they come at one drawing or one after the other, and whatever the board has: the
     * pizza example's own classes have readable names and no identifier under them, and its new
     * ones are numbered.
     */
    @Test
    void aNewTermIsPlacedWithRoomForItsIdentifier() {
        String base = "http://example.org/PIZZA_00";
        for (java.util.List<CanvasNode> board : Arrays.asList(
                Collections.singletonList(
                        new CanvasNode(base + "00001", NodeKind.CLASS, "pizza topping")),
                Collections.singletonList(new CanvasNode("http://example.org/PizzaTopping",
                        NodeKind.CLASS, "pizza topping")),
                Collections.<CanvasNode>emptyList())) {
            for (boolean atOnce : new boolean[] {true, false}) {
                java.util.List<java.awt.Rectangle> made = proposedThenMade(board, atOnce,
                        base + "10000", base + "10001", base + "10002");
                for (int i = 1; i < made.size(); i++) {
                    assertTrue(CanvasPlacement.isFree(made.subList(0, i), made.get(i)),
                            "on the board " + board + ", at once " + atOnce + ": " + made);
                }
            }
        }
    }

    /**
     * Sauce topping, under the board's one class if it has one, and two kinds of it: proposed, and
     * then made where each was drawn, as the board keeps them. Where the three stand then.
     */
    private static java.util.List<java.awt.Rectangle> proposedThenMade(
            java.util.List<CanvasNode> board, boolean atOnce, String... identifiers) {
        String[] names = {"sauce topping", "pesto topping", "white sauce topping"};
        String proposed = "urn:ontoboard:proposed:";
        CanvasLayout layout = new CanvasLayout();
        java.util.Map<String, String> under = new java.util.HashMap<String, String>();
        for (CanvasNode node : board) {
            layout.nodes.put(node.getId(), new CanvasLayout.NodeLayout(100, 100));
            under.put(proposed + 0, node.getId());
        }
        under.put(proposed + 1, proposed + 0);
        under.put(proposed + 2, proposed + 0);
        SchemaGraph graph = new SchemaGraph();
        graph.placeUnder(under);
        java.util.List<CanvasNode> drawn = new java.util.ArrayList<CanvasNode>(board);
        java.util.List<CanvasNode> kept = new java.util.ArrayList<CanvasNode>(board);
        for (int i = 0; i < names.length; i++) {
            drawn.add(new CanvasNode(proposed + i, NodeKind.CLASS, names[i]).asProposed());
            kept.add(new CanvasNode(identifiers[i], NodeKind.CLASS, names[i]));
            if (!atOnce || i == names.length - 1) {
                graph.render(new Projection(drawn, Collections.<CanvasEdge>emptyList()), layout);
            }
        }
        for (int i = 0; i < names.length; i++) {
            com.mxgraph.model.mxGeometry at =
                    ((mxCell) graph.getCellForId(proposed + i)).getGeometry();
            CanvasLayout.NodeLayout place = new CanvasLayout.NodeLayout(at.getX(), at.getY());
            place.w = 0;
            place.h = 0;
            layout.nodes.put(identifiers[i], place);
        }
        graph.render(new Projection(kept, Collections.<CanvasEdge>emptyList()), layout);
        java.util.List<java.awt.Rectangle> made = new java.util.ArrayList<java.awt.Rectangle>();
        for (String identifier : identifiers) {
            made.add(((mxCell) graph.getCellForId(identifier)).getGeometry().getRectangle());
        }
        return made;
    }

    /**
     * A box kept without a size is as big as its label once it is made (N11), and the next one is
     * placed by what is drawn: counted as 160 x 40, the sauces of Task 19's hand check, each taller
     * than that, touched.
     */
    @Test
    void aBoxStoredWithoutASizeCountsAsBigAsItIsDrawn() {
        String proposed = "urn:ontoboard:proposed:1";
        CanvasLayout layout = new CanvasLayout();
        layout.nodes.put(AGENT, new CanvasLayout.NodeLayout(100, 100));
        CanvasLayout.NodeLayout kept = new CanvasLayout.NodeLayout(140, 180);
        kept.w = 0;
        kept.h = 0;
        layout.nodes.put(PERSON, kept);
        CanvasNode agent = new CanvasNode(AGENT, NodeKind.CLASS, "Agent");
        CanvasNode person = new CanvasNode(PERSON, NodeKind.CLASS, "a person whose name, with all"
                + " that is said about them in it, takes more than the one line of a small box");
        SchemaGraph graph = new SchemaGraph();
        graph.render(new Projection(Arrays.asList(agent, person),
                Collections.<CanvasEdge>emptyList()), layout);
        java.awt.Rectangle drawn =
                ((mxCell) graph.getCellForId(PERSON)).getGeometry().getRectangle();
        assertTrue(drawn.height > 40, "more than one line: " + drawn);

        graph.placeUnder(Collections.singletonMap(proposed, AGENT));
        graph.render(new Projection(Arrays.asList(agent, person,
                new CanvasNode(proposed, NodeKind.CLASS, "pizza base").asProposed()),
                Collections.<CanvasEdge>emptyList()), layout);

        com.mxgraph.model.mxGeometry box = ((mxCell) graph.getCellForId(proposed)).getGeometry();
        assertTrue(CanvasPlacement.isFree(Collections.singletonList(drawn), box.getRectangle()),
                box.getRectangle() + " is too near " + drawn);
    }

    /**
     * Task 15's minor 12 (1.159.0, Task 8): every frame counted as taken for every new box, so a
     * subclass an answer proposed under a class in a pattern's frame was drawn below the whole
     * frame, far from its parent, and kept there on Accept. The frame its parent stands in is where
     * it goes: under its parent, as a subclass stands.
     */
    @Test
    void aProposedBoxUnderAParentInAFrameIsPlacedInThatFrame() {
        String pizza = "http://example.org/o#Pizza";
        String proposed = "urn:ontoboard:proposed:1";
        CanvasLayout layout = new CanvasLayout();
        CanvasLayout.FrameLayout frame = new CanvasLayout.FrameLayout();
        frame.id = SchemaGraph.FRAME_ID_PREFIX + "1";
        frame.label = "Pizza pattern";
        frame.w = 700;
        frame.h = 400;
        layout.frames.add(frame);
        // 160 x 60, the size a stored place has.
        layout.nodes.put(pizza, new CanvasLayout.NodeLayout(40, 40));
        SchemaGraph graph = new SchemaGraph();
        graph.placeUnder(Collections.singletonMap(proposed, pizza));

        graph.render(new Projection(
                Arrays.asList(new CanvasNode(pizza, NodeKind.CLASS, "Pizza"),
                        new CanvasNode(proposed, NodeKind.CLASS, "pizza base").asProposed()),
                Collections.singletonList(new CanvasEdge("sub|" + proposed + "|" + pizza,
                        proposed, pizza, "", CanvasEdge.Kind.SUBCLASS).asProposed())), layout);

        java.awt.Rectangle box =
                ((mxCell) graph.getCellForId(proposed)).getGeometry().getRectangle();
        assertEquals(40 + 60 + (int) de.fizkarlsruhe.ise.ontoboard.layout.HierarchyColumns.UNDER,
                box.y, "under Pizza's foot, not under the frame's: " + box);
        assertEquals(40 + (int) de.fizkarlsruhe.ise.ontoboard.layout.HierarchyColumns.INDENT,
                box.x, "indented, as a subclass stands: " + box);
        assertTrue(new java.awt.Rectangle(0, 0, 700, 400).contains(box),
                "in Pizza's frame: " + box);
    }

    /**
     * One moment for all the routing one action does: the board routed when it is already past
     * has its relation drawn by the plain connector, says so, and is routed in full by the next call
     * that brings time - though the board did not change, which otherwise costs nothing.
     */
    @Test
    void aRoutingOutOfTimeSaysSoAndIsDoneWhenThereIsTime() {
        CanvasLayout layout = new CanvasLayout();
        layout.nodes.put(PERSON, new CanvasLayout.NodeLayout(0, 0));
        layout.nodes.put(AGENT, new CanvasLayout.NodeLayout(400, 300));
        SchemaGraph graph = new SchemaGraph();
        graph.render(new Projection(
                Arrays.asList(new CanvasNode(PERSON, NodeKind.CLASS, "Person"),
                        new CanvasNode(AGENT, NodeKind.CLASS, "Agent")),
                Collections.singletonList(new CanvasEdge("rel|1", PERSON, AGENT, "∃ knows",
                        CanvasEdge.Kind.OBJECT_PROPERTY))), layout);

        graph.routeEdges(de.fizkarlsruhe.ise.ontoboard.layout.EdgeRouter.now() - 1);
        assertFalse(graph.isFullyRouted());
        assertNull(graph.routeOf(graph.getCellForId("rel|1")));

        graph.routeEdges();
        assertTrue(graph.isFullyRouted());
        assertNotNull(graph.routeOf(graph.getCellForId("rel|1")));
    }

    /**
     * N10 (1.158.0): what the assistant proposes is dashed in a colour nothing else on the board
     * uses, and keeps its kind's style first, so a proposed subclass line still has its arrowhead;
     * a line it takes away is dashed, faded and says "remove".
     */
    @Test
    void proposedCellsAreDashedInTheProposalColour() {
        String ink = SchemaStyles.PROPOSED_INK;
        String base = "urn:ontoboard:proposed:1";
        CanvasNode pizzaBase = new CanvasNode(base, NodeKind.CLASS, "pizza base");
        String box = SchemaGraph.styleForTesting(pizzaBase.asProposed());
        assertTrue(box.startsWith(SchemaStyles.CLASS + ";"), box);
        assertTrue(box.contains(";dashed=1"), box);
        assertTrue(box.contains(";strokeColor=" + ink), box);
        assertTrue(box.contains("dashPattern=" + SchemaStyles.PROPOSED_DASH), box);
        assertFalse(SchemaGraph.styleForTesting(pizzaBase).contains(ink));

        CanvasEdge sub = new CanvasEdge("sub|" + base + "|" + PERSON, base, PERSON, "",
                CanvasEdge.Kind.SUBCLASS);
        String line = SchemaGraph.lineStyle(sub.asProposed());
        assertTrue(line.startsWith(SchemaStyles.SUBCLASS + ";"), line);
        assertTrue(line.contains(";strokeColor=" + ink), line);
        assertTrue(line.contains(";dashed=1"), line);
        assertTrue(line.contains("dashPattern=" + SchemaStyles.PROPOSED_DASH), line);
        assertEquals(SchemaStyles.SUBCLASS, SchemaGraph.lineStyle(sub), "as it was, unproposed");
        CanvasEdge knows = new CanvasEdge("rel|2", PERSON, AGENT, "∀ knows",
                CanvasEdge.Kind.OBJECT_PROPERTY);
        String struck = SchemaGraph.lineStyle(knows.asRemoved());
        assertTrue(struck.startsWith(SchemaStyles.ONLY + ";"), struck);
        assertTrue(struck.contains(";dashed=1"), struck);
        // Faded by a tint, not by opacity, which the exported key reads as an imported term.
        assertTrue(struck.contains(";strokeColor=" + SchemaStyles.REMOVED_INK), struck);
        assertFalse(struck.contains("opacity="), struck);

        SchemaGraph graph = new SchemaGraph();
        graph.render(new Projection(
                Arrays.asList(new CanvasNode(PERSON, NodeKind.CLASS, "Person"),
                        new CanvasNode(AGENT, NodeKind.CLASS, "Agent"), pizzaBase.asProposed()),
                Arrays.asList(sub.asProposed(), knows.asRemoved())), new CanvasLayout());
        assertTrue(graph.getModel().getStyle(graph.getCellForId(base)).contains(ink));
        assertTrue(graph.getModel().getStyle(graph.getCellForId(sub.getId())).contains(ink));
        assertEquals("remove: ∀ knows", graph.getModel().getValue(graph.getCellForId("rel|2")));
        assertEquals("", graph.getModel().getValue(graph.getCellForId(sub.getId())));

        for (java.util.Map.Entry<String, java.util.Map<String, Object>> named
                : graph.getStylesheet().getStyles().entrySet()) {
            if (!named.getKey().equals(SchemaStyles.PROPOSED)) {
                for (Object value : named.getValue().values()) {
                    assertFalse(ink.equalsIgnoreCase(String.valueOf(value)), named.getKey());
                }
            }
        }
        assertTrue(graph.getStylesheet().getStyles().containsKey(SchemaStyles.PROPOSED),
                "the key's row has a style of its own, as every row has");
        for (String colour : PrefixColours.palette()) {
            assertFalse(ink.equalsIgnoreCase(colour), colour);
            assertFalse(SchemaStyles.REMOVED_INK.equalsIgnoreCase(colour), colour);
        }
        assertFalse(ink.equalsIgnoreCase(SchemaStyles.UNSATISFIABLE_STROKE));
    }

    /**
     * N10 (1.158.0 review): the board tells the preview's cells from its own - a box it adds or
     * changes, a line it adds or strikes - so that none of it is kept: not a label put on one of its
     * lines, not a drag of one of its boxes taken for the person arranging the board.
     */
    @Test
    void theBoardTellsThePreviewsCellsFromItsOwn() {
        String base = "urn:ontoboard:proposed:1";
        CanvasEdge sub = new CanvasEdge("sub|" + base + "|" + PERSON, base, PERSON, "",
                CanvasEdge.Kind.SUBCLASS);
        CanvasEdge knows = new CanvasEdge("rel|2", PERSON, AGENT, "∀ knows",
                CanvasEdge.Kind.OBJECT_PROPERTY);
        CanvasEdge own = new CanvasEdge("sub|" + PERSON + "|" + AGENT, PERSON, AGENT, "",
                CanvasEdge.Kind.SUBCLASS);
        SchemaGraph graph = new SchemaGraph();
        graph.render(new Projection(
                Arrays.asList(new CanvasNode(PERSON, NodeKind.CLASS, "Person").asProposed(),
                        new CanvasNode(AGENT, NodeKind.CLASS, "Agent"),
                        new CanvasNode(base, NodeKind.CLASS, "pizza base").asProposed()),
                Arrays.asList(sub.asProposed(), knows.asRemoved(), own)), new CanvasLayout());

        assertTrue(graph.isPreview(graph.getCellForId(base)), "a box it adds");
        assertTrue(graph.isPreview(graph.getCellForId(PERSON)), "a box whose rows it changes");
        assertTrue(graph.isPreview(graph.getCellForId(sub.getId())), "a line it adds");
        assertTrue(graph.isPreview(graph.getCellForId("rel|2")), "a line it strikes");
        assertFalse(graph.isPreview(graph.getCellForId(AGENT)));
        assertFalse(graph.isPreview(graph.getCellForId(own.getId())));
        assertFalse(graph.isPreview(null));
    }

    /**
     * The board writes nothing on a sub-property line - the arrowhead says it - and so a line the
     * assistant takes away said nothing either, where every other struck line says "remove"
     * (N10, 1.158.0 review).
     */
    @Test
    void aStruckSubPropertyLineSaysRemove() {
        String p = "http://example.org/o#p";
        String q = "http://example.org/o#q";
        String r = "http://example.org/o#r";
        SchemaGraph graph = new SchemaGraph();
        graph.render(new Projection(
                Arrays.asList(new CanvasNode(p, NodeKind.OBJECT_PROPERTY, "p"),
                        new CanvasNode(q, NodeKind.OBJECT_PROPERTY, "q"),
                        new CanvasNode(r, NodeKind.OBJECT_PROPERTY, "r")),
                Arrays.asList(new CanvasEdge("subprop|" + p + "|" + q, p, q, "rdfs:subPropertyOf",
                        CanvasEdge.Kind.SUB_PROPERTY).asRemoved(),
                        new CanvasEdge("subprop|" + q + "|" + r, q, r, "rdfs:subPropertyOf",
                                CanvasEdge.Kind.SUB_PROPERTY))), new CanvasLayout());

        assertEquals("remove", graph.convertValueToString(graph.getCellForId("subprop|" + p + "|" + q)));
        assertEquals("", graph.convertValueToString(graph.getCellForId("subprop|" + q + "|" + r)),
                "the board's own, as before");
    }

    /**
     * N10 (1.158.0, from the board's picture): the board's own lines are dashed in reds too - "only"
     * in plum, disjointness in red, a domain or range in tan - and beside a board's "only" line a
     * proposed line read as one more of them. So a line the assistant adds or takes away is drawn
     * heavier than any kind of line as well.
     */
    @Test
    void aProposedOrStruckLineIsHeavierThanAnyKindOfLine() {
        String base = "urn:ontoboard:proposed:1";
        CanvasEdge sub = new CanvasEdge("sub|" + base + "|" + PERSON, base, PERSON, "",
                CanvasEdge.Kind.SUBCLASS);
        CanvasEdge knows = new CanvasEdge("rel|2", PERSON, AGENT, "∀ knows",
                CanvasEdge.Kind.OBJECT_PROPERTY);
        CanvasEdge only = new CanvasEdge("rel|3", AGENT, PERSON, "∀ knows",
                CanvasEdge.Kind.OBJECT_PROPERTY);
        SchemaGraph graph = new SchemaGraph();
        graph.render(new Projection(
                Arrays.asList(new CanvasNode(PERSON, NodeKind.CLASS, "Person"),
                        new CanvasNode(AGENT, NodeKind.CLASS, "Agent"),
                        new CanvasNode(base, NodeKind.CLASS, "pizza base").asProposed()),
                Arrays.asList(sub.asProposed(), knows.asRemoved(), only)), new CanvasLayout());

        String width = com.mxgraph.util.mxConstants.STYLE_STROKEWIDTH;
        float heaviest = 0;
        for (String[] kind : BoardLook.LINES) {
            heaviest = Math.max(heaviest, com.mxgraph.util.mxUtils.getFloat(
                    graph.getStylesheet().getStyles().get(kind[0]), width, 1));
        }
        assertTrue(heaviest >= 1.6f, "the heaviest kind of line, " + heaviest);
        for (String id : new String[] {sub.getId(), "rel|2"}) {
            float drawn = com.mxgraph.util.mxUtils.getFloat(
                    graph.getCellStyle(graph.getCellForId(id)), width, 1);
            assertTrue(drawn >= heaviest + 0.8f, id + " is drawn " + drawn + " px wide, beside "
                    + heaviest + " for the heaviest kind of line");
        }
        assertEquals(1.4f, com.mxgraph.util.mxUtils.getFloat(
                graph.getCellStyle(graph.getCellForId("rel|3")), width, 1), 0.001f,
                "the board's own \"only\" line, as it was");
        assertTrue(graph.isPreview(graph.getCellForId(sub.getId())), "still told from the board's own");
        assertTrue(graph.isPreview(graph.getCellForId("rel|2")), "still told from the board's own");
    }
}
