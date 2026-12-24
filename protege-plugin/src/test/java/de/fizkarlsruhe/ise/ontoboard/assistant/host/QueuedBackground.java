package de.fizkarlsruhe.ise.ontoboard.assistant.host;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.Executor;

/** Background work held until the test runs it, in the order it was given. */
public final class QueuedBackground implements Executor {

    private final Deque<Runnable> queued = new ArrayDeque<Runnable>();

    @Override
    public synchronized void execute(Runnable work) {
        queued.addLast(work);
    }

    /** Runs what is queued, and what that queues, until nothing is left. */
    public void runAll() {
        Runnable next;
        while ((next = take()) != null) {
            next.run();
        }
    }

    /** Runs the first work queued, alone; false when nothing was queued. */
    public boolean runNext() {
        Runnable next = take();
        if (next == null) {
            return false;
        }
        next.run();
        return true;
    }

    public synchronized boolean isEmpty() {
        return queued.isEmpty();
    }

    private synchronized Runnable take() {
        return queued.pollFirst();
    }
}
