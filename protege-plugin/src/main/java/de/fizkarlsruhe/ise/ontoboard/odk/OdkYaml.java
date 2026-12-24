package de.fizkarlsruhe.ise.ontoboard.odk;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;
import org.yaml.snakeyaml.nodes.Tag;

/**
 * Reading and editing a project's {@code <id>-odk.yaml} without rewriting it.
 *
 * <p>This is the file the whole ODK workflow turns on, and OntoBoard could neither show it nor
 * change it: the wizard wrote it once and afterwards five scalars were read by one regex. On a
 * real ODK repository even those five are unreachable, because the regenerator refuses such a
 * project before reading anything - so exactly one key, {@code title}, was ever read.
 *
 * <p><b>Edits are spliced, not re-serialised.</b> That is the whole design and it was chosen by
 * measurement. Loading a real file and dumping it back rewrites 28 of its 41 lines - 13 even
 * with the indentation options tuned - normalising a flow sequence, a three-space nested indent,
 * CRLF to LF and a missing final newline. A one-word change would arrive in a pull request as a
 * whole-file diff, which is the quiet subtraction this project has now fixed twice. Locating the
 * value with the parser and replacing exactly those characters in the original text gives a
 * one-line diff.
 *
 * <p><b>Only the snakeyaml API that two different copies agree on.</b> snakeyaml arrives twice:
 * once as a compile dependency of robot-core, and once bundled inside
 * {@code protege-editor-owl}, which wins on the classpath and is older. The newer accessors -
 * {@code ScalarNode.getScalarStyle()} returning an enum, {@code LoaderOptions.setProcessComments}
 * - do not exist in Protege's copy, so this uses the legacy {@code getStyle()} and no
 * {@code LoaderOptions} at all. That it compiles here is the proof: the build resolves Protege's
 * copy, so anything that compiles works against either. The same two-copies-one-package trap
 * that {@code Explanations} documents for {@code ProtegeExplanationOrderer}.
 *
 * <p>What it refuses to edit matters as much as what it edits. A sequence, a nested mapping and
 * a block scalar are reported read-only, because replacing their span would delete the whole
 * structure; a file with a duplicate top-level key is refused outright, because YAML accepts one
 * silently and an edit would patch whichever copy the walk reached while ODK reads the other.
 */
public final class OdkYaml {

    /** Why an entry cannot be edited here, or null when it can. */
    public enum Editable {
        /** A plain scalar: safe to replace in place. */
        YES(null),

        /** A list. Replacing its span would delete every item. */
        SEQUENCE("a list - edit it in a text editor, so no item is lost"),

        /** A nested block, such as import_group. */
        MAPPING("a nested block - edit it in a text editor, so nothing inside it is lost"),

        /** A literal or folded scalar, whose span is the indicator and the whole body. */
        BLOCK("a block of text - its span covers every indented line, so replacing it here "
                + "would delete the block");

        private final String reason;

        Editable(String reason) {
            this.reason = reason;
        }

        /** What to tell the user, or null when the value is editable. */
        public String getReason() {
            return reason;
        }

        public boolean isEditable() {
            return reason == null;
        }
    }

    /** One value in the file, at any depth. */
    public static final class Entry {
        private final String key;
        private final String path;
        private final int depth;
        private final String value;
        private final int line;
        private final Editable editable;

        Entry(String key, String path, int depth, String value, int line, Editable editable) {
            this.key = key;
            this.path = path;
            this.depth = depth;
            this.value = value;
            this.line = line;
            this.editable = editable;
        }

        /** The leaf name, for display: {@code fail_on}, not {@code robot_report.fail_on}. */
        public String getKey() {
            return key;
        }

        /**
         * How to address this value: {@code robot_report.fail_on}, {@code export_formats[1]}.
         *
         * <p>A top-level key is its own path, so anything written against the old
         * key-only API keeps working.
         */
        public String getPath() {
            return path;
        }

        /** 0 for a top-level key, 1 for something one block in. For indenting a list. */
        public int getDepth() {
            return depth;
        }

        /** The scalar's text, or a short description for a structure. */
        public String getValue() {
            return value;
        }

        /** 1-based, for showing beside the key. */
        public int getLine() {
            return line;
        }

        public Editable getEditable() {
            return editable;
        }

        @Override
        public String toString() {
            return key + ": " + value;
        }
    }

    /** A file this class will not touch, and why. */
    public static final class UnreadableException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        UnreadableException(String message) {
            super(message);
        }
    }

    private OdkYaml() {
    }

    /**
     * Every top-level key, in file order.
     *
     * @throws UnreadableException when the file is not a YAML mapping, or declares a key twice
     */
    public static List<Entry> entriesIn(String text) {
        List<Entry> entries = new ArrayList<Entry>();
        collect(rootOf(text), "", 0, entries);
        return Collections.unmodifiableList(entries);
    }

    /**
     * Walks the whole document, not just the top level.
     *
     * <p>The reason this was ever shallow is worth stating, because it looked like a limit of
     * the technique and was not. Editing splices a value's own span out of the original text,
     * and a scalar's span is exactly its own characters wherever it sits - so a scalar two
     * blocks down is no more dangerous to replace than a top-level one. What cannot be spliced
     * is a <em>structure</em>, whose span covers everything inside it; that is still refused.
     *
     * <p>Before this, nine of {@code mwo-odk.yaml}'s thirteen top-level keys were editable and
     * the four structures were dead ends - which is where most of the custom-import workflow
     * left Prot&eacute;g&eacute;, because {@code import_group} and {@code robot_report} are
     * blocks. Their scalars are now reachable: {@code robot_report.fail_on},
     * {@code import_group.module_type}, {@code export_formats[1]}.
     *
     * <p>List items are scalars too, so an existing entry can be changed. Adding or removing one
     * is not here: that inserts or deletes a line rather than replacing a span, and is a
     * different piece of work.
     */
    private static void collect(Node node, String prefix, int depth, List<Entry> into) {
        if (node instanceof MappingNode) {
            Set<String> seen = new LinkedHashSet<String>();
            for (NodeTuple tuple : ((MappingNode) node).getValue()) {
                if (!(tuple.getKeyNode() instanceof ScalarNode)) {
                    continue;
                }
                String key = ((ScalarNode) tuple.getKeyNode()).getValue();
                if (!seen.add(key)) {
                    // Checked per mapping, not once for the file: two `products` inside
                    // import_group are as ambiguous as two at the top, and an edit would patch
                    // whichever copy the walk reached while ODK reads the other.
                    throw new UnreadableException("This file declares '"
                            + (prefix.isEmpty() ? key : prefix + "." + key) + "' more than once. "
                            + "OntoBoard will not edit a file with a duplicate key, because an "
                            + "edit could change the copy the build does not use. Remove the "
                            + "duplicate in a text editor first.");
                }
                Node value = tuple.getValueNode();
                String path = prefix.isEmpty() ? key : prefix + "." + key;
                into.add(new Entry(key, addressable(key) ? path : "", depth, describe(value),
                        value.getStartMark().getLine() + 1, editabilityOf(value)));
                if (addressable(key)) {
                    collect(value, path, depth + 1, into);
                }
            }
            return;
        }
        if (node instanceof SequenceNode) {
            List<Node> items = ((SequenceNode) node).getValue();
            for (int at = 0; at < items.size(); at++) {
                Node item = items.get(at);
                String path = prefix + "[" + at + "]";
                into.add(new Entry("[" + at + "]", path, depth, describe(item),
                        item.getStartMark().getLine() + 1, editabilityOf(item)));
                collect(item, path, depth + 1, into);
            }
        }
    }

    /**
     * Whether a key can be put in a path unambiguously.
     *
     * <p>A key containing {@code .} or {@code [} would make {@code a.b} mean two things. No ODK
     * configuration has one, and a value that cannot be addressed without ambiguity is shown
     * with an empty path and refused for editing rather than guessed at - the alternative is an
     * edit landing on a different key than the one clicked.
     */
    private static boolean addressable(String key) {
        return key != null && key.indexOf('.') < 0 && key.indexOf('[') < 0
                && key.indexOf(']') < 0;
    }

    /**
     * {@code text} with one key's value replaced, and everything else byte-identical.
     *
     * @throws UnreadableException when the key is absent or its value may not be replaced
     */
    public static String withValue(String text, String path, String newValue) {
        Node value = resolve(rootOf(text), path);
        if (value == null) {
            throw new UnreadableException("This file has no '" + path + "'.");
        }
        {
            Editable editable = editabilityOf(value);
            if (!editable.isEditable()) {
                throw new UnreadableException("'" + path + "' is " + editable.getReason() + ".");
            }
            int from = clamp(text, value.getStartMark().getIndex());
            int to = clamp(text, value.getEndMark().getIndex());
            String replacement = quoted(newValue, (ScalarNode) value);
            if (from == to) {
                // An empty value gives a zero-width span, and it sits BEFORE whatever spaces
                // follow the colon - measured. Inserting there would leave those spaces
                // stranded after the new value. Step past them, then add one only if the colon
                // is not already followed by whitespace, or "description:" gains a value with
                // no space and "description: " gains two.
                while (to < text.length()
                        && (text.charAt(to) == ' ' || text.charAt(to) == '	')) {
                    to++;
                }
                from = to;
                if (from == 0 || (text.charAt(from - 1) != ' ' && text.charAt(from - 1) != '	')) {
                    replacement = " " + replacement;
                }
            }
            return text.substring(0, from) + replacement + text.substring(to);
        }
    }

    /**
     * Adds an item to the end of a list, spliced in rather than rewritten.
     *
     * <p>The gap this closes. Every scalar in the file has been editable at any depth since
     * 1.89.0, and the one thing a user most often wants to do to an ODK YAML - add an import to
     * {@code import_group.products}, add a format to {@code export_formats} - still meant opening
     * a text editor. The documented roadmap has had it at number one ever since.
     *
     * <p><b>Indentation is copied from the list's own last item, never computed.</b> ODK files in
     * the wild indent sequences both ways - flush with the key, and two spaces in - and both are
     * valid YAML. Guessing would reformat somebody's file on the first edit, which is the whole
     * thing splice-not-rewrite exists to avoid. The last item is the one piece of evidence about
     * what this file does, so it is what gets copied.
     *
     * @param path a sequence: {@code export_formats}, {@code import_group.products}
     * @throws UnreadableException if there is no such list, or it is not a list
     */
    public static String appendTo(String text, String path, String newValue) {
        Node node = resolve(rootOf(text), path);
        if (node == null) {
            throw new UnreadableException("This file has no '" + path + "'.");
        }
        if (!(node instanceof SequenceNode)) {
            throw new UnreadableException("'" + path + "' is not a list.");
        }
        List<Node> items = ((SequenceNode) node).getValue();
        if (items.isEmpty()) {
            // Nothing to copy an indent from. An empty sequence is written `key: []` or as a key
            // with nothing under it, and the two need different edits; refusing is honest, and
            // the dialog says to add the first item by hand.
            throw new UnreadableException("'" + path + "' is empty, so there is no existing item "
                    + "to match the indentation of. Add the first one in a text editor.");
        }
        Node last = items.get(items.size() - 1);
        int end = clamp(text, last.getEndMark().getIndex());
        // Past the end of the line the last item finishes on, so a trailing comment stays with it.
        int lineEnd = text.indexOf('\n', end);
        if (lineEnd < 0) {
            lineEnd = text.length();
        }
        String indent = indentOfLineAt(text, clamp(text, last.getStartMark().getIndex()));
        String marker = dashAt(text, clamp(text, last.getStartMark().getIndex())) ? "- " : "- ";
        String addition = "\n" + indent + marker + scalarFor(newValue);
        return text.substring(0, lineEnd) + addition + text.substring(lineEnd);
    }

    /**
     * Adds texts to a list, in the file's own spelling of it (H3, 1.157.0): to a block list each
     * after the last, at its indentation ({@link #appendTo}); to a flow list after its last item,
     * its lines and comments kept ({@link #flowItemsAdded}, S6 1.160.0); and where the key is
     * not there, the key itself, at the indentation of the first key of the mapping it goes into,
     * holding {@code absent} and then them as a flow list. A key that holds nothing takes that
     * flow list in place of its empty value, its line's comment kept (S6): ODK v1.6.1's loader
     * refuses such a key ("should be List instead of value None"), so the file is read again by
     * ODK, as a missing key is. A text the list has already is not added again.
     *
     * <p>{@code absent} is what the list means when the key is missing - ODK's default for it -
     * because writing the key with the new texts alone would drop that default: three
     * annotations ODK kept until then would be stripped on the next refresh.
     *
     * <p>A file whose every line ends in CRLF keeps doing so; any other is left as its lines are.
     *
     * @param path a list of texts: {@code import_group.annotation_properties}
     * @throws UnreadableException when the key holds something that is not a list, or there is no
     *     mapping to add it to
     */
    public static String withItemsAdded(String text, String path, java.util.List<String> absent,
            java.util.List<String> items) {
        boolean crlf = text.contains("\r\n")
                && text.split("\n", -1).length - 1 == text.split("\r\n", -1).length - 1;
        String lf = crlf ? text.replace("\r\n", "\n") : text;
        String added = itemsAdded(lf, path, absent, items);
        return crlf ? added.replace("\n", "\r\n") : added;
    }

    private static String itemsAdded(String text, String path, java.util.List<String> absent,
            java.util.List<String> items) {
        MappingNode root = rootOf(text);
        Node node = resolve(root, path);
        if (node instanceof SequenceNode) {
            List<String> have = new ArrayList<String>();
            for (Node item : ((SequenceNode) node).getValue()) {
                if (item instanceof ScalarNode) {
                    have.add(((ScalarNode) item).getValue());
                }
            }
            List<String> adding = new ArrayList<String>();
            for (String item : items) {
                if (!have.contains(item) && !adding.contains(item)) {
                    adding.add(item);
                }
            }
            if (adding.isEmpty()) {
                return text;
            }
            int start = clamp(text, node.getStartMark().getIndex());
            if (start < text.length() && text.charAt(start) == '[') {
                return flowItemsAdded(text, (SequenceNode) node, start, adding);
            }
            String result = text;
            for (String item : adding) {
                result = appendTo(result, path, item);
            }
            return result;
        }
        if (node instanceof ScalarNode && Tag.NULL.equals(node.getTag())) {
            return emptyKeyFilled(text, root, path, node, absent, items);
        }
        if (node != null) {
            throw new UnreadableException("'" + path + "' is not a list.");
        }
        int dot = path.lastIndexOf('.');
        String parentPath = dot < 0 ? "" : path.substring(0, dot);
        String key = path.substring(dot + 1);
        Node parent = parentPath.isEmpty() ? root : resolve(root, parentPath);
        if (!(parent instanceof MappingNode) || ((MappingNode) parent).getValue().isEmpty()) {
            throw new UnreadableException("This file has no '" + parentPath + "' to add '" + key
                    + "' to.");
        }
        Node firstKey = ((MappingNode) parent).getValue().get(0).getKeyNode();
        int keyStart = clamp(text, firstKey.getStartMark().getIndex());
        int lineStart = text.lastIndexOf('\n', Math.max(0, keyStart - 1)) + 1;
        List<String> all = new ArrayList<String>(absent);
        for (String item : items) {
            if (!all.contains(item)) {
                all.add(item);
            }
        }
        return text.substring(0, lineStart) + indentOfLineAt(text, keyStart) + key + ": "
                + scalarFor(flowList(all)) + "\n" + text.substring(lineStart);
    }

    /**
     * A flow list with texts added after its last item (S6, 1.160.0), so that every line of it,
     * and a comment on one, stays as it was: on lines of their own at the last item's indent,
     * each {@code , "text"}, when the closing bracket is on a line after the last item; else on
     * that item's line, before the bracket. A comma the last item has already - a trailing one -
     * is kept, and the first new text then needs none. An empty list is written again whole.
     */
    private static String flowItemsAdded(String text, SequenceNode list, int start,
            List<String> adding) {
        int end = clamp(text, list.getEndMark().getIndex());
        List<Node> items = list.getValue();
        if (items.isEmpty()) {
            return text.substring(0, start) + scalarFor(flowList(adding)) + text.substring(end);
        }
        Node last = items.get(items.size() - 1);
        int lastEnd = clamp(text, last.getEndMark().getIndex());
        int lineEnd = text.indexOf('\n', lastEnd);
        if (lineEnd < 0) {
            lineEnd = text.length();
        }
        if (end - 1 < lineEnd) {
            // The bracket is on the last item's line.
            StringBuilder same = new StringBuilder();
            for (String item : adding) {
                same.append(", ").append(quotedItem(item));
            }
            return text.substring(0, lastEnd) + same + text.substring(lastEnd);
        }
        String afterLast = text.substring(lastEnd, lineEnd);
        int comment = afterLast.indexOf('#');
        boolean trailingComma = (comment < 0 ? afterLast : afterLast.substring(0, comment))
                .indexOf(',') >= 0;
        String indent = indentOfLineAt(text, clamp(text, last.getStartMark().getIndex()));
        StringBuilder lines = new StringBuilder();
        for (int at = 0; at < adding.size(); at++) {
            lines.append('\n').append(indent).append(at == 0 && trailingComma ? "" : ", ")
                    .append(quotedItem(adding.get(at)));
        }
        return text.substring(0, lineEnd) + lines + text.substring(lineEnd);
    }

    /**
     * A key that holds nothing - or null's own word - given {@code absent} and {@code items} as
     * a flow list in place of its empty value, on the key's line, a comment after it kept (S6,
     * 1.160.0). Read again before it is returned: a list it must be.
     */
    private static String emptyKeyFilled(String text, MappingNode root, String path, Node empty,
            List<String> absent, List<String> items) {
        int dot = path.lastIndexOf('.');
        Node parent = dot < 0 ? root : resolve(root, path.substring(0, dot));
        Node key = null;
        if (parent instanceof MappingNode) {
            for (NodeTuple tuple : ((MappingNode) parent).getValue()) {
                if (tuple.getValueNode() == empty) {
                    key = tuple.getKeyNode();
                }
            }
        }
        String notAList = "'" + path + "' is not a list.";
        if (key == null) {
            throw new UnreadableException(notAList);
        }
        int keyEnd = clamp(text, key.getEndMark().getIndex());
        int lineEnd = text.indexOf('\n', keyEnd);
        if (lineEnd < 0) {
            lineEnd = text.length();
        }
        int colon = text.indexOf(':', keyEnd);
        if (colon < 0 || colon >= lineEnd) {
            throw new UnreadableException(notAList);
        }
        java.util.regex.Matcher held = java.util.regex.Pattern.compile(
                "\\s*?(?:null|Null|NULL|~)?(\\s+#.*|\\s*)").matcher(text.substring(colon + 1,
                        lineEnd));
        if (!held.matches()) {
            throw new UnreadableException(notAList);
        }
        List<String> all = new ArrayList<String>(absent);
        for (String item : items) {
            if (!all.contains(item)) {
                all.add(item);
            }
        }
        String filled = text.substring(0, colon + 1) + " " + scalarFor(flowList(all))
                + held.group(1) + text.substring(lineEnd);
        if (!(resolve(rootOf(filled), path) instanceof SequenceNode)) {
            throw new UnreadableException(notAList);
        }
        return filled;
    }

    /**
     * Adds a whole mapping item to a list - an {@code import_group.products} entry, say.
     *
     * <p>{@link #appendTo} adds a scalar, which is enough for {@code export_formats} and not for
     * the list people actually need to add to. An import product is a mapping:
     *
     * <pre>
     * - id: ro
     *   mirror_from: http://purl.obolibrary.org/obo/ro.owl
     *   module_type: custom
     * </pre>
     *
     * <p><b>And unlike {@link #appendTo} it can seed an empty list,</b> which is the case that
     * matters. OntoBoard's own scaffold writes {@code products: []} into every project it
     * generates, so refusing an empty list meant refusing every project this plugin made - the
     * only ones where it would be adding the first product in the first place.
     *
     * <p>Refusing was right in 1.97.0 for a reason that turns out to be two reasons conflated.
     * The stated one was that an empty sequence is written both as {@code key: []} and as a key
     * with nothing under it, needing different edits. But those are not both empty sequences:
     * {@code products:} with nothing under it parses as <em>null</em>, not as a list, and is
     * rejected here by the same "is not a list" check as before. {@code []} is the only genuinely
     * empty sequence, and replacing that token is unambiguous.
     *
     * <p>Indentation is still copied from the list's own last item whenever there is one. Only for
     * {@code []} - where there is nothing to copy and the file is one OntoBoard wrote - is it
     * computed, as the key's own indent plus two.
     *
     * @param path a sequence: {@code import_group.products}
     * @param fields the item's keys and values, in the order they should be written; the first
     *     goes on the {@code -} line
     * @throws UnreadableException if there is no such list, or it is not a list, or no fields
     */
    public static String appendBlockTo(String text, String path,
            java.util.LinkedHashMap<String, String> fields) {
        if (fields == null || fields.isEmpty()) {
            throw new UnreadableException("An item with no keys in it cannot be added.");
        }
        Node node = resolve(rootOf(text), path);
        if (node == null) {
            throw new UnreadableException("This file has no '" + path + "'.");
        }
        if (!(node instanceof SequenceNode)) {
            // Covers `products:` with nothing under it, which YAML reads as null rather than as
            // an empty list - so it is not the second spelling of empty, it is a different value.
            throw new UnreadableException("'" + path + "' is not a list.");
        }
        List<Node> items = ((SequenceNode) node).getValue();
        if (items.isEmpty()) {
            return seedEmptyList(text, path, node, fields);
        }

        Node last = items.get(items.size() - 1);
        int start = clamp(text, last.getStartMark().getIndex());
        String indent = indentOfLineAt(text, start);
        int at = endOfItemAt(text, start, indent);
        return text.substring(0, at) + blockFor(indent, fields) + text.substring(at);
    }

    /**
     * Where the item beginning at {@code start} ends, found by indentation rather than by marks.
     *
     * <p><b>Not snakeyaml's end mark, and this is the trap {@link #removeFrom} documents from the
     * other direction.</b> A mapping inside a sequence ends, as far as snakeyaml is concerned, at
     * the point the following structure begins - so for the LAST item of a list the end mark sits
     * past the blank line after it and inside whatever top-level key comes next. Splicing there
     * put a new import product after {@code components:} in NFDIcore and after
     * {@code remove_owl_nothing: TRUE} in MWO, and the result was not YAML at all. Four of the
     * five real spellings broke; the test that found it appends to each of them and reparses.
     *
     * <p>So the item's own text is what is measured: its first line, then every following line
     * indented deeper than the dash. A line at the dash's own indent is the next item, a shallower
     * one closes the list, and a blank line ends the item unless the item's own keys go on after
     * it - which is also what keeps the blank line a file may have before its next key.
     */
    private static int endOfItemAt(String text, int start, String indent) {
        int at = text.indexOf('\n', start);
        if (at < 0) {
            return text.length();
        }
        while (at + 1 < text.length()) {
            int lineStart = at + 1;
            int lineEnd = text.indexOf('\n', lineStart);
            if (lineEnd < 0) {
                lineEnd = text.length();
            }
            String line = text.substring(lineStart, lineEnd);
            if (line.trim().isEmpty()) {
                // Inside the item when the item's own keys go on after it - YAML allows a blank
                // line in a mapping - and the end of it otherwise, keeping the blank line before
                // the next key (the 1.156.0 review: the keys after a blank line were left behind,
                // and became the item before's).
                int after = nextLineWithText(text, lineEnd);
                if (after < 0 || depthOf(text, after) <= indent.length()) {
                    return at;
                }
                at = lineEnd;
                continue;
            }
            int deep = depthOf(text, lineStart);
            if (deep <= indent.length()) {
                return at;
            }
            at = lineEnd;
        }
        return at;
    }

    /** Where the first line after {@code from} with anything on it starts; -1 for none. */
    private static int nextLineWithText(String text, int from) {
        int at = from;
        while (at < text.length()) {
            int start = at + 1;
            if (start > text.length()) {
                return -1;
            }
            int end = text.indexOf('\n', start);
            if (end < 0) {
                end = text.length();
            }
            if (!text.substring(start, end).trim().isEmpty()) {
                return start;
            }
            at = end;
        }
        return -1;
    }

    /** How far the line starting at {@code lineStart} is indented, in spaces and tabs. */
    private static int depthOf(String text, int lineStart) {
        int deep = 0;
        while (lineStart + deep < text.length()
                && (text.charAt(lineStart + deep) == ' ' || text.charAt(lineStart + deep) == '\t')) {
            deep++;
        }
        return deep;
    }

    /**
     * Replaces a flow-style {@code []} with the first item as a block.
     *
     * <p>The one place an indent is computed rather than copied, because an empty list offers
     * nothing to copy. Two spaces in from the key, which is what every ODK file in the wild does
     * for a sequence it indents at all, and what OntoBoard's own scaffold would have written.
     */
    private static String seedEmptyList(String text, String path, Node node,
            java.util.LinkedHashMap<String, String> fields) {
        int start = clamp(text, node.getStartMark().getIndex());
        int end = clamp(text, node.getEndMark().getIndex());
        String flow = text.substring(start, end);
        if (flow.indexOf('[') < 0) {
            throw new UnreadableException("'" + path + "' is empty but is not written as [], so "
                    + "there is no way to tell what shape to give it. Add the first entry in a "
                    + "text editor.");
        }
        String keyIndent = indentOfLineAt(text, start);
        return text.substring(0, start).replaceAll("[ \t]+$", "")
                + blockFor(keyIndent + "  ", fields) + text.substring(end);
    }

    /** The item as lines, each one newline-prefixed so it splices after an existing line. */
    private static String blockFor(String indent, java.util.LinkedHashMap<String, String> fields) {
        StringBuilder block = new StringBuilder();
        boolean first = true;
        for (java.util.Map.Entry<String, String> field : fields.entrySet()) {
            block.append('\n').append(indent);
            // Continuation keys align under the first one, which sits two characters past the
            // dash. Writing them at the dash's own indent would make them keys of the enclosing
            // mapping instead of the item's, which is a different document.
            block.append(first ? "- " : "  ");
            block.append(field.getKey()).append(": ").append(scalarFor(field.getValue()));
            first = false;
        }
        return block.toString();
    }

    /**
     * Removes one item from a list, with the whole of its line and nothing else.
     *
     * <p>Takes the line the item begins on through to the line its last nested value ends on, so
     * a mapping item - which is what an {@code import_group} product is - goes as one unit rather
     * than leaving its continuation lines orphaned under the item before it.
     *
     * @param path an item in a sequence: {@code export_formats[1]}
     * @throws UnreadableException if the path does not name an item of a list
     */
    public static String removeFrom(String text, String path) {
        int bracket = path == null ? -1 : path.lastIndexOf('[');
        if (bracket < 0) {
            throw new UnreadableException("'" + path + "' does not name an item of a list.");
        }
        Node node = resolve(rootOf(text), path);
        if (node == null) {
            throw new UnreadableException("This file has no '" + path + "'.");
        }
        int start = clamp(text, node.getStartMark().getIndex());
        int lineStart = text.lastIndexOf('\n', Math.max(0, start - 1)) + 1;

        // Bounded by the NEXT item, not by this one's end mark. snakeyaml ends a mapping inside a
        // sequence at the point the following item begins, not at the end of its own last line -
        // so taking "to the end of the line the end mark falls on" swallowed the next item's first
        // line as well. Removing one import product deleted the one after it; the test for that
        // failed on the first run and is the only reason this is written the hard way.
        Node next = siblingAfter(text, path);
        int lineEnd;
        if (next != null) {
            int nextStart = clamp(text, next.getStartMark().getIndex());
            lineEnd = text.lastIndexOf('\n', Math.max(0, nextStart - 1));
        } else {
            // The last item: its own lines, the first and every line indented deeper than its dash.
            // Not snakeyaml's end mark either: a mapping item ends where the next key begins, so
            // cutting to the end of that line took the next key's line too - Remove entry on the
            // last import product deleted ontoboard_term_names after it (D3, 1.156.0).
            int end = endOfItemAt(text, start, indentOfLineAt(text, start));
            lineEnd = end >= text.length() ? -1 : end;
        }
        if (lineEnd < 0) {
            // The last line of the file: take the newline before it instead, so the file does not
            // end up with a trailing blank line where the item used to be.
            return text.substring(0, Math.max(0, lineStart - 1));
        }
        return text.substring(0, lineStart) + text.substring(lineEnd + 1);
    }

    /**
     * {@code text} without one item of a list, whichever way the list is written (D20, 1.156.0).
     * A block list loses the item's lines, as {@link #removeFrom} takes them. A flow list on one
     * line - {@code annotation_properties: ["rdfs:label", "skos:definition"]}, as OntoBoard
     * writes it - is written again without the item, the other items exactly as they were. A list
     * left with nothing is written {@code []}: an empty key reads as null, which ODK refuses for a
     * list.
     *
     * @param path the list: {@code import_group.products[1].annotation_properties}
     * @throws UnreadableException if the path names no list, or no such item
     */
    public static String withoutItem(String text, String path, int index) {
        Node node = resolve(rootOf(text), path);
        if (!(node instanceof SequenceNode)) {
            throw new UnreadableException("'" + path + "' is not a list.");
        }
        List<Node> items = ((SequenceNode) node).getValue();
        if (index < 0 || index >= items.size()) {
            throw new UnreadableException("'" + path + "' has no item " + index + ".");
        }
        int from = clamp(text, node.getStartMark().getIndex());
        // Told from the text: the node's own flow style is typed differently across the
        // snakeyaml versions a Protégé may hold.
        if (from < text.length() && text.charAt(from) == '[') {
            int to = clamp(text, node.getEndMark().getIndex());
            StringBuilder kept = new StringBuilder("[");
            for (int at = 0; at < items.size(); at++) {
                if (at == index) {
                    continue;
                }
                Node item = items.get(at);
                kept.append(kept.length() > 1 ? ", " : "").append(text,
                        clamp(text, item.getStartMark().getIndex()),
                        clamp(text, item.getEndMark().getIndex()));
            }
            return text.substring(0, from) + kept.append(']') + text.substring(to);
        }
        String shorter = removeFrom(text, path + "[" + index + "]");
        if (items.size() > 1) {
            return shorter;
        }
        Node empty = resolve(rootOf(shorter), path);
        if (!(empty instanceof ScalarNode) || !((ScalarNode) empty).getValue().isEmpty()) {
            return shorter;
        }
        int at = clamp(shorter, empty.getStartMark().getIndex());
        String gap = at > 0 && (shorter.charAt(at - 1) == ' ' || shorter.charAt(at - 1) == '\t')
                ? "" : " ";
        return shorter.substring(0, at) + gap + "[]" + shorter.substring(at);
    }

    /** The item after the one this path names, or null when it is the last. */
    private static Node siblingAfter(String text, String path) {
        int bracket = path.lastIndexOf('[');
        int close = path.indexOf(']', bracket);
        if (close < 0) {
            return null;
        }
        int which;
        try {
            which = Integer.parseInt(path.substring(bracket + 1, close).trim());
        } catch (NumberFormatException notANumber) {
            return null;
        }
        Node parent = resolve(rootOf(text), path.substring(0, bracket));
        if (!(parent instanceof SequenceNode)) {
            return null;
        }
        List<Node> items = ((SequenceNode) parent).getValue();
        return which + 1 < items.size() ? items.get(which + 1) : null;
    }

    /** The leading whitespace of the line the index falls on. */
    private static String indentOfLineAt(String text, int index) {
        int lineStart = text.lastIndexOf('\n', Math.max(0, index - 1)) + 1;
        int at = lineStart;
        while (at < text.length() && (text.charAt(at) == ' ' || text.charAt(at) == '	')) {
            at++;
        }
        return text.substring(lineStart, at);
    }

    /** Whether the item at this index is written with a leading dash. */
    private static boolean dashAt(String text, int index) {
        String indent = indentOfLineAt(text, index);
        int lineStart = text.lastIndexOf('\n', Math.max(0, index - 1)) + 1;
        return text.startsWith(indent + "-", lineStart);
    }

    /**
     * A new scalar, quoted only when YAML would otherwise read it as something else.
     *
     * <p>A value added to a list has no original to copy a quoting style from, so this decides.
     * Anything that would parse as a boolean, a number, a null or a date is quoted, because
     * {@code - yes} in an ODK YAML is the boolean true and not the string "yes" - and so is a
     * value carrying a character that would change the structure.
     */
    /** The mark of a value written as YAML as it is: {@link #raw}. */
    private static final String RAW = "\u0001";

    /**
     * A value written as the YAML it is - a boolean, a list - not quoted as text: ODK reads its
     * configuration with types, and a quoted {@code "true"} is no boolean to it (1.155.0).
     */
    public static String raw(String yaml) {
        return RAW + yaml;
    }

    /** A list of texts, each quoted, as one line: {@code ["rdfs:label", "IAO:0000115"]}. */
    public static String flowList(java.util.List<String> items) {
        StringBuilder list = new StringBuilder("[");
        for (int i = 0; i < items.size(); i++) {
            list.append(i == 0 ? "" : ", ").append(quotedItem(items.get(i)));
        }
        return raw(list.append(']').toString());
    }

    /** A text as a flow list holds it: double-quoted, as a colon in it would otherwise not do. */
    private static String quotedItem(String item) {
        return '"' + item.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }

    /** A value as a person reads it: without the mark of {@link #raw}. */
    public static String shown(String value) {
        return value != null && value.startsWith(RAW) ? value.substring(RAW.length()) : value;
    }

    static String scalarFor(String value) {
        if (value != null && value.startsWith(RAW)) {
            return value.substring(RAW.length());
        }
        String text = value == null ? "" : value.trim();
        if (text.isEmpty()) {
            return "''";
        }
        String lower = text.toLowerCase(Locale.ROOT);
        boolean looksLikeSomethingElse =
                lower.matches("true|false|yes|no|on|off|null|~")
                || text.matches("[-+]?[0-9][0-9_]*(\\.[0-9]*)?([eE][-+]?[0-9]+)?")
                // A colon only separates a key from a value when whitespace follows it, or when it
                // ends the token. Quoting on any colon at all put quotes round every IRI in the
                // file - and an import's mirror_from is always a URL, which is the single most
                // common thing anybody adds to one of these lists. Same for '#': it starts a
                // comment only after whitespace.
                || text.contains(": ") || text.contains(":\t") || text.endsWith(":")
                || text.contains(" #") || text.contains("\t#") || text.startsWith("#")
                || text.indexOf('\n') >= 0
                || text.startsWith("[") || text.startsWith("{") || text.startsWith("*")
                || text.startsWith("&") || text.startsWith("!") || text.startsWith("%")
                || text.startsWith("@") || text.startsWith("`") || text.startsWith("\"")
                || text.startsWith("'");
        if (!looksLikeSomethingElse) {
            return text;
        }
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    /**
     * What a path holds: {@code "list"}, {@code "mapping"}, or {@code "other"} for a value or a
     * key with nothing under it; null when the text has no such path or is not YAML.
     */
    static String kindOf(String text, String path) {
        Node node;
        try {
            node = resolve(rootOf(text), path);
        } catch (RuntimeException notYaml) {
            return null;
        }
        return node == null ? null : node instanceof SequenceNode ? "list"
                : node instanceof MappingNode ? "mapping" : "other";
    }

    /**
     * The node a path names, or null.
     *
     * <p>Accepts {@code id}, {@code robot_report.fail_on} and {@code export_formats[1]}, and
     * mixtures of the two. A top-level key is a one-step path, so every caller written against
     * the key-only version keeps working unchanged.
     */
    private static Node resolve(Node from, String path) {
        if (path == null || path.trim().isEmpty()) {
            return null;
        }
        Node at = from;
        for (String step : path.trim().split("\\.")) {
            String name = step;
            // A step may carry indices: products[0], or even [0][1].
            int bracket = name.indexOf('[');
            String indices = bracket < 0 ? "" : name.substring(bracket);
            if (bracket >= 0) {
                name = name.substring(0, bracket);
            }
            if (!name.isEmpty()) {
                at = childOf(at, name);
                if (at == null) {
                    return null;
                }
            }
            for (String index : indexesIn(indices)) {
                if (!(at instanceof SequenceNode)) {
                    return null;
                }
                List<Node> items = ((SequenceNode) at).getValue();
                int which;
                try {
                    which = Integer.parseInt(index);
                } catch (NumberFormatException notANumber) {
                    return null;
                }
                if (which < 0 || which >= items.size()) {
                    return null;
                }
                at = items.get(which);
            }
        }
        return at;
    }

    private static Node childOf(Node node, String key) {
        if (!(node instanceof MappingNode)) {
            return null;
        }
        for (NodeTuple tuple : ((MappingNode) node).getValue()) {
            if (tuple.getKeyNode() instanceof ScalarNode
                    && key.equals(((ScalarNode) tuple.getKeyNode()).getValue())) {
                return tuple.getValueNode();
            }
        }
        return null;
    }

    /** The numbers in a run of {@code [0][2]}, in order. */
    private static List<String> indexesIn(String brackets) {
        List<String> found = new ArrayList<String>();
        int at = 0;
        while (at < brackets.length()) {
            int open = brackets.indexOf('[', at);
            int close = open < 0 ? -1 : brackets.indexOf(']', open);
            if (open < 0 || close < 0) {
                break;
            }
            found.add(brackets.substring(open + 1, close));
            at = close + 1;
        }
        return found;
    }

    /**
     * Whether a value is safe to write bare, or must be quoted.
     *
     * <p>A value carrying {@code #}, a colon-space, a leading or trailing space, or looking like
     * a boolean or a null, changes what the file means when written plain - and the user finds
     * out when CI fails rather than when they click OK. A value that was quoted stays quoted.
     */
    static String quoted(String value, ScalarNode original) {
        String text = value == null ? "" : value;
        Character style = original == null ? null : original.getStyle();
        boolean wasQuoted = style != null
                && (style.charValue() == '\'' || style.charValue() == '"');
        boolean needsQuotes = text.isEmpty()
                || text.contains("#")
                || text.contains(": ")
                || text.endsWith(":")
                || !text.equals(text.trim())
                || looksLikeSomethingElse(text);
        if (wasQuoted || needsQuotes) {
            return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        }
        return text;
    }

    /** Words YAML reads as a boolean or a null rather than as text. */
    private static boolean looksLikeSomethingElse(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.equals("true") || lower.equals("false") || lower.equals("yes")
                || lower.equals("no") || lower.equals("on") || lower.equals("off")
                || lower.equals("null") || lower.equals("~");
    }

    /**
     * A mark index, clamped to the text.
     *
     * <p>{@code Mark.getIndex()} is a <em>char</em> index, measured against the copy of
     * snakeyaml this build resolves: on a file containing an emoji, 39 chars and 38 codepoints,
     * the raw index selects {@code mwo} correctly while converting it through
     * {@code offsetByCodePoints} selects {@code wo} and a newline.
     *
     * <p>Worth recording because the first version of this class did convert, on the reasonable
     * belief that {@code Mark} counts codepoints - it is built over an {@code int[]} buffer, and
     * some versions document it that way. The conversion introduced exactly the off-by-one
     * corruption it was written to prevent, and a test with an emoji in it is what caught it.
     * Measuring beat reasoning, again.
     */
    static int clamp(String text, int index) {
        return Math.max(0, Math.min(index, text.length()));
    }

    private static MappingNode rootOf(String text) {
        if (text == null || text.trim().isEmpty()) {
            throw new UnreadableException("The configuration file is empty.");
        }
        Node root;
        try {
            // No LoaderOptions: comment processing is off by default, and the setter for it
            // exists only in the newer snakeyaml. Comments survive regardless, because the file
            // is spliced rather than re-serialised.
            root = new Yaml().compose(new java.io.StringReader(text));
        } catch (RuntimeException notYaml) {
            throw new UnreadableException("This file could not be read as YAML: "
                    + notYaml.getMessage());
        }
        if (!(root instanceof MappingNode)) {
            throw new UnreadableException("This file is not a YAML mapping, so it has no keys "
                    + "to show.");
        }
        return (MappingNode) root;
    }

    private static Editable editabilityOf(Node value) {
        if (value instanceof SequenceNode) {
            return Editable.SEQUENCE;
        }
        if (value instanceof MappingNode) {
            return Editable.MAPPING;
        }
        if (value instanceof ScalarNode) {
            Character style = ((ScalarNode) value).getStyle();
            // A literal or folded scalar's span covers the indicator and every indented line
            // under it, so a one-line replacement would delete the whole block.
            if (style != null && (style.charValue() == '|' || style.charValue() == '>')) {
                return Editable.BLOCK;
            }
            return Editable.YES;
        }
        return Editable.MAPPING;
    }

    /** What to show in the value column for something that is not a plain scalar. */
    private static String describe(Node value) {
        if (value instanceof SequenceNode) {
            int size = ((SequenceNode) value).getValue().size();
            return "(" + size + (size == 1 ? " item)" : " items)");
        }
        if (value instanceof MappingNode) {
            int size = ((MappingNode) value).getValue().size();
            return "(" + size + (size == 1 ? " key)" : " keys)");
        }
        if (value instanceof ScalarNode) {
            return ((ScalarNode) value).getValue();
        }
        return "";
    }
}
