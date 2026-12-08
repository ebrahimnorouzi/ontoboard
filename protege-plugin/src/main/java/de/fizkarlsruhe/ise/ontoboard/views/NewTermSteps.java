package de.fizkarlsruhe.ise.ontoboard.views;

import de.fizkarlsruhe.ise.ontoboard.assistant.session.TermMinting;
import de.fizkarlsruhe.ise.ontoboard.axiom.EntityFactory;
import de.fizkarlsruhe.ise.ontoboard.odk.IdRanges;
import de.fizkarlsruhe.ise.ontoboard.odk.TermMinter;
import de.fizkarlsruhe.ise.ontoboard.prov.Provenance;
import de.fizkarlsruhe.ise.ontoboard.prov.ProvenanceSettings;
import java.awt.Component;
import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.swing.JOptionPane;
import org.protege.editor.owl.OWLEditorKit;
import org.semanticweb.owlapi.model.EntityType;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The board's steps for making a term, shared (C1, 1.158.0): the name checked, an ID range
 * claimed where the project still has only ODK's placeholders, the identifier minted, the
 * provenance stamped. New subclass..., Create relation and the assistant's Accept take the same
 * steps, so a class the assistant adds is made as one made on the board is.
 */
public final class NewTermSteps {

    private static final Logger LOGGER = LoggerFactory.getLogger(NewTermSteps.class);

    private NewTermSteps() {
    }

    /**
     * The name to make the term with, trimmed; or null when there is none or the person, told
     * that another term reads the same, chose not to make a second.
     */
    static String checkName(Component parent, OWLOntology ontology, String name, String what) {
        // Found by a tester: OK on an empty field made a class with no label, which the board
        // then showed by its bare identifier. A second term with a name already taken is allowed
        // - it can be meant - but asked about: until the build reported duplicate_label, nothing
        // said two boxes now read alike. Checked as Create relation checks a property's (F7).
        EntityFactory.NameCheck check = EntityFactory.checkName(ontology, name, what);
        if (check.verdict() == EntityFactory.NameCheck.Verdict.REFUSED) {
            JOptionPane.showMessageDialog(parent, check.sentence(), "No name",
                    JOptionPane.WARNING_MESSAGE);
            return null;
        }
        if (check.verdict() == EntityFactory.NameCheck.Verdict.ASK
                && JOptionPane.showConfirmDialog(parent, check.sentence(), "Name already used",
                        JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE)
                        != JOptionPane.YES_OPTION) {
            return null;
        }
        return check.name();
    }

    /**
     * The minter to make the new {@code term} with, once this editor has claimed one of ODK's
     * placeholder ID ranges if the project still has only those; or null when they cancelled,
     * or the claim could not be written - and then nothing was written and nothing is made.
     *
     * <p>Asked after the name and before the identifier, so that cancelling the name never
     * touches the ranges file. What to ask and what to write are {@link TermMinter}'s; this only
     * shows the question.
     */
    static TermMinter afterClaimingARange(Component parent, String editorName, TermMinter minter,
            String term) {
        if (!minter.needsClaim()) {
            return minter;
        }
        List<String> placeholders = TermMinter.claimable(minter.getRanges());
        String[] choices = new String[placeholders.size()];
        for (int i = 0; i < choices.length; i++) {
            choices[i] = TermMinter.claimChoice(minter.getRanges(), placeholders.get(i));
        }
        Object chosen = RangeChoice.ask(parent,
                TermMinter.onLines(TermMinter.claimQuestion(editorName,
                        minter.getRangesFile().getName(), term), 90), choices);
        if (chosen == null) {
            return null;
        }
        try {
            return minter.claim(placeholders.get(java.util.Arrays.asList(choices).indexOf(chosen)));
        } catch (java.io.IOException | RuntimeException cannotClaim) {
            JOptionPane.showMessageDialog(parent, "Could not write your name into "
                    + minter.getRangesFile().getName() + ": " + cannotClaim.getMessage()
                    + "\n\nNothing was written, and no " + term + " was made.",
                    "Range not claimed", JOptionPane.WARNING_MESSAGE);
            return null;
        }
    }

    /**
     * Why no term can be made, and the way out: an ID range. The refusal said what was wrong and
     * not what to do, so a new contributor stopped at it.
     */
    static void explainNoRange(Component parent, OWLEditorKit kit, String why) {
        Object[] options = {"Open ID ranges...", "Close"};
        // Wrapped at a readable width: as two long lines it opened 1507px wide in a 1024px
        // Protégé, its sentence running off the screen (Phase 7, probe host, 2026-11-20).
        int choice = JOptionPane.showOptionDialog(parent,
                de.fizkarlsruhe.ise.ontoboard.ImportLinksOnOpen.wrapped(why + "\n\nAn ID range is"
                        + " a block of term numbers kept for one editor, so two people never give"
                        + " two terms the same identifier. Add one for yourself under"
                        + " OntoBoard > Project > ID ranges...; in a shared project a maintainer"
                        + " usually approves it in the pull request."),
                "No identifiers for you yet", JOptionPane.DEFAULT_OPTION,
                JOptionPane.INFORMATION_MESSAGE, null, options, options[0]);
        if (choice == 0) {
            de.fizkarlsruhe.ise.ontoboard.menu.IdRangesAction ranges =
                    new de.fizkarlsruhe.ise.ontoboard.menu.IdRangesAction();
            ranges.setEditorKit(kit);
            try {
                ranges.initialise();
                ranges.actionPerformed(null);
            } catch (Exception cannot) {
                LOGGER.warn("OntoBoard: ID ranges could not open", cannot);
            }
        }
    }

    /**
     * Provenance for a term just created, or nothing.
     *
     * <p>Whether to stamp is the ontology's decision more than the user's - see
     * {@link ProvenanceSettings}. An ontology that has never recorded provenance does not start
     * because somebody opened it here, since that would write a convention its maintainers never
     * chose into every term and show up as unexplained churn in their next diff.
     *
     * <p>The annotation properties are declared alongside, because {@code ROBOT report} flags an
     * undeclared annotation property - so stamping without declaring would make a project fail its
     * own quality check.
     */
    static List<OWLOntologyChange> provenanceFor(OWLOntology ontology, IRI iri,
            boolean isOdkProject) {
        return provenanceFor(ontology, iri, isOdkProject, ProvenanceSettings.load());
    }

    /** The same, with the settings given: Protégé's preferences differ from machine to machine. */
    static List<OWLOntologyChange> provenanceFor(OWLOntology ontology, IRI iri,
            boolean isOdkProject, ProvenanceSettings settings) {
        if (!settings.shouldStamp(ontology, isOdkProject)) {
            return new ArrayList<OWLOntologyChange>();
        }
        List<OWLOntologyChange> changes = new ArrayList<OWLOntologyChange>(
                Provenance.declareProperties(ontology));
        changes.addAll(Provenance.stampNew(ontology, iri, settings.canonicalAgent(),
                Provenance.today()));
        return changes;
    }

    /**
     * The board's minting for the assistant's Accept: the project's identifier style, an ID range
     * claimed first if the project has only placeholders, the board's refusals shown as the board
     * shows them, the board's provenance stamp.
     *
     * @param file the ontology's file, asked at each Accept: it can be saved elsewhere meanwhile
     * @param editor who is minting, for the ID ranges; in Protégé
     *     {@code IriGenerator::editorName}, as the board asks
     */
    static TermMinting minting(Component parent, OWLEditorKit kit, Supplier<File> file,
            Function<File, String> editor) {
        return new TermMinting() {
            @Override
            public List<IRI> mint(OWLOntology ontology, List<String> names,
                    List<EntityType<?>> types) {
                File at = file.get();
                String who = editor.apply(at);
                String term = names.size() != 1 ? "terms"
                        : EntityType.OBJECT_PROPERTY.equals(types.get(0)) ? "property" : "class";
                TermMinter minter = afterClaimingARange(parent, who,
                        TermMinter.forOntologyFile(at, who), term);
                if (minter == null) {
                    return null;
                }
                Set<String> taken = new HashSet<String>();
                List<IRI> minted = new ArrayList<IRI>();
                try {
                    for (int i = 0; i < names.size(); i++) {
                        IRI iri = minter.mintFor(ontology, names.get(i),
                                TermMinting.kindOf(types.get(i)), taken);
                        taken.add(iri.toString());
                        minted.add(iri);
                    }
                } catch (IllegalArgumentException invalid) {
                    JOptionPane.showMessageDialog(parent, invalid.getMessage(),
                            "Cannot use that name", JOptionPane.WARNING_MESSAGE);
                    return null;
                } catch (IdRanges.NoRangeException cannotMint) {
                    // Never a name-derived IRI instead: nobody mints outside their block.
                    explainNoRange(parent, kit, cannotMint.getMessage());
                    return null;
                }
                return minted;
            }

            @Override
            public List<OWLOntologyChange> stamp(OWLOntology ontology, IRI iri) {
                File at = file.get();
                return provenanceFor(ontology, iri,
                        TermMinter.forOntologyFile(at, editor.apply(at)).isOdkProject());
            }
        };
    }
}
