package de.fizkarlsruhe.ise.ontoboard.assistant.proposals;

/**
 * What a test card proposes (1.159.0, C4): a question, and the test that asks it - from a
 * template and its terms by name, or SPARQL written out - and, once checked, the file and its
 * text.
 */
public final class ProposedTest {

    /** A card that is no test card. */
    static final ProposedTest NONE = new ProposedTest(null, null, null, null, null, null, null,
            null);

    private final String question;
    private final String templateText;
    private final String className;
    private final String second;
    private final String most;
    private final String sparql;
    private final String file;
    private final String text;

    ProposedTest(String question, String templateText, String className, String second,
            String most, String sparql, String file, String text) {
        this.question = question;
        this.templateText = templateText;
        this.className = className;
        this.second = second;
        this.most = most;
        this.sparql = sparql;
        this.file = file;
        this.text = text;
    }

    /** The question in words: the test's first line. */
    public String getQuestion() {
        return question;
    }

    /** The template, as the answer named it, or null. */
    public String getTemplateText() {
        return templateText;
    }

    /** The class, by name, or null. */
    public String getClassName() {
        return className;
    }

    /** The second class, by name, or null. */
    public String getSecond() {
        return second;
    }

    /** The N of "no more than N", as written, or null. */
    public String getMost() {
        return most;
    }

    /** SPARQL written out instead of a template, or null. */
    public String getSparql() {
        return sparql;
    }

    /** Once checked: the file it writes, {@code src/sparql/<name>.rq}. */
    public String getFile() {
        return file;
    }

    /** Once checked: the file's text, the question its first line. */
    public String getText() {
        return text;
    }

    ProposedTest checked(String checkedFile, String checkedText) {
        return new ProposedTest(question, templateText, className, second, most, sparql,
                checkedFile, checkedText);
    }
}
