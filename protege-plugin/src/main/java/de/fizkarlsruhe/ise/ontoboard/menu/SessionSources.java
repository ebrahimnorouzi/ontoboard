package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.robot.SourceHierarchy;
import de.fizkarlsruhe.ise.ontoboard.robot.TermSearch;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * The sources Find terms has read, kept while its window is open (N8, I3 and F4 1.157.0).
 *
 * <p>Asked: terms from several ontologies, each still its own import. A source's parse is the slow
 * part of Find terms - 31 s for GO, 36 s for ChEBI lite, and some 700 MB of memory for the second -
 * so a source the person has chosen terms from is kept, to import from and to go back to without
 * reading it again. A source nothing is chosen from is let go once another loads, and closing the
 * window lets go of them all: keeping every source read would hold gigabytes for nothing.
 *
 * <p>Kept by the address it was read from. The chosen terms know a source by its ontology IRI, so
 * an ontology read by two addresses is one group of terms and may be two entries here, until the
 * one nothing is chosen through is let go.
 */
final class SessionSources {

    /** A source as Find terms read it: the ontology, its search and its hierarchies. */
    static final class Loaded {
        private final String address;
        private final OWLOntology ontology;
        private final TermSearch index;
        private final Map<SourceHierarchy.Kind, SourceHierarchy> trees;

        Loaded(String address, OWLOntology ontology, TermSearch index,
                Map<SourceHierarchy.Kind, SourceHierarchy> trees) {
            this.address = address;
            this.ontology = ontology;
            this.index = index;
            this.trees = trees;
        }

        String address() {
            return address;
        }

        OWLOntology ontology() {
            return ontology;
        }

        TermSearch index() {
            return index;
        }

        Map<SourceHierarchy.Kind, SourceHierarchy> trees() {
            return trees;
        }
    }

    /** What reads a source; Find terms' own downloads and parses it. */
    interface Loader {
        Loaded load(String address) throws Exception;
    }

    private final Map<String, Loaded> kept = new LinkedHashMap<String, Loaded>();

    /** The source read from {@code address}: the one kept, or read now by {@code loader}. */
    Loaded obtain(String address, Loader loader) throws Exception {
        Loaded known = get(address);
        if (known != null) {
            return known;
        }
        Loaded read = loader.load(address);
        synchronized (this) {
            kept.put(address, read);
        }
        return read;
    }

    /** The source kept for {@code address}, or null. */
    synchronized Loaded get(String address) {
        return kept.get(address);
    }

    /**
     * Keeps {@code shown} and every source something is chosen from; lets go of the rest - here
     * and in {@code chosen}, whose source for one of them held its ontology until the window
     * closed (1.157.0's review, finding 7).
     */
    synchronized void keepWhatIsChosenAnd(Loaded shown, ChosenTerms chosen) {
        Set<OWLOntology> keep = new HashSet<OWLOntology>();
        if (shown != null) {
            keep.add(shown.ontology());
        }
        for (ChosenTerms.Source source : chosen.sources()) {
            keep.add(source.ontology());
        }
        List<String> letGo = new ArrayList<String>();
        for (Map.Entry<String, Loaded> each : kept.entrySet()) {
            if (!keep.contains(each.getValue().ontology())) {
                letGo.add(each.getKey());
            }
        }
        for (String address : letGo) {
            kept.remove(address);
        }
        chosen.forgetUnchosenBut(shown == null ? null : shown.ontology());
    }

    /** Lets go of every source: the window is closed. */
    synchronized void clear() {
        kept.clear();
    }

    /** The addresses kept, in the order they were read. */
    synchronized List<String> addresses() {
        return Collections.unmodifiableList(new ArrayList<String>(kept.keySet()));
    }

    /**
     * What Find terms says when a source does not fit in Protégé's memory (N6): full ChEBI, about
     * 800 MB of file, needs more than Protégé is usually given.
     *
     * @param maxMemoryBytes what Protégé may use, {@code Runtime.maxMemory()}
     */
    static String tooLarge(long maxMemoryBytes) {
        double gigabytes = maxMemoryBytes / (double) (1L << 30);
        String amount = gigabytes == Math.rint(gigabytes)
                ? String.format(Locale.ROOT, "%d GB", (long) gigabytes)
                : String.format(Locale.ROOT, "%.1f GB", gigabytes);
        return "This ontology needs more memory than Protégé has - it may use " + amount
                + ". Protégé's memory is the -Xmx line of the file it starts with "
                + "(Protege.l4j.ini on Windows, run.sh on Linux and macOS); a larger one takes "
                + "effect when Protégé starts again. Or load a smaller release of the ontology, "
                + "such as its lite or base file.";
    }
}
