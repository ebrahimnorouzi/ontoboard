package de.fizkarlsruhe.ise.ontoboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Builds ahead, on a thread of its own, what Protégé 5.6's annotation renderer otherwise builds
 * on the Swing thread the first time it shows an annotation whose text could be a link (D17,
 * 1.156.0).
 *
 * <p>The first New subclass... under IAO's {@code document} in a pizza project kept Protégé from
 * answering. Samples of the event thread, taken by a probe, named Protégé and not OntoBoard: the
 * renderer asks each of its link extractors whether a literal is a link, and two of them build
 * their registry on first use - {@code Bioregistry.getInstance()} parses the bundled
 * bioregistry.json, and {@code IdentifiersDotOrgManager.get()} downloads identifiers.org's whole
 * registry. The new class is selected, its annotations are drawn, and the window waits for both;
 * on a slow network for as long as the download takes.
 *
 * <p>Both are lazy, synchronized singletons, so asking for them early on another thread is all it
 * takes: the renderer then finds them built. identifiers.org is asked for only when Protégé would
 * ask for it itself, with its "use online link extractors" preference on. Protégé 5.5.0 has
 * neither registry: there is nothing to do there, and nothing is done.
 */
public final class ProtegeWarmUp {

    static final String BIOREGISTRY = "org.protege.editor.owl.model.bioregistry.Bioregistry";
    static final String IDENTIFIERS_DOT_ORG =
            "org.protege.editor.owl.model.identifiers.IdentifiersDotOrgManager";
    private static final String RENDERER_PREFERENCES =
            "org.protege.editor.owl.ui.renderer.OWLRendererPreferences";

    private static final AtomicBoolean STARTED = new AtomicBoolean();

    private ProtegeWarmUp() {
    }

    /**
     * Starts the warm-up the first time it is asked for in a session; later calls do nothing.
     *
     * @param protege the class loader of Protégé's OWL editor bundle, which exports both
     *     registries
     * @return the thread, already started, or null when it was started before
     */
    public static Thread startOnce(ClassLoader protege) {
        if (protege == null || !STARTED.compareAndSet(false, true)) {
            return null;
        }
        return start(protege, registriesToWarm(onlineLinksAllowed(protege)));
    }

    /**
     * Calls each target's static, argument-free method on a daemon thread of low priority. A class
     * or method that is not there is passed over, and so is one that fails: Protégé then builds it
     * on first use, as it always has.
     *
     * @param targets pairs of a class name and the name of the static method to call
     */
    static Thread start(final ClassLoader loader, List<String[]> targets) {
        final List<String[]> asked = new ArrayList<String[]>(targets);
        Thread warm = new Thread(() -> {
            for (String[] target : asked) {
                try {
                    Class.forName(target[0], true, loader).getMethod(target[1]).invoke(null);
                } catch (ReflectiveOperationException | LinkageError | RuntimeException absent) {
                    // Not in this Protégé, or it failed: then it is built on first use, as before.
                }
            }
        }, "OntoBoard: Protégé's link registries");
        warm.setDaemon(true);
        warm.setPriority(Thread.MIN_PRIORITY);
        warm.start();
        return warm;
    }

    /** The registries to build: identifiers.org's only when Protégé may go online for links. */
    static List<String[]> registriesToWarm(boolean onlineLinksAllowed) {
        List<String[]> targets = new ArrayList<String[]>();
        targets.add(new String[] {BIOREGISTRY, "getInstance"});
        if (onlineLinksAllowed) {
            targets.add(new String[] {IDENTIFIERS_DOT_ORG, "get"});
        }
        return Collections.unmodifiableList(targets);
    }

    /**
     * Protégé's own "use online link extractors" preference, false wherever it cannot be read -
     * Protégé 5.5.0 has no such preference and goes online for no link.
     */
    static boolean onlineLinksAllowed(ClassLoader protege) {
        try {
            // The preference is looked for before Protégé's preferences are asked for at all.
            Class<?> preferences = Class.forName(RENDERER_PREFERENCES, false, protege);
            java.lang.reflect.Method online = preferences.getMethod("isUseOnlineLinkExtractors");
            Object instance = preferences.getMethod("getInstance").invoke(null);
            return Boolean.TRUE.equals(online.invoke(instance));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException absent) {
            return false;
        }
    }
}
