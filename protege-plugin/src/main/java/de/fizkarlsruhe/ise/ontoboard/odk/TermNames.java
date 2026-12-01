package de.fizkarlsruhe.ise.ontoboard.odk;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A project's choice of names for its new terms, written into its ODK configuration (1.155.0):
 * {@code ontoboard_term_names: readable} or {@code numbered}, and - for readable names - ODK's
 * {@code namespaces}. ODK's base release keeps only the terms its namespaces name,
 * {@code <uribase>/<ID>} when none are set, so a readable {@code <uribase>/<id>/BoiledEgg} would
 * be dropped from it; its report, told to go by the project's own terms, would not see it either.
 *
 * <p>Spliced, as {@link OdkYaml} edits: every other line of the file stays as it was, its line
 * endings too. ODK reads the configuration with dacite, not strictly, and ignores the key it does
 * not know, as OntoBoard's own rendering of ODK's templates does.
 */
public final class TermNames {

    private TermNames() {
    }

    /**
     * The configuration with the choice written: the key set where it is, added where it is not;
     * for readable names, the project's readable address in ODK's {@code namespaces}, beside
     * {@code <uribase>/<ID>_} where the configuration names none. Back to numbered, the
     * namespaces are kept: the readable terms made meanwhile stay at home in the base release.
     *
     * @param fileName the configuration's name, {@code <id>-odk.yaml}: the id where the file
     *                 gives none, and what is said
     * @throws IllegalArgumentException when ODK's {@code namespaces} is a list in brackets, which
     *                                  is not spliced: with what to add to it by hand
     */
    public static String choose(String configText, boolean readable, String fileName) {
        String text = configText.replace("\r\n", "\n");
        Map<String, String> values = valuesOf(text);
        String value = readable ? TermMinter.READABLE_NAMES : TermMinter.NUMBERED_NAMES;
        text = values.containsKey(TermMinter.TERM_NAMES_KEY)
                ? OdkYaml.withValue(text, TermMinter.TERM_NAMES_KEY, value)
                : withLines(text, TermMinter.TERM_NAMES_KEY + ": " + value);
        if (readable) {
            String id = idOf(values, fileName);
            String readableNamespace = TermMinter.projectAddress(values, id) + "/";
            String numbered = uribaseOf(values) + "/" + id.toUpperCase(Locale.ROOT) + "_";
            if (!values.containsKey("namespaces")) {
                text = withLines(text, "namespaces:\n  - " + numbered + "\n  - "
                        + readableNamespace);
            } else if (!listed(values, readableNamespace)) {
                if (inBrackets(text)) {
                    throw new IllegalArgumentException("ODK's namespaces in " + fileName + " is a "
                            + "list in brackets, which OntoBoard does not rewrite. Add "
                            + readableNamespace + " to it - by hand, in a text editor - so that "
                            + "ODK's base release keeps the terms named there, then choose "
                            + "readable names again.");
                }
                text = OdkYaml.appendTo(text, "namespaces", readableNamespace);
            }
        }
        return keepingEachEnding(configText, text);
    }

    /**
     * {@code edited} - {@code original} with its line endings made {@code \n} and a few lines
     * changed or added - with each line's own ending (A8, 1.156.0): a line kept, or changed in
     * its place, ends as it did; a new line ends as the line before it. The file came back with
     * every line CRLF where one of them was, every line changed for git.
     */
    static String keepingEachEnding(String original, String edited) {
        List<String> oldText = new ArrayList<String>();
        List<String> oldEnd = new ArrayList<String>();
        split(original, oldText, oldEnd);
        List<String> newText = new ArrayList<String>();
        List<String> newEnd = new ArrayList<String>();
        split(edited, newText, newEnd);
        int n = oldText.size();
        int m = newText.size();
        // The longest common run of lines, kept: what is between two kept lines was changed.
        int[][] common = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                common[i][j] = oldText.get(i).equals(newText.get(j)) ? common[i + 1][j + 1] + 1
                        : Math.max(common[i + 1][j], common[i][j + 1]);
            }
        }
        String[] ending = new String[m];
        List<Integer> goneOld = new ArrayList<Integer>();
        List<Integer> cameNew = new ArrayList<Integer>();
        int i = 0;
        int j = 0;
        while (i < n || j < m) {
            if (i < n && j < m && oldText.get(i).equals(newText.get(j))) {
                inTheirPlaces(goneOld, cameNew, oldEnd, ending);
                ending[j++] = oldEnd.get(i++);
            } else if (j < m && (i == n || common[i][j + 1] >= common[i + 1][j])) {
                cameNew.add(j++);
            } else {
                goneOld.add(i++);
            }
        }
        inTheirPlaces(goneOld, cameNew, oldEnd, ending);
        int crlf = 0;
        for (String end : oldEnd) {
            crlf += "\r\n".equals(end) ? 1 : "\n".equals(end) ? -1 : 0;
        }
        String last = crlf > 0 ? "\r\n" : "\n";
        StringBuilder out = new StringBuilder(edited.length() + m);
        for (int at = 0; at < m; at++) {
            String end = "";
            if (!newEnd.get(at).isEmpty()) {
                end = ending[at] != null && !ending[at].isEmpty() ? ending[at] : last;
                last = end;
            }
            out.append(newText.get(at)).append(end);
        }
        return out.toString();
    }

    /** Lines changed where they stood keep the endings of the lines they replace, in order. */
    private static void inTheirPlaces(List<Integer> goneOld, List<Integer> cameNew,
            List<String> oldEnd, String[] ending) {
        for (int at = 0; at < Math.min(goneOld.size(), cameNew.size()); at++) {
            ending[cameNew.get(at)] = oldEnd.get(goneOld.get(at));
        }
        goneOld.clear();
        cameNew.clear();
    }

    /** The lines of a text, and each one's ending: {@code \r\n}, {@code \n}, or none. */
    private static void split(String text, List<String> lines, List<String> endings) {
        int from = 0;
        while (from < text.length()) {
            int newline = text.indexOf('\n', from);
            if (newline < 0) {
                lines.add(text.substring(from));
                endings.add("");
                return;
            }
            boolean crlf = newline > from && text.charAt(newline - 1) == '\r';
            lines.add(text.substring(from, crlf ? newline - 1 : newline));
            endings.add(crlf ? "\r\n" : "\n");
            from = newline + 1;
        }
    }

    /** Every value by its path: {@code uribase}, {@code namespaces[1]}. */
    private static Map<String, String> valuesOf(String text) {
        Map<String, String> values = new LinkedHashMap<String, String>();
        for (OdkYaml.Entry entry : OdkYaml.entriesIn(text)) {
            values.put(entry.getPath(), entry.getValue());
        }
        return values;
    }

    private static boolean listed(Map<String, String> values, String namespace) {
        for (Map.Entry<String, String> entry : values.entrySet()) {
            if (entry.getKey().startsWith("namespaces[") && entry.getValue() != null
                    && entry.getValue().trim().equals(namespace)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the top-level {@code namespaces} is written {@code [ ... ]}. */
    private static boolean inBrackets(String text) {
        for (String line : text.split("\n")) {
            if (line.startsWith("namespaces:")) {
                return line.substring("namespaces:".length()).trim().startsWith("[");
            }
        }
        return false;
    }

    /** {@code text} with these lines added at its end, a top-level key and what is under it. */
    private static String withLines(String text, String lines) {
        return (text.isEmpty() || text.endsWith("\n") ? text : text + "\n") + lines + "\n";
    }

    private static String idOf(Map<String, String> values, String fileName) {
        String id = values.get("id");
        if (id != null && !id.trim().isEmpty()) {
            return id.trim();
        }
        String name = fileName == null ? "" : fileName;
        return name.endsWith("-odk.yaml") ? name.substring(0, name.length() - "-odk.yaml".length())
                : name;
    }

    private static String uribaseOf(Map<String, String> values) {
        String uribase = values.get("uribase");
        String base = uribase == null || uribase.trim().isEmpty() ? "http://purl.obolibrary.org/obo"
                : uribase.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base;
    }
}
