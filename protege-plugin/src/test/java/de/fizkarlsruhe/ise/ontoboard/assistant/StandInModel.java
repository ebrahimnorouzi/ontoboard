package de.fizkarlsruhe.ise.ontoboard.assistant;

import de.fizkarlsruhe.ise.ontoboard.assistant.connect.ChatRequest;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.ModelCallException;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.ModelClient;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.Reply;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.StreamListener;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The tests' one stand-in for a model (1.159.0, N9): it answers from a script and remembers what
 * it was asked. A test that needs replies gives it to a session, with
 * {@code session.setClientFactory((connection, key) -> model)}. A test that forgets is refused
 * before anything is sent, because a test run calls no address but a {@code FakeModelServer}'s.
 */
public final class StandInModel implements ModelClient {

    /** The answer's pieces, streamed in this order. */
    public List<String> deltas = new ArrayList<String>();

    /** Thrown once the pieces are streamed, when set. */
    public ModelCallException failure;

    /**
     * Run once, during the next answer: after its pieces are streamed, before it ends. It may
     * throw, as a model call that breaks would.
     */
    public Runnable whileAnswering;

    /** The last request. */
    public ChatRequest asked;

    /** Why the stand-in's answer ends: "end_turn", or "max_tokens", "length", "refusal". */
    public String stopReason = "end_turn";

    /** How many requests were made. */
    public int calls;

    /** Whether the session stopped the call. */
    public boolean stopped;

    /** A model whose answer is {@code reply}, in one piece. */
    public static StandInModel answering(String reply) {
        StandInModel model = new StandInModel();
        model.answers(reply);
        return model;
    }

    /** From now on, the answer is {@code reply}, in one piece. */
    public void answers(String reply) {
        deltas = new ArrayList<String>(Collections.singletonList(reply));
    }

    @Override
    public List<String> listModels() {
        return Collections.emptyList();
    }

    @Override
    public Reply chat(ChatRequest request, StreamListener listener) throws ModelCallException {
        asked = request;
        calls++;
        StringBuilder text = new StringBuilder();
        for (String delta : deltas) {
            listener.onText(delta);
            text.append(delta);
        }
        Runnable during = whileAnswering;
        whileAnswering = null;
        if (during != null) {
            during.run();
        }
        if (failure != null) {
            throw failure;
        }
        return new Reply(text.toString(), 10, 5, stopReason, 3);
    }

    @Override
    public void stop() {
        stopped = true;
    }
}
