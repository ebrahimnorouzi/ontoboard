package de.fizkarlsruhe.ise.ontoboard.canvas;

import java.util.Map;

/**
 * Assigns a stroke colour per namespace so a diagram mixing several vocabularies is
 * readable at a glance - imported BFO or RO terms stop looking like local ones.
 *
 * <p>Assignments are written into the caller's map (the sidecar's {@code prefixColors}),
 * so a namespace keeps its colour across restarts. Without that persistence the palette
 * would be handed out in whatever order entities happened to be projected, and the same
 * ontology would come back in different colours each session.
 *
 * <p>A board saved before 1.66.0 keeps the colours it stored, because a stored assignment always
 * wins: only a namespace met for the first time takes the current palette. Rewriting old boards onto
 * it would be a one-line migration dropping any stored value the palette no longer holds, and is
 * deliberately not done - silently recolouring somebody's saved diagram is a worse outcome than a
 * board carrying one old hex.
 */
public final class PrefixColours {

    /**
     * A lightness ladder rather than a hue wheel.
     *
     * <p>The eight colours here before claimed to "remain distinguishable for the most common forms
     * of colour blindness". Measured, three pairs collapse: {@code #C2554D} and {@code #8A6D3B} are
     * deltaE 5.2 apart under deuteranopia, and {@code #B08900} and {@code #C2554D} are 2.9 apart
     * under tritanopia - which is to say indistinguishable.
     *
     * <p>Eight hues cannot survive a dichromatic collapse. Five spread across a 3.9-to-9.1 contrast
     * range give a worst pair of deltaE 18.6 across normal, deuteranopic, protanopic and tritanopic
     * vision, because lightness is a second channel that no deficiency takes away.
     *
     * <p>A board with more than five namespaces reuses a colour, which is the honest trade: the
     * legend's "Namespaces on this board" section lists every one of them by IRI and remains the
     * authority. A colour two vocabularies share is a smaller lie than a colour two people cannot
     * tell apart.
     */
    private static final String[] PALETTE = {
        "#2B7FD4", // blue,   3.88:1 on the canvas
        "#7B3FA0", // violet, 6.46:1
        "#1E7F5C", // green,  4.65:1
        "#B35C00", // orange, 4.44:1
        "#3B4652", // slate,  9.05:1
    };

    private final Map<String, String> assignments;
    private final Map<String, String> fills;

    /** @param assignments live map to read and extend, typically {@code layout.prefixColors} */
    public PrefixColours(Map<String, String> assignments) {
        this(assignments, java.util.Collections.<String, String>emptyMap());
    }

    /**
     * @param assignments the outlines, as above
     * @param fills the fills somebody chose, by namespace - typically {@code layout.prefixFills} -
     *     read and never written
     */
    public PrefixColours(Map<String, String> assignments, Map<String, String> fills) {
        this.assignments = assignments;
        this.fills = fills == null ? java.util.Collections.<String, String>emptyMap() : fills;
    }

    /**
     * The fill for the namespace {@code iri} belongs to (1.157.0, H6): the one somebody chose, or
     * else the tint of its outline - the same on every board, as the outline is. None for a box
     * that names no term (1.159.0, N3), which keeps its kind's fill.
     */
    public String fillFor(String iri) {
        String namespace = namespaceOf(iri);
        if (namespace == null) {
            return null;
        }
        String chosen = fills.get(namespace);
        return chosen != null ? chosen : tintOf(colourFor(iri));
    }

    /**
     * A light tint of an outline, for a box's fill (1.157.0, H6): the outline mixed with 88 % white.
     * The board's dark text keeps a contrast of 4.5:1 or more on the tint of each colour of
     * {@link #palette}, and the five tints stay as far apart as their outlines.
     */
    public static String tintOf(String outline) {
        java.awt.Color colour;
        try {
            colour = java.awt.Color.decode(outline);
        } catch (RuntimeException notAColour) {
            return "#FFFFFF";
        }
        return String.format("#%02X%02X%02X", tint(colour.getRed()), tint(colour.getGreen()),
                tint(colour.getBlue()));
    }

    private static int tint(int channel) {
        return (int) Math.round(255 - (255 - channel) * 0.12);
    }

    /** The five outlines, in the order they are handed out from. */
    public static java.util.List<String> palette() {
        return java.util.Collections.unmodifiableList(java.util.Arrays.asList(PALETTE));
    }

    /**
     * The stroke colour for the namespace {@code iri} belongs to. Stable for the session. None for
     * a box that names no term - a class expression's or a literal's (1.159.0, N3) - which keeps
     * its kind's outline, and nothing is kept for it.
     */
    public String colourFor(String iri) {
        String namespace = namespaceOf(iri);
        if (namespace == null) {
            return null;
        }
        String existing = assignments.get(namespace);
        if (existing != null) {
            return existing;
        }
        // Derived from the namespace, not from how many namespaces have been seen. Keying on
        // assignments.size() meant that removing one namespace and adding another handed out a
        // duplicate, and that the same vocabulary got a different colour on a different board -
        // the opposite of what the persistence in this class exists for.
        int hash = 0;
        for (int i = 0; i < namespace.length(); i++) {
            hash = 31 * hash + namespace.charAt(i);
        }
        int start = Math.floorMod(hash, PALETTE.length);
        String colour = PALETTE[start];
        // Probe forward for one nobody on this board is using, so two namespaces share a colour
        // only once all five are spoken for.
        for (int k = 0; k < PALETTE.length; k++) {
            String candidate = PALETTE[(start + k) % PALETTE.length];
            if (!assignments.containsValue(candidate)) {
                colour = candidate;
                break;
            }
        }
        assignments.put(namespace, colour);
        return colour;
    }

    /**
     * Everything up to and including the final {@code #} or {@code /}. Returns the whole
     * string when neither is present, so a delimiter-less IRI still groups with itself.
     *
     * <p>Null for the id of a box that names no term (1.159.0, N3): a class expression's or a
     * literal's id has neither, and was taken whole, so each such box was a namespace of its own.
     */
    public static String namespaceOf(String iri) {
        if (iri == null || de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout.namesNoTerm(iri)) {
            return null;
        }
        int hash = iri.lastIndexOf('#');
        if (hash >= 0) {
            return iri.substring(0, hash + 1);
        }
        int slash = iri.lastIndexOf('/');
        if (slash >= 0) {
            return iri.substring(0, slash + 1);
        }
        return iri;
    }
}
