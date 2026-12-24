package de.fizkarlsruhe.ise.ontoboard.sheet;

import java.util.ArrayList;
import java.util.List;

/**
 * A term's names folded once, for F1's ranking of what a person typed (1.156.0's chooser; shared
 * with the sheets' suggestions in 1.157.0, N21): exact, then the start, then the start of a word,
 * then anywhere - in the label, the identifier or the short form, case and punctuation folded
 * away as {@link LabelIndex#loosen} folds them.
 */
public final class FoldedName {

    private final String label;
    private final String identifier;
    private final String shortForm;
    /** Where, in {@link #label}, each word after the first begins. */
    private final int[] wordStarts;

    public FoldedName(String label, String identifier, String shortForm) {
        this.label = LabelIndex.loosen(label == null ? "" : label);
        this.identifier = LabelIndex.loosen(identifier == null ? "" : identifier);
        this.shortForm = LabelIndex.loosen(shortForm == null ? "" : shortForm);
        this.wordStarts = wordStartsOf(label == null ? "" : label);
    }

    /**
     * 0 exact, 1 the start, 2 the start of a word, 3 anywhere; -1 no match.
     *
     * @param folded what was typed, already folded by {@link LabelIndex#loosen}
     */
    public int rank(String folded) {
        RANKED.get()[0]++;
        if (folded.equals(label) || folded.equals(identifier) || folded.equals(shortForm)) {
            return 0;
        }
        if (label.startsWith(folded) || identifier.startsWith(folded)
                || shortForm.startsWith(folded)) {
            return 1;
        }
        for (int start : wordStarts) {
            if (label.startsWith(folded, start)) {
                return 2;
            }
        }
        if (label.contains(folded) || identifier.contains(folded) || shortForm.contains(folded)) {
            return 3;
        }
        return -1;
    }

    /**
     * How many names {@link #rank} has been asked about on this thread so far: for a test that
     * holds a search to one look at each name, which no machine's speed changes (1.160.0, T1).
     */
    public static long rankedOnThisThread() {
        return RANKED.get()[0];
    }

    /** The names each thread has ranked so far: see {@link #rankedOnThisThread}. */
    private static final ThreadLocal<long[]> RANKED = ThreadLocal.withInitial(() -> new long[1]);

    /** Where, in the folded label, each word after the first begins. */
    private static int[] wordStartsOf(String label) {
        List<Integer> starts = new ArrayList<Integer>();
        int folded = 0;
        boolean inWord = false;
        for (int at = 0; at < label.length(); at++) {
            boolean letter = Character.isLetterOrDigit(label.charAt(at));
            if (letter) {
                if (!inWord && folded > 0) {
                    starts.add(folded);
                }
                folded++;
            }
            inWord = letter;
        }
        int[] out = new int[starts.size()];
        for (int at = 0; at < out.length; at++) {
            out[at] = starts.get(at);
        }
        return out;
    }
}
