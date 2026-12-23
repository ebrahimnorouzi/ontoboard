package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * H4 (1.156.0): the assistant had no place in the OntoBoard menu - its column was found by
 * looking at the OntoBoard tab, and once closed, through Window > Views. OntoBoard > Assistant
 * holds three items.
 */
class AssistantMenuActionsTest {

    private static Map<String, Element> extensions() throws Exception {
        org.w3c.dom.Document document;
        try (InputStream in = AssistantMenuActionsTest.class.getResourceAsStream("/plugin.xml")) {
            assertNotNull(in, "plugin.xml missing from the built classpath");
            document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in);
        }
        Map<String, Element> byId = new HashMap<String, Element>();
        NodeList all = document.getElementsByTagName("extension");
        for (int i = 0; i < all.getLength(); i++) {
            Element extension = (Element) all.item(i);
            byId.put(extension.getAttribute("id"), extension);
        }
        return byId;
    }

    private static String valueOf(Element extension, String tag) {
        NodeList found = extension.getElementsByTagName(tag);
        return found.getLength() == 0 ? null : ((Element) found.item(0)).getAttribute("value");
    }

    @Test
    void theFourItemsAreInPluginXml() throws Exception {
        Map<String, Element> byId = extensions();
        Element menu = byId.get("menu.OntoBoard.assistant");
        assertNotNull(menu, "no OntoBoard > Assistant");
        assertEquals("Assistant", valueOf(menu, "name"));
        assertTrue(valueOf(menu, "path").startsWith("ontoboard.menu.OntoBoard/"),
                valueOf(menu, "path"));

        String[][] items = {
            {"menu.OntoBoard.assistant.show", "Show the assistant",
                AssistantMenuActions.ShowAssistant.class.getName()},
            {"menu.OntoBoard.assistant.setup", "Set up a model...",
                AssistantMenuActions.SetUpModel.class.getName()},
            {"menu.OntoBoard.assistant.ask", "Ask about the selected term...",
                AssistantMenuActions.AskAboutSelected.class.getName()},
            {"menu.OntoBoard.assistant.next", "What next?",
                AssistantMenuActions.WhatNext.class.getName()}};
        for (String[] item : items) {
            Element entry = byId.get(item[0]);
            assertNotNull(entry, item[0]);
            assertEquals(item[1], valueOf(entry, "name"), item[0]);
            assertTrue(valueOf(entry, "path").startsWith("ontoboard.menu.OntoBoard.assistant/"),
                    item[0] + ": " + valueOf(entry, "path"));
            assertEquals(item[2], valueOf(entry, "class"), item[0]);
            assertTrue(valueOf(entry, "toolTip") != null
                    && !valueOf(entry, "toolTip").trim().isEmpty(), item[0] + " says what it does");
        }
    }

    /** The self-test names the four among the items it does not run, and why. */
    @Test
    void theSelfTestListsTheFourItems() {
        String said = String.join("\n", SelfTestAction.skippedWithReasons());

        assertTrue(said.contains("Assistant > Show the assistant, Set up a model..., Ask about "
                + "the selected term..., What next?"), said);
    }

    /**
     * C5 (1.159.0): asked from a tab that holds an assistant column - the Sheets tab - the item
     * shows that column, where the person is working; from any other tab, the OntoBoard tab's,
     * as before. A Sheets column the person closed stays closed: the OntoBoard tab's is shown.
     */
    @Test
    void askingFromATabWithAColumnShowsThatColumn() {
        Object window = new Object();
        String sheets = "the Sheets tab";
        String board = "the OntoBoard tab";
        String entities = "the Entities tab";
        de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantSessions.Column inBoard =
                columnIn(board);
        de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantSessions.Column inSheets =
                columnIn(sheets);
        de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantSessions.register(window, inBoard);
        de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantSessions.register(window, inSheets);
        try {
            assertSame(sheets, AssistantMenuActions.tabToShow(window, sheets, board));
            assertSame(board, AssistantMenuActions.tabToShow(window, entities, board));
            assertSame(board, AssistantMenuActions.tabToShow(window, board, board));
            assertSame(board, AssistantMenuActions.tabToShow(window, null, board));

            de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantSessions.unregister(window,
                    inSheets);
            assertSame(board, AssistantMenuActions.tabToShow(window, sheets, board),
                    "the Sheets column closed: the OntoBoard tab's");
        } finally {
            de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantSessions.unregister(window);
        }
    }

    /** A column that is inside one tab only. */
    private static de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantSessions.Column columnIn(
            final Object tab) {
        return new de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantSessions.Column() {
            @Override
            public void showSettings() {
            }

            @Override
            public boolean askAboutSelected() {
                return true;
            }

            @Override
            public void explain(java.util.List<
                    de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem> items,
                    String question) {
            }

            @Override
            public boolean isIn(Object container) {
                return container == tab;
            }
        };
    }
}
