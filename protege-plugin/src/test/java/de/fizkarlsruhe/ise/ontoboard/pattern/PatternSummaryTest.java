package de.fizkarlsruhe.ise.ontoboard.pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.IRI;

/** What the chooser says about a pattern. Every claim in it is an assertion about the file. */
class PatternSummaryTest {

    /** The numbers shown are the ones read from the file. */
    /**
     * A4 (1.156.0): ten patterns showed their competency questions as their description, and then
     * again under "Answers:". They are shown once, beside a description of the pattern's own.
     */
    @Test
    void theQuestionsAreShownOnce() throws Exception {
        for (String id : PatternIndexTest.DESCRIPTIONS_WRITTEN) {
            DesignPattern pattern = PatternLibrary.find(id);
            String html = PatternSummary.asHtml(pattern, PatternLibrary.contentsOf(pattern));
            String first = PatternSummary.escape(
                    pattern.getCompetencyQuestions().split(";")[0].trim());
            int at = html.indexOf(first);

            assertTrue(at >= 0, id + ":\n" + html);
            org.junit.jupiter.api.Assertions.assertEquals(-1, html.indexOf(first, at + 1),
                    id + " shows its questions twice:\n" + html);
            assertFalse(pattern.getDescription().isEmpty(), id + " has a description of its own");
        }
    }

    @Test
    void theSummaryQuotesTheFile() throws Exception {
        DesignPattern affordance = PatternLibrary.find("affordance");
        PatternLibrary.Contents contents = PatternLibrary.contentsOf(affordance);

        String html = PatternSummary.asHtml(affordance, contents);

        // Seven: eight in its signature, one of which is owl:Nothing.
        assertTrue(html.contains("7 classes"), "metadata.json says 2: " + html);
        assertFalse(html.contains("2 classes"));
    }

    /** A duplicate says so, and names what it duplicates. */
    @Test
    void aDuplicateIsCalledOut() throws Exception {
        DesignPattern copy = PatternLibrary.find("collectionentity");

        String html = PatternSummary.asHtml(copy, PatternLibrary.contentsOf(copy));

        assertTrue(html.contains("collection"), html);
        assertTrue(html.contains("second name"), html);

        // Agentrole declares agent-role's IRI with twice its terms: another version, not a copy.
        DesignPattern agentrole = PatternLibrary.find("agentrole");
        String version = PatternSummary.asHtml(agentrole, PatternLibrary.contentsOf(agentrole));
        assertTrue(version.contains("agent-role</b> declares the same ontology IRI with other"
                + " terms: this one has 8, agent-role has 4"), version);
    }

    /** A pattern that is nobody's duplicate does not mention duplication. */
    @Test
    void aUniquePatternSaysNothingAboutDuplicates() throws Exception {
        DesignPattern componency = PatternLibrary.find("componency");

        String html = PatternSummary.asHtml(componency, PatternLibrary.contentsOf(componency));

        assertFalse(html.contains("second name"), html);
    }

    /** The imports are explained, because what arrives is smaller than the file. */
    @Test
    void theImportsAreExplained() {
        List<IRI> one = new ArrayList<IRI>();
        one.add(IRI.create("http://example.org/a.owl"));
        assertTrue(PatternSummary.importsSentence(one).contains("1 other ontology"));

        List<IRI> four = new ArrayList<IRI>();
        for (int at = 0; at < 4; at++) {
            four.add(IRI.create("http://example.org/" + at + ".owl"));
        }
        String sentence = PatternSummary.importsSentence(four);
        assertTrue(sentence.contains("4 other ontologies"), sentence);
        assertTrue(sentence.contains("does not bring these in"), sentence);
    }

    /** A long import list is cut off rather than scrolled through. */
    @Test
    void aLongImportListIsTruncated() throws Exception {
        DesignPattern affordance = PatternLibrary.find("affordance");

        String html = PatternSummary.asHtml(affordance, PatternLibrary.contentsOf(affordance));

        int items = html.split("<li>", -1).length - 1;
        assertTrue(items <= PatternSummary.MOST_IMPORTS_SHOWN + 1,
                items + " list items for four imports");
    }

    /**
     * What is said first - already imported, found by a term - comes before what the pattern says
     * about itself, escaped, and nothing is said when there is nothing to say.
     */
    @Test
    void whatIsSaidFirstComesFirst() throws Exception {
        DesignPattern componency = PatternLibrary.find("componency");
        PatternLibrary.Contents contents = PatternLibrary.contentsOf(componency);

        String html = PatternSummary.asHtml(componency, contents, null,
                "Already imported into this ontology. Found by its terms: a <part>.");

        assertTrue(html.contains("Already imported into this ontology."), html);
        assertTrue(html.contains("a &lt;part&gt;"), html);
        assertTrue(html.indexOf("Already imported") < html.indexOf("Contains:"), html);
        assertTrue(PatternSummary.asHtml(componency, contents, null, null)
                .equals(PatternSummary.asHtml(componency, contents)));
    }

    /** Markup in the data is escaped, not rendered. */
    @Test
    void theDataCannotWriteHtml() {
        assertTrue(PatternSummary.escape("a <b> & c").equals("a &lt;b&gt; &amp; c"),
                PatternSummary.escape("a <b> & c"));
    }

    // ---------- 1.157.0: the source, the reference and the licence (N52) ----------

    private static DesignPattern linked(String source, String reference, String licence) {
        return new DesignPattern("p", "P", "odp", "example.org", "structural", "general", "", "",
                "", "").withLinks(source, reference, licence);
    }

    /** The publisher's page, by its host, and a copy the Internet Archive keeps: ODP's does not answer. */
    @Test
    void theSourceIsALinkWithAnArchivedCopy() throws Exception {
        DesignPattern actingfor = PatternLibrary.find("actingfor");
        String html = PatternSummary.asHtml(actingfor, PatternLibrary.contentsOf(actingfor));

        assertTrue(html.contains("Published at <a href=\"https://ontologydesignpatterns.org/wiki/"
                + "Submissions:ActingFor\">ontologydesignpatterns.org</a>"), html);
        assertTrue(html.contains("<a href=\"https://web.archive.org/web/2025/https://"
                + "ontologydesignpatterns.org/wiki/Submissions:ActingFor\">an archived copy</a>"),
                html);
    }

    @Test
    void aReferenceIsLinkedWhenItHasAnAddress() {
        String linked = PatternSummary.provenance(linked("https://example.org/p",
                "A paper: https://doi.org/10.1/x", ""));
        assertTrue(linked.contains("Reference: A paper: <a href=\"https://doi.org/10.1/x\">"
                + "https://doi.org/10.1/x</a>"), linked);

        String plain = PatternSummary.provenance(linked("https://example.org/p",
                "ISO 21838-2:2020", ""));
        assertTrue(plain.contains("Reference: ISO 21838-2:2020"), plain);
        assertFalse(plain.contains("href=\"ISO"), plain);
    }

    @Test
    void noReferenceIsSaid() {
        assertTrue(PatternSummary.provenance(linked("https://example.org/p", "", ""))
                .contains("The publisher states no reference."));
    }

    @Test
    void theLicenceIsNamedAndLinked() {
        String said = PatternSummary.provenance(linked("https://example.org/p", "",
                "https://creativecommons.org/licenses/by/4.0/"));
        assertTrue(said.contains("Licence: <a href=\"https://creativecommons.org/licenses/by/4.0/"
                + "\">CC BY 4.0</a>"), said);
    }

    @Test
    void noLicenceIsSaid() {
        assertTrue(PatternSummary.provenance(linked("https://example.org/p", "", ""))
                .contains("No licence found: the publisher states none."));
    }

    /** Your own pattern is a file on this machine: no published page, reference or licence line. */
    @Test
    void yourOwnPatternSaysItsFile(@org.junit.jupiter.api.io.TempDir java.io.File dir) {
        DesignPattern mine = new DesignPattern("mine", "Mine", "yours", "example.org",
                "uncategorised", "general", "", "", "", "", new java.io.File(dir, "mine.owl"));

        assertEquals("", PatternSummary.provenance(mine));
    }
}
