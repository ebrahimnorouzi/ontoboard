package de.fizkarlsruhe.ise.ontoboard.menu;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Find terms' suggested ontologies, narrowed as one types (J2, 1.156.0).
 *
 * <p>A study participant copied BFO 2020's address from the slides by hand: it was the first
 * suggestion all along, behind the small arrow of an editable combo box that looked like a text
 * field and completed nothing. The suggestions are now a list under the Ontology box, and what is
 * typed narrows it - by any word of an entry's name, of what it is, or of its address, ignoring
 * case.
 *
 * <p>The order is: entries whose name ("BFO 2020" in "BFO 2020 - a top-level ontology...") starts
 * with what was typed, then entries with a word that starts with it, then entries that merely
 * contain it; within each, the order the entries were offered in.
 */
final class SourceSuggestions {

    private final LinkedHashMap<String, String> addressToWhatItIs;

    /** @param addressToWhatItIs each address with the few words Find terms shows beside it */
    SourceSuggestions(LinkedHashMap<String, String> addressToWhatItIs) {
        this.addressToWhatItIs = new LinkedHashMap<String, String>(addressToWhatItIs);
    }

    /** The addresses that match what was typed, best first; all of them, in order, for nothing. */
    List<String> filter(String typed) {
        String query = typed == null ? "" : typed.trim().toLowerCase(Locale.ROOT);
        if (query.isEmpty()) {
            return new ArrayList<String>(addressToWhatItIs.keySet());
        }
        List<String> nameStarts = new ArrayList<String>();
        List<String> wordStarts = new ArrayList<String>();
        List<String> contains = new ArrayList<String>();
        for (Map.Entry<String, String> entry : addressToWhatItIs.entrySet()) {
            String what = entry.getValue() == null ? "" : entry.getValue();
            String name = nameOf(what).toLowerCase(Locale.ROOT);
            String words = (what + " " + entry.getKey()).toLowerCase(Locale.ROOT);
            if (!name.isEmpty() && name.startsWith(query)) {
                nameStarts.add(entry.getKey());
            } else if (aWordStartsWith(words, query)) {
                wordStarts.add(entry.getKey());
            } else if (words.contains(query)) {
                contains.add(entry.getKey());
            }
        }
        List<String> matching = new ArrayList<String>(nameStarts);
        matching.addAll(wordStarts);
        matching.addAll(contains);
        return matching;
    }

    /** What an address is, as offered; empty for an address not offered. */
    String describe(String address) {
        String what = addressToWhatItIs.get(address);
        return what == null ? "" : what;
    }

    /** The name in "BFO 2020 - a top-level ontology...": what comes before " - "; empty if none. */
    static String nameOf(String what) {
        int dash = what == null ? -1 : what.indexOf(" - ");
        return dash < 0 ? "" : what.substring(0, dash).trim();
    }

    /** Words are split on anything that is not a letter or a digit. */
    private static boolean aWordStartsWith(String text, String query) {
        for (String word : text.split("[^\\p{L}\\p{N}]+")) {
            if (word.startsWith(query)) {
                return true;
            }
        }
        return false;
    }
}
