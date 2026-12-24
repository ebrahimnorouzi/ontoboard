package de.fizkarlsruhe.ise.ontoboard.views;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import org.protege.editor.owl.model.event.EventType;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.awt.Point;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * {@link SchemaCanvasView} itself needs a live {@code OWLEditorKit} to construct, which is
 * not available in a headless unit test. What is testable in isolation is the reset core
 * that {@code switchToActiveOntology()} calls when Protege fires
 * {@code EventType.ACTIVE_ONTOLOGY_CHANGED} - exercised directly here, with no view, no
 * listener wiring, and no Swing involved.
 */
class SchemaCanvasViewTest {

    private static final String PERSON = "http://example.org/tiny#Person";

    /**
     * The Add button's label is cut rather than allowed to grow.
     *
     * <p>Its width is pinned in the toolbar, because {@code describeSelectionOnButton} rewrites the
     * label on every selection change: "Add selected" is 108px and "Add Cheesey vegetable topping" is
     * 211, so clicking through the class tree shifted everything to its right by up to 103px -
     * including the Find field, which slid out from under the pointer mid-type. Pinning the width
     * without eliding would only move the problem: the layout would clip mid-word, with nothing on
     * screen to say anything had been cut.
     */
    /**
     * A board whose settings ask for an arrangement 1.157.0 took out says so, once, and what it is
     * laid out by instead (H7).
     */
    @Test
    void anArrangementTakenOutIsSaidWithWhatTheBoardUsesInstead() {
        assertEquals("This board's settings ask for Organic, which OntoBoard 1.157.0 took out: it"
                + " could not keep lines off labels. The board is laid out by Outline; More > Board"
                + " settings... chooses another arrangement.",
                SchemaCanvasView.arrangementTakenOut("Organic",
                        de.fizkarlsruhe.ise.ontoboard.canvas.CanvasLayouts.Algorithm.SECTIONS));
    }

    @Test
    void aLongLabelIsElidedRatherThanClipped() {
        assertEquals("", SchemaCanvasView.elide(null, 14));
        assertEquals("", SchemaCanvasView.elide("   ", 14));
        assertEquals("Margherita", SchemaCanvasView.elide("Margherita", 14));
        // Exactly at the limit is not cut; one over is. "Pizza toppings" is fourteen characters,
        // so it stays whole - which is the boundary this pair exists to pin.
        assertEquals("Pizza toppings", SchemaCanvasView.elide("Pizza toppings", 14));
        assertEquals("Pizza topping\u2026", SchemaCanvasView.elide("Pizza toppings!", 14));
        assertEquals("Cheesey veget\u2026",
                SchemaCanvasView.elide("Cheesey vegetable topping", 14));
        // Never longer than the limit it was given, whatever it is asked.
        assertTrue(SchemaCanvasView.elide("Cheesey vegetable topping", 14).length() <= 14);
        assertTrue(SchemaCanvasView.elide("abcdefghij", 1).length() <= 2);
    }

    /**
     * The first-run hint yields to whatever the board is already saying.
     *
     * <p>1.68.0 inverted the pan gesture and put a one-time sentence in the status line to say so.
     * That sentence runs after {@code loadLayoutForActiveOntology}, which writes "the saved
     * arrangement could not be read" to the same label - and that is the one message in this plugin a
     * mouse hint must never bury, because it names a file the user has to go and look at. 1.67.0 split
     * the status bar in two precisely because one label with two producers loses messages; this is the
     * same defect arriving through a new door.
     *
     * <p>The empty-looking case is the one worth pinning: {@code boardStatus} is initialised to a
     * single space, so a plain {@code isEmpty()} would have called that "already saying something" and
     * the hint would never have appeared at all.
     */
    @Test
    void theFirstRunHintDoesNotBuryAWarning() {
        assertTrue(SchemaCanvasView.firstRunHintFits(false, " "), "a space is an empty line");
        assertTrue(SchemaCanvasView.firstRunHintFits(false, ""));
        assertTrue(SchemaCanvasView.firstRunHintFits(false, null), "before the label exists");
        assertFalse(SchemaCanvasView.firstRunHintFits(true, " "), "shown once, ever");
        assertFalse(SchemaCanvasView.firstRunHintFits(false,
                "The saved arrangement could not be read, so the board starts empty."),
                "a warning about a file outranks a hint about the mouse");
    }

    /**
     * The shortcuts fit the screen (1.159.0, N11): the wheel's rows made a list that already
     * reached below a 720-pixel screen taller still, and its OK below with it (probe host n11).
     */
    @Test
    void theShortcutsFitTheScreen() {
        java.awt.Component shown = SchemaCanvasView.shortcutsShown();
        int ceiling = de.fizkarlsruhe.ise.ontoboard.menu.TallForm.tallestUnscrolled();
        assertTrue(shown.getPreferredSize().height <= ceiling,
                "the shortcuts are " + shown.getPreferredSize().height + " tall, the screen allows " + ceiling);
    }

    /**
     * The first-run hint says how to zoom with the device in hand (1.159.0, N11): on a trackpad
     * or a Magic Mouse two fingers move the board and a pinch or Cmd + scroll zooms; a wheel
     * zooms.
     */
    @Test
    void theFirstRunHintSaysHowToZoomWithTheDeviceInHand() {
        String mac = SchemaCanvasView.firstRunHint(true, true);
        assertTrue(mac.contains("two fingers to move the board"), mac);
        assertTrue(mac.contains("pinch or Cmd + scroll to zoom"), mac);
        assertFalse(mac.contains("wheel to zoom"), mac);
        String touchpad = SchemaCanvasView.firstRunHint(true, false);
        assertTrue(touchpad.contains("pinch or Ctrl + scroll to zoom"), touchpad);

        String wheel = SchemaCanvasView.firstRunHint(false, false);
        assertTrue(wheel.contains("wheel to zoom"), wheel);
        assertTrue(wheel.contains("Press ? on the board for every shortcut."), wheel);
    }

    private static CanvasLayout layoutWithSomethingInEveryPerOntologyCollection() {
        CanvasLayout layout = new CanvasLayout();
        layout.ontologyIri = "http://example.org/previous#";
        layout.onCanvas.add("http://example.org/previous#Person");
        layout.nodes.put("http://example.org/previous#Person",
                new CanvasLayout.NodeLayout(310, 190));

        CanvasLayout.FrameLayout frame = new CanvasLayout.FrameLayout();
        frame.id = "frame-1";
        frame.label = "Core";
        layout.frames.add(frame);

        CanvasLayout.NoteLayout note = new CanvasLayout.NoteLayout();
        note.id = "note-1";
        note.text = "left over from the previous ontology";
        layout.notes.add(note);

        layout.prefixColors.put("ex", "#FF0000");
        layout.prefixFills.put("ex", "#FFEEDD");
        return layout;
    }

    @Test
    void resetLayoutForOntologySwapsIriAndDiscardsEveryPerOntologyCollection() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology nextOntology = manager.createOntology(IRI.create("http://example.org/next#"));

        CanvasLayout layout = layoutWithSomethingInEveryPerOntologyCollection();

        SchemaCanvasView.resetLayoutForOntology(nextOntology, layout);

        assertEquals("http://example.org/next#", layout.ontologyIri);
        assertTrue(layout.onCanvas.isEmpty(), "onCanvas from the previous ontology must not survive");
        assertTrue(layout.nodes.isEmpty(), "node positions from the previous ontology must not survive");
        assertTrue(layout.frames.isEmpty(), "frames from the previous ontology must not survive");
        assertTrue(layout.notes.isEmpty(), "notes from the previous ontology must not survive");
        assertTrue(layout.prefixColors.isEmpty(), "prefix colors from the previous ontology must not survive");
        assertTrue(layout.prefixFills.isEmpty(), "prefix fills from the previous ontology must not survive");
    }

    /**
     * {@code nodes} is keyed by entity IRI alone, with no ontology qualifier. Two
     * ontologies that share an imported vocabulary term (BFO, RO, SKOS, ...) can easily
     * share an IRI - this is the actual failure the bug report described: a stale
     * position surviving a switch purely because its key happens to match in the new
     * ontology, not because the user placed it there.
     */
    @Test
    void resetLayoutForOntologyDropsAStoredPositionEvenWhenItsIriAlsoExistsInTheNewOntology() throws Exception {
        String sharedIri = "http://example.org/shared#Person";

        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology nextOntology = manager.createOntology(IRI.create("http://example.org/next#"));
        OWLDataFactory factory = manager.getOWLDataFactory();
        OWLClass sharedClass = factory.getOWLClass(IRI.create(sharedIri));
        manager.addAxiom(nextOntology, factory.getOWLDeclarationAxiom(sharedClass));

        CanvasLayout layout = new CanvasLayout();
        layout.nodes.put(sharedIri, new CanvasLayout.NodeLayout(310, 190));

        SchemaCanvasView.resetLayoutForOntology(nextOntology, layout);

        assertTrue(layout.nodes.isEmpty(),
                "a stored position must not survive a switch just because its IRI also exists "
                        + "in the new ontology");
    }
    // ---------- which Protege events mean the diagram is out of date ----------

    /**
     * The one that was missing. Classification is its own event channel: starting a reasoner
     * changes no axiom, so neither the ontology-change listener nor the active-ontology listener
     * hears anything, and the canvas went on showing what it had computed before.
     *
     * <p>The symptom was exactly backwards from useful - turn inferences on with no reasoner
     * started, be told to start one, start one, and still see nothing until you toggled the
     * button off and on or happened to make an edit.
     */
    @Test
    void classifyingRefreshesTheDiagramWhenInferencesAreShown() {
        assertTrue(SchemaCanvasView.shouldRefreshFor(EventType.ONTOLOGY_CLASSIFIED, true));
    }

    /** ELK and HermiT genuinely disagree, so what is drawn is no longer what the reasoner says. */
    @Test
    void switchingReasonerRefreshesTheDiagramWhenInferencesAreShown() {
        assertTrue(SchemaCanvasView.shouldRefreshFor(EventType.REASONER_CHANGED, true));
    }

    /**
     * A classification changes nothing visible on an asserted-only diagram, and re-rendering a
     * large board for no difference is a stutter with no purpose.
     */
    @Test
    void classifyingDoesNotRedrawADiagramThatIsNotShowingInferences() {
        assertFalse(SchemaCanvasView.shouldRefreshFor(EventType.ONTOLOGY_CLASSIFIED, false));
        assertFalse(SchemaCanvasView.shouldRefreshFor(EventType.REASONER_CHANGED, false));
    }

    /** Reverting from disk can change every axiom and fires no axiom-change event. */
    @Test
    void reloadingRefreshesWhetherOrNotInferencesAreShown() {
        assertTrue(SchemaCanvasView.shouldRefreshFor(EventType.ONTOLOGY_RELOADED, false));
        assertTrue(SchemaCanvasView.shouldRefreshFor(EventType.ONTOLOGY_RELOADED, true));
    }

    /**
     * ACTIVE_ONTOLOGY_CHANGED is handled on its own branch, by a full reset rather than a
     * refresh. Refreshing for it here as well would render the new ontology through the old
     * layout before the reset had run.
     */
    @Test
    void switchingOntologyIsNotHandledAsAPlainRefresh() {
        assertFalse(SchemaCanvasView.shouldRefreshFor(EventType.ACTIVE_ONTOLOGY_CHANGED, true));
    }

    /**
     * Everything else either cannot alter this diagram or already arrives through the
     * ontology-change listener, and refreshing twice for one edit makes a large board stutter.
     */
    @Test
    void theRemainingEventsDoNotRedrawTheDiagram() {
        for (EventType type : new EventType[] {EventType.ONTOLOGY_SAVED,
                EventType.ONTOLOGY_LOADED, EventType.ONTOLOGY_CREATED,
                EventType.ONTOLOGY_VISIBILITY_CHANGED, EventType.ENTITY_RENDERER_CHANGED,
                EventType.ENTITY_RENDERING_CHANGED, EventType.ABOUT_TO_CLASSIFY}) {
            assertFalse(SchemaCanvasView.shouldRefreshFor(type, true),
                    type + " should not trigger a redraw");
        }
    }

    /**
     * ABOUT_TO_CLASSIFY specifically: the reasoner has not finished, so refreshing on it would
     * query a reasoner mid-classification and draw whatever it had at that moment.
     */
    @Test
    void theDiagramIsNotRedrawnBeforeTheReasonerHasFinished() {
        assertFalse(SchemaCanvasView.shouldRefreshFor(EventType.ABOUT_TO_CLASSIFY, true));
    }

    @Test
    void noEventIsNotAnEvent() {
        assertFalse(SchemaCanvasView.shouldRefreshFor(null, true));
    }


    // ================================================== what capturePositions writes back

    /**
     * Moving a sticky note or resizing a frame is kept.
     *
     * <p>It was not. {@code capturePositions} walked the entity nodes only, so the
     * {@code CELLS_MOVED} listener fired, this captured nothing about notes or frames, and an
     * unchanged sidecar was saved. The next refresh - which any edit anywhere in Protege triggers -
     * redrew both from the position they had before the drag. A note dragged beside the class it
     * comments on went back to the corner; a frame resized to enclose a group snapped back.
     *
     * <p>Nothing could have caught it, which is the more useful half of the story: the capture was
     * an inline loop in a 2,114-line view over a live {@code mxGraph}, so there was no seam a unit
     * test could reach. It is a static function over a {@code Bounds} lookup now, and this is the
     * test that was impossible to write before.
     */
    @Test
    void captureKeepsNoteAndFramePositions() {
        CanvasLayout layout = new CanvasLayout();
        layout.nodes.put(PERSON, new CanvasLayout.NodeLayout(0, 0));

        CanvasLayout.NoteLayout note = new CanvasLayout.NoteLayout();
        note.id = "ontoboard-note-1";
        note.text = "check this with Bob";
        note.x = 60;
        note.y = 60;
        layout.notes.add(note);

        CanvasLayout.FrameLayout frame = new CanvasLayout.FrameLayout();
        frame.id = "ontoboard-frame-1";
        frame.label = "Toppings";
        frame.x = 40;
        frame.y = 40;
        frame.w = 340;
        frame.h = 240;
        layout.frames.add(frame);

        // What the user did: dragged the term, dragged the note beside it, grew the frame.
        final Map<String, double[]> moved = new HashMap<String, double[]>();
        moved.put(PERSON, new double[] {300, 120, 160, 60});
        moved.put("ontoboard-note-1", new double[] {480, 140, 180, 100});
        moved.put("ontoboard-frame-1", new double[] {200, 80, 620, 400});

        SchemaCanvasView.captureInto(layout, Collections.singleton(PERSON),
                new SchemaCanvasView.Bounds() {
                    @Override
                    public double[] of(String id) {
                        return moved.get(id);
                    }
                });

        assertEquals(300, layout.nodes.get(PERSON).x, 0.001);
        assertEquals(480, note.x, 0.001, "the note must keep where it was dragged");
        assertEquals(140, note.y, 0.001, "the note must keep where it was dragged");
        assertEquals(200, frame.x, 0.001, "the frame must keep where it was dragged");
        assertEquals(620, frame.w, 0.001, "the frame must keep the width it was given");
        assertEquals(400, frame.h, 0.001, "the frame must keep the height it was given");
    }

    /** A cell that is no longer on the board leaves its stored position alone. */
    @Test
    void captureLeavesAbsentCellsUntouched() {
        CanvasLayout layout = new CanvasLayout();
        CanvasLayout.NoteLayout note = new CanvasLayout.NoteLayout();
        note.id = "ontoboard-note-1";
        note.x = 77;
        note.y = 88;
        layout.notes.add(note);

        SchemaCanvasView.captureInto(layout, Collections.<String>emptySet(),
                new SchemaCanvasView.Bounds() {
                    @Override
                    public double[] of(String id) {
                        // Nothing is on the board - a refresh that has not run yet, or a note the
                        // renderer skipped. Overwriting with zeros would move it to the corner,
                        // which is the same data loss by a different route.
                        return null;
                    }
                });

        assertEquals(77, note.x, 0.001);
        assertEquals(88, note.y, 0.001);
    }

    // ================================================== turning a screen point into a graph point

    /**
     * A point on the graph control converts without a scroll term.
     *
     * <p>The bug this pins: the drop path added the viewport's scroll offset on top of coordinates
     * that already included it. The same {@code TransferHandler} is installed on the scroll pane and
     * on the graph control inside it, and the control is the full-size canvas - so its coordinates
     * are already scrolled. On a board scrolled down 500 pixels a class dropped in the middle of the
     * visible area was recorded 500 units below it, off-screen, and the drop looked like it had done
     * nothing at all.
     *
     * <p>Three gestures used to compute this three different ways: the double-click path called the
     * library's converter and was right, cursor sharing divided by the zoom and was right, and the
     * drop path added the scroll and was wrong. They now share one function, and the absence of a
     * scroll term is the thing worth asserting - it is what came back.
     */
    @Test
    void aGraphControlPointNeedsNoScrollTerm() {
        // Scale 1, no translate: the point is itself, however far the board has been scrolled.
        assertEquals(new Point(400, 300),
                SchemaCanvasView.graphPointFromControl(400, 300, 1.0, 0, 0));
    }

    /** The zoom is divided out, so a click at 200% lands where it was aimed. */
    @Test
    void theZoomIsDividedOut() {
        assertEquals(new Point(200, 150),
                SchemaCanvasView.graphPointFromControl(400, 300, 2.0, 0, 0));
        assertEquals(new Point(800, 600),
                SchemaCanvasView.graphPointFromControl(400, 300, 0.5, 0, 0));
    }

    /** The view translate is subtracted - zero on a default view, not in general. */
    @Test
    void theViewTranslateIsSubtracted() {
        assertEquals(new Point(380, 290),
                SchemaCanvasView.graphPointFromControl(400, 300, 1.0, 20, 10));
        // Applied after the zoom, the way mxGraphComponent.getPointForEvent does it.
        assertEquals(new Point(180, 140),
                SchemaCanvasView.graphPointFromControl(400, 300, 2.0, 20, 10));
    }

    /**
     * A zero or negative scale falls back to 1 rather than dividing by zero.
     *
     * <p>Not hypothetical: {@code mxGraphView.getScale()} is a double that a layout or an animation
     * can leave at zero mid-update, and an infinite coordinate puts a node nowhere recoverable.
     */
    @Test
    void anImpossibleScaleDoesNotProduceAnInfiniteCoordinate() {
        assertEquals(new Point(400, 300),
                SchemaCanvasView.graphPointFromControl(400, 300, 0, 0, 0));
        assertEquals(new Point(400, 300),
                SchemaCanvasView.graphPointFromControl(400, 300, -1, 0, 0));
    }

    // ================================================== what Delete reports

    /**
     * Delete distinguishes three outcomes, because they mean different things to the user.
     *
     * <p>"Removed from the board" and "deleted from the ontology" look identical on a canvas - the
     * node disappears either way - and nothing in the interface told them apart. A curator who
     * believes they have retired a term and has only hidden it finds out at the next release; one who
     * believes the reverse spends an afternoon hunting a class that was never gone.
     */
    @Test
    void aRemovalKnowsWhatItDid() {
        SchemaCanvasView.Removal removal = new SchemaCanvasView.Removal(3, 1, 2);

        assertEquals(3, removal.getTerms());
        assertEquals(1, removal.getAnnotations());
        assertEquals(2, removal.getSkipped());
        assertFalse(removal.nothingSelected());
    }

    /**
     * An empty selection is its own outcome, not a removal of nothing.
     *
     * <p>Pressing Delete with nothing selected used to do nothing and say nothing, which is
     * indistinguishable from a broken shortcut. It now says what to do instead.
     */
    @Test
    void anEmptySelectionIsDistinguishableFromHavingRemovedNothing() {
        assertTrue(new SchemaCanvasView.Removal(0, 0, 0).nothingSelected());
        // Something was selected and none of it could be removed - an edge, which is an axiom. That
        // is not "nothing selected", and saying so is the difference between a hint and a shrug.
        assertFalse(new SchemaCanvasView.Removal(0, 0, 1).nothingSelected());
    }

    // ================================================== editing a term's editorial note

    /**
     * What a note box's contents mean, given what was there.
     *
     * <p>The canvas can now read and write a term's {@code IAO:0000116} editor note in place, which
     * is what a domain expert actually leaves behind - the heavy border used to say a note existed
     * and nothing on the board would say what it was. The four cases are separated from the dialog
     * because the dialog cannot be tested and this can, and because each wrong answer is quiet:
     * replacing where it should add writes a second annotation, and treating whitespace as text
     * leaves an empty note in a release.
     */
    @Test
    void anEmptyBoxOverAnExistingNoteRemovesIt() {
        assertEquals(SchemaCanvasView.NoteEdit.REMOVE,
                SchemaCanvasView.noteEditFor("check with Bob", ""));
        assertEquals(SchemaCanvasView.NoteEdit.REMOVE,
                SchemaCanvasView.noteEditFor("check with Bob", "   "));
    }

    @Test
    void textWhereThereWasNoneAddsANote() {
        assertEquals(SchemaCanvasView.NoteEdit.ADD,
                SchemaCanvasView.noteEditFor("", "check the base"));
        assertEquals(SchemaCanvasView.NoteEdit.ADD,
                SchemaCanvasView.noteEditFor(null, "check the base"));
    }

    @Test
    void differentTextOverAnExistingNoteReplacesIt() {
        assertEquals(SchemaCanvasView.NoteEdit.REPLACE,
                SchemaCanvasView.noteEditFor("check the base", "check the base with Bob"));
    }

    /**
     * Whitespace-only differences are not edits.
     *
     * <p>Rewriting the axiom for a trailing space would, in a live session, republish it to every
     * peer and stamp fresh provenance on it - for something nobody typed on purpose.
     */
    @Test
    void invisibleDifferencesAreNotEdits() {
        assertEquals(SchemaCanvasView.NoteEdit.UNCHANGED,
                SchemaCanvasView.noteEditFor("check the base", "check the base  "));
        assertEquals(SchemaCanvasView.NoteEdit.UNCHANGED,
                SchemaCanvasView.noteEditFor("  check the base", "check the base"));
        assertEquals(SchemaCanvasView.NoteEdit.UNCHANGED, SchemaCanvasView.noteEditFor("", "   "));
        assertEquals(SchemaCanvasView.NoteEdit.UNCHANGED, SchemaCanvasView.noteEditFor(null, null));
    }

    // ---------- no ontology open is a state, not an error ----------

    /**
     * An empty layout can be stamped for no ontology at all.
     *
     * <p>Protege has no active ontology while it is switching between them and before the first
     * one loads, and the canvas builds itself on construction. Until 1.74.0 this threw a
     * NullPointerException out of {@code initialiseOWLView}, and Protege answered by replacing
     * the Schema Canvas with "An error occurred whilst creating the view" for the rest of the
     * session - the tab's only view, gone, with nothing to click to bring it back.
     *
     * <p>It had been that way since the view was written. No release found it, because the host
     * self-test opened the tab without ever building what is inside it; the first run that
     * actually built the view found it immediately.
     */
    @Test
    void anEmptyLayoutCanBeStampedWithNoOntologyAtAll() {
        CanvasLayout layout = new CanvasLayout();
        layout.onCanvas.add("http://example.org/o#Left");

        SchemaCanvasView.resetLayoutForOntology(null, layout);

        assertEquals("", layout.ontologyIri, "no ontology means no IRI, not a crash");
        assertTrue(layout.onCanvas.isEmpty(), "and the board is cleared as it would be otherwise");
    }

    /**
     * Arrange says which terms it left alone, so nobody looks for a pattern's classes to have
     * moved with the rest (1.135.1).
     */
    @Test
    void arrangeSaysWhatStayedInFrames() {
        assertEquals("", SchemaCanvasView.inFramesSentence(0));
        assertEquals(" The term inside a frame stays where it is.",
                SchemaCanvasView.inFramesSentence(1));
        assertEquals(" The 12 terms inside frames stay where they are.",
                SchemaCanvasView.inFramesSentence(12));
    }

    /**
     * What Relate says outlives a zoom, and File &gt; Save still turns it into "Saved." (1.135.1
     * review): a turn of the wheel after Relate made the line "Zoomed to 90%.", which asks for no
     * save, so after the save the board went on saying nothing about it.
     */
    @Test
    void aRelateLineOutlivesAZoomAndTheSaveSaysSaved() {
        String related = SchemaCanvasView.relatedStatus(
                "egg boiling to raw egg by has specified input", 0.8);
        assertEquals("Related egg boiling to raw egg by has specified input: both ends in view"
                + " at 80%. File > Save keeps it.", related);
        String zoomed = de.fizkarlsruhe.ise.ontoboard.canvas.CanvasZoom.afterZoom(related, 0.9);
        assertEquals(related, zoomed);
        assertEquals("Saved.", SavedStatus.afterSave(zoomed, false));
        assertEquals("Saved.", SavedStatus.afterSave(SchemaCanvasView.relatedStatus(
                "egg boiling to raw egg by has specified input", Double.NaN), false));
    }

    /**
     * What Arrange writes, with its sentence about the frames, is a line the zoom follows: the
     * zoom recognises its own lines exactly, so this pins the two together.
     */
    @Test
    void theZoomFollowsWhatArrangeWrites() {
        for (de.fizkarlsruhe.ise.ontoboard.canvas.CanvasLayouts.Algorithm algorithm
                : de.fizkarlsruhe.ise.ontoboard.canvas.CanvasLayouts.Algorithm.values()) {
            for (int kept : new int[] {0, 1, 12}) {
                for (boolean fitted : new boolean[] {true, false}) {
                    String said = de.fizkarlsruhe.ise.ontoboard.canvas.CanvasZoom.arranged(fitted,
                            fitted ? 0.31 : 0.5, algorithm) + SchemaCanvasView.inFramesSentence(kept);
                    assertEquals("Zoomed to 90%.",
                            de.fizkarlsruhe.ise.ontoboard.canvas.CanvasZoom.afterZoom(said, 0.9),
                            said);
                    assertEquals(said,
                            de.fizkarlsruhe.ise.ontoboard.canvas.CanvasZoom.afterZoom(said,
                                    fitted ? 0.31 : 0.5),
                            "already at the zoom it names: " + said);
                }
            }
        }
    }

    /**
     * H5 (1.156.0): Export image's What is read by position, so its words name the areas in
     * {@code CanvasExport.Area}'s order, the whole board first.
     */
    @Test
    void theExportsChoicesNameItsAreasInOrder() {
        de.fizkarlsruhe.ise.ontoboard.canvas.CanvasExport.Area[] areas =
                de.fizkarlsruhe.ise.ontoboard.canvas.CanvasExport.Area.values();
        assertEquals(areas.length, SchemaCanvasView.EXPORT_AREAS.length);
        assertEquals("WHOLE_BOARD The whole board | SHOWN_NOW What is shown now | "
                + "SELECTION The selection", areas[0] + " " + SchemaCanvasView.EXPORT_AREAS[0]
                + " | " + areas[1] + " " + SchemaCanvasView.EXPORT_AREAS[1] + " | " + areas[2]
                + " " + SchemaCanvasView.EXPORT_AREAS[2]);
    }

    /**
     * N6 (1.159.0): "Showing all 85 terms" is said again once the board has 88 - an answer's three
     * classes accepted, a class made in Protégé, an Undo - and how many of how many on a board
     * past its limit. Any other status line is left as it is: what the board said since is newer.
     */
    @Test
    void theCountShownIsSaidAgainWhenTheBoardGainsTerms() {
        assertEquals(SchemaCanvasView.howMuchIsShown(88),
                SchemaCanvasView.statusAfter(SchemaCanvasView.howMuchIsShown(85), 88));
        assertTrue(SchemaCanvasView.howMuchIsShown(88).startsWith("Showing all 88 terms."),
                SchemaCanvasView.howMuchIsShown(88));
        int past = SchemaCanvasView.EVERYTHING_LIMIT + 1;
        assertEquals(SchemaCanvasView.howMuchIsShown(past),
                SchemaCanvasView.statusAfter(SchemaCanvasView.howMuchIsShown(85), past));
        assertEquals(SchemaCanvasView.howMuchIsShown(85), SchemaCanvasView.statusAfter(
                SchemaCanvasView.howMuchIsShown(past), 85), "and back under the limit");
        assertEquals("Saved.", SchemaCanvasView.statusAfter("Saved.", 88));
        assertEquals(null, SchemaCanvasView.statusAfter(null, 88));
    }

    /**
     * The shortcuts fit without scrolling (1.159.0, the look phase): in two columns they are no
     * taller than {@code TallForm} allows a dialog on a 720 px screen - Windows' taskbar leaves
     * windows 680 px - and a screen wide enough for them, as 1920 x 1080 is, shows them so,
     * unscrolled. How wide two columns are depends on the font: 1,231 px in Protégé's own on
     * Windows, 1,430 in DejaVu Sans; the next test holds every screen to its width.
     */
    @Test
    void theShortcutsFitWithoutScrolling() {
        int wanted = new de.fizkarlsruhe.ise.ontoboard.canvas.ShortcutsPanel()
                .getPreferredSize().height;
        int ceiling = de.fizkarlsruhe.ise.ontoboard.menu.TallForm.tallestUnscrolledOn(680);
        java.awt.Component wide = SchemaCanvasView.shortcutsShownOn(
                new java.awt.Dimension(1920, 1040));
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertTrue(wanted <= ceiling, "two columns are " + wanted
                        + " px tall; a 720 px screen allows " + ceiling),
                () -> assertTrue(wide instanceof de.fizkarlsruhe.ise.ontoboard.canvas.ShortcutsPanel
                        && ((de.fizkarlsruhe.ise.ontoboard.canvas.ShortcutsPanel) wide)
                                .columns() == 2,
                        "on 1920 x 1080, two columns, unscrolled: " + wide));
    }

    /**
     * The shortcuts never outgrow the screen (1.159.0, L5's probe): on a 1152 x 720 screen at 300%,
     * whose windows are 672 px high, the two columns came to a dialog 1,263 px wide, past the
     * screen's edge. Where two columns do not fit a screen's width one does, scrolled when it is
     * taller than {@code TallForm} allows: on a small screen, a usual one and a large one, in
     * whatever font the run has, the dialog is never wider than the screen nor taller than it may
     * be.
     */
    @Test
    void theShortcutsNeverOutgrowTheScreen() {
        java.util.List<org.junit.jupiter.api.function.Executable> checks =
                new java.util.ArrayList<org.junit.jupiter.api.function.Executable>();
        for (java.awt.Dimension screen : new java.awt.Dimension[] {
            new java.awt.Dimension(1152, 672), new java.awt.Dimension(1280, 680),
            new java.awt.Dimension(1920, 1040)}) {
            java.awt.Component shown = SchemaCanvasView.shortcutsShownOn(screen);
            int dialog = SchemaCanvasView.dialogWidth((javax.swing.JComponent) shown);
            int tall = shown.getPreferredSize().height;
            int ceiling = de.fizkarlsruhe.ise.ontoboard.menu.TallForm
                    .tallestUnscrolledOn(screen.height);
            String on = "windows up to " + screen.width + " x " + screen.height + ": ";
            checks.add(() -> assertTrue(dialog <= screen.width, on + "a dialog " + dialog
                    + " px wide"));
            checks.add(() -> assertTrue(tall <= ceiling, on + tall + " px tall, " + ceiling
                    + " allowed"));
        }
        org.junit.jupiter.api.Assertions.assertAll(checks);
    }

    /**
     * A long status is read whole (1.159.0; 1.157.0's minor): after Arrange the board's line was
     * cut, and "The 61 terms inside frames stay where they are" was only in its tooltip. On a
     * status bar 900 px wide, the board's line - beside the session's 220 px - takes a second line
     * rather than cutting it.
     */
    @Test
    void aLongStatusIsReadWhole() throws Exception {
        String said = de.fizkarlsruhe.ise.ontoboard.canvas.CanvasZoom.arranged(false, 0.5,
                de.fizkarlsruhe.ise.ontoboard.canvas.CanvasLayouts.Algorithm.HIERARCHICAL)
                + SchemaCanvasView.inFramesSentence(61);
        javax.swing.JComponent line = SchemaCanvasView.boardLine();
        SchemaCanvasView.say(line, said, said);
        javax.swing.JPanel bar = SchemaCanvasView.statusBar(
                new javax.swing.JLabel("Working through git"), line, new javax.swing.JLabel(""));
        // A line that wraps asks for its height once it knows its width: the layout runs again.
        // doLayout, as validate lays out nothing that is not on a screen.
        for (int pass = 0; pass < 3; pass++) {
            bar.setSize(900, bar.getPreferredSize().height);
            bar.doLayout();
        }
        assertEquals(said, shownOn(line), "the board's line, " + line.getWidth() + " x "
                + line.getHeight() + " px");
    }

    /**
     * B1 (1.160.0, a check): on Linux, with Protégé 1,024 px wide, the board's line showed 246 px
     * of a 923 px status after Arrange (the hand check of 1.157.0, before StatusLine). Read whole
     * in a bar 1,024 px wide, and in one that leaves the board's line those 246 px: 494, less the
     * border's 12, the session's 220 and two gaps of 8.
     */
    @Test
    void aLongStatusIsReadWholeAtTheNarrowWidth() throws Exception {
        String said = de.fizkarlsruhe.ise.ontoboard.canvas.CanvasZoom.arranged(false, 0.5,
                de.fizkarlsruhe.ise.ontoboard.canvas.CanvasLayouts.Algorithm.HIERARCHICAL)
                + SchemaCanvasView.inFramesSentence(61);
        for (int width : new int[] {1024, 494}) {
            javax.swing.JComponent line = SchemaCanvasView.boardLine();
            SchemaCanvasView.say(line, said, said);
            javax.swing.JPanel bar = SchemaCanvasView.statusBar(
                    new javax.swing.JLabel("Working through git"), line,
                    new javax.swing.JLabel(""));
            for (int pass = 0; pass < 3; pass++) {
                bar.setSize(width, bar.getPreferredSize().height);
                bar.doLayout();
            }
            if (width == 494) {
                assertEquals(246, line.getWidth(), "the board's line in the narrow bar");
            }
            assertEquals(said, shownOn(line), "in a bar " + width + " px wide, the board's line "
                    + line.getWidth() + " x " + line.getHeight() + " px");
        }
    }

    /**
     * What a person reads on the board's line: a label's text as Swing cuts it to fit, or a text
     * area's text when its last character lies inside its height.
     */
    private static String shownOn(javax.swing.JComponent line) throws Exception {
        if (line instanceof javax.swing.JLabel) {
            javax.swing.JLabel label = (javax.swing.JLabel) line;
            java.awt.Rectangle inside = javax.swing.SwingUtilities.calculateInnerArea(label, null);
            return javax.swing.SwingUtilities.layoutCompoundLabel(label,
                    label.getFontMetrics(label.getFont()), label.getText(), label.getIcon(),
                    label.getVerticalAlignment(), label.getHorizontalAlignment(),
                    label.getVerticalTextPosition(), label.getHorizontalTextPosition(), inside,
                    new java.awt.Rectangle(), new java.awt.Rectangle(), label.getIconTextGap());
        }
        javax.swing.text.JTextComponent area = (javax.swing.text.JTextComponent) line;
        @SuppressWarnings("deprecation")
        java.awt.Rectangle end = area.modelToView(area.getDocument().getLength());
        return end != null && end.y + end.height <= area.getHeight() ? area.getText()
                : "cut at " + area.getHeight() + " px: " + area.getText();
    }

    /**
     * The toolbar's buttons are flat (1.159.0, the look phase): at rest only their words, on the
     * bar's own colour; a background under the pointer, and while a mode is on; their words and
     * tooltip as they were. On a bar whose look and feel draws raised buttons, as Protégé's did.
     */
    @Test
    void theToolbarsButtonsAreFlat() {
        javax.swing.JToolBar bar = new javax.swing.JToolBar();
        bar.setRollover(false);
        javax.swing.JButton arrange = new javax.swing.JButton("Arrange");
        arrange.setToolTipText("Lay the board out");
        javax.swing.JToggleButton focus = new javax.swing.JToggleButton("Focus");
        bar.add(arrange);
        bar.add(focus);

        SchemaCanvasView.flat(bar);

        java.awt.image.BufferedImage rest = painted(arrange, bar.getBackground());
        arrange.getModel().setRollover(true);
        java.awt.image.BufferedImage hover = painted(arrange, bar.getBackground());
        arrange.getModel().setRollover(false);
        java.awt.image.BufferedImage off = painted(focus, bar.getBackground());
        focus.setSelected(true);
        java.awt.image.BufferedImage on = painted(focus, bar.getBackground());
        String barColour = hex(bar.getBackground().getRGB());
        int w = rest.getWidth();
        int h = rest.getHeight();
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals("Arrange", arrange.getText(), "its words"),
                () -> assertEquals("Lay the board out", arrange.getToolTipText(), "its tooltip"),
                () -> assertEquals(barColour + " " + barColour + " " + barColour,
                        hex(rest.getRGB(2, 2)) + " " + hex(rest.getRGB(w / 2, 1)) + " "
                                + hex(rest.getRGB(1, h / 2)),
                        "at rest, no face and no border: the bar's colour"),
                () -> assertTrue(hover.getRGB(3, h / 2) != rest.getRGB(3, h / 2),
                        "under the pointer, a background: " + hex(hover.getRGB(3, h / 2))),
                () -> assertTrue(on.getRGB(3, h / 2) != off.getRGB(3, h / 2),
                        "a mode on has a background: " + hex(on.getRGB(3, h / 2))));
    }

    /**
     * Flat, the toolbar's buttons keep their size, so a bar that wraps wraps where it did: the
     * room their look and feel's border gave them is kept. A look and feel that sizes its buttons
     * by rules of its own does not give a basic painter with that room the same size - macOS's
     * Aqua made Arrange 61 x 20 flat for its 56 x 18, and Windows' 45 x 20 for its 45 x 21
     * (1.159.0's pull request, 2026-12-23) - so this is asked where it does: Metal, the tests'
     * look and feel on Windows and Linux. Keeping the size under those two as well is 1.161.0's.
     */
    @Test
    void theToolbarsButtonsKeepTheirSize() {
        javax.swing.JToolBar bar = new javax.swing.JToolBar();
        bar.setRollover(false);
        javax.swing.JButton arrange = new javax.swing.JButton("Arrange");
        javax.swing.JToggleButton focus = new javax.swing.JToggleButton("Focus");
        bar.add(arrange);
        bar.add(focus);
        java.awt.Dimension arrangeWas = arrange.getPreferredSize();
        java.awt.Dimension focusWas = focus.getPreferredSize();
        java.awt.Dimension basic = basicSize(arrange);
        org.junit.jupiter.api.Assumptions.assumeTrue(basic.equals(arrangeWas),
                () -> javax.swing.UIManager.getLookAndFeel().getName() + " sizes Arrange "
                        + arrangeWas.width + " x " + arrangeWas.height
                        + ", a basic painter with the same room " + basic.width + " x "
                        + basic.height);

        SchemaCanvasView.flat(bar);

        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(arrangeWas, arrange.getPreferredSize(), "Arrange's size"),
                () -> assertEquals(focusWas, focus.getPreferredSize(), "Focus's size"));
    }

    /** The size a basic painter gives {@code button}'s words, in the room its border gives. */
    private static java.awt.Dimension basicSize(javax.swing.AbstractButton button) {
        java.awt.Insets room = button.getInsets();
        javax.swing.JButton basic = new javax.swing.JButton(button.getText());
        basic.setUI(new javax.swing.plaf.basic.BasicButtonUI());
        basic.setBorder(javax.swing.BorderFactory.createEmptyBorder(room.top, room.left,
                room.bottom, room.right));
        return basic.getPreferredSize();
    }

    private static java.awt.image.BufferedImage painted(javax.swing.AbstractButton button,
            java.awt.Color under) {
        button.setSize(button.getPreferredSize());
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(button.getWidth(),
                button.getHeight(), java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = image.createGraphics();
        g.setColor(under);
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        button.paint(g);
        g.dispose();
        return image;
    }

    private static String hex(int rgb) {
        return String.format("%06X", rgb & 0xFFFFFF);
    }
}
