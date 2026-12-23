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
        tasks.put("explain-findings", Collections.<String>emptyList());
        tasks.put("fill-sheet", Collections.<String>emptyList());
        tasks.put("clean-sheet", Collections.<String>emptyList());
        tasks.put("suggest-definition", Arrays.asList("subject", "parents", "hasDefinition"));
        tasks.put("better-wording", Arrays.asList("subject", "property", "text", "language"));
        tasks.put("sentence-to-owl", Arrays.asList("subject", "sentence"));
        tasks.put("better-axiom", Arrays.asList("subject", "axiom"));
        tasks.put("revise", Arrays.asList("what", "request"));
        tasks.put("explain-questions", Collections.<String>emptyList());
        tasks.put("suggest-reuse", Collections.<String>emptyList());
        tasks.put("what-next", Collections.<String>emptyList());
        return Collections.unmodifiableMap(tasks);
    }

    private TaskPrompts() {
    }

    /** Every task's id. */
    public static List<String> ids() {
        return Collections.unmodifiableList(new java.util.ArrayList<String>(TASKS.keySet()));
    }

    /** How Settings names each task. */
    private static final Map<String, String> NAMES = names();

    private static Map<String, String> names() {
        Map<String, String> names = new LinkedHashMap<String, String>();
        names.put("explain-inconsistency", "Explain why the ontology is inconsistent");
        names.put("explain-unsatisfiable", "Explain why a class is unsatisfiable");
        names.put("explain-result", "Explain a result");
        names.put("explain-row", "Explain a row of a result");
        names.put("explain-findings", "Explain a sheet's findings");
        names.put("fill-sheet", "Propose rows for a sheet");
        names.put("clean-sheet", "Propose fixes for a sheet's findings");
        names.put("suggest-definition", "Suggest a definition");
        names.put("better-wording", "Suggest a better wording");
        names.put("sentence-to-owl", "Write a sentence as OWL");
        names.put("better-axiom", "Suggest a better axiom");
        names.put("revise", "Revise a proposal");
        names.put("explain-questions", "Say which questions the ontology cannot answer yet");
        names.put("suggest-reuse", "Choose terms to reuse among those OntoBoard found");
        names.put("what-next", "Say what comes next in the project");
        return Collections.unmodifiableMap(names);
    }

    /** What each placeholder stands for, as the Tasks page says it. */
    private static final Map<String, String> MEANS = means();

    private static Map<String, String> means() {
        Map<String, String> means = new LinkedHashMap<String, String>();
        means.put("label", "the class's name");
        means.put("subject", "the term's name");
        means.put("parents", "the term's parents");
        means.put("hasDefinition", "whether the term has a definition");
        means.put("property", "the property's name");
        means.put("text", "the text");
        means.put("language", "the text's language");
        means.put("sentence", "the sentence");
        means.put("axiom", "the axiom");
        means.put("what", "the proposal");
        means.put("request", "the person's words");
        return Collections.unmodifiableMap(means);
    }

    /** A short hash of a prompt's text: the first 8 hex digits of its SHA-256. */
    public static String hash(String text) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(
                    (text == null ? "" : text).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 4; i++) {
                hex.append(String.format(java.util.Locale.ROOT, "%02x", digest[i] & 0xff));
            }
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException never) {
            throw new IllegalStateException(never);
        }
    }

    /** How Settings names task {@code id}. */
    public static String name(String id) {
        String name = NAMES.get(id);
        return name == null ? id : name;
    }

    /** What placeholder {@code name} stands for: "the sentence". */
    public static String means(String name) {
        String means = MEANS.get(name);
        return means == null ? "the " + name : means;
    }

    /** Any name in braces: a placeholder, or a choice's start or end. */
    private static final Pattern ANY_NAME = Pattern.compile("\\{[?!/]?([A-Za-z][A-Za-z0-9-]*)\\}");

    /**
     * What is wrong with {@code text} as task {@code id}'s prompt, in the person's words: a
     * placeholder of the task it leaves out - the model will not see what it stood for - and a
     * name in braces the task does not have, which is sent as written. Empty for none.
     */
    public static List<String> check(String id, String text) {
        List<String> said = new java.util.ArrayList<String>();
        String body = text == null ? "" : text;
        for (String name : placeholders(id)) {
            if (!body.contains("{" + name + "}") && !body.contains("{?" + name + "}")
                    && !body.contains("{!" + name + "}")) {
                said.add("{" + name + "} is missing: the model will not see " + means(name));
            }
        }
        java.util.Set<String> unknown = new java.util.LinkedHashSet<String>();
        Matcher name = ANY_NAME.matcher(body);
        while (name.find()) {
            if (!placeholders(id).contains(name.group(1))) {
                unknown.add(name.group(1));
            }
        }
        for (String word : unknown) {
            said.add("{" + word + "} is not a placeholder of this task: it is sent as written");
        }
        return said;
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
