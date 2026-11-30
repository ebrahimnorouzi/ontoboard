package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import javax.swing.JLabel;
import org.junit.jupiter.api.Test;

/**
 * Imported terms' Keep one definition... (D20, 1.156.0), seen in a probe on pizza-bfo: its
 * question was one line 2,468 px wide on a screen 1,280 px wide, so Keep skos:definition was cut
 * and Cancel was off the screen. Every one of its messages wraps to a width a 1024 px screen
 * holds.
 */
class KeepOneDefinitionMessageTest {

    /** What ImportedTerms.TwoDefinitions.describe() said for pizza-bfo's eight classes. */
    private static final String PIZZA_BFO = "IAO:0000115 from nfdi-organization-identified-located, "
            + "nfdi-process-role-realization, nfdi-role-borne-by-agent, nfdi-temporal-region; "
            + "skos:definition from bfo, bfo_process_site_and_history, "
            + "bfo_specific_dependence_and_inherence, nfdi-organization-identified-located, "
            + "nfdi-process-role-realization, nfdi-role-borne-by-agent, nfdi-temporal-region";

    private static int widthOf(String html) {
        return new JLabel(html).getPreferredSize().width;
    }

    @Test
    void everyKeepOneMessageFitsA1024Screen() {
        String question = ImportedTermsAction.keepOneQuestion(8, PIZZA_BFO);
        String withoutOdk = ImportedTermsAction.keepOneWithoutOdk(8, PIZZA_BFO);
        String done = ImportedTermsAction.keepOneDone(Arrays.asList(
                "Written to pizzabfo-odk.yaml.",
                "nfdi-organization-identified-located: skos:definition is taken out of the import "
                        + "by ODK's filter, which reads annotation_properties under its product in "
                        + "pizzabfo-odk.yaml, when the import is next refreshed."));

        for (String message : new String[] {question, withoutOdk, done}) {
            assertTrue(widthOf(message) <= 600, widthOf(message) + " px: " + message);
        }
        assertTrue(question.contains("8 classes get two definitions"), question);
    }
}
