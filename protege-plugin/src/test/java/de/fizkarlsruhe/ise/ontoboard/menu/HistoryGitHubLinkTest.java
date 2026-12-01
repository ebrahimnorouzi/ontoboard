package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/**
 * A row of History leads to its release on GitHub (1.155.0, asked by the user): the tag's files
 * there, or the release's folder where the release is a folder only.
 */
class HistoryGitHubLinkTest {

    @Test
    void aTaggedReleaseLeadsToItsTag() {
        assertEquals("https://github.com/ISE-FIZKarlsruhe/mwo/tree/v3.0.2",
                HistoryAction.gitHubLink("ISE-FIZKarlsruhe/mwo", "v3.0.2", null));
    }

    @Test
    void aReleaseThatIsAFolderOnlyLeadsToTheFolder() {
        assertEquals("https://github.com/kitchen-lab/egg/tree/HEAD/releases/2026-11-19",
                HistoryAction.gitHubLink("kitchen-lab/egg", null, "2026-11-19"));
    }

    @Test
    void aTagIsWrittenAsAPathCanHoldIt() {
        assertEquals("https://github.com/kitchen-lab/egg/tree/release%201.0%2Bfinal",
                HistoryAction.gitHubLink("kitchen-lab/egg", "release 1.0+final", null));
    }

    /** No GitHub origin, or a row that is no release - what is open: no link. */
    @Test
    void withoutGitHubOrAReleaseThereIsNoLink() {
        assertNull(HistoryAction.gitHubLink(null, "v1.0.0", null));
        assertNull(HistoryAction.gitHubLink("kitchen-lab/egg", null, null));
    }

    /**
     * A6 (1.156.0): a release whose files GitHub keeps - ODK v1.6.1 keeps release files out of
     * git - opens at its release page, where they are; the tag's tree showed none of them.
     */
    @Test
    void releasesWithAssetsOpenTheReleasePage() {
        assertEquals("https://github.com/kitchen-lab/egg/releases/tag/v1.1.0",
                HistoryAction.linkFor("kitchen-lab/egg", "v1.1.0", true));
        assertEquals("https://github.com/kitchen-lab/egg/tree/v1.1.0",
                HistoryAction.linkFor("kitchen-lab/egg", "v1.1.0", false));
        assertEquals("https://github.com/kitchen-lab/egg/releases/tag/release%201.0",
                HistoryAction.linkFor("kitchen-lab/egg", "release 1.0", true));
        assertNull(HistoryAction.linkFor(null, "v1.1.0", true));
    }

    /** A6 (1.156.0): Swing tells a double-click as two clicks, and the browser opened twice. */
    @Test
    void aDoubleClickOpensOnce() {
        java.util.List<String> opened = new java.util.ArrayList<String>();
        javax.swing.JTable table = versions();
        HistoryAction.VersionClicks clicks = new HistoryAction.VersionClicks(table,
                row -> "https://github.com/kitchen-lab/egg/tree/v1.0." + row, opened::add);

        clicks.mouseClicked(click(table, onTheText(table, 0), 1));
        clicks.mouseClicked(click(table, onTheText(table, 0), 2));

        assertEquals(java.util.Collections.singletonList(
                "https://github.com/kitchen-lab/egg/tree/v1.0.0"), opened);
    }

    /** A6 (1.156.0): a click in the version's cell beside its text is a click on the row. */
    @Test
    void aClickBesideTheTextOpensNothing() {
        java.util.List<String> opened = new java.util.ArrayList<String>();
        javax.swing.JTable table = versions();
        HistoryAction.VersionClicks clicks = new HistoryAction.VersionClicks(table,
                row -> "https://github.com/kitchen-lab/egg/tree/v1.0." + row, opened::add);
        java.awt.Rectangle cell = table.getCellRect(1, 0, false);

        clicks.mouseClicked(click(table,
                new java.awt.Point(cell.x + cell.width - 4, cell.y + cell.height / 2), 1));

        assertEquals(java.util.Collections.<String>emptyList(), opened);
        clicks.mouseClicked(click(table, onTheText(table, 1), 1));
        assertEquals(java.util.Collections.singletonList(
                "https://github.com/kitchen-lab/egg/tree/v1.0.1"), opened);
    }

    /** Two versions, as History's first column shows them, at History's width for it. */
    private static javax.swing.JTable versions() {
        javax.swing.JTable table = new javax.swing.JTable(new javax.swing.table.DefaultTableModel(
                new Object[][] {{"1.0.0", "a"}, {"1.0.1", "b"}}, new Object[] {"Version", "Terms"}));
        table.setRowHeight(24);
        table.getColumnModel().getColumn(0).setPreferredWidth(110);
        table.getColumnModel().getColumn(0).setWidth(110);
        table.getColumnModel().getColumn(1).setWidth(290);
        table.setSize(400, 48);
        table.doLayout();
        return table;
    }

    /** A point on the version's text: just inside the cell's left edge, half way down. */
    private static java.awt.Point onTheText(javax.swing.JTable table, int row) {
        java.awt.Rectangle cell = table.getCellRect(row, 0, false);
        return new java.awt.Point(cell.x + 6, cell.y + cell.height / 2);
    }

    private static java.awt.event.MouseEvent click(javax.swing.JTable table, java.awt.Point at,
            int count) {
        return new java.awt.event.MouseEvent(table, java.awt.event.MouseEvent.MOUSE_CLICKED,
                System.currentTimeMillis(), 0, at.x, at.y, count, false,
                java.awt.event.MouseEvent.BUTTON1);
    }
}
