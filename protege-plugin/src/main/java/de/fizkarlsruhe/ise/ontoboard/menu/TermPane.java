package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.Counted;
import de.fizkarlsruhe.ise.ontoboard.robot.Explanations;
import de.fizkarlsruhe.ise.ontoboard.robot.TermSearch;
import java.awt.BorderLayout;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.swing.JEditorPane;
import javax.swing.JPanel;
import javax.swing.UIManager;
import org.semanticweb.owlapi.model.AxiomType;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClassAssertionAxiom;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLSubAnnotationPropertyOfAxiom;
import org.semanticweb.owlapi.model.OWLSubClassOfAxiom;
import org.semanticweb.owlapi.model.OWLSubDataPropertyOfAxiom;
import org.semanticweb.owlapi.model.OWLSubObjectPropertyOfAxiom;
import org.semanticweb.owlapi.model.parameters.Imports;

/**
 * The term selected in Find terms, before it is imported (N5, F4 1.157.0): what it is called and
 * means, how the source defines it, and where the source uses it.
 *
 * <p>Asked for: "nice features to add and see the axioms there". The table showed a label and a
 * definition; whether {@code realizes} runs from a process to a realizable entity, or the other
 * way, could only be read after importing it.
 *
 * <p>The axioms are the source's own, in Manchester syntax with labels where it has them, as
 * Explanations renders them elsewhere in OntoBoard: the term's parents first, then the rest of what
 * defines it. Its uses are counted whole and the first twenty listed - ChEBI lite's top classes are
 * used in tens of thousands of axioms, and rendering them all would hold the window.
 */
final class TermPane extends JPanel implements javax.swing.Scrollable {

    private static final long serialVersionUID = 1L;

    /** How many of a term's uses are listed; the rest are counted. */
    static final int FIRST_USES = 20;

    /** What the pane shows for one term, without Swing. */
    static final class Content {
        private final String label;
        private final String shortIri;
        private final String iri;
        private final String definition;
        private final List<String> synonyms;
        private final List<String> defining;
        private final int usedIn;
        private final List<String> firstUses;

        Content(String label, String shortIri, String iri, String definition,
                List<String> synonyms, List<String> defining, int usedIn,
                List<String> firstUses) {
            this.label = label;
            this.shortIri = shortIri;
            this.iri = iri;
            this.definition = definition;
            this.synonyms = Collections.unmodifiableList(synonyms);
            this.defining = Collections.unmodifiableList(defining);
            this.usedIn = usedIn;
            this.firstUses = Collections.unmodifiableList(firstUses);
        }

        String label() {
            return label;
        }

        String shortIri() {
            return shortIri;
        }

        String iri() {
            return iri;
        }

        /** Its definition, or "" when it has none. */
        String definition() {
            return definition;
        }

        List<String> synonyms() {
            return synonyms;
        }

        /** The axioms that define it, in Manchester syntax: its parents first. */
        List<String> defining() {
            return defining;
        }

        /** How many other axioms of the source use it. */
        int usedIn() {
            return usedIn;
        }

        /** The first {@link #FIRST_USES} of those, rendered. */
        List<String> firstUses() {
            return firstUses;
        }
    }

    /**
     * What to show for {@code entity} of {@code source}.
     *
     * @param term what the search knows of it - its label, definition and synonyms; null when the
     *     search has nothing, and then its IRI's last part is its name
     */
    static Content contentFor(OWLOntology source, OWLEntity entity, TermSearch.Term term) {
        Set<OWLAxiom> defining = new HashSet<OWLAxiom>(definingAxioms(source, entity));
        List<OWLAxiom> ordered = new ArrayList<OWLAxiom>(defining);
        List<String> rendered = new ArrayList<String>();
        final java.util.Map<OWLAxiom, String> texts = new java.util.HashMap<OWLAxiom, String>();
        for (OWLAxiom axiom : ordered) {
            texts.put(axiom, Explanations.render(source, axiom));
        }
        Collections.sort(ordered, new Comparator<OWLAxiom>() {
            @Override
            public int compare(OWLAxiom one, OWLAxiom other) {
                int byRank = rankOf(one, entity) - rankOf(other, entity);
                return byRank != 0 ? byRank : texts.get(one).compareToIgnoreCase(texts.get(other));
            }
        });
        for (OWLAxiom axiom : ordered) {
            rendered.add(texts.get(axiom));
        }

        Set<OWLAxiom> uses = new HashSet<OWLAxiom>(source.getReferencingAxioms(entity,
                Imports.INCLUDED));
        uses.removeAll(defining);
        for (OWLOntology part : source.getImportsClosure()) {
            uses.removeAll(part.getAnnotationAssertionAxioms(entity.getIRI()));
        }
        uses.removeIf(axiom -> axiom.isOfType(AxiomType.DECLARATION));
        List<OWLAxiom> first = new ArrayList<OWLAxiom>(uses);
        Collections.sort(first);
        List<String> firstUses = new ArrayList<String>();
        for (OWLAxiom use : first.subList(0, Math.min(FIRST_USES, first.size()))) {
            firstUses.add(Explanations.render(source, use));
        }

        String iri = entity.getIRI().toString();
        return new Content(term == null ? TermSearch.localName(iri) : term.getLabel(),
                term == null ? TermSearch.localName(iri) : term.getShortIri(), iri,
                term == null || term.getDefinition() == null ? "" : term.getDefinition(),
                term == null ? Collections.<String>emptyList() : term.getSynonyms(), rendered,
                uses.size(), firstUses);
    }

    /** The axioms that define the term, as Protégé's description of it lists them. */
    private static Set<? extends OWLAxiom> definingAxioms(OWLOntology source, OWLEntity entity) {
        if (entity.isOWLClass()) {
            return source.getAxioms(entity.asOWLClass(), Imports.INCLUDED);
        }
        if (entity.isOWLObjectProperty()) {
            return source.getAxioms(entity.asOWLObjectProperty(), Imports.INCLUDED);
        }
        if (entity.isOWLDataProperty()) {
            return source.getAxioms(entity.asOWLDataProperty(), Imports.INCLUDED);
        }
        if (entity.isOWLAnnotationProperty()) {
            return source.getAxioms(entity.asOWLAnnotationProperty(), Imports.INCLUDED);
        }
        if (entity.isOWLNamedIndividual()) {
            return source.getAxioms(entity.asOWLNamedIndividual(), Imports.INCLUDED);
        }
        return Collections.emptySet();
    }

    /** 0 for a named parent or type, 1 for an anonymous one, 2 for the rest. */
    private static int rankOf(OWLAxiom axiom, OWLEntity entity) {
        if (axiom instanceof OWLSubClassOfAxiom) {
            OWLSubClassOfAxiom sub = (OWLSubClassOfAxiom) axiom;
            if (sub.getSubClass().equals(entity)) {
                return sub.getSuperClass().isAnonymous() ? 1 : 0;
            }
        }
        if (axiom instanceof OWLClassAssertionAxiom) {
            return ((OWLClassAssertionAxiom) axiom).getClassExpression().isAnonymous() ? 1 : 0;
        }
        if (axiom instanceof OWLSubObjectPropertyOfAxiom
                && ((OWLSubObjectPropertyOfAxiom) axiom).getSubProperty().equals(entity)) {
            return 0;
        }
        if (axiom instanceof OWLSubDataPropertyOfAxiom
                && ((OWLSubDataPropertyOfAxiom) axiom).getSubProperty().equals(entity)) {
            return 0;
        }
        if (axiom instanceof OWLSubAnnotationPropertyOfAxiom
                && ((OWLSubAnnotationPropertyOfAxiom) axiom).getSubProperty().equals(entity)) {
            return 0;
        }
        return 2;
    }

    private final JEditorPane text = new JEditorPane("text/html", "");

    TermPane() {
        super(new BorderLayout());
        text.setEditable(false);
        text.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
        // The table's font, which is plain where a label's is bold (Metal): the headings alone are.
        java.awt.Font plain = UIManager.getFont("Table.font");
        text.setFont(plain != null ? plain : UIManager.getFont("Label.font"));
        text.setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 6, 4, 6));
        add(text, BorderLayout.CENTER);
        show(null);
    }

    /**
     * As tall as its text wrapped at the width it is given (M11, 1.160.0): measured without a
     * width, an HTML pane is as wide as its longest line, and BFO's definition of function made
     * this one 1,849 px wide in a view of 965.
     */
    @Override
    public java.awt.Dimension getPreferredSize() {
        int width = getWidth();
        if (width <= 0 || isPreferredSizeSet()) {
            return super.getPreferredSize();
        }
        java.awt.Insets insets = getInsets();
        // A text pane measures its lines at its own size; it gets its own back once measured.
        java.awt.Dimension was = text.getSize();
        text.setSize(Math.max(1, width - insets.left - insets.right), Short.MAX_VALUE);
        int height = text.getPreferredSize().height;
        text.setSize(was);
        return new java.awt.Dimension(width, height + insets.top + insets.bottom);
    }

    @Override
    public java.awt.Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(java.awt.Rectangle visible, int orientation,
            int direction) {
        return text.getScrollableUnitIncrement(visible, orientation, direction);
    }

    @Override
    public int getScrollableBlockIncrement(java.awt.Rectangle visible, int orientation,
            int direction) {
        return orientation == javax.swing.SwingConstants.VERTICAL ? visible.height
                : visible.width;
    }

    /** Its lines wrap at the view's width: the pane never scrolls sideways. */
    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    /** As tall as the view when its text is shorter, so the view shows no other colour. */
    @Override
    public boolean getScrollableTracksViewportHeight() {
        return getParent() instanceof javax.swing.JViewport
                && getParent().getHeight() > getPreferredSize().height;
    }

    /** Shows one term, or the hint of what the pane is for when {@code content} is null. */
    void show(Content content) {
        text.setText(html(content));
        text.setCaretPosition(0);
    }

    /** What the pane shows now, as plain text: for tests and for copying. */
    String shownText() {
        try {
            // An HTML document's text starts with the line break before its body.
            return text.getDocument().getText(0, text.getDocument().getLength()).trim();
        } catch (javax.swing.text.BadLocationException cannot) {
            return "";
        }
    }

    static String html(Content content) {
        if (content == null) {
            return "<html><font color=gray>Select a term to see what it means, how the source "
                    + "defines it and where it uses it.</font></html>";
        }
        StringBuilder html = new StringBuilder("<html><b>").append(escape(content.label()))
                .append("</b> &nbsp;<font color=gray>").append(escape(content.shortIri()))
                .append("</font>");
        if (!content.definition().isEmpty()) {
            html.append("<br>").append(escape(content.definition()));
        }
        if (!content.synonyms().isEmpty()) {
            html.append("<br><i>Also called:</i> ")
                    .append(escape(String.join("; ", content.synonyms())));
        }
        html.append("<br><br><b>").append(content.defining().isEmpty()
                ? "No axiom of the source defines it." : "Defined by") .append("</b>");
        for (String axiom : content.defining()) {
            html.append("<br>&nbsp;&nbsp;").append(escape(axiom));
        }
        html.append("<br><br><b>Used in ").append(Counted.of(content.usedIn(), "other axiom",
                "other axioms")).append(" of the source</b>");
        for (String use : content.firstUses()) {
            html.append("<br>&nbsp;&nbsp;").append(escape(use));
        }
        int more = content.usedIn() - content.firstUses().size();
        if (more > 0) {
            html.append("<br>&nbsp;&nbsp;<font color=gray>and ").append(Counted.of(more, "more",
                    "more")).append("</font>");
        }
        return html.append("</html>").toString();
    }

    private static String escape(String text) {
        return text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;");
    }
}
