package de.fizkarlsruhe.ise.ontoboard.proc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A command whose every line goes to a sink (1.157.0, Project scripts): the sink has them all,
 * and the outcome keeps only the last of them. A script printing for minutes was held in memory
 * line by line, while its window showed the last 4,000, until Protege ran out of memory.
 */
class ProcessRunnerSinkTest {

    /** 3,000 numbered lines, from whatever shell this machine has. */
    private static List<String> threeThousandLines() {
        return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT)
                .contains("win")
                ? Arrays.asList("cmd", "/c", "for", "/L", "%i", "in", "(1,1,3000)", "do",
                        "@echo", "line", "%i")
                : Arrays.asList("sh", "-c",
                        "i=1; while [ $i -le 3000 ]; do echo line $i; i=$((i+1)); done");
    }

    @Test
    void aSinkGetsEveryLineAndTheOutcomeKeepsTheLast() throws Exception {
        List<String> told = Collections.synchronizedList(new ArrayList<String>());
        ProcessRunner.Outcome outcome = ProcessRunner.real().run(null, threeThousandLines(), 2,
                told::add);

        assertTrue(outcome.isSuccess(), outcome.toString());
        assertEquals(3000, told.size(), "the sink is told every line");
        assertEquals("line 3000", told.get(2999).trim());
        assertEquals(ProcessRunner.KEPT_WITH_A_SINK, outcome.getOutput().size());
        assertEquals("line 3000", outcome.getOutput().get(outcome.getOutput().size() - 1).trim());
        assertEquals("line " + (3001 - ProcessRunner.KEPT_WITH_A_SINK),
                outcome.getOutput().get(0).trim());
    }

    /** Without a sink nothing changes: the outcome is the whole transcript, as builds read it. */
    @Test
    void withoutASinkTheOutcomeKeepsEveryLine() throws Exception {
        ProcessRunner.Outcome outcome = ProcessRunner.real().run(null, threeThousandLines(), 2,
                null);

        assertTrue(outcome.isSuccess(), outcome.toString());
        assertEquals(3000, outcome.getOutput().size());
    }
}
