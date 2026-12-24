package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedStep;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.IRI;

/**
 * N4 (1.159.0, C6): What next? sends the project's state as a chip - what OntoBoard found, and
 * the one next step with its button, the only step a card may run - and, for a term to define,
 * the term itself. With no model, the same step is shown with its button.
 */
class WhatNextTest {

    private static final String MENU = "de.fizkarlsruhe.ise.ontoboard.menu.";
    private static final long AT = 1766250000000L;

    /** A project at the end of the guide's path: every step of it done. */
    private static ProjectState.Builder atTheEnd() {
        Guide.Facts facts = new Guide.Facts();
        facts.inProject = true;
        facts.hasRequirements = true;
        facts.patterns = 1;
        facts.importModules = 2;
        facts.ownClasses = 10;
        facts.ownTests = 3;
        facts.releases = 2;
        facts.gitRepository = true;
        return ProjectState.builder(facts);
    }

    private static ProjectState.LastRun passed() {
        return new ProjectState.LastRun(true, Collections.<String>emptyList(), AT);
    }

    private static ProjectState.LastRun failed(String... targets) {
        return new ProjectState.LastRun(false, Arrays.asList(targets), AT);
    }

    @Test
    void theChipSaysWhatOntoBoardFoundAndOffersTheNextStepAlone() {
        ProjectState state = atTheEnd().lastBuild(failed("test", "reason"))
                .withoutTest(Arrays.asList("Which pizzas are vegetarian?"))
                .unreleased(Arrays.asList("src/ontology/pizza-edit.owl")).make();

        ContextItem chip = WhatNext.chip(state);

        assertEquals(ContextItem.Kind.RESULT, chip.getKind());
        assertEquals("Project state", chip.getTitle());
        assertEquals(1, chip.getSteps().size(), "one step at a time: " + chip.getSteps());
        ProposedStep step = chip.getSteps().get(0);
        assertEquals("failed-build", step.getId());
        assertEquals("Make the build pass", step.getTitle());
        assertEquals(MENU + "BuildAction", step.getAction());
        assertEquals("Build...", step.getActionLabel());
        String text = chip.getText();
        assertTrue(text.contains("Make the build pass") && text.contains("failed-build")
                && text.contains("Build..."), text);
        assertTrue(text.contains("test and reason"), text);
        assertTrue(text.contains("\"Which pizzas are vegetarian?\""), "the other facts too: "
                + text);
        assertTrue(text.contains("src/ontology/pizza-edit.owl"), text);
    }

    /**
     * 1.160.0, M37: a test a card of this conversation wrote that is not there now is named, as
     * moved or removed outside the assistant, and the chip says its facts are read now.
     */
    @Test
    void aCardsTestFileGoneIsSaid() {
        ProjectState state = atTheEnd().lastBuild(passed()).make();

        String text = WhatNext.chip(state, Arrays.asList(
                "src/sparql/every_kind_of_vegetarian_pizza_has_some_topping.rq")).getText();

        assertTrue(text.contains("src/sparql/every_kind_of_vegetarian_pizza_has_some_topping.rq"),
                text);
        assertTrue(text.contains("moved or removed"), text);
        assertTrue(text.contains("read from the project's files now"), text);
        assertTrue(!WhatNext.chip(state).getText().contains("moved or removed"),
                "none gone, none said");
    }

    @Test
    void aTermToDefineIsSentWithItsOwnChip() {
        ProjectState state = atTheEnd().lastBuild(passed()).withoutDefinition(
                Arrays.asList("deep pan base", "thin base"),
                Arrays.asList("http://example.org/pizza#DeepPanBase",
                        "http://example.org/pizza#ThinBase")).make();

        List<ContextItem> chips = WhatNext.chips(state);

        assertEquals(2, chips.size(), chips.toString());
        assertEquals(ContextItem.Kind.TERM, chips.get(1).getKind());
        assertEquals(IRI.create("http://example.org/pizza#DeepPanBase"), chips.get(1).getIri());
        ProposedStep step = chips.get(0).getSteps().get(0);
        assertEquals("no-definition", step.getId());
        assertEquals(ProjectState.SELECT + "http://example.org/pizza#DeepPanBase",
                step.getAction());
        assertEquals("Show deep pan base", step.getActionLabel());
        String text = chips.get(0).getText();
        assertTrue(text.contains("deep pan base <http://example.org/pizza#DeepPanBase>")
                && text.contains("thin base <http://example.org/pizza#ThinBase>"), text);
    }

    @Test
    void withNothingWaitingNoStepIsOffered() {
        ContextItem chip = WhatNext.chip(atTheEnd().lastBuild(passed()).make());

        assertTrue(chip.getSteps().isEmpty(), chip.getSteps().toString());
        assertTrue(chip.getText().contains("Nothing waits that OntoBoard can see"),
                chip.getText());
        assertTrue(chip.getText().contains("nothing to run"), chip.getText());
    }

    @Test
    void theStepShownWithNoModelIsTheOneOffered() {
        ProjectState.Step next = atTheEnd().lastBuild(failed("test")).make().next();

        ProposedStep shown = WhatNext.offered(next);

        assertEquals(next.getId(), shown.getId());
        assertEquals(next.getTitle(), shown.getTitle());
        assertEquals(next.getWords(), shown.getWords());
        assertEquals(next.getAction(), shown.getAction());
        assertEquals(next.getActionLabel(), shown.getActionLabel());
    }

    @Test
    void aStepThatShowsATermNamesIt() {
        assertEquals(IRI.create("http://example.org/pizza#ThinBase"),
                GuideAction.selectedTerm(ProjectState.SELECT
                        + "http://example.org/pizza#ThinBase"));
        assertNull(GuideAction.selectedTerm(MENU + "BuildAction"));
        assertNull(GuideAction.selectedTerm(null));
    }
}
