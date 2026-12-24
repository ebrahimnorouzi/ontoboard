package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;
import org.junit.jupiter.api.Test;

/**
 * M34 (1.160.0): Find terms opened as tall as the screen's usable part and was then centred on
 * the workspace, so its bottom - Close with it - could sit under the taskbar. Imports graph and
 * Project scripts open the same way. A window is kept inside the usable part of its screen.
 */
class WindowsTest {

    /** A 1,280 x 720 screen whose taskbar takes the bottom 40 pixels. */
    private static final Rectangle USABLE = new Rectangle(0, 0, 1280, 680);

    @Test
    void theWindowStaysInsideTheUsableScreen() {
        Rectangle centred = new Rectangle(190, 60, 900, 680);
        Rectangle inside = new Rectangle(100, 100, 400, 300);
        // A taskbar 48 pixels wide on the left of a second screen, left of the first.
        Rectangle second = new Rectangle(-1872, 0, 1872, 1040);

        assertAll(
                () -> assertEquals(new Rectangle(190, 0, 900, 680),
                        Windows.insideUsable(centred, USABLE),
                        "centred low on the screen: moved up, its bottom above the taskbar"),
                () -> assertEquals(new Rectangle(190, 60, 900, 680), centred,
                        "the rectangle given is left as it was"),
                () -> assertEquals(new Rectangle(0, 0, 1280, 680),
                        Windows.insideUsable(new Rectangle(-50, -20, 1400, 800), USABLE),
                        "larger than the usable part: as large as it, at its corner"),
                () -> assertEquals(new Rectangle(-1872, 100, 900, 700),
                        Windows.insideUsable(new Rectangle(-1950, 100, 900, 700), second),
                        "past the taskbar on the left of a second screen: moved right of it"),
                () -> assertEquals(new Rectangle(1280 - 400, 680 - 300, 400, 300),
                        Windows.insideUsable(new Rectangle(1100, 500, 400, 300), USABLE),
                        "past the right and the bottom: moved back inside"),
                () -> assertEquals(inside, Windows.insideUsable(inside, USABLE),
                        "inside already: where it was"));
    }

    /**
     * L1 (1.160.0): under Xvfb the question about a release that did not finish opened at 0,0
     * while Protégé's window was at 448,156, 1,024 x 768 (the Linux hand check of 1.157.0). A
     * dialog is centred over its frame and kept inside the usable screen.
     */
    @Test
    void aDialogIsCentredOverItsFrameInsideTheScreen() {
        Rectangle usable = new Rectangle(0, 0, 1920, 1080);
        Dimension question = new Dimension(743, 173);

        assertAll(
                () -> assertEquals(new Point(588, 453), Windows.centredOver(
                        new Rectangle(448, 156, 1024, 768), question, usable)),
                () -> assertEquals(new Point(0, 907), Windows.centredOver(
                        new Rectangle(-500, 900, 1024, 768), question, usable),
                        "a frame partly off the screen: the dialog inside it"),
                () -> assertEquals(new Point(0, 0), Windows.centredOver(
                        new Rectangle(0, 0, 400, 100), new Dimension(2000, 1200), usable),
                        "larger than the screen: at its corner"));
    }
}
