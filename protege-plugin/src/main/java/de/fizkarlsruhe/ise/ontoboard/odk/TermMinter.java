package de.fizkarlsruhe.ise.ontoboard.odk;

import de.fizkarlsruhe.ise.ontoboard.axiom.EntityFactory;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import org.semanticweb.owlapi.model.AddAxiom;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;

/**
 * Decides what IRI a new term gets, and makes the axioms that introduce it.
 *
 * <p>Two projects want two different things and both are correct, so the policy is discovered
 * rather than configured:
 *
 * <ul>
 *   <li>An <b>ODK or OBO project</b> - one with an {@code -idranges.owl} beside its ontology -
 *       mints opaque numeric identifiers like {@code MWO_0001000} from the editor's own allocated
 *       block, and carries the name the user typed as an {@code rdfs:label}. That is what makes
 *       two people editing one ontology safe, and it is the convention every OBO ontology follows.
 *   <li>Any <b>other project</b> keeps the existing behaviour: an IRI built from the name, under
 *       the ontology's own namespace. Forcing numeric identifiers on a project that never asked
 *       for them would be a worse imposition than the collision risk it avoids, since a lone
 *       editor has no one to collide with.
 * </ul>
 *
 * <p><b>The label is not optional in numeric mode.</b> {@code MWO_0001000} is unreadable, so
 * failing to attach {@code rdfs:label} would turn every new term into an opaque number in every
 * view - the canvas, the class hierarchy, and every downstream consumer. {@link #declare} always
 * emits it, which is why creation goes through this class rather than through
 * {@link EntityFactory#declare} directly.
 */
public final class TermMinter {

    /** How this project names new terms. */
    public enum Style {
        /** Numeric identifiers from an allocated range, with the typed name as rdfs:label. */
        NUMERIC,
        /** An IRI built from the typed name, under the ontology's namespace. */
        FROM_NAME,
        /**
         * An ODK project that chose readable names ({@code ontoboard_term_names: readable} in its
         * configuration, 1.155.0): an IRI from the typed name under the project's own address -
         * a class BoiledEgg, a property or an individual hasPart - with the name as its label.
         */
        READABLE
    }

    /** The configuration key and value a project chooses readable names with. */
    public static final String TERM_NAMES_KEY = "ontoboard_term_names";
    public static final String READABLE_NAMES = "readable";
    public static final String NUMBERED_NAMES = "numbered";

    private final Style style;
    private final IdRanges ranges;
    private final String editor;
    private final File rangesFile;
    /** Where readable names go, ending in a slash; null unless {@link Style#READABLE}. */
    private final String readableNamespace;

    private TermMinter(Style style, IdRanges ranges, String editor, File rangesFile) {
        this(style, ranges, editor, rangesFile, null);
    }

    private TermMinter(Style style, IdRanges ranges, String editor, File rangesFile,
            String readableNamespace) {
        this.style = style;
        this.ranges = ranges;
        this.editor = editor;
        this.rangesFile = rangesFile;
        this.readableNamespace = readableNamespace;
    }

    /**
     * Works out the policy for the ontology in {@code ontologyFile}.
     *
     * <p>Looks for a sibling {@code *-idranges.owl}, which is where ODK puts it. An unreadable or
     * malformed one falls back to naming from the typed name rather than failing: being unable to
     * create a class at all because a metadata file is broken would be a disproportionate
     * response, and the fallback is the behaviour every non-ODK project already has.
     *
     * @param ontologyFile the ontology's own file, or null when it has never been saved
     * @param editor who is minting - matched against the ranges' allocations
     */
    public static TermMinter forOntologyFile(File ontologyFile, String editor) {
        String readable = readableNamespaceOf(ontologyFile);
        File found = findRangesFile(ontologyFile);
        if (readable != null) {
            // The ranges are still read: Protege reads them as well, and the person's range is
            // claimed so that it does not ask (rangesNameNobodyYet).
            IdRanges kept = null;
            if (found != null) {
                try {
                    kept = IdRanges.parse(new String(Files.readAllBytes(found.toPath()),
                            StandardCharsets.UTF_8));
                } catch (IOException | RuntimeException unusable) {
                    kept = null;
                }
            }
            return new TermMinter(Style.READABLE, kept, editor, kept == null ? null : found,
                    readable);
        }
        if (found == null) {
            return new TermMinter(Style.FROM_NAME, null, editor, null);
        }
        try {
            String text = new String(Files.readAllBytes(found.toPath()), StandardCharsets.UTF_8);
            return new TermMinter(Style.NUMERIC, IdRanges.parse(text), editor, found);
        } catch (IOException | RuntimeException unusable) {
            // Every way the file can be unusable, not the two that were thought of. IdRanges.parse
            // also throws IllegalArgumentException for a block whose bounds run backwards and
            // NumberFormatException for a non-numeric iddigits or bound, and neither was caught -
            // so one typo in a metadata file stopped "New class here..." with an exception from a
            // code path that had nothing to do with creating a class. Falling back to naming from
            // the typed name is what this method's javadoc already promises.
            return new TermMinter(Style.FROM_NAME, null, editor, null);
        }
    }

    /**
     * Reads the project's releases for their identifiers on a thread of its own, so that the
     * first New subclass... finds them read. {@link #releasedIdentifiers} remembers each file
     * until it changes, but the first time it read every release on the Swing thread: with a long
     * history of merged releases, the first new class of a session waited for all of them - a
     * code review's finding. Nothing happens for an ontology without ranges.
     *
     * @return the thread, already started, or null when there is nothing to read
     */
    public static Thread readReleasesInBackground(File ontologyFile) {
        final File found = findRangesFile(ontologyFile);
        if (found == null) {
            return null;
        }
        Thread reader = new Thread(() -> {
            try {
                String text = new String(Files.readAllBytes(found.toPath()),
                        StandardCharsets.UTF_8);
                releasedIdentifiers(found, IdRanges.parse(text));
            } catch (IOException | RuntimeException unusable) {
                // Then the first new term reads them, and says what is wrong, as before.
            }
        }, "OntoBoard: identifiers in the releases");
        reader.setDaemon(true);
        reader.setPriority(Thread.MIN_PRIORITY);
        inFlight = reader;
        reader.start();
        return reader;
    }

    /** The read {@link #readReleasesInBackground} started last; it may have ended. */
    private static volatile Thread inFlight;

    /** How a caller waits for the background read; null for {@link #waitBehindADialog}. */
    private static volatile Waiter waiter;

    /** Waits for a reading thread to end. */
    interface Waiter {
        void waitFor(Thread reading) throws InterruptedException;
    }

    /** For tests: the read to treat as running in the background, or null for none. */
    static void readingInTheBackground(Thread reading) {
        inFlight = reading;
    }

    /** For tests: how to wait for the background read, or null for the dialog. */
    static void waitWith(Waiter replacement) {
        waiter = replacement;
    }

    /**
     * Waits while the background read is still running (D17, 1.156.0). The first New subclass...
     * of a session asked for every release's identifiers while that read was not done, and read
     * them all a second time on the Swing thread, with nothing on the screen to say why Protégé
     * did not answer. Now what is read once is read once, and the wait has a dialog.
     */
    private static void awaitTheBackgroundRead() {
        Thread reading = inFlight;
        if (reading == null || !reading.isAlive() || reading == Thread.currentThread()) {
            return;
        }
        Waiter chosen = waiter;
        try {
            if (chosen != null) {
                chosen.waitFor(reading);
            } else {
                waitBehindADialog(reading);
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Waits until {@code reading} has ended. On the Swing thread, a wait longer than a quarter of
     * a second is shown in a dialog that says what is being read and closes by itself when it is
     * done; anywhere else the wait is quiet.
     */
    static void waitBehindADialog(final Thread reading) {
        if (!SwingUtilities.isEventDispatchThread() || GraphicsEnvironment.isHeadless()) {
            joinQuietly(reading, 0);
            return;
        }
        joinQuietly(reading, 250);
        if (!reading.isAlive()) {
            return;
        }
        Window owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow();
        final JDialog dialog = new JDialog(owner, "Reading the project's releases",
                Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        // A plain label a line, as BackgroundRun's window has.
        JPanel text = new JPanel();
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("Reading the project's releases...");
        title.setFont(title.getFont().deriveFont(Font.BOLD));
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        text.add(title);
        JLabel note = new JLabel("The new term gets an identifier that no release has used.");
        note.setAlignmentX(Component.LEFT_ALIGNMENT);
        note.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        text.add(note);
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        content.add(text, BorderLayout.NORTH);
        JProgressBar bar = new JProgressBar();
        bar.setIndeterminate(true);
        content.add(bar, BorderLayout.CENTER);
        dialog.setContentPane(content);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        Thread closer = new Thread(() -> {
            joinQuietly(reading, 0);
            SwingUtilities.invokeLater(dialog::dispose);
        }, "OntoBoard: waiting for the releases");
        closer.setDaemon(true);
        closer.start();
        dialog.setVisible(true);
        joinQuietly(reading, 0);
    }

    private static void joinQuietly(Thread reading, long millis) {
        try {
            reading.join(millis);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    /** How many release files have been read for identifiers and remembered. For tests. */
    static int filesRemembered() {
        return READ.size();
    }

    /** How many times a tagged release's file was read from git. For tests. */
    static int tagFilesRead() {
        return TAG_FILES_READ.get();
    }

    private static final java.util.concurrent.atomic.AtomicInteger TAG_FILES_READ =
            new java.util.concurrent.atomic.AtomicInteger();

    /**
     * The {@code *-idranges.owl} beside {@code ontologyFile}, or null.
     *
     * <p>Only a sibling counts: an idranges file elsewhere in the repository belongs to a
     * different ontology, and minting from another ontology's ranges would hand out identifiers in
     * someone else's space.
     */
    public static File findRangesFile(File ontologyFile) {
        if (ontologyFile == null) {
            return null;
        }
        File directory = ontologyFile.getParentFile();
        if (directory == null || !directory.isDirectory()) {
            return null;
        }
        File[] candidates = directory.listFiles();
        if (candidates == null) {
            return null;
        }
        for (File candidate : candidates) {
            if (candidate.isFile()
                    && candidate.getName().toLowerCase().endsWith("-idranges.owl")) {
                return candidate;
            }
        }
        return null;
    }

    public Style getStyle() {
        return style;
    }

    public boolean isNumeric() {
        return style == Style.NUMERIC;
    }

    /**
     * Whether the terms are minted for an ODK project - numbered from its ranges, or named
     * readably as the project chose - and not for a file of its own. Asked by Record who edits
     * terms, which follows an ODK project; isNumeric() answered it, and the new terms of a project
     * with readable names were never stamped (the 1.155.0 review's M8).
     */
    public boolean isOdkProject() {
        return style == Style.NUMERIC || style == Style.READABLE;
    }

    /** The ranges in force, or null when naming from the typed name. */
    public IdRanges getRanges() {
        return ranges;
    }

    /** The {@code -idranges.owl} minted from, or null when naming from the typed name. */
    public File getRangesFile() {
        return rangesFile;
    }

    /**
     * Whether this editor has to claim one of ODK's placeholder ranges before the first term.
     *
     * <p>ODK seeds a project's ranges allocated to {@code ONTOLOGY-CREATOR} and
     * {@code ADDITIONAL EDITOR}, for the people who start it to put their names in. Nobody mints
     * under a placeholder, so every new term in such a project was refused until somebody edited
     * the file by hand; the board asks instead. Only while every range is a placeholder: once one
     * carries a name the project has begun allocating, and a further editor is given a range the
     * way that project gives them - ID ranges... - and told so when minting is refused.
     */
    public boolean needsClaim() {
        return isNumeric() && rangesNameNobodyYet();
    }

    /**
     * Whether the project's ID ranges are still ODK's placeholders and none is this editor's -
     * whatever the project's names: Protege reads the ranges and asks "No Id Range Found For
     * Current User" in a project with readable names as well.
     */
    public boolean rangesNameNobodyYet() {
        return ranges != null && ranges.isOdkPlaceholders() && ranges.rangeFor(editor) == null;
    }

    /**
     * Whether the project's ranges name others and not this editor (E1, 1.156.0): ranges that
     * are not ODK's placeholders - those are the claim's question - and none of this name.
     * Protégé asks on its own as such a project opens.
     */
    public boolean rangesLeaveYouOut() {
        return ranges != null && !ranges.getRanges().isEmpty() && !ranges.isOdkPlaceholders()
                && editor != null && !editor.trim().isEmpty() && ranges.rangeFor(editor) == null;
    }

    /** The placeholders the question offers, in the file's order; none unless all are. */
    public static List<String> claimable(IdRanges ranges) {
        Set<String> placeholders = new java.util.LinkedHashSet<String>();
        if (ranges != null && ranges.isOdkPlaceholders()) {
            for (IdRanges.Range range : ranges.getRanges()) {
                placeholders.add(range.getAllocatedTo());
            }
        }
        return new ArrayList<String>(placeholders);
    }

    /**
     * One answer to the question, with what comes with it:
     * {@code ONTOLOGY-CREATOR: 0 to 999999 (EGGBOIL_0000000 to EGGBOIL_0999999)} - the numbers
     * as the file states them, and the identifiers a user will see on the board.
     */
    public static String claimChoice(IdRanges ranges, String placeholder) {
        IdRanges.Range range = ranges == null ? null : ranges.rangeFor(placeholder);
        if (range == null) {
            return placeholder;
        }
        return placeholder + ": " + range.getLower() + " to " + range.getUpper() + " ("
                + localPart(ranges.iriFor(range.getLower())) + " to "
                + localPart(ranges.iriFor(range.getUpper())) + ")";
    }

    private static String localPart(String iri) {
        return iri.substring(Math.max(iri.lastIndexOf('/'), iri.lastIndexOf('#')) + 1);
    }

    /**
     * The question asked before the first term, for a dialog titled "Which range is yours?".
     *
     * <p>It says what Cancel does, because Cancel does nothing at all - no name is written and
     * no term is made - and a dialog that closes without a word otherwise reads as a failure.
     *
     * @param term what is being made: "class", "individual", "property"
     */
    public static String claimQuestion(String editor, String rangesFileName, String term) {
        return "This project's ID ranges are still the two placeholders ODK seeds a project with,"
                + " allocated to nobody yet. Which range is yours?\n\n"
                + "OntoBoard writes \"" + editor + "\" into the one you choose, in "
                + rangesFileName + ", and makes the new " + term + " from it. Commit "
                + rangesFileName + " so that nobody else claims the same range.\n\n"
                + "Cancel writes nothing and makes no " + term + ".";
    }

    /**
     * What ID ranges... says of a file whose ranges are all ODK's placeholders, or null for any
     * other. Its usual advice - allocate a block to yourself - would add a third range beside the
     * two that are waiting for a name.
     */
    public static String unclaimedNote(IdRanges ranges, String editor) {
        if (ranges == null || !ranges.isOdkPlaceholders()) {
            return null;
        }
        return "These are the placeholders ODK seeds a project with - "
                + String.join(" and ", claimable(ranges)) + " - allocated to nobody yet. The "
                + "first new term you make on the board asks which one is yours and writes \""
                + editor + "\" into it.";
    }

    /**
     * Writes this editor's name into the range allocated to {@code placeholder} and returns the
     * minter that mints from it.
     *
     * <p>The file is read again first, so the claim is made on it as it is now: a range somebody
     * else has claimed since is refused by {@link IdRanges#claim}, not written over. It is read
     * strictly as UTF-8, so that writing it back gives every other byte as it was; a file that is
     * not UTF-8 is refused rather than rewritten.
     *
     * @throws IllegalStateException when this editor has nothing to claim
     * @throws IllegalArgumentException when {@link IdRanges#claim} refuses
     * @throws IOException when the file cannot be read as UTF-8, or written
     */
    public TermMinter claim(String placeholder) throws IOException {
        if (!rangesNameNobodyYet()) {
            throw new IllegalStateException("'" + editor + "' has nothing to claim: "
                    + (isNumeric() ? "the ranges in " + rangesFile.getName() + " are not all "
                            + "ODK's placeholders, or one is theirs already"
                            : "this project has no ID ranges") + ".");
        }
        String before = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(Files.readAllBytes(rangesFile.toPath())))
                .toString();
        String after = IdRanges.claim(before, placeholder, editor);
        Files.write(rangesFile.toPath(), after.getBytes(StandardCharsets.UTF_8));
        return new TermMinter(style, IdRanges.parse(after), editor, rangesFile,
                readableNamespace);
    }

    /**
     * Where readable names go when the project beside {@code ontologyFile} chose them - the
     * {@code ontoboard_term_names: readable} of its {@code <id>-odk.yaml} - or null: its
     * {@code uribase}, then its {@code uribase_suffix} or id, as ODK names the project's own
     * address, and a slash.
     */
    public static String readableNamespaceOf(File ontologyFile) {
        File folder = ontologyFile == null ? null : ontologyFile.getAbsoluteFile().getParentFile();
        File[] files = folder == null ? null : folder.listFiles();
        if (files == null) {
            return null;
        }
        for (File file : files) {
            String name = file.getName();
            if (!file.isFile() || !name.endsWith("-odk.yaml")) {
                continue;
            }
            try {
                return readableNamespaceOf(new String(Files.readAllBytes(file.toPath()),
                        StandardCharsets.UTF_8), name);
            } catch (IOException unreadable) {
                return null;
            }
        }
        return null;
    }

    /**
     * The same, of a configuration's text and its file name ({@code <id>-odk.yaml}); null when
     * it does not choose readable names, or cannot be read.
     */
    public static String readableNamespaceOf(String configText, String fileName) {
        try {
            Map<String, String> values = new LinkedHashMap<String, String>();
            for (OdkYaml.Entry entry : OdkYaml.entriesIn(configText)) {
                values.put(entry.getPath(), entry.getValue());
            }
            String chosen = values.get(TERM_NAMES_KEY);
            if (chosen == null || !READABLE_NAMES.equalsIgnoreCase(chosen.trim())) {
                return null;
            }
            String name = fileName == null ? "" : fileName;
            return projectAddress(values, name.endsWith("-odk.yaml")
                    ? name.substring(0, name.length() - "-odk.yaml".length()) : name) + "/";
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    /** ODK's address of the project: uribase, then uribase_suffix or the id. */
    static String projectAddress(Map<String, String> values, String idFromFileName) {
        String uribase = values.get("uribase");
        String base = uribase == null || uribase.trim().isEmpty()
                ? "http://purl.obolibrary.org/obo" : uribase.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        String suffix = values.get("uribase_suffix");
        String id = values.get("id");
        String last = suffix != null && !suffix.trim().isEmpty() ? suffix.trim()
                : id != null && !id.trim().isEmpty() ? id.trim() : idFromFileName;
        return base + "/" + last;
    }

    /**
     * What a typed name becomes in a readable IRI: its words joined as {@link #localNameFor}
     * joins them, beginning in upper case for a class and in lower case for a property or an
     * individual - "boiled egg" a class BoiledEgg, "has part" a property hasPart.
     */
    public static String readableName(String typed, EntityFactory.Kind kind) {
        String name = localNameFor(typed);
        int first = name.charAt(0) == '_' ? 1 : 0;
        if (first < name.length() && Character.isLetter(name.charAt(first))) {
            char letter = name.charAt(first);
            char cased = kind == EntityFactory.Kind.CLASS ? Character.toUpperCase(letter)
                    : Character.toLowerCase(letter);
            name = name.substring(0, first) + cased + name.substring(first + 1);
        }
        return name;
    }

    /**
     * A text broken into lines for a dialog that does not wrap what it shows
     * (JOptionPane): no line longer than {@code width}, broken between words. The line
     * breaks the text has stay, so paragraphs stay paragraphs.
     */
    public static String onLines(String text, int width) {
        StringBuilder all = new StringBuilder();
        String[] paragraphs = text.split("\n", -1);
        for (int i = 0; i < paragraphs.length; i++) {
            all.append(i == 0 ? "" : "\n").append(oneOnLines(paragraphs[i], width));
        }
        return all.toString();
    }

    private static String oneOnLines(String sentence, int width) {
        StringBuilder lines = new StringBuilder();
        int onThisLine = 0;
        for (String word : sentence.split(" ")) {
            if (onThisLine > 0 && onThisLine + 1 + word.length() > width) {
                lines.append('\n');
                onThisLine = 0;
            } else if (onThisLine > 0) {
                lines.append(' ');
                onThisLine++;
            }
            lines.append(word);
            onThisLine += word.length();
        }
        return lines.toString();
    }

    /** The example readable names are explained with while a project has no labels yet. */
    static final String[] NEUTRAL_EXAMPLE = {"new term", "NewTerm"};

    /**
     * A class label of {@code ontology}'s own and the readable name it makes, for the texts that
     * explain readable names (D12, 1.156.0): "'pizza base' becomes PizzaBase" in the pizza, where
     * every project was given the egg's "'boiled egg' becomes BoiledEgg".
     *
     * <p>The first label in alphabetical order that has two words or more - one word shows
     * nothing of how words are joined - else the first label; {@link #NEUTRAL_EXAMPLE} while the
     * ontology has none, or for no ontology. Only labels the ontology itself states count, not an
     * import's.
     */
    public static String[] classExample(OWLOntology ontology) {
        java.util.TreeSet<String> labels =
                new java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        if (ontology != null) {
            for (org.semanticweb.owlapi.model.OWLClass type : ontology.getClassesInSignature(
                    org.semanticweb.owlapi.model.parameters.Imports.EXCLUDED)) {
                for (org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom said
                        : ontology.getAnnotationAssertionAxioms(type.getIRI())) {
                    if (said.getProperty().isLabel() && said.getValue().asLiteral().isPresent()) {
                        String label = said.getValue().asLiteral().get().getLiteral().trim();
                        if (!label.isEmpty()) {
                            labels.add(label);
                        }
                    }
                }
            }
        }
        List<String> candidates = new ArrayList<String>();
        for (String label : labels) {
            if (label.contains(" ")) {
                candidates.add(label);
            }
        }
        candidates.addAll(labels);
        for (String label : candidates) {
            try {
                return new String[] {label, readableName(label, EntityFactory.Kind.CLASS)};
            } catch (RuntimeException noName) {
                // A label no name can be made of is no example; the next one is tried.
            }
        }
        return NEUTRAL_EXAMPLE.clone();
    }

    /** {@link #describe(OWLOntology)} without an ontology: a neutral example. */
    public String describe() {
        return describe(null);
    }

    /**
     * One line describing what will happen, for a dialog to show before the user commits; an
     * example of readable names is taken from {@code ontology}'s own labels.
     *
     * <p>Worth showing because the two styles produce very different IRIs, and a user who expects
     * {@code #Person} and gets {@code MWO_0001000} will think something has gone wrong.
     */
    public String describe(OWLOntology ontology) {
        if (style == Style.READABLE) {
            String[] example = classExample(ontology);
            return "New terms are named from what you type, in " + readableNamespace + " - '"
                    + example[0] + "' becomes " + example[1] + ", a property or an individual "
                    + "'has part' hasPart - with what you type as the label. This project chose "
                    + "readable names (" + TERM_NAMES_KEY + " in its ODK configuration).";
        }
        if (!isNumeric()) {
            return "New terms are named from what you type - 'tensile test' becomes TensileTest,"
                    + " labelled 'tensile test' - in the namespace this ontology's terms use.";
        }
        if (needsClaim()) {
            return "New terms get numeric identifiers, with what you type as the label. This "
                    + "project's ID ranges are still ODK's placeholders - "
                    + String.join(" and ", claimable(ranges)) + " - so OntoBoard first asks which "
                    + "one is yours and writes \"" + editor + "\" into it.";
        }
        IdRanges.Range mine = ranges.rangeFor(editor);
        if (mine == null) {
            return "This project allocates numeric identifiers, but none are allocated to '"
                    + editor + "'. Add a range to " + rangesFile.getName() + " before creating "
                    + "terms.";
        }
        return "New terms get numeric identifiers from your range (" + mine.getLower() + " to "
                + mine.getUpper() + "), with what you type as the label.";
    }

    /**
     * The IRI for a new term whose label is {@code label}.
     *
     * @throws IllegalArgumentException when a from-name IRI cannot be built from the label, or a
     *     term has that IRI already: see {@link #refuseTaken}
     * @throws IdRanges.NoRangeException when numeric minting is not possible for this editor,
     *     which is deliberately not caught here - creating a term with a colliding identifier is
     *     worse than not creating one
     */
    public IRI mintFor(OWLOntology ontology, String label, EntityFactory.Kind kind) {
        IRI iri = mintFor(ontology, label, kind, Collections.<String>emptySet());
        refuseTaken(ontology, iri, kind);
        return iri;
    }

    /**
     * The IRI for one of several new terms minted before any is declared (C1, 1.158.0): the
     * assistant's Accept may make a class and a relation at once. A from-name IRI a term has
     * already is left to the caller, which says so on the new term's card.
     *
     * @param alsoTaken identifiers minted for the others, each taken as the ontology's own are
     * @throws IllegalArgumentException also when the IRI is one of {@code alsoTaken}: two names
     *     that make one identifier - "thin base" and "thin/base" - would declare one term with
     *     two labels
     */
    public IRI mintFor(OWLOntology ontology, String label, EntityFactory.Kind kind,
            Set<String> alsoTaken) {
        IRI iri;
        if (style == Style.READABLE) {
            iri = IRI.create(readableNamespace + readableName(label, kind));
            refuseTaken(ontology, iri, kind);
        } else {
            iri = mint(ontology, label, alsoTaken);
        }
        if (alsoTaken.contains(iri.toString())) {
            throw new IllegalArgumentException(iri + " is the identifier another new term gets"
                    + " too. Give the two different names.");
        }
        return iri;
    }

    /**
     * Refuses an IRI a term of the ontology or its imports has: the new term would be that one. On
     * the board "thin/base" beside a "thin base" made nothing, and gave the old class the new one's
     * label and parent (1.158.0's review; readable names were refused so from the start).
     */
    private static void refuseTaken(OWLOntology ontology, IRI iri, EntityFactory.Kind kind) {
        if (!ontology.getEntitiesInSignature(iri,
                org.semanticweb.owlapi.model.parameters.Imports.INCLUDED).isEmpty()) {
            throw new IllegalArgumentException(iri + " is the name of a term this ontology has "
                    + "already. Give the new " + (kind == EntityFactory.Kind.CLASS ? "class"
                            : kind == EntityFactory.Kind.INDIVIDUAL ? "individual" : "property")
                    + " another name.");
        }
    }

    /**
     * The IRI for a new term whose label is {@code label}, by the numbered or the from-name
     * style; a project with readable names mints with {@link #mintFor(OWLOntology, String,
     * EntityFactory.Kind)}, which knows the kind.
     */
    public IRI mintFor(OWLOntology ontology, String label) {
        if (style == Style.READABLE) {
            return mintFor(ontology, label, EntityFactory.Kind.CLASS);
        }
        return mint(ontology, label, Collections.<String>emptySet());
    }

    /** By the numbered or the from-name style, each of {@code alsoTaken} taken as well. */
    private IRI mint(OWLOntology ontology, String label, Set<String> alsoTaken) {
        if (!isNumeric()) {
            return IRI.create(namespaceForNewTerms(ontology) + localNameFor(label));
        }
        Set<String> taken = new HashSet<String>(alsoTaken);
        // The imports' terms as well: a sheet's are numbered from the same ranges and declared in
        // a component, and a class made on the board was given one's number (1.158.0's review).
        for (OWLEntity entity : ontology.getSignature(
                org.semanticweb.owlapi.model.parameters.Imports.INCLUDED)) {
            taken.add(entity.getIRI().toString());
        }
        taken.addAll(releasedIdentifiers(rangesFile, ranges));
        return IRI.create(ranges.mint(editor, taken));
    }

    /**
     * Every identifier with these ranges' prefix that a release of this project has carried.
     *
     * <p>Counted as taken, because "taken" meant what the open ontology mentions, and that
     * forgets every term deleted after it was released. A tester released {@code steel plate}
     * as HARDTEST_0001001, deleted it and made {@code aluminium plate}, which was given
     * HARDTEST_0001001; the next release said "Relabelled: aluminium plate, was steel plate".
     * Whoever had used that identifier for a steel plate now meant aluminium. An identifier that
     * has been released keeps its meaning.
     *
     * <p>Read as text, not parsed: a merged release can run to tens of megabytes, and New
     * subclass... waits for this. The identifier's own part - {@code HARDTEST_0001001} - is
     * looked for wherever it stands, because a release may write the namespace as a prefix. A
     * match that is not really an identifier costs one unused number; a miss would hand an
     * identifier out twice. Each file is read again only when it changes.
     *
     * <p>The releases are those {@link ReleaseHistory#releasesOf} lists: the git tags ODK's release
     * makes as well as the folders under {@code releases/}. Every {@code .owl} in every folder is
     * read, as before; of a release that is only a tag, {@code <id>.owl} as the tag holds it. That
     * file is read from git once a session - git names it by its content, so it cannot change
     * unnoticed - and which tags there are and which hold the file is asked of git again only
     * when the repository's tags have changed ({@link ReleaseTags}).
     *
     * <p>ODK v1.6.1's .gitignore keeps the release files out of git, so its tags hold none (the
     * 1.155.0 review's I2): the release files at the project's root - what the last release made
     * here - are read too, and every release History fetched from GitHub.
     *
     * @param rangesFile the {@code -idranges.owl} beside the edit file; the releases are under
     *     the project root that file's directory belongs to
     */
    public static Set<String> releasedIdentifiers(File rangesFile, IdRanges ranges) {
        awaitTheBackgroundRead();
        return releasedIdentifiers(rangesFile, ranges, GitHubReleases.cacheFolder());
    }

    /** {@link #releasedIdentifiers(File, IdRanges)}, the GitHub releases fetched into {@code cache}. */
    static Set<String> releasedIdentifiers(File rangesFile, IdRanges ranges, File cache) {
        Set<String> released = new HashSet<String>();
        File directory = rangesFile == null ? null : rangesFile.getAbsoluteFile().getParentFile();
        if (directory == null || ranges == null || ranges.getIdPrefix().isEmpty()) {
            return released;
        }
        File root = projectRootAbove(directory);
        String prefix = ranges.getIdPrefix();
        int cut = Math.max(prefix.lastIndexOf('/'), prefix.lastIndexOf('#')) + 1;
        String local = prefix.substring(cut);
        // HARDTEST_ wherever it stands, unless the prefix ends in / or #: then only the whole
        // namespace is distinctive enough to look for.
        Pattern identifier = Pattern.compile(local.isEmpty()
                ? Pattern.quote(prefix) + "([0-9]+)"
                : "(?<![A-Za-z0-9])" + Pattern.quote(local) + "([0-9]+)");
        File[] versions = new File(root, "releases").listFiles();
        for (File version : versions == null ? new File[0] : versions) {
            File[] files = version.isDirectory() ? version.listFiles() : null;
            if (files == null) {
                continue;
            }
            for (File file : files) {
                if (file.isFile() && file.getName().toLowerCase(Locale.ROOT).endsWith(".owl")) {
                    for (String digits : numbersIn(file, identifier)) {
                        released.add(prefix + digits);
                    }
                }
            }
        }
        String id = idOf(rangesFile);
        if (id != null) {
            for (File file : releaseFilesAtTheRoot(root, directory, id)) {
                for (String digits : numbersIn(file, identifier)) {
                    released.add(prefix + digits);
                }
            }
            // What the tags hold, through one git process however many there are (1.159.0, N7),
            // as History has read them since 1.158.0 (N2): each started its own.
            try (GitTags.Reading reading = GitTags.reading(root)) {
                for (ReleaseHistory.Entry release : ReleaseHistory.releasesOf(root, id,
                        de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner.real(), cache)) {
                    File file = release.file();
                    if (file != null && release.folder() == null) {
                        // Fetched from GitHub; a folder that holds the file was read above.
                        for (String digits : numbersIn(file, identifier)) {
                            released.add(prefix + digits);
                        }
                    } else if (file == null && release.tag() != null) {
                        for (String digits : numbersIn(release, identifier)) {
                            released.add(prefix + digits);
                        }
                    }
                }
            }
        }
        return released;
    }

    /**
     * ODK's release files in OWL at the project's root - {@code <id>.owl}, {@code <id>-base.owl}
     * and the rest - which prepare_release copies there and v1.6.1's .gitignore keeps out of
     * git. None where the edit file is at the root itself: there {@code <id>.owl} may be the
     * edit file.
     */
    private static List<File> releaseFilesAtTheRoot(File root, File editDirectory, String id) {
        List<File> found = new ArrayList<File>();
        if (root.getAbsoluteFile().equals(editDirectory.getAbsoluteFile())) {
            return found;
        }
        File[] files = root.listFiles();
        for (File file : files == null ? new File[0] : files) {
            if (file.isFile() && file.getName().toLowerCase(Locale.ROOT).endsWith(".owl")
                    && ReleaseProducts.isProductName(file.getName(), id)) {
                found.add(file);
            }
        }
        return found;
    }

    /**
     * The release tags whose ontology is not on this machine: the tag holds no file - ODK v1.6.1
     * keeps them on GitHub - and History has not fetched it, nor is there a copy under
     * {@code releases/}. Which terms such a release carried is not known here, so Readable names
     * from labels does not rename on a guess (the 1.155.0 review's I2). Empty without git.
     */
    public static List<String> releasesNotRead(File rangesFile) {
        return releasesNotRead(rangesFile, GitHubReleases.cacheFolder());
    }

    /** {@link #releasesNotRead(File)}, the GitHub releases fetched into {@code cache}. */
    static List<String> releasesNotRead(File rangesFile, File cache) {
        List<String> unread = new ArrayList<String>();
        File directory = rangesFile == null ? null : rangesFile.getAbsoluteFile().getParentFile();
        String id = rangesFile == null ? null : idOf(rangesFile);
        if (directory == null || id == null) {
            return unread;
        }
        File root = projectRootAbove(directory);
        de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner.Runner git =
                de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner.real();
        Set<String> read = new HashSet<String>();
        for (ReleaseHistory.Entry release : ReleaseHistory.releasesOf(root, id, git, cache)) {
            if (release.file() != null || release.tag() != null) {
                read.add(release.version());
            }
        }
        for (String tag : GitTags.releases(root, git)) {
            String version = GitTags.versionOf(tag);
            if (version != null && !read.contains(version)) {
                unread.add(tag);
            }
        }
        return unread;
    }

    /** The ontology's id, from its {@code <id>-idranges.owl}; null when the name has none. */
    private static String idOf(File rangesFile) {
        String name = rangesFile.getName();
        String suffix = "-idranges.owl";
        return name.toLowerCase(Locale.ROOT).endsWith(suffix) && name.length() > suffix.length()
                ? name.substring(0, name.length() - suffix.length()) : null;
    }

    /**
     * The numbers a tagged release's file holds: read from git the first time, remembered by the
     * file's blob id - what git names it by, from its content - for the rest of the session.
     */
    private static Set<String> numbersIn(ReleaseHistory.Entry release, Pattern identifier) {
        String key = "git blob " + release.blob() + '|' + identifier.pattern();
        Set<String> found = READ.get(key);
        if (found != null) {
            return found;
        }
        byte[] held;
        try {
            TAG_FILES_READ.incrementAndGet();
            held = release.bytes();
        } catch (IOException unreadable) {
            // Not remembered, so the next new term tries again.
            return new HashSet<String>();
        }
        found = new HashSet<String>();
        // As for a file: a byte that is not UTF-8 is replaced, never thrown on.
        Matcher match = identifier.matcher(new String(held, StandardCharsets.UTF_8));
        while (match.find()) {
            found.add(match.group(1));
        }
        READ.put(key, Collections.unmodifiableSet(found));
        return found;
    }

    /**
     * The project root releases are written under, for an edit file in {@code directory}: above
     * {@code src/ontology}, or the directory itself - the rule {@code ReleaseAction.projectRootOf}
     * applies when it writes one.
     */
    private static File projectRootAbove(File directory) {
        File src = directory.getParentFile();
        if ("ontology".equalsIgnoreCase(directory.getName()) && src != null
                && "src".equalsIgnoreCase(src.getName()) && src.getParentFile() != null) {
            return src.getParentFile();
        }
        return directory;
    }

    /** What a release file was found to hold, by path, size, date and what was looked for. */
    private static final Map<String, Set<String>> READ = Collections.synchronizedMap(
            new LinkedHashMap<String, Set<String>>(16, 0.75f, true) {
                private static final long serialVersionUID = 1L;

                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Set<String>> eldest) {
                    // Room for every release a project is likely to have: at 64 a review found a
                    // history of 70 releases evicted each file before its next use, so every New
                    // subclass... read them all again.
                    return size() > 4096;
                }
            });

    private static Set<String> numbersIn(File file, Pattern identifier) {
        String key = file.getAbsolutePath() + '|' + file.length() + '|' + file.lastModified()
                + '|' + identifier.pattern();
        Set<String> found = READ.get(key);
        if (found != null) {
            return found;
        }
        found = new HashSet<String>();
        // A byte that is not UTF-8 is replaced rather than thrown on: one stray character in a
        // comment must not make a whole release's identifiers look free.
        java.nio.charset.CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPLACE)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPLACE);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), decoder))) {
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                Matcher match = identifier.matcher(line);
                while (match.find()) {
                    found.add(match.group(1));
                }
            }
        } catch (IOException unreadable) {
            // Not remembered, so the next new term tries again.
            return found;
        }
        READ.put(key, Collections.unmodifiableSet(found));
        return found;
    }

    /**
     * What a typed name becomes in an IRI: as typed when it already is a name, and otherwise
     * its words joined - "tensile test" is TensileTest. It used to refuse anything with a space,
     * so the term a materials scientist meant could not be made without being renamed by hand,
     * and then had no label.
     */
    public static String localNameFor(String typed) {
        String trimmed = typed == null ? "" : typed.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Give the new term a name.");
        }
        if (trimmed.matches("[A-Za-z_][A-Za-z0-9_.-]*")) {
            return trimmed;
        }
        StringBuilder name = new StringBuilder();
        for (String word : trimmed.split("[^\\p{L}\\p{N}]+")) {
            if (!word.isEmpty()) {
                name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        if (name.length() == 0) {
            throw new IllegalArgumentException("'" + trimmed + "' has no letters or digits to "
                    + "name a term after.");
        }
        if (Character.isDigit(name.charAt(0))) {
            name.insert(0, '_');
        }
        return name.toString();
    }

    /**
     * The namespace this ontology's own named terms are in, so a new one sits beside them; the
     * ontology's IRI and {@code #} when it has none - and when its terms are numbered
     * ({@code PREFIX_0001001}), because a name there breaks the convention everyone else follows.
     */
    public static String namespaceForNewTerms(OWLOntology ontology) {
        java.util.Map<String, Integer> named = new java.util.HashMap<String, Integer>();
        int numbered = 0;
        for (OWLEntity entity : ontology.getSignature(
                org.semanticweb.owlapi.model.parameters.Imports.EXCLUDED)) {
            if (entity.isBuiltIn() || entity.isOWLDatatype()) {
                continue;
            }
            String iri = entity.getIRI().toString();
            int cut = Math.max(iri.lastIndexOf('#'), iri.lastIndexOf('/')) + 1;
            if (cut <= 0 || cut >= iri.length()) {
                continue;
            }
            if (iri.substring(cut).matches("[A-Za-z]+_[0-9]+")) {
                numbered++;
                continue;
            }
            String namespace = iri.substring(0, cut);
            Integer seen = named.get(namespace);
            named.put(namespace, seen == null ? 1 : seen + 1);
        }
        String best = null;
        for (java.util.Map.Entry<String, Integer> namespace : named.entrySet()) {
            if (best == null || namespace.getValue() > named.get(best)) {
                best = namespace.getKey();
            }
        }
        return best != null && named.get(best) > numbered ? best
                : EntityFactory.namespaceOf(ontology);
    }

    /**
     * Everything needed to introduce the term: its declaration and, in numeric mode, its label.
     *
     * <p>The label is added only in numeric mode. In from-name mode the IRI already carries the
     * name, and adding a redundant {@code rdfs:label} to every term would be an unrequested change
     * to how the ontology is written.
     */
    public List<OWLOntologyChange> declare(OWLOntology ontology, IRI iri, EntityFactory.Kind kind,
            String label) {
        List<OWLOntologyChange> changes =
                new ArrayList<OWLOntologyChange>(EntityFactory.declare(ontology, iri, kind));
        // A name typed with spaces is the label: the IRI carries only "TensileTest".
        boolean renamed = label != null && !label.trim().isEmpty()
                && !iri.toString().endsWith(label.trim());
        if ((isNumeric() || style == Style.READABLE || renamed) && label != null
                && !label.trim().isEmpty()) {
            OWLDataFactory factory = ontology.getOWLOntologyManager().getOWLDataFactory();
            changes.add(new AddAxiom(ontology, factory.getOWLAnnotationAssertionAxiom(
                    factory.getRDFSLabel(), iri, factory.getOWLLiteral(label.trim(), "en"))));
        }
        return changes;
    }
}
