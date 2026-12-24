package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.event.MouseWheelListener;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JPanel;
import org.junit.jupiter.api.Test;

/**
 * The board's wheel and fingers (1.159.0, N11). Reported on a Mac: "working with the board
 * suddenly zoom out and in with mouse". Every wheel event was one zoom step, and Java gives a
 * trackpad's and a Magic Mouse's small steps a whole rotation of 0 - which zoomed out.
 *
 * <p>The events here are shaped as Java makes them. On a Mac, OpenJDK 11's
 * {@code CPlatformResponder} adds a touch surface's deltas up and gives the whole part as the
 * rotation and the raw delta as the precise rotation; a wheel mouse's small turn is rounded up to
 * a whole step. On Windows, {@code AwtComponent::WmMouseWheel} gives the delta over 120, a notch's
 * being exactly one.
 */
class WheelGestureTest {

    private static final double PRECISION = 1e-9;

    private static void assertZoom(double factor, WheelGesture.Move move) {
        assertEquals(WheelGesture.Move.Kind.ZOOM, move.kind(), move.toString());
        assertEquals(factor, move.factor(), PRECISION, move.toString());
    }

    private static void assertMove(double dx, double dy, WheelGesture.Move move) {
        assertEquals(WheelGesture.Move.Kind.MOVE, move.kind(), move.toString());
        assertEquals(dx, move.dx(), PRECISION, move.toString());
        assertEquals(dy, move.dy(), PRECISION, move.toString());
    }

    private static void assertNothing(WheelGesture.Move move) {
        assertEquals(WheelGesture.Move.Kind.NOTHING, move.kind(), move.toString());
    }

    /** A plain scroll, a line of scroll on a Mac. */
    private static WheelGesture.Move mac(WheelGesture gesture, int rotation, double precise, long when) {
        return gesture.read(rotation, precise, 1, false, false, when, WheelGesture.Device.AUTO);
    }

    /** A plain scroll on Windows, three lines a notch as Windows sets it. */
    private static WheelGesture.Move windows(WheelGesture gesture, int rotation, double precise,
            long when) {
        return gesture.read(rotation, precise, 3, false, false, when, WheelGesture.Device.AUTO);
    }

    /**
     * Two fingers on a Mac trackpad, slowly: deltas 0.3, 0.4 and 0.5 come as rotations 0, 1 and 0.
     * Every event moved the board, by as much as the fingers moved, and none zoomed - the first
     * and the third zoomed out a whole step each, before.
     */
    @Test
    void aTrackpadsSmallStepsMoveTheBoardAndNeverZoom() {
        WheelGesture gesture = new WheelGesture(true);

        assertMove(0, -0.3 * WheelGesture.LINE_PIXELS, mac(gesture, 0, -0.3, 1000));
        assertMove(0, -0.4 * WheelGesture.LINE_PIXELS, mac(gesture, -1, -0.4, 1016));
        assertMove(0, -0.5 * WheelGesture.LINE_PIXELS, mac(gesture, 0, -0.5, 1032));
    }

    /** An event that moved nothing - Windows and macOS both send them - does nothing at all. */
    @Test
    void anEventThatMovedNothingDoesNothing() {
        for (WheelGesture.Device device : WheelGesture.Device.values()) {
            WheelGesture gesture = new WheelGesture(true);
            assertNothing(gesture.read(0, 0.0, 1, false, false, 1000, device));
            assertNothing(gesture.read(0, 0.0, 1, false, true, 2000, device));
            assertNothing(gesture.read(0, 0.0, 1, true, false, 3000, device));
        }
    }

    /**
     * A wheel mouse on a Mac: a slow notch's delta of 0.1 is rounded up to a whole step, which
     * only a wheel gets. It zooms one step, in when turned away, out when turned back.
     */
    @Test
    void aMacWheelNotchZoomsOneStepTheWayItTurned() {
        WheelGesture gesture = new WheelGesture(true);

        assertZoom(WheelGesture.STEP, mac(gesture, -1, -0.1, 1000));
        assertZoom(WheelGesture.STEP, mac(gesture, -1, -0.1, 1100));
        assertZoom(1 / WheelGesture.STEP, mac(gesture, 1, 0.1, 3000));
    }

    /** A wheel on Windows or Linux: a notch is exactly one, and zooms one step. */
    @Test
    void aWindowsWheelNotchZoomsOneStepTheWayItTurned() {
        WheelGesture gesture = new WheelGesture(false);

        assertZoom(WheelGesture.STEP, windows(gesture, -1, -1.0, 1000));
        assertZoom(1 / WheelGesture.STEP, windows(gesture, 1, 1.0, 3000));
        assertZoom(1 / (WheelGesture.STEP * WheelGesture.STEP), windows(gesture, 2, 2.0, 5000));
    }

    /**
     * A sideways swipe comes as Shift and the wheel, on a Mac as on Windows. It moves the board
     * sideways and never zooms - whatever the device, a mouse's tilt included.
     */
    @Test
    void aSidewaysSwipeMovesTheBoardSideways() {
        WheelGesture mac = new WheelGesture(true);
        assertMove(-0.6 * WheelGesture.LINE_PIXELS, 0,
                mac.read(0, -0.6, 1, true, false, 1000, WheelGesture.Device.AUTO));
        assertMove(-0.6 * WheelGesture.LINE_PIXELS, 0,
                mac.read(0, -0.6, 1, true, false, 3000, WheelGesture.Device.MOUSE));

        WheelGesture windows = new WheelGesture(false);
        assertMove(3 * WheelGesture.LINE_PIXELS, 0,
                windows.read(1, 1.0, 3, true, false, 1000, WheelGesture.Device.AUTO));
    }

    /**
     * Cmd + scroll on a Mac, Ctrl + scroll elsewhere, zooms on any device: a touch surface by as
     * much as the fingers moved, a wheel a step a notch.
     */
    @Test
    void cmdOrCtrlScrollZoomsByAsMuchAsItMoved() {
        WheelGesture mac = new WheelGesture(true);
        assertZoom(Math.pow(WheelGesture.TOUCH_STEP, 0.5),
                mac.read(0, -0.5, 1, false, true, 1000, WheelGesture.Device.AUTO));
        assertZoom(Math.pow(WheelGesture.TOUCH_STEP, -0.25),
                mac.read(0, 0.25, 1, false, true, 1016, WheelGesture.Device.AUTO));

        WheelGesture windows = new WheelGesture(false);
        assertZoom(WheelGesture.STEP,
                windows.read(-1, -1.0, 3, false, true, 1000, WheelGesture.Device.AUTO));
    }

    /**
     * After the fingers lift, momentum sends a run of events, some with a whole step. They move
     * the board on, and none of them zooms.
     */
    @Test
    void momentumKeepsMovingTheBoardAndNeverZooms() {
        WheelGesture gesture = new WheelGesture(true);
        int[] rotations = {0, -2, -2, -1, -1, 0, -1, 0, 0, 0};
        double[] precise = {-0.4, -2.2, -1.8, -1.2, -0.9, -0.6, -0.7, -0.3, -0.2, -0.1};
        for (int i = 0; i < rotations.length; i++) {
            WheelGesture.Move move = mac(gesture, rotations[i], precise[i], 1000 + 16 * i);
            assertMove(0, precise[i] * WheelGesture.LINE_PIXELS, move);
        }
    }

    /**
     * A burst ends after a pause, and the next is read afresh: a touchpad on Windows, then a
     * wheel mouse's notch two seconds later.
     */
    @Test
    void aBurstAfterAPauseIsReadAfresh() {
        WheelGesture gesture = new WheelGesture(false);
        assertMove(0, 0.25 * 3 * WheelGesture.LINE_PIXELS, windows(gesture, 0, 0.25, 1000));
        assertMove(0, 0.5 * 3 * WheelGesture.LINE_PIXELS, windows(gesture, 0, 0.5, 1016));

        assertZoom(WheelGesture.STEP, windows(gesture, -1, -1.0, 3000));
    }

    /**
     * A fast flick's first step is as big as a fast wheel's, so on its own it says nothing. On a
     * Mac it moves the board - a misread flick must never zoom - and elsewhere it zooms, as a
     * wheel there does.
     */
    @Test
    void anUnclearFirstStepNeverZoomsOnAMac() {
        assertMove(0, -2.3 * WheelGesture.LINE_PIXELS, mac(new WheelGesture(true), -2, -2.3, 1000));
        assertZoom(WheelGesture.STEP * WheelGesture.STEP,
                windows(new WheelGesture(false), -2, -2.3, 1000));
    }

    /** An unclear first step follows the device Auto read last: the trackpad, then the wheel. */
    @Test
    void anUnclearFirstStepFollowsTheDeviceReadLast() {
        WheelGesture gesture = new WheelGesture(true);
        assertMove(0, -0.3 * WheelGesture.LINE_PIXELS, mac(gesture, 0, -0.3, 1000));
        assertMove(0, -2.3 * WheelGesture.LINE_PIXELS, mac(gesture, -2, -2.3, 3000));

        assertZoom(WheelGesture.STEP, mac(gesture, -1, -0.1, 6000));
        assertZoom(WheelGesture.STEP * WheelGesture.STEP, mac(gesture, -2, -2.3, 9000));
    }

    /**
     * Mouse and Trackpad, in Board settings, decide for Auto. Mouse: the wheel zooms a step for
     * each whole step and never on a fraction; Trackpad: the wheel moves the board, and Cmd or
     * Ctrl + scroll zooms by as much as it moved, as on a touch surface.
     */
    @Test
    void mouseMakesTheWheelZoomAndTrackpadMakesItMove() {
        WheelGesture mouse = new WheelGesture(true);
        assertNothing(mouse.read(0, -0.3, 1, false, false, 1000, WheelGesture.Device.MOUSE));
        assertZoom(WheelGesture.STEP,
                mouse.read(-1, -0.4, 1, false, false, 1016, WheelGesture.Device.MOUSE));

        WheelGesture trackpad = new WheelGesture(false);
        assertMove(0, -3 * WheelGesture.LINE_PIXELS,
                trackpad.read(-1, -1.0, 3, false, false, 1000, WheelGesture.Device.TRACKPAD));
        assertZoom(WheelGesture.TOUCH_STEP,
                trackpad.read(-1, -1.0, 3, false, true, 3000, WheelGesture.Device.TRACKPAD));
    }

    /** The setting is kept as the device's name; anything else, or none, is Auto. */
    @Test
    void theDeviceIsReadFromItsSetting() {
        assertEquals(WheelGesture.Device.TRACKPAD, WheelGesture.Device.named("TRACKPAD"));
        assertEquals(WheelGesture.Device.MOUSE, WheelGesture.Device.named("MOUSE"));
        assertEquals(WheelGesture.Device.AUTO, WheelGesture.Device.named(null));
        assertEquals(WheelGesture.Device.AUTO, WheelGesture.Device.named("a pen"));
    }

    // ------------------------------------------------------------------------------- the listener

    private static MouseWheelEvent event(JPanel on, int modifiers, int scrollAmount, int rotation,
            double precise) {
        return new MouseWheelEvent(on, MouseEvent.MOUSE_WHEEL, 1000, modifiers, 40, 30, 40, 30, 0,
                false, MouseWheelEvent.WHEEL_UNIT_SCROLL, scrollAmount, rotation, precise);
    }

    private static final class Heard {
        final List<String> zooms = new ArrayList<String>();
        final List<String> moves = new ArrayList<String>();

        MouseWheelListener listener(boolean mac, WheelGesture.Device device) {
            return WheelGesture.listener(new WheelGesture(mac), () -> device,
                    (factor, at) -> zooms.add(String.format(java.util.Locale.ROOT, "%.4f at %d,%d",
                            factor, at.getX(), at.getY())),
                    (dx, dy) -> moves.add(String.format(java.util.Locale.ROOT, "%.2f,%.2f", dx, dy)));
        }
    }

    /**
     * M28 (1.160.0): on Windows and Linux a mouse whose wheel scrolls smoothly reads as a touch
     * surface under Auto, and moves the board instead of zooming. The first touch burst says once,
     * on the board's status line, where to choose Mouse; on a Mac, where a trackpad is the common
     * device, and once a device is chosen, nothing is said.
     */
    @Test
    void theFirstTouchBurstOnWindowsHintsOnce() {
        List<String> windows = hintsHeard(false, WheelGesture.Device.AUTO);
        List<String> mac = hintsHeard(true, WheelGesture.Device.AUTO);
        List<String> chosen = hintsHeard(false, WheelGesture.Device.TRACKPAD);

        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(1, windows.size(), "one hint for two bursts: " + windows),
                () -> assertTrue(!windows.isEmpty() && windows.get(0).contains("Board settings")
                        && windows.get(0).contains("Mouse"), "naming where: " + windows),
                () -> assertEquals("[]", mac.toString(), "none on a Mac"),
                () -> assertEquals("[]", chosen.toString(), "none once a device is chosen"));
    }

    /** Two bursts of a touchpad's small steps, 1.5 s apart, then a wheel's notch: what is said. */
    private static List<String> hintsHeard(boolean mac, WheelGesture.Device device) {
        List<String> hints = new ArrayList<String>();
        MouseWheelListener listener = WheelGesture.listener(new WheelGesture(mac), () -> device,
                (factor, at) -> { }, (dx, dy) -> { }, hints::add);
        long[] when = {1000, 1016, 1032, 2500, 2516, 4000};
        int[] rotation = {0, 0, 1, 0, 0, -1};
        double[] precise = {0.3, 0.4, 0.5, -0.3, -0.2, -1.0};
        for (int i = 0; i < when.length; i++) {
            listener.mouseWheelMoved(new MouseWheelEvent(new JPanel(), MouseEvent.MOUSE_WHEEL,
                    when[i], 0, 40, 30, 40, 30, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3,
                    rotation[i], precise[i]));
        }
        return hints;
    }

    /** The board's listener: a trackpad's small step moves the board, and the event is spent. */
    @Test
    void theListenerMovesTheBoardForATrackpadsStep() {
        Heard heard = new Heard();
        MouseWheelEvent step = event(new JPanel(), 0, 1, 0, 0.3);

        heard.listener(true, WheelGesture.Device.AUTO).mouseWheelMoved(step);

        assertEquals("[]", heard.zooms.toString());
        assertEquals("[0.00," + String.format(java.util.Locale.ROOT, "%.2f",
                0.3 * WheelGesture.LINE_PIXELS) + "]", heard.moves.toString());
        assertTrue(step.isConsumed(), "the scroll pane does not scroll it as well");
    }

    /** A wheel's notch zooms about the pointer, where the event says it is. */
    @Test
    void theListenerZoomsAboutThePointerForANotch() {
        Heard heard = new Heard();
        MouseWheelEvent notch = event(new JPanel(), 0, 3, -1, -1.0);

        heard.listener(false, WheelGesture.Device.AUTO).mouseWheelMoved(notch);

        assertEquals("[1.2000 at 40,30]", heard.zooms.toString());
        assertEquals("[]", heard.moves.toString());
        assertTrue(notch.isConsumed());
    }

    /** Cmd is the Mac's zoom key, Ctrl everybody's; Shift moves the board sideways. */
    @Test
    void theListenerReadsCmdCtrlAndShift() {
        Heard heard = new Heard();
        MouseWheelListener listener = heard.listener(true, WheelGesture.Device.AUTO);

        listener.mouseWheelMoved(event(new JPanel(), InputEvent.META_DOWN_MASK, 1, 0, -0.5));
        listener.mouseWheelMoved(event(new JPanel(), InputEvent.CTRL_DOWN_MASK, 1, 0, -0.5));
        listener.mouseWheelMoved(event(new JPanel(), InputEvent.SHIFT_DOWN_MASK, 1, 0, -0.5));

        String half = String.format(java.util.Locale.ROOT, "%.4f",
                Math.pow(WheelGesture.TOUCH_STEP, 0.5));
        assertEquals("[" + half + " at 40,30, " + half + " at 40,30]", heard.zooms.toString());
        assertEquals("[" + String.format(java.util.Locale.ROOT, "%.2f",
                -0.5 * WheelGesture.LINE_PIXELS) + ",0.00]", heard.moves.toString());
    }
}
