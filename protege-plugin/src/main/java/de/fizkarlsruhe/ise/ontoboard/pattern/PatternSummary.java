package de.fizkarlsruhe.ise.ontoboard.pattern;

import java.util.List;
import org.semanticweb.owlapi.model.IRI;

/**
 * What to say about a pattern once its file has been read.
 *
 * <p>Separate from the dialog so that what it claims can be tested. The claims are the point: a
 * chooser that states a pattern's size is making an assertion, and the harvested metadata gets
 * that assertion wrong for 41 of the 123 patterns, so every number here comes from the file.
 */
public final class PatternSummary {

    /** Beyond this many imports, listing them stops being reading and starts being scrolling. */
    static final int MOST_IMPORTS_SHOWN = 6;

    private PatternSummary() {
    }

    /**
     * The pane the details are shown in: HTML, read only, whose text never holds it wider than
     * the pane it is in (R7, 1.159.0).
     *
     * <p>Swing breaks text only at spaces, and an address has none. An ontology IRI or a
     * reference's address held the details of 125 of the 162 patterns wider than the library's
     * pane, which scrolled sideways, and in DejaVu Sans on Linux cut them off. Here a run of text
     * asks for no width of its own, so a word longer than the line is broken where the line
     * ends, as a browser breaks an address it cannot otherwise fit. Words that fit still break at
     * their spaces, and the text is the text: nothing is inserted to break at, so an address
     * copied from the pane is the address.
     */
    public static javax.swing.JEditorPane pane() {
        javax.swing.JEditorPane pane = new javax.swing.JEditorPane();
        pane.setEditorKit(new Wrapping());
        pane.setEditable(false);
        pane.setBorder(javax.swing.BorderFactory.createEmptyBorder(6, 8, 6, 8));
        return pane;
    }

    /** HTML whose text asks for no width of its own: see {@link #pane()}. */
    private static final class Wrapping extends javax.swing.text.html.HTMLEditorKit {
        private static final long serialVersionUID = 1L;

        /** Swing's own views, but a run of text that may be broken anywhere the line ends. */
        private static final javax.swing.text.ViewFactory VIEWS = new HTMLFactory() {
            @Override
            public javax.swing.text.View create(javax.swing.text.Element element) {
                if (element.getAttributes().getAttribute(
                        javax.swing.text.StyleConstants.NameAttribute)
                        == javax.swing.text.html.HTML.Tag.CONTENT) {
                    return new javax.swing.text.html.InlineView(element) {
                        @Override
                        public float getMinimumSpan(int axis) {
                            return axis == X_AXIS ? 0 : super.getMinimumSpan(axis);
                        }
                    };
                }
                return super.create(element);
            }
        };

        @Override
        public javax.swing.text.ViewFactory getViewFactory() {
            return VIEWS;
        }
    }

    /** The details pane, as HTML. */
    public static String asHtml(DesignPattern pattern, PatternLibrary.Contents contents) {
        return asHtml(pattern, contents, null);
    }

    /**
     * The same, with the reason the pattern was suggested.
     *
     * <p>At the top, above everything the pattern says about itself. Somebody looking at a
     * suggested pattern is deciding whether the suggestion is any good, and the evidence is how
     * they decide - a ranked list with no reason is a magic box.
     */
    public static String asHtml(DesignPattern pattern, PatternLibrary.Contents contents,
            String whySuggested) {
        return asHtml(pattern, contents, whySuggested, null);
    }

    /**
     * The same, with something about this pattern and this ontology said first: that it is
     * imported already, or which of its terms a search found it by. Plain text; it is escaped.
     */
    public static String asHtml(DesignPattern pattern, PatternLibrary.Contents contents,
            String whySuggested, String sayFirst) {
        return asHtml(pattern, contents, whySuggested, sayFirst,
                ReasonerVerdict.forPattern(pattern.getId()));
    }

    /** The same, with what a reasoner said about the pattern given rather than looked up. */
    static String asHtml(DesignPattern pattern, PatternLibrary.Contents contents,
            String whySuggested, String sayFirst, ReasonerVerdict verdict) {
        StringBuilder html = new StringBuilder("<html><body style='font-family:sans-serif'>");
        html.append("<h2 style='margin-bottom:2px'>").append(escape(pattern.getName()))
            .append("</h2>");
        html.append("<div style='color:#777777;margin-bottom:8px'>")
            .append(escape(pattern.getCollection())).append(" &middot; ")
            .append(escape(pattern.getPublisher())).append(" &middot; ")
            .append(escape(pattern.getCategory())).append(" &middot; ")
            .append(escape(pattern.getDomain())).append("</div>");
        html.append(provenance(pattern));
        if (sayFirst != null && !sayFirst.trim().isEmpty()) {
            html.append(note(escape(sayFirst.trim())));
        }
        if (whySuggested != null && !whySuggested.trim().isEmpty()) {
            html.append("<div style='background:#E8F1FB;padding:6px;margin:6px 0'><b>Suggested:"
                    + "</b> ").append(escape(whySuggested)).append("</div>");
        }

        if (pattern.isDuplicate() && PatternLibrary.twinNote(pattern).startsWith("same as")) {
            html.append(note("This is <b>" + escape(pattern.getSameAs()) + "</b> under a second "
                    + "name. Importing both would import the same terms twice."));
        } else if (pattern.isDuplicate()) {
            DesignPattern twin = PatternLibrary.find(pattern.getSameAs());
            html.append(note("<b>" + escape(pattern.getSameAs()) + "</b> declares the same"
                    + " ontology IRI with other terms: this one has "
                    + pattern.getTermIris().size() + ", " + escape(pattern.getSameAs()) + " has "
                    + (twin == null ? "others" : String.valueOf(twin.getTermIris().size()))
                    + ". Import the one whose terms you need, not both."));
        }

        // WHAT A REASONER FOUND, before the import rather than after. It is measured, written to
        // patterns/soundness.tsv and published on the web pages - which is the one place a
        // curator working inside Protege is not looking. Importing a pattern whose class cannot
        // have an instance makes their own ontology unsatisfiable, and the first they would hear
        // of it is their own reasoner refusing to classify something unrelated. Since 1.155.0
        // OntoBoard curates the library and no bundled pattern is flagged; this box is for the
        // one that is not repaired yet.
        //
        // Said in red, and only when there is something to say: a box on every pattern saying
        // "a reasoner is happy with this" is a box nobody reads.
        if (verdict.isWorthSaying()) {
            html.append("<div style='background:#FBE9E7;padding:6px;margin:6px 0'>"
                    + "<b style='color:#B3261E'>A reasoner objects: ")
                .append(escape(verdict.getShortLabel()))
                .append("</b><br>")
                .append(escape(verdict.describe()))
                .append("<br><span style='color:#777777'>OntoBoard has not repaired this one: "
                        + "the library's patterns are curated by the smallest change, each "
                        + "change recorded in the pattern itself, and this one is not yet."
                        + "</span></div>");
        }

        // Where a contributed pattern came from, said out loud. Everything else here is a
        // published pattern somebody can look up; this one is a file on this machine, and a
        // chooser that showed the two identically would be claiming a provenance it has not got.
        // The path is also the only way to find the file again when it does not say what you
        // expected.
        if (pattern.isContributed()) {
            html.append(note("Your own, read from <br><code>"
                    + escape(pattern.getFile().getAbsolutePath()) + "</code>"));
        }

        if (!pattern.getDescription().isEmpty()) {
            html.append("<p>").append(escape(pattern.getDescription())).append("</p>");
        }
        if (!pattern.getCompetencyQuestions().isEmpty()) {
            html.append("<p><b>Answers:</b> ").append(escape(pattern.getCompetencyQuestions()))
                .append("</p>");
        }

        html.append("<p><b>Contains:</b> ").append(contents.describe());
        if (contents.getOntologyIri() != null) {
            html.append("<br><span style='color:#777777'>")
                .append(escape(contents.getOntologyIri().toString())).append("</span>");
        }
        html.append("</p>");

        List<IRI> imports = contents.getImports();
        if (!imports.isEmpty()) {
            StringBuilder listed = new StringBuilder(importsSentence(imports));
            listed.append("<ul style='margin-top:2px'>");
            int shown = 0;
            for (IRI one : imports) {
                if (shown++ >= MOST_IMPORTS_SHOWN) {
                    listed.append("<li>and ").append(imports.size() - MOST_IMPORTS_SHOWN)
                          .append(" more</li>");
                    break;
                }
                listed.append("<li>").append(escape(one.toString())).append("</li>");
            }
            html.append(note(listed.append("</ul>").toString()));
        }
        return html.append("</body></html>").toString();
    }

    /**
     * Where the pattern was published, the reference its publisher states, and its licence, each
     * on a line of its own under the grey one (1.157.0, N52); empty for one of the person's own,
     * which is a file on this machine and says so further down.
     *
     * <p>The page is linked by its host, with a copy the Internet Archive keeps beside it, as the
     * documentation site links it: ODP's own site does not answer. A reference is linked where it
     * gives an address. A pattern without one, or without a licence, says so rather than leaving
     * a reader to wonder whether anybody looked: patterns/references.tsv and licences.tsv record
     * where.
     */
    static String provenance(DesignPattern pattern) {
        if (pattern.isContributed()) {
            return "";
        }
        StringBuilder lines = new StringBuilder("<div style='margin-bottom:8px'>");
        String source = pattern.getSource();
        if (!source.isEmpty()) {
            lines.append("Published at ").append(link(source, hostOf(source))).append(" (")
                .append(link(archived(source), "an archived copy")).append(")<br>");
        }
        String reference = pattern.getReference();
        if (reference.isEmpty()) {
            lines.append("<span style='color:#777777'>The publisher states no reference.</span>"
                    + "<br>");
        } else {
            lines.append("Reference: ").append(withItsAddressLinked(reference)).append("<br>");
        }
        String licence = pattern.getLicence();
        if (licence.isEmpty()) {
            lines.append("<span style='color:#777777'>No licence found: the publisher states "
                    + "none.</span>");
        } else {
            lines.append("Licence: ").append(link(licence, Licences.nameOf(licence)));
        }
        return lines.append("</div>").toString();
    }

    /** The Internet Archive's copy of a page, by the address the documentation site uses. */
    static String archived(String url) {
        return "https://web.archive.org/web/2025/" + url;
    }

    private static String link(String url, String text) {
        return "<a href=\"" + escape(url).replace("\"", "&quot;") + "\">" + escape(text) + "</a>";
    }

    /** A page's host, without "www.": the name a link to it is shown by. */
    private static String hostOf(String url) {
        try {
            String host = new java.net.URI(url).getHost();
            if (host != null && !host.isEmpty()) {
                return host.startsWith("www.") ? host.substring(4) : host;
            }
        } catch (java.net.URISyntaxException notAnAddress) {
            // Shown whole, then.
        }
        return url;
    }

    /** A citation as the page words it, its address linked. */
    private static String withItsAddressLinked(String reference) {
        java.util.regex.Matcher address = java.util.regex.Pattern.compile("https?://\\S+")
                .matcher(reference);
        if (!address.find()) {
            return escape(reference);
        }
        return escape(reference.substring(0, address.start()))
                + link(address.group(), address.group())
                + escape(reference.substring(address.end()));
    }

    /**
     * What the pattern's own imports mean for the import about to happen.
     *
     * <p>Worth a sentence rather than a silent omission: 101 of the 123 patterns declare
     * {@code owl:imports}, four of them pulling in DUL, and somebody who expected a whole
     * pattern file to arrive should know why what arrives is smaller. Extracting a module is
     * the right behaviour - it is what ODK does - but it is not the obvious one.
     */
    static String importsSentence(List<IRI> imports) {
        return "This pattern imports " + imports.size()
                + (imports.size() == 1 ? " other ontology" : " other ontologies")
                + ". Extracting a module takes the terms you choose and the axioms that give "
                + "them meaning; it does not bring these in, which is what keeps an upper "
                + "ontology out of your project.";
    }

    private static String note(String text) {
        return "<div style='background:#F3F3F3;padding:6px;margin:6px 0'>" + text + "</div>";
    }

    static String escape(String text) {
        return text == null ? ""
                : text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
