package de.fizkarlsruhe.ise.ontoboard;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.junit.jupiter.api.Test;

/**
 * The smoke on Windows ({@code tools/smoke.ps1}) and on Linux and macOS ({@code tools/smoke.sh},
 * B1, 1.156.0) ask the same of a Protégé: the same verdicts waited for and read in protege.log,
 * the same option given to the JVM, the same lines printed. Two scripts in two languages drift
 * apart unless something holds them to the same lines; this does.
 */
class SmokeScriptsAgreeTest {

    private static final Path TOOLS = Paths.get("tools");

    /** What both read, pass and print, each word for word. */
    private static final String[] SHARED = {
        // The verdicts waited for, and read.
        "OntoBoard self-check: (PASS|FAIL) ([0-9]+)/([0-9]+)",
        "OntoBoard self-test: (PASS|FAIL)",
        "Plugin: OntoBoard \\(([^)]+)\\)",
        "Starting bundle ontoboard",
        "OntoBoard self-check FAILED:",
        "OntoBoard self-test item: .*FAILED",
        // What fails a run wherever it appears.
        "UnsupportedClassVersionError",
        "zip END header not found",
        "OutOfMemoryError",
        // How the self-test is asked for.
        "-Dontoboard.selftest=true",
        // The verdict printed.
        "FAILED  ",
        "PASSED  OntoBoard ",
    };

    private static String read(String name) throws IOException {
        Path script = TOOLS.resolve(name);
        assertTrue(Files.isRegularFile(script), "tools/" + name + " is there");
        return new String(Files.readAllBytes(script), StandardCharsets.UTF_8);
    }

    @Test
    void bothScriptsWaitForTheSameVerdicts() throws IOException {
        String windows = read("smoke.ps1");
        String elsewhere = read("smoke.sh");

        for (String shared : SHARED) {
            assertTrue(windows.contains(shared), "smoke.ps1 does not have: " + shared);
            assertTrue(elsewhere.contains(shared), "smoke.sh does not have: " + shared);
        }
    }

    /** bash stops at the first carriage return; and the runners have bash, not pwsh (N5). */
    @Test
    void smokeShIsABashScriptWithLfEndings() throws IOException {
        String text = read("smoke.sh");
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);

        assertTrue(text.startsWith("#!/usr/bin/env bash\n"), "a bash script");
        for (byte each : bytes) {
            assertFalse(each == '\r', "LF only, whatever the checkout");
        }
    }
}
