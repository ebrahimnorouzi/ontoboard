package de.fizkarlsruhe.ise.ontoboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

/**
 * D17 (1.156.0): the first New subclass... under IAO's document kept Protégé from answering. A
 * probe's samples of the event thread named Protégé 5.6's annotation renderer building its link
 * registries there on first use - the bundled Bioregistry, and identifiers.org's whole registry
 * downloaded - so they are built ahead, on a thread of their own, when the board opens a project.
 */
class ProtegeWarmUpTest {

    static final List<String> CALLED = Collections.synchronizedList(new ArrayList<String>());

    /** Stands in for Protégé's Bioregistry: says on which thread it was built. */
    public static final class FakeRegistry {
        private FakeRegistry() {
        }

        public static Object getInstance() {
            CALLED.add(SwingUtilities.isEventDispatchThread() ? "on the event thread"
                    : "off the event thread");
            return null;
        }
    }

    @Test
    void theWarmUpRunsOffTheEventThreadWhenAProjectOpens() throws Exception {
        CALLED.clear();
        Thread[] started = new Thread[1];
        List<String[]> targets = Arrays.asList(
                new String[] {FakeRegistry.class.getName(), "getInstance"},
                // Protégé 5.5.0 has none of these: a class that is not there is passed over.
                new String[] {"org.protege.editor.owl.model.NoSuchRegistry", "get"});

        SwingUtilities.invokeAndWait(() -> started[0] = ProtegeWarmUp.start(
                ProtegeWarmUpTest.class.getClassLoader(), targets));
        started[0].join(10_000);

        assertTrue(started[0].isDaemon(), "a daemon thread, which never holds Protégé open");
        assertEquals(Arrays.asList("off the event thread"), CALLED);
    }

    /**
     * identifiers.org's registry is a download: asked for ahead only when Protégé would download
     * it itself - its "use online link extractors" preference on - and never otherwise.
     */
    @Test
    void identifiersOrgIsAskedOnlyWhenProtegeMayGoOnline() {
        List<String> offline = new ArrayList<String>();
        for (String[] target : ProtegeWarmUp.registriesToWarm(false)) {
            offline.add(target[0]);
        }
        List<String> online = new ArrayList<String>();
        for (String[] target : ProtegeWarmUp.registriesToWarm(true)) {
            online.add(target[0]);
        }

        assertEquals(Arrays.asList("org.protege.editor.owl.model.bioregistry.Bioregistry"),
                offline);
        assertEquals(Arrays.asList("org.protege.editor.owl.model.bioregistry.Bioregistry",
                "org.protege.editor.owl.model.identifiers.IdentifiersDotOrgManager"), online);
        // Protégé 5.5.0, which the tests compile against, has no such preference: not online.
        assertEquals(false, ProtegeWarmUp.onlineLinksAllowed(getClass().getClassLoader()));
    }
}
