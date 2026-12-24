package de.fizkarlsruhe.ise.ontoboard.axiom;

import de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * Asks which property an edge uses and how it should be read in OWL.
 *
 * <p>Both questions are asked together because they are one decision: "Person worksFor
 * Organization" is meaningless until you also say whether that means every Person works for
 * some Organization, or only Persons work for Organizations, and so on. The candidate's
 * plain-language explanation is shown so a domain expert can answer without knowing
 * description logic.
 *
 * <p>The sentence names the property chosen, and follows every change to it; under it, the dialog
 * says when the relation does not fit the property's domain or range, and when it starts at a term
 * an import brings (1.135.1, Windows study rehearsal). The sentence read "Every boiled egg is
 * related to some egg boiling" whatever property was picked, and the egg guide's slips went
 * through without a word, to fail a build several tasks later. The form is built apart from
 * showing it, so a test can read it; the decisions it collects are applied by
 * {@link EdgeAxioms}.
 *
 * <p>The property is chosen in the terms chooser (D5, F1, 1.156.0): a list chose the first
 * property in the alphabet for the person, and OK without a look related the two terms by it.
 * Nothing is chosen at the start, the properties that fit come first, OK without one asks for
 * one, and New property... makes one named what the search holds.
 */
public final class RelationDialog {

    /** What the user chose, or {@code null} if they cancelled. */
    public static final class Choice {
        private final OWLObjectProperty property;
        private final String newPropertyName;
        private final EdgeAxioms.Candidate candidate;

        Choice(OWLObjectProperty property, String newPropertyName,
                EdgeAxioms.Candidate candidate) {
            this.property = property;
            this.newPropertyName = newPropertyName;
            this.candidate = candidate;
        }

        /** An existing property, or {@code null} when {@link #getNewPropertyName()} is set. */
        public OWLObjectProperty getProperty() {
            return property;
        }

        /** A name to mint a new property from, or {@code null} when an existing one was picked. */
        public String getNewPropertyName() {
            return newPropertyName;
        }

        public EdgeAxioms.Candidate getCandidate() {
            return candidate;
        }
    }

    /** Dark orange: read as a warning, and 4.5:1 or better on the dialog's background. */
    private static final Color WARNING = new Color(0xA0, 0x40, 0x00);

    /** The dialog's form, apart from showing it. */
    static final class Form {
        final JPanel panel;
        final TermChooserPanel chooser;
        final JButton newProperty;
        final JComboBox<EdgeAxioms.Candidate> candidateBox;
        final JLabel sentence;
        final JLabel warning;
        private final OWLDataFactory factory;
        /** Set when New property... closed the form: the new property is named in the search. */
        boolean newPropertyAsked;
        /** How New property... closes the form; the dialog that shows it sets it. */
        Runnable closeForNewProperty = () -> { };

        Form(JPanel panel, TermChooserPanel chooser, JButton newProperty,
                JComboBox<EdgeAxioms.Candidate> candidateBox, JLabel sentence, JLabel warning,
                OWLDataFactory factory) {
            this.panel = panel;
            this.chooser = chooser;
            this.newProperty = newProperty;
            this.candidateBox = candidateBox;
            this.sentence = sentence;
            this.warning = warning;
            this.factory = factory;
        }

        /** The existing property a person chose, or null while none is. */
        OWLObjectProperty chosen() {
            TermChoices.Entry entry = chooser.chosen();
            return entry == null ? null : factory.getOWLObjectProperty(entry.iri());
        }
    }

    private RelationDialog() {
    }

    /**
     * @return the choice, or {@code null} if the user cancelled - in which case the caller
     *     must apply no changes at all
     */
    public static Choice ask(Component parent, OWLOntology ontology, OWLClass source,
            OWLClass target) {
        return ask(build(ontology, source, target), ontology, swing(parent));
    }

    /** What the dialog shows a person, apart from showing it: so that a test can answer. */
    interface Dialogs {
        /** The form; true for OK, or for New property.... */
        boolean form(Form form);

        /** Something said, with OK to close it. */
        void tell(String title, String message);

        /** A question; true for Yes. */
        boolean ask(String title, String question);
    }

    /** The dialogs, shown: Enter on the search's one match is OK, and so is New property.... */
    private static Dialogs swing(final Component parent) {
        return new Dialogs() {
            @Override
            public boolean form(final Form form) {
                final JOptionPane pane = new JOptionPane(form.panel, JOptionPane.PLAIN_MESSAGE,
                        JOptionPane.OK_CANCEL_OPTION);
                JDialog dialog = pane.createDialog(parent, "Create relation");
                dialog.setResizable(true);
                form.chooser.onEnterWithOnlyMatch(() -> pane.setValue(JOptionPane.OK_OPTION));
                form.closeForNewProperty = () -> pane.setValue(JOptionPane.OK_OPTION);
                dialog.addWindowListener(new java.awt.event.WindowAdapter() {
                    @Override
                    public void windowOpened(java.awt.event.WindowEvent event) {
                        form.chooser.searchField().requestFocusInWindow();
                    }
                });
                dialog.setVisible(true);
                dialog.dispose();
                return Integer.valueOf(JOptionPane.OK_OPTION).equals(pane.getValue());
            }

            @Override
            public void tell(String title, String message) {
                JOptionPane.showMessageDialog(parent, message, title,
                        JOptionPane.WARNING_MESSAGE);
            }

            @Override
            public boolean ask(String title, String question) {
                return JOptionPane.showConfirmDialog(parent, question, title,
                        JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE)
                        == JOptionPane.YES_OPTION;
            }
        };
    }

    /**
     * The relation chosen on the form, as a person answers the dialogs; null for Cancel.
     *
     * <p>OK with no property chosen says to choose one and the form comes back (D5). A new
     * property's name - what the search holds when New property... is pressed - is checked as the
     * board checks a class's (F7, {@link EntityFactory#checkName}): a blank one is refused with a
     * sentence, and one another term already has is asked about. Either way the form comes back
     * with everything chosen in it.
     */
    static Choice ask(Form form, OWLOntology ontology, Dialogs dialogs) {
        while (true) {
            form.newPropertyAsked = false;
            if (!dialogs.form(form)) {
                return null;
            }
            EdgeAxioms.Candidate candidate =
                    (EdgeAxioms.Candidate) form.candidateBox.getSelectedItem();
            if (form.newPropertyAsked) {
                EntityFactory.NameCheck check = EntityFactory.checkName(ontology,
                        form.chooser.searchText(), "property");
                if (check.verdict() == EntityFactory.NameCheck.Verdict.REFUSED) {
                    dialogs.tell("No name", check.sentence());
                } else if (check.verdict() == EntityFactory.NameCheck.Verdict.GOES
                        || dialogs.ask("Name already used", check.sentence())) {
                    return new Choice(null, check.name(), candidate);
                }
                continue;
            }
            OWLObjectProperty chosen = form.chosen();
            if (chosen != null) {
                return new Choice(chosen, null, candidate);
            }
            dialogs.tell("No property", "Choose a property first: click it in the list or the "
                    + "tree, or type until only one is left and press Enter - or type a new one's "
                    + "name and press New property... to make it.");
        }
    }

    /** The form for a relation from {@code source} to {@code target}. */
    static Form build(final OWLOntology ontology, final OWLClass source, final OWLClass target) {
        final String sourceLabel = DisplayLabels.forEntity(ontology, source);
        final String targetLabel = DisplayLabels.forEntity(ontology, target);
        TermChooserPanel chooser = new TermChooserPanel(
                TermChoices.objectProperties(ontology, source, target), "a property");
        // M10 (1.160.0): at 560 the list had 273 px and cut a row as short as "characteristic
        // of - obo:RO_0000052" before its source. At 760 it has about 460: BFO 2020's longest
        // label and identifier need 413 in DejaVu Sans, Linux's font.
        chooser.setPreferredSize(new Dimension(760, 300));
        JButton newProperty = new JButton("New property...");
        newProperty.setToolTipText("Makes a new property, named what the search holds.");
        JComboBox<EdgeAxioms.Candidate> candidateBox =
                new JComboBox<EdgeAxioms.Candidate>(EdgeAxioms.Candidate.values());
        candidateBox.setSelectedItem(EdgeAxioms.DEFAULT);

        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        row.add(newProperty);
        row.add(Box.createHorizontalStrut(18));
        JLabel readingCaption = new JLabel("Read this edge as:  ");
        readingCaption.setLabelFor(candidateBox);
        row.add(readingCaption);
        row.add(candidateBox);

        JPanel top = new JPanel(new BorderLayout(0, 6));
        top.add(new JLabel(sourceLabel + "  →  " + targetLabel), BorderLayout.NORTH);
        top.add(chooser, BorderLayout.CENTER);
        top.add(row, BorderLayout.SOUTH);

        // Below the fields, and as tall as they need: a sentence pinned into a fixed panel took its
        // height from the fields, as the ODK form's message did.
        JLabel sentence = new JLabel();
        sentence.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        sentence.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel warning = new JLabel();
        warning.setForeground(WARNING);
        warning.setAlignmentX(Component.LEFT_ALIGNMENT);
        warning.setVisible(false);
        JPanel said = new JPanel();
        said.setLayout(new BoxLayout(said, BoxLayout.Y_AXIS));
        said.add(sentence);
        said.add(Box.createVerticalStrut(6));
        said.add(warning);

        JPanel panel = new JPanel(new BorderLayout());
        panel.add(top, BorderLayout.NORTH);
        panel.add(said, BorderLayout.CENTER);

        final Form form = new Form(panel, chooser, newProperty, candidateBox, sentence, warning,
                ontology.getOWLOntologyManager().getOWLDataFactory());
        Runnable refresh = () -> refresh(form, ontology, source, target, sourceLabel, targetLabel);
        newProperty.addActionListener(event -> {
            form.newPropertyAsked = true;
            form.closeForNewProperty.run();
        });
        chooser.onChosen(entry -> refresh.run());
        candidateBox.addActionListener(event -> refresh.run());
        // A search that leaves the chosen property out drops the choice: the sentence follows.
        chooser.searchField().getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                refresh.run();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                refresh.run();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                refresh.run();
            }
        });
        refresh.run();
        return form;
    }

    /** The sentence and the warning, for what is chosen now. */
    private static void refresh(Form form, OWLOntology ontology, OWLClass source, OWLClass target,
            String sourceLabel, String targetLabel) {
        EdgeAxioms.Candidate candidate = (EdgeAxioms.Candidate) form.candidateBox.getSelectedItem();
        if (candidate == null) {
            form.sentence.setText("");
            form.warning.setVisible(false);
            return;
        }
        OWLObjectProperty property = form.chosen();
        String propertyLabel = property != null ? DisplayLabels.forEntity(ontology, property) : "";
        // Named placeholders, substituted once: replacing every capital A and B once mangled three
        // of the six sentences ("American Hotnything that relates...").
        form.sentence.setText("<html><body style='width:340px'><i>" + candidate.explainedFor(
                escape(sourceLabel), propertyLabel.isEmpty() ? null : "<b>" + escape(propertyLabel)
                        + "</b>", escape(targetLabel)) + "</i></body></html>");
        List<String> notes = new ArrayList<String>();
        String misfit = PropertyFit.warningFor(ontology, candidate, source, property, target);
        if (misfit != null) {
            notes.add(misfit);
        }
        String imported = PropertyFit.importedNote(ontology, source);
        if (imported != null) {
            notes.add(imported);
        }
        form.warning.setText(notes.isEmpty() ? "" : "<html><body style='width:340px'>"
                + escape(String.join(" ", notes)) + "</body></html>");
        form.warning.setVisible(!notes.isEmpty());
        form.panel.revalidate();
        // The dialog grows with the text: a warning added after it was laid out had no room at
        // all. It never shrinks, so a size the person chose stays.
        Window window = SwingUtilities.getWindowAncestor(form.panel);
        if (window != null) {
            Dimension wanted = window.getPreferredSize();
            if (window.getWidth() < wanted.width || window.getHeight() < wanted.height) {
                window.setSize(Math.max(window.getWidth(), wanted.width),
                        Math.max(window.getHeight(), wanted.height));
            }
        }
    }

    private static String escape(String text) {
        return text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;");
    }
}
