package de.fizkarlsruhe.ise.ontoboard;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * {@code licenses/THIRD-PARTY-NOTICES.txt}, rendered from {@code licenses/third-party.tsv} (G1,
 * 1.156.0).
 *
 * <p>The notice file is committed and carried in the jar; it is rendered here from the table, as
 * {@code PatternIndexTest} keeps {@code patterns/index.tsv}: {@link ThirdPartyNoticesTest} fails
 * with the difference when the committed file is no longer the table rendered, and
 * {@code -Dthirdparty.write=true} writes it for a person to commit.
 */
final class ThirdPartyNotices {

    private ThirdPartyNotices() {
    }

    /** One library the plugin jar embeds: one row of the table. */
    static final class Row {
        final String jar;
        final String artifact;
        final String version;
        final String spdx;
        final List<String> texts;
        final List<String> notices;
        final String source;
        final String knownFrom;

        Row(String[] cells) {
            jar = cells[0];
            artifact = cells[1];
            version = cells[2];
            spdx = cells[3];
            texts = split(cells[4]);
            notices = split(cells[5]);
            source = cells[6];
            knownFrom = cells[7];
        }

        /** The artifact's own name, without its group. */
        String name() {
            int colon = artifact.lastIndexOf(':');
            return colon < 0 ? artifact : artifact.substring(colon + 1);
        }

        private static List<String> split(String cell) {
            List<String> parts = new ArrayList<String>();
            for (String part : cell.split(";")) {
                if (!part.trim().isEmpty()) {
                    parts.add(part.trim());
                }
            }
            return parts;
        }
    }

    /** The table's rows, without its comment lines and its header. */
    static List<Row> rows(Path tsv) throws IOException {
        List<Row> rows = new ArrayList<Row>();
        for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
            if (line.trim().isEmpty() || line.startsWith("#") || line.startsWith("jar\t")) {
                continue;
            }
            String[] cells = line.split("\t", -1);
            if (cells.length != 8) {
                throw new IllegalStateException("a row of " + cells.length + " cells, not 8: "
                        + line);
            }
            rows.add(new Row(cells));
        }
        return rows;
    }

    /** The notice file, LF line endings, from the table and the NOTICE files it names. */
    static String render(Path tsv) throws IOException {
        List<Row> rows = rows(tsv);
        Path texts = tsv.getParent().resolve("texts");
        StringBuilder out = new StringBuilder();
        out.append("OntoBoard - the third-party libraries in the plugin jar\n");
        out.append("=======================================================\n\n");
        paragraph(out, "The OntoBoard plugin jar embeds the " + rows.size() + " libraries "
                + "listed below. Each remains under its own licence. Their licence texts are in "
                + "the jar under META-INF/licenses/, named on each library's \"Licence text\" "
                + "line, and OntoBoard's own licence and notice are META-INF/LICENSE and "
                + "META-INF/NOTICE. This file is rendered from protege-plugin/licenses/"
                + "third-party.tsv; change the table, not this file.");
        Map<String, Integer> byLicence = new TreeMap<String, Integer>();
        for (Row row : rows) {
            byLicence.merge(row.spdx, 1, Integer::sum);
        }
        List<Map.Entry<String, Integer>> counted =
                new ArrayList<Map.Entry<String, Integer>>(byLicence.entrySet());
        Collections.sort(counted, (a, b) -> b.getValue().equals(a.getValue())
                ? a.getKey().compareTo(b.getKey()) : b.getValue() - a.getValue());
        out.append("By licence:\n");
        for (Map.Entry<String, Integer> licence : counted) {
            out.append(String.format("  %3d  %s", licence.getValue(), licence.getKey()))
                    .append('\n');
        }
        out.append('\n');
        for (Row row : rows) {
            out.append(row.name()).append(' ').append(row.version).append("  (")
                    .append(row.artifact).append(", ").append(row.jar).append(")\n");
            out.append("  Licence:      ").append(row.spdx).append('\n');
            out.append("  Licence text: ").append(inJar(row.texts)).append('\n');
            if (!row.notices.isEmpty()) {
                out.append("  NOTICE:       ").append(inJar(row.notices)).append('\n');
            }
            out.append("  Source:       ").append(row.source).append('\n');
            out.append("  Licence read: ").append(row.knownFrom).append("\n\n");
        }
        out.append("NOTICE files passed on (Apache License 2.0, section 4(d))\n");
        out.append("--------------------------------------------------------\n\n");
        for (Row row : rows) {
            for (String notice : row.notices) {
                out.append("== ").append(row.name()).append(' ').append(row.version)
                        .append(" (").append(notice).append(") ==\n");
                String text = new String(Files.readAllBytes(texts.resolve(notice)),
                        StandardCharsets.UTF_8).replace("\r\n", "\n").replace("\r", "\n");
                out.append(text.replaceAll("\\s+$", "")).append("\n\n");
            }
        }
        return out.toString();
    }

    private static String inJar(List<String> files) {
        List<String> named = new ArrayList<String>();
        for (String file : files) {
            named.add("META-INF/licenses/" + file);
        }
        return String.join(", ", named);
    }

    /** A paragraph wrapped at 96 characters. */
    private static void paragraph(StringBuilder out, String text) {
        int width = 0;
        for (String word : Arrays.asList(text.split(" "))) {
            if (width > 0 && width + 1 + word.length() > 96) {
                out.append('\n');
                width = 0;
            } else if (width > 0) {
                out.append(' ');
                width++;
            }
            out.append(word);
            width += word.length();
        }
        out.append("\n\n");
    }
}
