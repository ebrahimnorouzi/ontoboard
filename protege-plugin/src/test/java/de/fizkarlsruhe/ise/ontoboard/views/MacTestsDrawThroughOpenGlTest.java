package de.fizkarlsruhe.ise.ontoboard.views;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.GraphicsEnvironment;
import org.junit.jupiter.api.Test;

/**
 * On a Mac the unit tests draw windows through OpenGL, as Protege 5.6.9's own Java 11 does.
 *
 * <p>The build's JDK 25 draws through Metal unless told otherwise. On macOS 26.7.3 its Metal
 * pipeline crashed the test JVM in 5 of 13 test-macos runs of 1.159.0 and 1.160.0 - a window closed
 * while Java2D's queue flusher still told its layer to start the display link - while smoke-macos,
 * running Protege's Java 11 on the same runners, passed every time. The pom's mac profile gives the
 * test JVM {@code -Dsun.java2d.opengl=true}; this fails if that is lost, or if OpenGL could not be
 * had and Java went back to Metal.
 */
class MacTestsDrawThroughOpenGlTest {

    @Test
    void aMacTestJvmDrawsWindowsThroughOpenGl() {
        assumeTrue(System.getProperty("os.name", "").startsWith("Mac"), "a Mac's JDK only");
        assumeTrue(!GraphicsEnvironment.isHeadless(), "a desktop");
        String drawnBy = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice()
                .getDefaultConfiguration().getClass().getName();
        assertTrue(drawnBy.startsWith("sun.java2d.opengl."), "windows are drawn by " + drawnBy);
    }
}
