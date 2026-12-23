package de.fizkarlsruhe.ise.ontoboard.layout;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Canvas presentation state. Deliberately contains no OWL semantics: everything here is
 * about how the diagram looks, never about what the ontology means.
 *
 * <p>Public mutable fields are intentional. This is a Jackson DTO edited in place by the
 * canvas; getters would add noise without adding safety.
 */
public class CanvasLayout {

    public static final int CURRENT_VERSION = 1;

    public int version = CURRENT_VERSION;
    public String ontologyIri;
    public List<String> onCanvas = new ArrayList<>();
    public Map<String, NodeLayout> nodes = new LinkedHashMap<>();
    public List<FrameLayout> frames = new ArrayList<>();
    public List<NoteLayout> notes = new ArrayList<>();
    public Map<String, String> prefixColors = new LinkedHashMap<>();

    /**
     * The fill somebody chose for a namespace's boxes, by namespace (1.157.0, H6). Only chosen ones:
     * every other namespace is filled with its outline's tint, worked out the same every time. Left
     * out of the file while there are none, so a board stays as 1.156.0 wrote it.
     */
    @com.fasterxml.jackson.annotation.JsonInclude(
            com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY)
    public Map<String, String> prefixFills = new LinkedHashMap<>();

    /**
     * The labels somebody put where they wanted them, by line (1.157.0, H6) - see
     * {@link LabelPlaces}. Left out of the file while there are none.
     */
    @com.fasterxml.jackson.annotation.JsonInclude(
            com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY)
    public Map<String, LabelLayout> labels = new LinkedHashMap<>();

    /**
     * Where somebody put a line's label: its chip's centre, and where the line's two ends stood
     * then - the source's x, y, w and h, then the target's.
     */
    public static class LabelLayout {
        public double x;
        public double y;
        public double[] ends;

        public LabelLayout copy() {
            LabelLayout copy = new LabelLayout();
            copy.x = x;
            copy.y = y;
            copy.ends = ends == null ? null : ends.clone();
            return copy;
        }
    }

    /**
     * Whether the board shows the whole ontology, new terms included as they are made. True for
     * every board created since 1.131.0; absent - null - on a board saved before, which was
     * chosen term by term and keeps what it shows.
     */
    public Boolean showsEverything;

    /** Terms taken off a board that shows everything, so they do not come back on their own. */
    public List<String> hidden = new ArrayList<>();

    /** Classes folded on the board: what is under them is not drawn until they are opened. */
    public List<String> collapsed = new ArrayList<>();

    /**
     * Whether somebody has moved things by hand since the board was last arranged. Until then a new
     * class or pattern arrives by arranging the board again, so the hierarchy stays clear; after,
     * nothing is moved under them and it goes in the nearest free place.
     *
     * <p>False once the board has arranged itself. Null on a new board, and on every board saved
     * before 1.135.1, which never wrote it: such a board that holds positions is taken as arranged
     * by hand when it is opened, because the arrangement in it may well be somebody's work.
     */
    public Boolean arrangedByHand;

    /**
     * The project's board look (1.155.0): what it changes of the defaults - {@code obClass.fill},
     * {@code board.spacing} - shared through git with the ontology, over each person's own. Left
     * out of the file while the project has none, so a sidecar stays as 1.154.0 wrote it.
     */
    @com.fasterxml.jackson.annotation.JsonInclude(
            com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY)
    public Map<String, String> look;

    /**
     * A copy that shares nothing with this one.
     *
     * <p>For {@link BoardHistory}, which holds the board as it was before each action. Every collection
     * and every nested object is rebuilt: the canvas mutates this DTO in place - positions are written
     * straight into {@code nodes}, a note's text into its {@code NoteLayout} - so a copy that shared any
     * of them would be a history whose entries all silently became the present.
     *
     * <p>Not {@code clone()} and not serialisation through Jackson. A hand-written copy has to be
     * updated when a field is added, which is a small cost with a loud failure mode - a test asserting
     * that no two copies share a reference - where a reflective copy would keep working and quietly
     * start sharing a new field.
     */
    public CanvasLayout copy() {
        CanvasLayout copy = new CanvasLayout();
        copy.version = version;
        copy.ontologyIri = ontologyIri;
        copy.onCanvas = new ArrayList<>(onCanvas);
        copy.nodes = new LinkedHashMap<>();
        for (Map.Entry<String, NodeLayout> entry : nodes.entrySet()) {
            copy.nodes.put(entry.getKey(), entry.getValue() == null
                    ? null : entry.getValue().copy());
        }
        copy.frames = new ArrayList<>();
        for (FrameLayout frame : frames) {
            copy.frames.add(frame == null ? null : frame.copy());
        }
        copy.notes = new ArrayList<>();
        for (NoteLayout note : notes) {
            copy.notes.add(note == null ? null : note.copy());
        }
        copy.prefixColors = new LinkedHashMap<>(prefixColors);
        copy.prefixFills = new LinkedHashMap<>(prefixFills);
        copy.labels = new LinkedHashMap<>();
        for (Map.Entry<String, LabelLayout> label : labels.entrySet()) {
            copy.labels.put(label.getKey(), label.getValue() == null ? null
                    : label.getValue().copy());
        }
        copy.showsEverything = showsEverything;
        copy.arrangedByHand = arrangedByHand;
        copy.hidden = new ArrayList<>(hidden);
        copy.collapsed = new ArrayList<>(collapsed);
        copy.look = look == null ? null : new LinkedHashMap<>(look);
        return copy;
    }

    /**
     * Becomes a copy of {@code other}, in place.
     *
     * <p>In place because the canvas hands this instance to {@code CanvasMembership} and to the
     * projection, and both keep the reference. Replacing the field on the view would leave membership
     * editing the board nobody is drawing - a bug whose symptom is that undo appears to work and the
     * next action puts everything back.
     */
    public void copyFrom(CanvasLayout other) {
        if (other == null) {
            return;
        }
        CanvasLayout snapshot = other.copy();
        version = snapshot.version;
        ontologyIri = snapshot.ontologyIri;
        onCanvas.clear();
        onCanvas.addAll(snapshot.onCanvas);
        nodes.clear();
        nodes.putAll(snapshot.nodes);
        frames.clear();
        frames.addAll(snapshot.frames);
        notes.clear();
        notes.addAll(snapshot.notes);
        prefixColors.clear();
        prefixColors.putAll(snapshot.prefixColors);
        prefixFills.clear();
        prefixFills.putAll(snapshot.prefixFills);
        labels.clear();
        labels.putAll(snapshot.labels);
        showsEverything = snapshot.showsEverything;
        // Copied since 1.135.1: without it, Arrange > Outline and then Undo brought the hand-made
        // arrangement back with the flag cleared, and the next new class arranged it away again.
        arrangedByHand = snapshot.arrangedByHand;
        hidden.clear();
        hidden.addAll(snapshot.hidden);
        collapsed.clear();
        collapsed.addAll(snapshot.collapsed);
        look = snapshot.look;
    }

    /**
     * True when this layout describes {@code candidateOntologyIri}.
     *
     * <p>A sidecar sits beside the ontology <em>file</em> but names the ontology <em>IRI</em>, and
     * those come apart: a repository cloned to another machine, or an ontology whose IRI was
     * corrected, leaves a sidecar keyed to identities that no longer exist. Loading it anyway gives
     * an empty canvas - every stored IRI matches nothing - which is then saved back over the file,
     * destroying the original arrangement without a word.
     *
     * <p>A layout with no recorded IRI is accepted: sidecars written before this was recorded are
     * not worth discarding.
     */
    public boolean belongsTo(String candidateOntologyIri) {
        if (ontologyIri == null || ontologyIri.trim().isEmpty()) {
            return true;
        }
        return ontologyIri.equals(candidateOntologyIri);
    }

    /**
     * Drops canvas members and positions for entities the ontology no longer declares.
     *
     * <p>A stale entry renders nothing, so it is invisible, and it survives every save - one real
     * project was found carrying a position for a class that did not exist anywhere in its
     * ontology. Pruning on load keeps the file honest about what it describes.
     *
     * @param declaredIris every entity IRI the ontology currently declares
     * @return the IRIs removed, so the caller can say what it cleaned up rather than doing it
     *     silently
     */
    /**
     * Whether an id names a node the board draws but the ontology does not declare: a class
     * expression's node, or a datatype. Its position is kept like a term's - it used to be
     * dropped, so every drawing put each restriction's node back into the first free slot.
     */
    public static boolean isDerived(String id) {
        return id != null && (namesNoTerm(id)
                || id.startsWith("http://www.w3.org/2001/XMLSchema#")
                || id.startsWith("http://www.w3.org/1999/02/22-rdf-syntax-ns#")
                || id.startsWith("http://www.w3.org/2000/01/rdf-schema#"));
    }

    /**
     * Whether an id is the box of something that is not a term - a class expression, or a literal
     * (1.159.0, N3). Such an id has no namespace, so the box takes no namespace's colour, and the
     * board keeps no namespace colour or fill under it. A datatype's box is a term's: it is keyed
     * by the datatype's IRI.
     */
    public static boolean namesNoTerm(String id) {
        return id != null && (id.startsWith("exp|") || id.startsWith("lit|"));
    }

    public List<String> pruneMissing(java.util.Set<String> declaredIris) {
        List<String> removed = new ArrayList<>();
        for (String iri : new ArrayList<>(onCanvas)) {
            if (!declaredIris.contains(iri)) {
                onCanvas.remove(iri);
                removed.add(iri);
            }
        }
        hidden.retainAll(declaredIris);
        collapsed.retainAll(declaredIris);
        // Positions are pruned against the same set rather than against onCanvas, so a position
        // orphaned without a membership entry is cleaned up too.
        for (String iri : new ArrayList<>(nodes.keySet())) {
            if (!declaredIris.contains(iri) && !isDerived(iri)) {
                nodes.remove(iri);
                if (!removed.contains(iri)) {
                    removed.add(iri);
                }
            }
        }
        return removed;
    }

    /**
     * The pattern frames a 1.135.0 board saved, given back their pattern (1.135.2); how many.
     *
     * <p>1.135.0 titled a pattern's frame with the pattern's name and wrote no {@link
     * FrameLayout#pattern}, so 1.135.1 read it as a frame somebody drew: never dropped once empty,
     * never unframed once its import went, and the outline placed below and right of it. Found on
     * the maintainer's pizza board: "Objectrole Pattern" and "dataset", empty, their imports
     * taken back - 8,649 x 7,431 px after Arrange &gt; Outline, 2,915 x 2,952 once they went.
     *
     * <p>A frame with no pattern is adopted only when its title is a library pattern's name, that
     * pattern was imported into this project once - which is how 1.135.0 came to draw it - and it
     * holds none of the project's terms and none of its notes: those are somebody's arrangement
     * whatever the frame is called, and taken for a pattern's frame, Arrange &gt; Outline would
     * have removed it and moved what it held, and an empty one would have been dropped with its
     * notes left loose (1.135.2 review). What it holds is read as an empty pattern frame is: a term or a
     * note whose middle is inside it. 1.135.0 put no note in a pattern's frame; the note 1.135.1
     * gives one ({@link #PATTERN_NOTE_PREFIX}) is the pattern's, and the place of a node the
     * ontology does not declare - a restriction's, kept after its import went - is no term. Read
     * once the positions of terms the ontology no longer declares are gone.
     *
     * @param patternIdNamed the id of the library pattern with this name, or null
     * @param importedOnce whether the pattern with this id was ever imported into the project
     */
    public int adoptPatternFramesSavedBy1350(
            java.util.function.Function<String, String> patternIdNamed,
            java.util.function.Predicate<String> importedOnce) {
        int adopted = 0;
        for (FrameLayout frame : frames) {
            if (frame == null || frame.pattern != null || frame.label == null) {
                continue;
            }
            String id = patternIdNamed.apply(frame.label);
            if (id != null && !holdsSomebodysWork(frame) && importedOnce.test(id)) {
                frame.pattern = id;
                adopted++;
            }
        }
        return adopted;
    }

    /**
     * How the id of the note a pattern's frame carries begins: the board's note prefix and
     * "pattern-also-". The view's notes use it, so the two cannot drift apart.
     */
    public static final String PATTERN_NOTE_PREFIX = "ontoboard-note-pattern-also-";

    /** Whether the middle of a term's box, or of a note not the pattern's, is inside the frame. */
    private boolean holdsSomebodysWork(FrameLayout frame) {
        for (Map.Entry<String, NodeLayout> node : nodes.entrySet()) {
            NodeLayout at = node.getValue();
            if (at != null && !isDerived(node.getKey())
                    && inside(frame, at.x + at.w / 2, at.y + at.h / 2)) {
                return true;
            }
        }
        for (NoteLayout note : notes) {
            if (note != null && (note.id == null || !note.id.startsWith(PATTERN_NOTE_PREFIX))
                    && inside(frame, note.x + note.w / 2, note.y + note.h / 2)) {
                return true;
            }
        }
        return false;
    }

    private static boolean inside(FrameLayout frame, double x, double y) {
        return x >= frame.x && x <= frame.x + frame.w && y >= frame.y && y <= frame.y + frame.h;
    }

    public static class NodeLayout {
        public double x;
        public double y;
        public double w = 160;
        public double h = 60;

        public NodeLayout() {
        }

        public NodeLayout(double x, double y) {
            this.x = x;
            this.y = y;
        }

        NodeLayout copy() {
            NodeLayout copy = new NodeLayout(x, y);
            copy.w = w;
            copy.h = h;
            return copy;
        }
    }

    public static class FrameLayout {
        public String id;
        public String label;
        public double x;
        public double y;
        public double w;
        public double h;
        public String fill = "#EEF3FA";
        public String stroke = "#4A90D9";

        /**
         * The library pattern this frame was made for, by id; null for a frame somebody drew, and
         * for a pattern's frame saved before 1.135.1, which is known by its label instead.
         */
        public String pattern;

        /** A copy that shares nothing, for the history and for Ctrl+D. */
        public FrameLayout copy() {
            FrameLayout copy = new FrameLayout();
            copy.id = id;
            copy.label = label;
            copy.pattern = pattern;
            copy.x = x;
            copy.y = y;
            copy.w = w;
            copy.h = h;
            copy.fill = fill;
            copy.stroke = stroke;
            return copy;
        }
    }

    public static class NoteLayout {
        public String id;
        public String text;
        public double x;
        public double y;
        public double w = 180;
        public double h = 120;
        public String color = "#FFF3B0";
        public int fontSize = 12;

        /** A copy that shares nothing, for the history and for Ctrl+D. */
        public NoteLayout copy() {
            NoteLayout copy = new NoteLayout();
            copy.id = id;
            copy.text = text;
            copy.x = x;
            copy.y = y;
            copy.w = w;
            copy.h = h;
            copy.color = color;
            copy.fontSize = fontSize;
            return copy;
        }
    }
}
