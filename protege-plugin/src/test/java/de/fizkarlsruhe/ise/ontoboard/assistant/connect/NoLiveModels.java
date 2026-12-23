package de.fizkarlsruhe.ise.ontoboard.assistant.connect;

import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestPlan;

/**
 * Keeps every test away from a live model (1.159.0, N9). Before the first test, the run tells the
 * model clients to call no address but those its {@link FakeModelServer}s register. A test that
 * forgets its stand-in is then refused before anything is sent, instead of reaching whatever
 * answers at its connection's address: on a developer's machine, often their own Ollama.
 *
 * <p>Registered through {@code META-INF/services}, as {@code OwnSettingsOff} is, so it holds for
 * every run of the JUnit Platform: Maven's two, the scaled one included, and an IDE's.
 */
public class NoLiveModels implements TestExecutionListener {

    @Override
    public void testPlanExecutionStarted(TestPlan testPlan) {
        FakeModelServer.guardTheRun();
    }
}
