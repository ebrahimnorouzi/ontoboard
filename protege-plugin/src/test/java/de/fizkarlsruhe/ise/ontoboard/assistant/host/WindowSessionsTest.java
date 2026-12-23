package de.fizkarlsruhe.ise.ontoboard.assistant.host;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.session.AssistantSession;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.OWLOntologyID;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.model.SetOntologyID;

/**
 * C5 (1.159.0): a window's assistant columns - the OntoBoard tab's and the Sheets tab's - show one
 * conversation per ontology, not one each. A conversation is stopped when the last column showing
 * the window's conversations closes, a notice goes to the columns that show its conversation, and
 * another window has conversations of its own. F11's stale session and the ID follow (N6,
 * 1.159.0) moved here from the column with the sessions.
 */
class WindowSessionsTest {

    /** A conversation, as far as the window's store sees one. */
    private static final class Talk {
        private final OWLOntology ontology;
        private boolean stopped;

        private Talk(OWLOntology ontology) {
            this.ontology = ontology;
        }
    }

    /** A column: what it shows, and the notices it was given. */
    private static final class Column implements WindowSessions.Viewer<Talk> {
        private Talk shows;
        private final List<String> notices = new ArrayList<String>();
        private int settingsChanged;

        @Override
        public Talk shown() {
            return shows;
        }

        @Override
        public void notice(String text) {
            notices.add(text);
        }

        @Override
        public void settingsChanged() {
            settingsChanged++;
        }
    }

    private static WindowSessions<Talk> window() {
        return new WindowSessions<Talk>(talk -> talk.stopped = true, talk -> talk.ontology);
    }

    private static OWLOntology ontology(OWLOntologyManager manager, String iri) throws Exception {
        return manager.createOntology(IRI.create(iri));
    }

    private static OWLOntology ontology(String iri) throws Exception {
        return ontology(OWLManager.createOWLOntologyManager(), iri);
    }

    @Test
    void twoColumnsInOneWindowShowOneConversation() throws Exception {
        WindowSessions<Talk> window = window();
        Column board = new Column();
        Column sheets = new Column();
        window.join(board);
        window.join(sheets);
        final OWLOntology pizza = ontology("http://example.org/pizza");
        final int[] made = {0};
        Talk first = window.sessionFor(pizza, () -> {
            made[0]++;
            return new Talk(pizza);
        });
        Talk second = window.sessionFor(pizza, () -> {
            made[0]++;
            return new Talk(pizza);
        });
        assertNotNull(first);
        assertSame(first, second, "the Sheets tab's column shows the OntoBoard tab's conversation");
        assertEquals(1, made[0], "one conversation made for the ontology");
        assertEquals(Collections.singletonList(first), new ArrayList<Talk>(window.sessions()));
    }

    @Test
    void theLastColumnToCloseStopsTheConversations() throws Exception {
        WindowSessions<Talk> window = window();
        Column board = new Column();
        Column sheets = new Column();
        window.join(board);
        window.join(sheets);
        final OWLOntology pizza = ontology("http://example.org/pizza");
        Talk talk = window.sessionFor(pizza, () -> new Talk(pizza));
        ExecutorService work = window.background();
        ExecutorService checks = window.checker();

        assertFalse(window.leave(sheets), "the OntoBoard tab's column still shows it");
        assertFalse(talk.stopped);
        assertFalse(work.isShutdown());
        assertSame(talk, window.sessionFor(pizza, () -> new Talk(pizza)),
                "closing the Sheets column keeps the conversation");

        assertTrue(window.leave(board), "the last column closed");
        assertTrue(talk.stopped, "an answer in flight is stopped with the last column");
        assertTrue(work.isShutdown());
        assertTrue(checks.isShutdown());
        assertTrue(window.sessions().isEmpty());
    }

    @Test
    void aNoticeReachesTheColumnsShowingItsConversation() throws Exception {
        WindowSessions<Talk> window = window();
        Column board = new Column();
        Column sheets = new Column();
        window.join(board);
        window.join(sheets);
        final OWLOntology pizza = ontology("http://example.org/pizza");
        final OWLOntology egg = ontology("http://example.org/egg");
        board.shows = window.sessionFor(pizza, () -> new Talk(pizza));
        sheets.shows = window.sessionFor(egg, () -> new Talk(egg));

        window.say(board.shows, "Conversation saved.");
        assertEquals(Collections.singletonList("Conversation saved."), board.notices);
        assertTrue(sheets.notices.isEmpty(), "a column showing another ontology is not told");

        // Shown by none of them: every column hears it rather than none.
        Talk unseen = new Talk(pizza);
        window.say(unseen, "Not saved: the folder is read-only.");
        assertEquals("Not saved: the folder is read-only.", board.notices.get(1));
        assertEquals(Collections.singletonList("Not saved: the folder is read-only."),
                sheets.notices);
    }

    @Test
    void anotherWindowHasItsOwnConversations() {
        Object oneWindow = new Object();
        Object another = new Object();
        WindowSessions<AssistantSession> first = WindowSessions.of(oneWindow);
        assertSame(first, WindowSessions.of(oneWindow), "one store for a window");
        assertNotSame(first, WindowSessions.of(another), "another window has its own");

        WindowSessions.Viewer<AssistantSession> column = new WindowSessions.Viewer<AssistantSession>() {
            @Override
            public AssistantSession shown() {
                return null;
            }

            @Override
            public void notice(String text) {
            }
        };
        first.join(column);
        assertTrue(first.leave(column));
        assertNotSame(first, WindowSessions.of(oneWindow),
                "a column opened after the last one closed starts afresh");
    }

    /**
     * A model set up in the Sheets tab's column is the OntoBoard tab's too: that column no longer
     * says the assistant needs a model. The column the change was made in has already followed it.
     */
    @Test
    void aSettingsChangeInOneColumnReachesTheOthers() {
        WindowSessions<Talk> window = window();
        Column board = new Column();
        Column sheets = new Column();
        Column third = new Column();
        window.join(board);
        window.join(sheets);
        window.join(third);

        window.settingsChanged(sheets);

        assertEquals(1, board.settingsChanged);
        assertEquals(1, third.settingsChanged);
        assertEquals(0, sheets.settingsChanged, "the column it was made in has followed it");
    }

    /** F11 (N6, 1.159.0), now the window's: an ontology removed and its file opened again. */
    @Test
    void aRemovedOntologyOpenedAgainGetsAConversationOfItsOwn() throws Exception {
        WindowSessions<Talk> window = window();
        Column board = new Column();
        window.join(board);
        final OWLOntology removed = ontology("http://example.org/pizza");
        Talk old = window.sessionFor(removed, () -> new Talk(removed));
        BoardPreviews drawn = new BoardPreviews(() -> null, null);
        window.preview(old, drawn);
        assertSame(drawn, window.previewOf(old));

        final OWLOntology reopened = ontology("http://example.org/pizza");
        Talk fresh = window.sessionFor(reopened, () -> new Talk(reopened));
        assertNotSame(old, fresh);
        assertTrue(old.stopped, "the removed ontology's conversation is stopped");
        assertNull(window.previewOf(old), "and its answers are no longer drawn");
        assertSame(reopened, fresh.ontology);
    }

    /** The ID follow (review 1.153.0 reasoner-01), now the window's. */
    @Test
    void aNewOntologyIriKeepsTheConversation() throws Exception {
        WindowSessions<Talk> window = window();
        window.join(new Column());
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        final OWLOntology pizza = ontology(manager, "http://example.org/pizza");
        Talk talk = window.sessionFor(pizza, () -> new Talk(pizza));
        List<OWLOntologyChange> changes = Collections.<OWLOntologyChange>singletonList(
                new SetOntologyID(pizza, new OWLOntologyID(
                        com.google.common.base.Optional.of(
                                IRI.create("http://example.org/pizzeria")),
                        com.google.common.base.Optional.<IRI>absent())));
        manager.applyChanges(changes);
        window.follow(changes);
        assertSame(talk, window.sessionFor(pizza, () -> new Talk(pizza)));
    }
}
