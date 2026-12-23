package de.fizkarlsruhe.ise.ontoboard.assistant.tasks;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The prompt of each task the assistant does for a button (1.159.0, Phase 2): what it is asked to
 * do, in words a person can change. Shipped as files, {@code /assistant/tasks/<id>.md}.
 */
public final class TaskPrompts {

    /** Every task's prompt and its placeholders, in the order Settings lists them. */
    private static final Map<String, List<String>> TASKS = tasks();

    private static Map<String, List<String>> tasks() {
        Map<String, List<String>> tasks = new LinkedHashMap<String, List<String>>();
        tasks.put("explain-inconsistency", Collections.<String>emptyList());
        tasks.put("explain-unsatisfiable", Arrays.asList("label"));
        tasks.put("explain-result", Collections.<String>emptyList());
        tasks.put("explain-row", Collections.<String>emptyList());
        tasks.put("suggest-definition", Arrays.asList("subject", "parents", "hasDefinition"));
        tasks.put("better-wording", Arrays.asList("subject", "property", "text", "language"));
        tasks.put("sentence-to-owl", Arrays.asList("subject", "sentence"));
        tasks.put("better-axiom", Arrays.asList("subject", "axiom"));
        tasks.put("revise", Arrays.asList("what", "request"));
        return Collections.unmodifiableMap(tasks);
    }

    private TaskPrompts() {
    }

    /** Every task's id. */
    public static List<String> ids() {
        return Collections.unmodifiableList(new java.util.ArrayList<String>(TASKS.keySet()));
    }

    /** The placeholders this task's prompt is given. */
    public static List<String> placeholders(String id) {
        List<String> names = TASKS.get(id);
        return names == null ? Collections.<String>emptyList() : names;
    }

    /**
     * The shipped prompt's text, or null for a task OntoBoard does not have: the file's text with
     * its line ends as LF and the newline that ends the file left off, nothing else.
     */
    public static String shipped(String id) {
        if (!TASKS.containsKey(id)) {
            return null;
        }
        String text = de.fizkarlsruhe.ise.ontoboard.assistant.roles.Resources.text(
                "/assistant/tasks/" + id + ".md");
        if (text == null) {
            throw new IllegalStateException("/assistant/tasks/" + id
                    + ".md is missing from the OntoBoard jar");
        }
        int end = text.length();
        while (end > 0 && text.charAt(end - 1) == '\n') {
            end--;
        }
        return text.substring(0, end);
    }

    /** {@code {?name}...{/name}} and {@code {!name}...{/name}}: a part kept or left out. */
    private static final Pattern CHOICE = Pattern.compile(
            "\\{([?!])([A-Za-z][A-Za-z0-9-]*)\\}(.*?)\\{/\\2\\}", Pattern.DOTALL);

    /** {@code {name}}: a placeholder. */
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Za-z][A-Za-z0-9-]*)\\}");

    /**
     * {@code text} with its placeholders filled in from {@code values}:
     * <ul>
     * <li>{@code {name}} is the value; a name no value is given for stays as it is written;</li>
     * <li>{@code {?name}...{/name}} is kept when the value is given and not empty, and
     * {@code {!name}...{/name}} when it is not. They are not nested.</li>
     * </ul>
     * A value is put in as it is: a brace in a label is never read as a placeholder.
     */
    public static String render(String text, Map<String, String> values) {
        if (text == null) {
            return null;
        }
        StringBuilder kept = new StringBuilder();
        Matcher choice = CHOICE.matcher(text);
        int at = 0;
        while (choice.find()) {
            kept.append(text, at, choice.start());
            String value = values.get(choice.group(2));
            boolean given = value != null && !value.isEmpty();
            if (given == "?".equals(choice.group(1))) {
                kept.append(choice.group(3));
            }
            at = choice.end();
        }
        kept.append(text.substring(at));
        String body = kept.toString();
        StringBuilder out = new StringBuilder();
        Matcher name = PLACEHOLDER.matcher(body);
        at = 0;
        while (name.find()) {
            out.append(body, at, name.start());
            String value = values.get(name.group(1));
            out.append(value != null ? value : name.group());
            at = name.end();
        }
        out.append(body.substring(at));
        return out.toString();
    }

    /** The shipped prompt of task {@code id}, given these names and values in turn. */
    public static String ask(String id, String... namesAndValues) {
        Map<String, String> values = new LinkedHashMap<String, String>();
        for (int i = 0; i + 1 < namesAndValues.length; i += 2) {
            values.put(namesAndValues[i], namesAndValues[i + 1]);
        }
        return render(shipped(id), values);
    }
}
