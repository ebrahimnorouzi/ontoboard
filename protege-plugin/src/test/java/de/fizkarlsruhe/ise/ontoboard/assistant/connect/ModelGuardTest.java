package de.fizkarlsruhe.ise.ontoboard.assistant.connect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.MiniPizza;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.AssistantSession;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.OntologyAccess;
import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * No test can reach a live model (1.159.0, N9). A session given no stand-in calls its
 * connection's address for real. In a test run the model clients refuse every address but those a
 * {@link FakeModelServer} registered, before anything is sent: so a test that forgets its stand-in
 * cannot reach a real model, such as an Ollama on the developer's own machine.
 */
class ModelGuardTest {

    private final OWLOntology pizza = MiniPizza.load();

    @Test
    void aSessionWithoutAStandInCallsNoModel() throws Exception {
        try (ServerSocket nobodyRegistered =
                new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            AtomicInteger reached = new AtomicInteger();
            Thread accepting = new Thread(() -> {
                while (!nobodyRegistered.isClosed()) {
                    // Each connection is counted and closed at once, so that a call that does get
                    // through fails fast instead of waiting for an answer.
                    try (Socket came = nobodyRegistered.accept()) {
                        reached.incrementAndGet();
                    } catch (IOException closed) {
                        return;
                    }
                }
            }, "ModelGuardTest: an address no FakeModelServer registered");
            accepting.setDaemon(true);
            accepting.start();
            String address = "127.0.0.1:" + nobodyRegistered.getLocalPort();

            AssistantSession session = new AssistantSession(new OntologyAccess() {
                @Override
                public OWLOntology ontology() {
                    return pizza;
                }

                @Override
                public IRI selected() {
                    return MiniPizza.iri("VegetarianPizza");
                }

                @Override
                public File ontologyFile() {
                    return null;
                }
            }, Runnable::run, Runnable::run);
            session.setRole("Ontology expert", "ROLE");
            session.setConfirmer((host, tokens, subject) -> true);
            session.setConnection(Connection.of("Ollama", ConnectionKind.OLLAMA)
                    .withBaseUrl("http://" + address).withModel("llama3.1"), "");

            session.send("What is a vegetarian pizza?");

            assertEquals(0, reached.get(), "a connection reached " + address
                    + ", which no FakeModelServer registered");
            assertFalse(session.isBusy());
            String error = session.turns().get(0).getError();
            assertNotNull(error, "the call is refused, and the turn says so");
            assertTrue(error.contains(address), error);
        }
    }
}
