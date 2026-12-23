package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantSessions;
import java.awt.event.ActionEvent;
import org.protege.editor.core.ui.view.ViewComponentPlugin;
import org.protege.editor.core.ui.workspace.TabbedWorkspace;
import org.protege.editor.core.ui.workspace.WorkspaceTab;
import org.protege.editor.core.ui.workspace.WorkspaceTabPlugin;
import org.protege.editor.core.ui.workspace.WorkspaceViewsTab;
import org.protege.editor.owl.ui.action.ProtegeOWLAction;

/**
 * OntoBoard &gt; Assistant (H4, 1.156.0): the assistant's place in the OntoBoard menu. Its column
 * was found by looking at the OntoBoard tab, and once closed only through Window &gt; Views.
 *
 * <p>Each item brings the OntoBoard tab forward with the column and asks the column, through
 * {@link AssistantSessions}, which each column registers with under its window's editor kit.
 */
public final class AssistantMenuActions {

    /** How the column's id ends: Protégé composes a view's id from the bundle and the view's. */
    static final String VIEW_ID_END = ".AssistantView";

    private AssistantMenuActions() {
    }

    /**
     * Brings the OntoBoard tab forward with its Assistant column: brought to the front where the
     * tab has it, and where it was closed, placed again as Window &gt; Views places a view - the
     * person shows where. The column, or null until it is placed: the one in that tab, where
     * another tab has a column too (F7, N6, 1.159.0).
     */
    static AssistantSessions.Column showTheColumn(TabbedWorkspace workspace, Object editorKit) {
        WorkspaceTab selected = workspace.getSelectedTab();
        if (selected != null && tabToShow(editorKit, selected, null) == selected) {
            // Asked from a tab with a column of its own - the Sheets tab (C5, 1.159.0): that
            // column, where the person is working; the OntoBoard tab is not brought forward.
            String viewId = viewId(workspace);
            if (viewId != null && selected instanceof WorkspaceViewsTab
                    && ((WorkspaceViewsTab) selected).getViewsPane().containsView(viewId)) {
                ((WorkspaceViewsTab) selected).bringViewToFront(viewId);
            }
            return AssistantSessions.columnIn(editorKit, selected);
        }
        WorkspaceTab board = boardTab(workspace);
        if (board == null) {
            return null;
        }
        workspace.setSelectedTab(board);
        String viewId = viewId(workspace);
        if (viewId == null) {
            return null;
        }
        if (board instanceof WorkspaceViewsTab
                && ((WorkspaceViewsTab) board).getViewsPane().containsView(viewId)) {
            ((WorkspaceViewsTab) board).bringViewToFront(viewId);
        } else {
            // Protégé's own placing: it does not look for the view first, so only where the tab
            // has none - asked twice, it would place a second column.
            workspace.getViewManager().showView(viewId);
        }
        return AssistantSessions.columnIn(editorKit, board);
    }

    /**
     * Which tab's column a menu item shows (C5, 1.159.0): the selected tab's, where it holds one
     * - the Sheets tab - and the OntoBoard tab's from any other. A column the person closed in
     * the Sheets tab stays closed: the OntoBoard tab's is shown.
     */
    static <T> T tabToShow(Object editorKit, T selected, T board) {
        return selected != null && AssistantSessions.columnInside(editorKit, selected) != null
                ? selected : board;
    }

    /** The OntoBoard tab, opened where it is not. */
    private static WorkspaceTab boardTab(TabbedWorkspace workspace) {
        for (WorkspaceTab tab : workspace.getWorkspaceTabs()) {
            if (tab.getId() != null && tab.getId().endsWith("OntoBoardTab")) {
                return tab;
            }
        }
        for (WorkspaceTabPlugin plugin : workspace.getOrderedPlugins()) {
            if ("OntoBoard".equals(plugin.getLabel())) {
                return workspace.addTabForPlugin(plugin);
            }
        }
        return null;
    }

    /** The assistant column's id, as this Protégé knows it. */
    private static String viewId(TabbedWorkspace workspace) {
        for (ViewComponentPlugin plugin : workspace.getViewManager().getViewComponentPlugins()) {
            if (plugin.getId() != null && plugin.getId().endsWith(VIEW_ID_END)) {
                return plugin.getId();
            }
        }
        return null;
    }

    /**
     * OntoBoard &gt; Assistant &gt; What next? (1.159.0, C6): the project's next step, worked out
     * by OntoBoard and worded in the column; with no model set up, the step and its button there.
     */
    public static final class WhatNext extends ProtegeOWLAction {
        private static final long serialVersionUID = 1L;

        @Override
        public void initialise() {
        }

        @Override
        public void dispose() {
        }

        @Override
        public void actionPerformed(ActionEvent event) {
            AssistantSessions.Column column = showTheColumn(getOWLWorkspace(), getOWLEditorKit());
            if (column != null) {
                column.whatNext();
            }
        }
    }

    /** OntoBoard &gt; Assistant &gt; Show the assistant. */
    public static final class ShowAssistant extends ProtegeOWLAction {
        private static final long serialVersionUID = 1L;

        @Override
        public void initialise() {
        }

        @Override
        public void dispose() {
        }

        @Override
        public void actionPerformed(ActionEvent event) {
            showTheColumn(getOWLWorkspace(), getOWLEditorKit());
        }
    }

    /** OntoBoard &gt; Assistant &gt; Set up a model...: the column's Settings. */
    public static final class SetUpModel extends ProtegeOWLAction {
        private static final long serialVersionUID = 1L;

        @Override
        public void initialise() {
        }

        @Override
        public void dispose() {
        }

        @Override
        public void actionPerformed(ActionEvent event) {
            AssistantSessions.Column column = showTheColumn(getOWLWorkspace(), getOWLEditorKit());
            if (column != null) {
                column.showSettings();
            }
        }
    }

    /**
     * OntoBoard &gt; Assistant &gt; Ask about the selected term...: the cursor in the question
     * box, the selected term the question's first chip.
     */
    public static final class AskAboutSelected extends ProtegeOWLAction {
        private static final long serialVersionUID = 1L;

        @Override
        public void initialise() {
        }

        @Override
        public void dispose() {
        }

        @Override
        public void actionPerformed(ActionEvent event) {
            AssistantSessions.Column column = showTheColumn(getOWLWorkspace(), getOWLEditorKit());
            if (column != null) {
                // Says in the column what to do when no term is selected.
                column.askAboutSelected();
            }
        }
    }
}
