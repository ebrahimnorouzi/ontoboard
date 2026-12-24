package de.fizkarlsruhe.ise.ontoboard.odk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

/**
 * S2 (1.160.0): the containers releases run, by the names the releases gave them, for Protégé's
 * quit to take away. A container is not the program that asked for it: Protégé closed during a
 * release left ODK's container writing into the project after it.
 */
class ReleaseContainersTest {

    private static ProcessRunner.Outcome ok() {
        return new ProcessRunner.Outcome(0, Collections.<String>emptyList(), false);
    }

    /**
     * A quit takes away each container a release still runs, not one whose run is over, and says
     * first that Protégé quits: a release its end wakes then keeps its mark and its copy.
     */
    @Test
    void theQuitHookTakesNamedReleaseContainersAway() {
        String over = ReleaseContainers.newName();
        String running = ReleaseContainers.newName();
        final AtomicBoolean quitting = new AtomicBoolean();
        final List<List<String>> ran = new ArrayList<List<String>>();
        ReleaseContainers.started("docker", over);
        ReleaseContainers.started("podman", running);
        ReleaseContainers.finished(over);
        try {
            ReleaseContainers.quitHook((folder, command, minutes, sink) -> {
                assertTrue(quitting.get(), "said before anything is taken away");
                ran.add(command);
                return ok();
            }, quitting).run();
        } finally {
            ReleaseContainers.finished(running);
        }

        assertTrue(quitting.get());
        assertEquals(Collections.singletonList(Arrays.asList("podman", "rm", "-f", running)),
                ran);
    }

    /** One that cannot be taken away does not keep the others: the quit goes on. */
    @Test
    void aContainerThatCannotBeTakenAwayDoesNotKeepTheOthers() {
        String first = ReleaseContainers.newName();
        String second = ReleaseContainers.newName();
        final List<List<String>> ran = new ArrayList<List<String>>();
        ReleaseContainers.started("docker", first);
        ReleaseContainers.started("docker", second);
        try {
            ReleaseContainers.quitHook((folder, command, minutes, sink) -> {
                ran.add(command);
                if (command.contains(first)) {
                    throw new IOException("Cannot run program \"docker\"");
                }
                return ok();
            }, new AtomicBoolean()).run();
        } finally {
            ReleaseContainers.finished(first);
            ReleaseContainers.finished(second);
        }

        assertEquals(Arrays.asList(Arrays.asList("docker", "rm", "-f", first),
                Arrays.asList("docker", "rm", "-f", second)), ran);
    }

    /** Each release has a container of its own, of the one form a mark is read with. */
    @Test
    void eachReleaseHasAContainerOfItsOwn() {
        String one = ReleaseContainers.newName();
        String two = ReleaseContainers.newName();

        assertNotEquals(one, two);
        assertTrue(one.startsWith("ontoboard-release-"), one);
        assertTrue(ReleaseContainers.isAReleaseContainer(one), one);
        assertFalse(ReleaseContainers.isAReleaseContainer("ontoboard-7"));
        assertFalse(ReleaseContainers.isAReleaseContainer("-f"));
    }
}
