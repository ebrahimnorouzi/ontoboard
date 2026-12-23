package de.fizkarlsruhe.ise.ontoboard.assistant.host;

import de.fizkarlsruhe.ise.ontoboard.assistant.session.AssistantSession;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.OWLOntologyID;

/**
 * The assistant's conversations in one Prot&eacute;g&eacute; window: one per ontology, shown by
 * every Assistant column the window has (C5, 1.159.0). The Sheets tab's column and the OntoBoard
 * tab's are two views of the same conversation - its turns, its cards, its context - not two
 * conversations about one ontology, which is what each column keeping its own made of them.
 *
 * <p>The window is its editor kit, held weakly as {@link AssistantSessions} holds it. The store
 * lives while a column has joined it: the last column to close stops the conversations - an
 * answer in flight with them - and the two threads they ran on, as a column closing did when each
 * had its own. A column opened after that starts afresh.
 *
 * <p>F11's stale conversation (N6, 1.159.0) and the ID follow (review 1.153.0 reasoner-01) moved
 * here with the conversations: an ontology removed and its file opened again gets a conversation
 * of its own, and a new ontology IRI keeps the one it had.
 *
 * <p>Generic in the conversation only so its rules can be tested without a model or a window;
 * Prot&eacute;g&eacute; uses {@link #of(Object)}.
 */
public final class WindowSessions<S> {

    /** A column showing the window's conversations. */
    public interface Viewer<S> {
        /** The conversation it shows now, or null. */
        S shown();

        /** A line for the person, in the column's notice line. */
        void notice(String text);

        /** Settings were changed in another of the window's columns. */
        default void settingsChanged() {
        }
    }

    private static final Map<Object, WindowSessions<AssistantSession>> WINDOWS =
            Collections.synchronizedMap(
                    new WeakHashMap<Object, WindowSessions<AssistantSession>>());

    private final Map<OWLOntologyID, S> sessions = new HashMap<OWLOntologyID, S>();
    /** By conversation: which of its answers the window's board draws (N10, 1.158.0). */
    private final Map<S, BoardPreviews> previews = new IdentityHashMap<S, BoardPreviews>();
    private final List<Viewer<S>> viewers = new CopyOnWriteArrayList<Viewer<S>>();
    private final Consumer<S> stop;
    private final Function<S, OWLOntology> madeFor;
    private ExecutorService background;
    /** Reasoner checks of proposed removals, apart from model calls (1.138.0, review I4). */
    private ExecutorService checker;

    WindowSessions(Consumer<S> stop, Function<S, OWLOntology> madeFor) {
        this.stop = stop;
        this.madeFor = madeFor;
    }

    /** The conversations of the window this editor kit is. */
    public static WindowSessions<AssistantSession> of(Object editorKit) {
        synchronized (WINDOWS) {
            WindowSessions<AssistantSession> window = WINDOWS.get(editorKit);
            if (window == null) {
                window = new WindowSessions<AssistantSession>(AssistantSession::stop,
                        AssistantSession::ontology);
                WINDOWS.put(editorKit, window);
            }
            return window;
        }
    }

    /**
     * This ontology's conversation, made by {@code make} the first time a column needs it. A
     * conversation made for another object with the same ID - the ontology removed and its file
     * opened again - is stopped and not drawn any more: an Accept would change the removed object
     * while the open one stayed as it was.
     */
    public synchronized S sessionFor(OWLOntology ontology, Supplier<S> make) {
        S stale = OntologyIds.takeStale(sessions, ontology, madeFor);
        if (stale != null) {
            stop.accept(stale);
            previews.remove(stale);
        }
        S session = sessions.get(ontology.getOntologyID());
        if (session == null) {
            session = make.get();
            sessions.put(ontology.getOntologyID(), session);
        }
        return session;
    }

    /**
     * A new ontology IRI or version IRI keeps the conversation. Each column hears an edit and
     * passes it on, so this is heard once for each: the second time there is nothing left to move.
     */
    public synchronized void follow(List<? extends OWLOntologyChange> changes) {
        OntologyIds.follow(sessions, changes);
    }

    /** The window's conversations, a copy. */
    public synchronized Collection<S> sessions() {
        return new ArrayList<S>(sessions.values());
    }

    /** What draws this conversation's answers on the window's board. */
    public synchronized void preview(S session, BoardPreviews board) {
        previews.put(session, board);
    }

    public synchronized BoardPreviews previewOf(S session) {
        return session == null ? null : previews.get(session);
    }

    /** Every conversation's board preview, a copy. */
    public synchronized Collection<BoardPreviews> previews() {
        return new ArrayList<BoardPreviews>(previews.values());
    }

    /** A column opened: it shows the window's conversations until it {@link #leave}s. */
    public void join(Viewer<S> viewer) {
        if (viewer != null && !viewers.contains(viewer)) {
            viewers.add(viewer);
        }
    }

    /**
     * A column closed. The last one stops every conversation, and the threads they ran on, and
     * the window starts afresh with the next column; true when it was the last.
     */
    public boolean leave(Viewer<S> viewer) {
        viewers.remove(viewer);
        if (!viewers.isEmpty()) {
            return false;
        }
        List<S> stopping;
        synchronized (this) {
            stopping = new ArrayList<S>(sessions.values());
            sessions.clear();
            previews.clear();
            if (background != null) {
                background.shutdownNow();
                background = null;
            }
            if (checker != null) {
                checker.shutdownNow();
                checker = null;
            }
        }
        for (S session : stopping) {
            stop.accept(session);
        }
        synchronized (WINDOWS) {
            WINDOWS.values().remove(this);
        }
        return true;
    }

    /** The thread the conversations call their models on. */
    public synchronized ExecutorService background() {
        if (background == null) {
            background = daemon("OntoBoard assistant");
        }
        return background;
    }

    /** The thread the conversations check proposed removals with the reasoner on. */
    public synchronized ExecutorService checker() {
        if (checker == null) {
            checker = daemon("OntoBoard assistant checks");
        }
        return checker;
    }

    private static ExecutorService daemon(final String name) {
        return Executors.newSingleThreadExecutor(work -> {
            Thread thread = new Thread(work, name);
            thread.setDaemon(true);
            return thread;
        });
    }

    /**
     * A notice about a conversation - a saved one, a save that failed - to the columns that show
     * it; to every column when none does, rather than to none. It went to the column that had
     * made the conversation, which could be closed by then.
     */
    public void say(S session, String text) {
        List<Viewer<S>> showing = new ArrayList<Viewer<S>>();
        for (Viewer<S> viewer : viewers) {
            if (session != null && viewer.shown() == session) {
                showing.add(viewer);
            }
        }
        for (Viewer<S> viewer : showing.isEmpty() ? viewers : showing) {
            viewer.notice(text);
        }
    }

    /**
     * Settings changed in one column - a model set up, a role chosen - reach the window's others:
     * the preferences are one, and the OntoBoard tab's column went on saying the assistant needed
     * a model after one was set up in the Sheets tab's. The column it was made in has followed it.
     */
    public void settingsChanged(Viewer<S> from) {
        for (Viewer<S> viewer : viewers) {
            if (viewer != from) {
                viewer.settingsChanged();
            }
        }
    }
}
