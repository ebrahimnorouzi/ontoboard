package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * C6 (1.159.0), N1: a project's state and the one next step it calls for - the guide's first,
 * then a failing check, a question without a test, terms without a definition, an import not
 * made, a sheet's findings and changes not released.
 */
class ProjectStateTest {

    private static final String MENU = "de.fizkarlsruhe.ise.ontoboard.menu.";
    private static final long AT = 1766250000000L;

    /** A project at the end of the guide's path: every step of it done. */
    private static Guide.Facts finished() {
        Guide.Facts facts = new Guide.Facts();
        facts.inProject = true;
        facts.hasRequirements = true;
        facts.patterns = 1;
        facts.importModules = 2;
        facts.ownClasses = 10;
        facts.ownTests = 3;
        facts.releases = 2;
        facts.gitRepository = true;
        return facts;
    }

    private static ProjectState.Builder atTheEnd() {
        return ProjectState.builder(finished());
    }

    private static ProjectState.LastRun failed(String... targets) {
        return new ProjectState.LastRun(false, Arrays.asList(targets), AT);
    }

    @Test
    void theGuidesNextStepComesFirst() {
        Guide.Facts facts = finished();
        facts.ownTests = 0;

        ProjectState.Step step = ProjectState.builder(facts).lastBuild(failed("test"))
                .unreleased(Arrays.asList("src/ontology/pizza-edit.owl")).make().next();

        assertEquals(ProjectState.Kind.GUIDE, step.getKind());
        assertEquals("tests", step.getId());
        assertEquals("tests", step.getAction());
        assertEquals("Write a test", step.getActionLabel());
    }

    @Test
    void nothingWaitsAtTheEnd() {
        ProjectState.Step step = atTheEnd().lastBuild(new ProjectState.LastRun(true,
                Collections.<String>emptyList(), AT)).make().next();

        assertEquals(ProjectState.Kind.NONE, step.getKind());
        assertNull(step.getAction());
        assertTrue(step.getWords().startsWith("Nothing waits that OntoBoard can see"),
                step.getWords());
    }

    @Test
    void aFailedBuildIsTheNextStep() {
        ProjectState.Step step = atTheEnd().lastBuild(failed("test", "reason")).make().next();

        assertEquals(ProjectState.Kind.FAILED_BUILD, step.getKind());
        assertEquals(MENU + "BuildAction", step.getAction());
        assertEquals("Build...", step.getActionLabel());
        assertTrue(step.getWords().contains("The last Build here failed: test and reason."),
                step.getWords());
    }

    @Test
    void aFailedReleaseIsTheNextStep() {
        ProjectState.Step step = atTheEnd().lastRelease(failed()).make().next();

        assertEquals(ProjectState.Kind.FAILED_RELEASE, step.getKind());
        assertEquals(MENU + "ReleaseAction", step.getAction());
        assertTrue(step.getWords().startsWith("The last Release here failed."), step.getWords());
    }

    @Test
    void aFailingQuestionIsTheNextStep() {
        ProjectState.Step step = atTheEnd().failing(Arrays.asList("Which pizzas are spicy?"))
                .make().next();

        assertEquals(ProjectState.Kind.FAILING_QUESTION, step.getKind());
        assertEquals(MENU + "BuildAction", step.getAction());
        assertTrue(step.getWords().startsWith("1 competency question is not answered:"
                + " \"Which pizzas are spicy?\"."), step.getWords());
    }

    @Test
    void aQuestionWithoutATestIsTheNextStep() {
        ProjectState.Step step = atTheEnd().withoutTest(Arrays.asList("Which cities are in"
                + " Italy?", "Which pizzas are vegetarian?")).make().next();

        assertEquals(ProjectState.Kind.NO_TEST, step.getKind());
        assertEquals(ProjectState.TEST + "Which cities are in Italy?", step.getAction());
        assertEquals("Write a test from a question...", step.getActionLabel());
        assertTrue(step.getWords().startsWith("2 competency questions have no test yet:"),
                step.getWords());
    }

    /**
     * The step names its first question (1.160.0, M18), and its button opens Write a test from a
     * question... on it, not on the first rule's words.
     */
    @Test
    void theNoTestStepNamesItsQuestion() {
        ProjectState.Step step = atTheEnd().withoutTest(Arrays.asList("Which cities are in"
                + " Italy?", "Which pizzas are vegetarian?")).make().next();

        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals("Which cities are in Italy?", step.getQuestion()),
                () -> assertEquals("Which cities are in Italy?",
                        GuideAction.questionOf(step.getAction())),
                () -> assertNull(GuideAction.questionOf("tests"), "the guide's own step: none"),
                () -> assertNull(atTheEnd().failing(Arrays.asList("Which pizzas are spicy?"))
                        .make().next().getQuestion(), "another step names none"));
    }

    @Test
    void termsWithoutADefinitionAreTheNextStep() {
        ProjectState.Step step = atTheEnd().withoutDefinition(
                Arrays.asList("pizza base", "topping", "pizza", "spicy pizza"),
                Arrays.asList("http://x/Base", "http://x/Topping", "http://x/Pizza",
                        "http://x/Spicy")).make().next();

        assertEquals(ProjectState.Kind.NO_DEFINITION, step.getKind());
        assertTrue(step.getWords().startsWith("4 of the ontology's own terms have no"
                + " definition: pizza base, topping, pizza and 1 more."), step.getWords());
        assertEquals(ProjectState.SELECT + "http://x/Base", step.getAction());
        assertEquals("Show pizza base", step.getActionLabel());
        assertEquals("http://x/Base", step.getTerm());
    }

    @Test
    void anImportNotMadeIsTheNextStep() {
        ProjectState.Step step = atTheEnd().importsNotMade(Arrays.asList("polymer, from"
                + " ChEBI")).make().next();

        assertEquals(ProjectState.Kind.IMPORT_NOT_MADE, step.getKind());
        assertEquals(MENU + "ImportTermsAction", step.getAction());
        assertTrue(step.getWords().contains("polymer, from ChEBI"), step.getWords());
    }

    @Test
    void aSheetsFindingsAreTheNextStep() {
        Map<String, Integer> one = new LinkedHashMap<String, Integer>();
        one.put("pizza-extras", 4);
        Map<String, Integer> two = new LinkedHashMap<String, Integer>(one);
        two.put("toppings", 5);

        ProjectState.Step step = atTheEnd().sheetFindings(one).make().next();
        ProjectState.Step both = atTheEnd().sheetFindings(two).make().next();

        assertEquals(ProjectState.Kind.SHEET_FINDINGS, step.getKind());
        assertEquals(MENU + "SheetEditorAction", step.getAction());
        assertTrue(step.getWords().startsWith("pizza-extras has 4 findings."), step.getWords());
        assertTrue(both.getWords().startsWith("2 sheets have 9 findings: pizza-extras 4,"
                + " toppings 5."), both.getWords());
    }

    @Test
    void changesNotReleasedAreTheNextStep() {
        ProjectState.Step step = atTheEnd().unreleased(Arrays.asList(
                "src/ontology/pizza-edit.owl")).make().next();

        assertEquals(ProjectState.Kind.UNRELEASED, step.getKind());
        assertEquals(MENU + "ReleaseAction", step.getAction());
        assertTrue(step.getWords().startsWith("1 file changed since the newest release:"
                + " src/ontology/pizza-edit.owl."), step.getWords());
    }

    /** One step, never a list: each fact taken away in turn shows the next in its order. */
    @Test
    void oneStepAtATimeInItsOrder() {
        Map<String, Integer> findings = new LinkedHashMap<String, Integer>();
        findings.put("pizza-extras", 4);
        ProjectState.Builder state = atTheEnd().lastBuild(failed("test"))
                .lastRelease(failed("prepare_release"))
                .failing(Arrays.asList("Which pizzas are spicy?"))
                .withoutTest(Arrays.asList("Which cities are in Italy?"))
                .withoutDefinition(Arrays.asList("pizza base"), Arrays.asList("http://x/Base"))
                .importsNotMade(Arrays.asList("polymer, from ChEBI"))
                .sheetFindings(findings)
                .unreleased(Arrays.asList("src/ontology/pizza-edit.owl"));
        List<ProjectState.Kind> order = new ArrayList<ProjectState.Kind>();

        order.add(state.make().next().getKind());
        state.lastBuild(null);
        order.add(state.make().next().getKind());
        state.lastRelease(null);
        order.add(state.make().next().getKind());
        state.failing(Collections.<String>emptyList());
        order.add(state.make().next().getKind());
        state.withoutTest(Collections.<String>emptyList());
        order.add(state.make().next().getKind());
        state.withoutDefinition(Collections.<String>emptyList(), Collections.<String>emptyList());
        order.add(state.make().next().getKind());
        state.importsNotMade(Collections.<String>emptyList());
        order.add(state.make().next().getKind());
        state.sheetFindings(Collections.<String, Integer>emptyMap());
        order.add(state.make().next().getKind());
        state.unreleased(Collections.<String>emptyList());
        order.add(state.make().next().getKind());

        assertEquals(Arrays.asList(ProjectState.Kind.FAILED_BUILD,
                ProjectState.Kind.FAILED_RELEASE, ProjectState.Kind.FAILING_QUESTION,
                ProjectState.Kind.NO_TEST, ProjectState.Kind.NO_DEFINITION,
                ProjectState.Kind.IMPORT_NOT_MADE, ProjectState.Kind.SHEET_FINDINGS,
                ProjectState.Kind.UNRELEASED, ProjectState.Kind.NONE), order);
    }
}
