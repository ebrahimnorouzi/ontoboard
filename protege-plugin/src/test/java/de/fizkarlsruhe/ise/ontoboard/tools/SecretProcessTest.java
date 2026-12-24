package de.fizkarlsruhe.ise.ontoboard.tools;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * Running a store's program for real: what it is given reaches it, and one that does not end is
 * ended at the timeout. Both programs are this system's own, started by this test alone.
 */
class SecretProcessTest {

    @Test
    void stdinReachesTheProcessAndATimeoutStopsIt() {
        assertTimeoutPreemptively(Duration.ofSeconds(30), () -> {
            // Lines ended as Windows ends them: findstr writes a line back with the end it read.
            byte[] sent = "first line\r\nsecond, with \u00e9 and \u2018quotes\u2019\r\n"
                    .getBytes(StandardCharsets.UTF_8);
            SecretProcess.Result echoed = SecretProcess.SYSTEM.run(echoing(), sent, 20000L);
            assertFalse(echoed.timedOut());
            assertEquals(0, echoed.exit(), new String(echoed.stderr(), StandardCharsets.UTF_8));
            assertArrayEquals(sent, echoed.stdout());

            // It cannot end within the second it is given: no duration is asserted.
            SecretProcess.Result stopped = SecretProcess.SYSTEM.run(lasting40Seconds(),
                    new byte[0], 1000L);
            assertTrue(stopped.timedOut());
        });
    }

    private static boolean windows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    /** Writes back what it reads, started directly: no shell in between. */
    private static List<String> echoing() {
        return windows() ? Arrays.asList("findstr", "^") : Arrays.asList("cat");
    }

    private static List<String> lasting40Seconds() {
        return windows() ? Arrays.asList("ping", "-n", "40", "127.0.0.1")
                : Arrays.asList("sleep", "40");
    }
}
