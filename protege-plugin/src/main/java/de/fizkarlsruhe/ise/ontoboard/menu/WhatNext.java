package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedStep;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.semanticweb.owlapi.model.IRI;

/**
 * What next? (1.159.0, C6): the project's state as the chip the assistant is asked about - what
 * OntoBoard found, and the one next step with its button, the only step a card may run - and,
 * for a term to define, the term's own chip. With no model, the column shows the same step.
 */
public final class WhatNext {

    /** How many items of a list the chip names: the terms without a definition, the questions. */
    static final int FIRST = 10;

    private WhatNext() {
    }

    /** The step as the assistant is offered it, and as the column shows it with no model. */
    public static ProposedStep offered(ProjectState.Step step) {
        return ProposedStep.offered(step.getId(), step.getTitle(), step.getWords(),
                step.getAction(), step.getActionLabel());
    }

    /** The "Project state" chip: what OntoBoard found, and the next step, offered alone. */
    public static ContextItem chip(ProjectState state) {
        return chip(state, Collections.<String>emptyList());
    }

    /**
     * The chip, naming the tests this conversation's cards wrote that are not there now
     * (1.160.0, M37): moved or removed since, outside the assistant.
     */
    public static ContextItem chip(ProjectState state, List<String> gone) {
        ProjectState.Step next = state.next();
        return ContextItem.projectState(describe(state, next, gone), next.getAction() == null
                ? Collections.<ProposedStep>emptyList()
                : Collections.singletonList(offered(next)));
    }

    /** What What next? sends: the chip, and for a term to define, that term's own chip. */
    public static List<ContextItem> chips(ProjectState state) {
        return chips(state, Collections.<String>emptyList());
    }

    /** The chips, naming the tests this conversation's cards wrote that are gone (M37). */
    public static List<ContextItem> chips(ProjectState state, List<String> gone) {
        List<ContextItem> chips = new ArrayList<ContextItem>();
        chips.add(chip(state, gone));
        ProjectState.Step next = state.next();
        if (next.getKind() == ProjectState.Kind.NO_DEFINITION && next.getTerm() != null) {
            chips.add(ContextItem.term(IRI.create(next.getTerm()), false));
        }
        return chips;
    }

    /** The chip's text: the step, its button, then every fact OntoBoard found. */
    static String describe(ProjectState state, ProjectState.Step next) {
        return describe(state, next, Collections.<String>emptyList());
    }

    /** The chip's text, naming the tests this conversation's cards wrote that are gone (M37). */
    static String describe(ProjectState state, ProjectState.Step next, List<String> gone) {
        StringBuilder out = new StringBuilder();
        out.append("The next step, worked out by OntoBoard: ").append(next.getTitle())
                .append('\n').append(next.getWords()).append('\n');
        if (next.getAction() == null) {
            out.append("No button does it: there is nothing to run.\n");
        } else {
            out.append("Its button: ").append(next.getActionLabel())
                    .append(". A run block offers to press it, with step: ").append(next.getId())
                    .append('\n');
        }
        // 1.160.0, M37: read now, so a file changed outside this conversation reads as it is.
        out.append("\nWhat OntoBoard found, read from the project's files now:\n");
        out.append("- The last Build here: ").append(run(state.getLastBuild())).append('\n');
        out.append("- The last Release here: ").append(run(state.getLastRelease())).append('\n');
        out.append("- Questions not answered: ").append(listed(quoted(state.getFailing())))
                .append('\n');
        out.append("- Questions with no test: ").append(listed(quoted(state.getWithoutTest())))
                .append('\n');
        List<String> labels = state.withoutDefinitionLabels();
        List<String> iris = state.withoutDefinitionIris();
        out.append("- Own terms without a definition: ")
                .append(labels.isEmpty() ? "none" : Integer.toString(labels.size())).append('\n');
        for (int i = 0; i < labels.size() && i < FIRST; i++) {
            out.append("  - ").append(labels.get(i))
                    .append(i < iris.size() ? " <" + iris.get(i) + ">" : "").append('\n');
        }
        if (labels.size() > FIRST) {
            out.append("  - and ").append(labels.size() - FIRST).append(" more\n");
        }
        out.append("- Terms chosen to reuse whose import was not made: ")
                .append(listed(state.getImportsNotMade())).append('\n');
        // 1.160.0, F3: the open editor's, or read from the sheet files before the tab is shown.
        out.append("- The sheets' findings: ").append(findings(state.getSheetFindings()))
                .append('\n');
        out.append("- Files changed since the newest release: ")
                .append(listed(state.getUnreleased())).append('\n');
        if (gone != null && !gone.isEmpty()) {
            out.append("- Tests a card of this conversation wrote that are not there now: ")
                    .append(listed(gone)).append(" (moved or removed since, outside the"
                            + " assistant)\n");
        }
        if (!state.getUnread().isEmpty()) {
            // 1.160.0, M25: a "none" above may only mean it could not be read.
            out.append("- OntoBoard could not read: ").append(String.join("; ",
                    state.getUnread())).append(". What depends on it above is not known.\n");
        }
        return out.toString().trim();
    }

    private static String run(ProjectState.LastRun run) {
        if (run == null) {
            return "none recorded on this machine";
        }
        return run.isSucceeded() ? "passed" : run.getFailed().isEmpty() ? "failed"
                : "failed: " + ProjectState.named(run.getFailed());
    }

    private static List<String> quoted(List<String> items) {
        List<String> each = new ArrayList<String>();
        for (String item : items) {
            each.add("\"" + item + "\"");
        }
        return each;
    }

    /** "none", or the first few joined, and how many more. */
    private static String listed(List<String> items) {
        if (items.isEmpty()) {
            return "none";
        }
        List<String> shown = items.size() > FIRST ? items.subList(0, FIRST) : items;
        return String.join(", ", shown)
                + (items.size() > FIRST ? " and " + (items.size() - FIRST) + " more" : "");
    }

    private static String findings(Map<String, Integer> bySheet) {
        List<String> each = new ArrayList<String>();
        for (Map.Entry<String, Integer> sheet : bySheet.entrySet()) {
            if (sheet.getValue() != null && sheet.getValue() > 0) {
                each.add(sheet.getKey() + " " + sheet.getValue());
            }
        }
        return each.isEmpty() ? "none" : String.join(", ", each);
    }
}
