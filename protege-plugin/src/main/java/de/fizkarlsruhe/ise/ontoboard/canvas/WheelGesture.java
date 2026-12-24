package de.fizkarlsruhe.ise.ontoboard.canvas;

import java.awt.event.MouseWheelEvent;
import java.awt.event.MouseWheelListener;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * What one turn of the wheel, or one stroke of two fingers, does on the board (1.159.0, N11).
 *
 * <p>Reported on a Mac: "working with the board suddenly zoom out and in with mouse". Every wheel
 * event was one zoom step, in when its rotation was below 0. A trackpad and a Magic Mouse send a
 * stream of small events, and Java gives each the whole steps of the running sum as its rotation
 * (OpenJDK 11's {@code CPlatformResponder}; Windows' {@code WmMouseWheel} does the same for a
 * precision touchpad). Most have a rotation of 0, which zoomed out a whole step; momentum went on
 * sending them after the fingers lifted, and a sideways swipe, which comes as Shift and the wheel,
 * zoomed too.
 *
 * <p>Now:
 * <ul>
 *   <li>a zoom goes by the sign and size of what moved, and an event that moved nothing does
 *       nothing;
 *   <li>on a touch surface the wheel moves the board, momentum included;
 *   <li>Cmd or Ctrl and the wheel zooms on any device, by as much as it moved - a pinch zooms too,
 *       through {@code PinchZoom};
 *   <li>Shift and the wheel moves the board sideways;
 *   <li>a wheel mouse zooms a step a notch, as it did.
 * </ul>
 *
 * <p><b>Auto</b> reads each burst - events less than {@link #BURST_GAP_MS} apart - as it comes. An
 * event that moved without a whole step can come only from a touch surface or a smoothly
 * scrolling wheel, and makes its burst a touch burst for good. At a burst's start, a small turn
 * rounded up to a whole step (as Java gives only a Mac's wheel mouse), or a whole notch (as
 * Windows and Linux give a wheel), makes it a wheel's. Any other start - a fast flick's first big
 * step, or a fast spin - follows the device Auto read last, and before any, moves the board on a
 * Mac, where a misread flick must never zoom, and zooms elsewhere. Mouse and Trackpad, in Board
 * settings, decide where Auto would misread.
 */
public final class WheelGesture {

    /** A burst of events ends after this long without one. Momentum keeps a burst going. */
    static final long BURST_GAP_MS = 300;

    /** One zoom step of a wheel's notch: mxGraph's own zoom factor. */
    public static final double STEP = 1.2;

    /** The zoom for one unit of a touch surface's movement: ten pixels of the fingers on a Mac. */
    public static final double TOUCH_STEP = 1.1;

    /** How far the board moves for one unit of movement, a line of the scroll amount. */
    public static final double LINE_PIXELS = 12;

    /** The person's pointing device, as Board settings offers it. */
    public enum Device {
        AUTO("Auto: each scroll read as it comes"),
        MOUSE("Mouse: the wheel zooms"),
        TRACKPAD("Trackpad or Magic Mouse: two fingers move the board");

        private final String label;

        Device(String label) {
            this.label = label;
        }

        /** What Board settings calls it. */
        public String getLabel() {
            return label;
        }

        /** The device a setting names; Auto for none, or one this version does not know. */
        public static Device named(String setting) {
            for (Device device : values()) {
                if (device.name().equals(setting)) {
                    return device;
                }
            }
            return AUTO;
        }
    }

    /** What an event does: a zoom by a factor about the pointer, a move by pixels, or nothing. */
    public static final class Move {

        /** The three things an event can do. */
        public enum Kind {
            ZOOM,
            MOVE,
            NOTHING
        }

        static final Move NOTHING = new Move(Kind.NOTHING, 1, 0, 0);

        private final Kind kind;
        private final double factor;
        private final double dx;
        private final double dy;

        private Move(Kind kind, double factor, double dx, double dy) {
            this.kind = kind;
            this.factor = factor;
            this.dx = dx;
            this.dy = dy;
        }

        static Move zoom(double factor) {
            return new Move(Kind.ZOOM, factor, 0, 0);
        }

        static Move move(double dx, double dy) {
            return new Move(Kind.MOVE, 1, dx, dy);
        }

        public Kind kind() {
            return kind;
        }

        /** By how much to zoom: above 1 in, below 1 out. 1 unless this is a zoom. */
        public double factor() {
            return factor;
        }

        /** How far to move the board across, in pixels; right is positive. */
        public double dx() {
            return dx;
        }

        /** How far to move the board down, in pixels; down is positive. */
        public double dy() {
            return dy;
        }

        @Override
        public String toString() {
            switch (kind) {
                case ZOOM:
                    return String.format(Locale.ROOT, "zoom by %.4f", factor);
                case MOVE:
                    return String.format(Locale.ROOT, "move by (%.2f, %.2f)", dx, dy);
                default:
                    return "nothing";
            }
        }
    }

    /** Zooms the board by a factor, about where the event is. */
    public interface Zoomer {
        void zoomBy(double factor, MouseWheelEvent at);
    }

    /** Moves the board by pixels. */
    public interface Mover {
        void moveBy(double dx, double dy);
    }

    private final boolean mac;
    /** When the last event came; none has, at first. */
    private long lastAt = Long.MIN_VALUE;
    /** This burst's device as Auto read it: true a touch surface, false a wheel, null not told. */
    private Boolean touchBurst;
    /** The device Auto read last, for a burst whose start does not tell; null before any. */
    private Boolean touchLast;
    /** Whether the hint below was given; once for this board. */
    private boolean hinted;
    /** The hint waiting to be said, or null. */
    private String hint;

    /**
     * What the board's status line says once, at the first burst Auto reads as a touch surface
     * on Windows or Linux (M28, 1.160.0): a mouse whose wheel scrolls smoothly reads so too, and
     * moves the board where its wheel zoomed before.
     */
    static final String TOUCH_HINT = "Read as a touchpad: two fingers move the board. For a"
            + " mouse whose wheel should zoom, choose Mouse in More > Board settings..., Your"
            + " pointing device.";

    /** @param mac whether this is a Mac, whose touch surfaces are the common device */
    public WheelGesture(boolean mac) {
        this.mac = mac;
    }

    /** For this computer: a Mac when Java says it is one. */
    public static WheelGesture forThisComputer() {
        return new WheelGesture(System.getProperty("os.name", "").startsWith("Mac"));
    }

    /**
     * What one event does.
     *
     * @param rotation the whole steps, {@link MouseWheelEvent#getWheelRotation()}
     * @param precise the steps with their fraction, {@link MouseWheelEvent#getPreciseWheelRotation()}
     * @param scrollAmount the lines a step scrolls, {@link MouseWheelEvent#getScrollAmount()}
     * @param sideways Shift held, as a sideways swipe and a tilted wheel arrive
     * @param zoomKey Cmd or Ctrl held
     * @param when the event's time, in milliseconds
     * @param device the person's pointing device
     */
    public Move read(int rotation, double precise, int scrollAmount, boolean sideways,
            boolean zoomKey, long when, Device device) {
        boolean starts = lastAt == Long.MIN_VALUE || when < lastAt || when - lastAt > BURST_GAP_MS;
        lastAt = when;
        if (starts) {
            touchBurst = null;
        }
        double moved = Double.isNaN(precise) || Double.isInfinite(precise) ? rotation : precise;
        if (moved == 0) {
            return Move.NOTHING;
        }
        if (rotation == 0) {
            touchBurst = Boolean.TRUE;
        } else if (starts && aWheelsStep(rotation, moved)) {
            touchBurst = Boolean.FALSE;
        }
        if (touchBurst != null) {
            touchLast = touchBurst;
        }
        if (device == Device.AUTO && !mac && Boolean.TRUE.equals(touchBurst) && !hinted) {
            hinted = true;
            hint = TOUCH_HINT;
        }
        boolean touch;
        if (device == Device.MOUSE) {
            touch = false;
        } else if (device == Device.TRACKPAD) {
            touch = true;
        } else {
            touch = touchBurst != null ? touchBurst : touchLast != null ? touchLast : mac;
        }
        double line = Math.max(1, scrollAmount) * LINE_PIXELS;
        if (zoomKey) {
            return touch ? Move.zoom(Math.pow(TOUCH_STEP, -moved)) : wheelZoom(rotation);
        }
        if (sideways) {
            return Move.move(moved * line, 0);
        }
        return touch ? Move.move(0, moved * line) : wheelZoom(rotation);
    }

    /** The hint waiting to be said, once; null when there is none. */
    public String takeHint() {
        String said = hint;
        hint = null;
        return said;
    }

    /** A wheel's zoom: a step for each whole step, in when turned away; none for a fraction. */
    private static Move wheelZoom(int rotation) {
        return rotation == 0 ? Move.NOTHING : Move.zoom(Math.pow(STEP, -rotation));
    }

    /**
     * Whether the first event of a burst can only be a wheel's: on a Mac a small turn rounded up
     * to a whole step, which Java does for a wheel and never for a touch surface, whose sum starts
     * again with each stroke; elsewhere a whole notch, the precise rotation equal to the whole.
     */
    private boolean aWheelsStep(int rotation, double moved) {
        if (mac) {
            return Math.abs(rotation) == 1 && Math.abs(moved) < 0.5
                    && Math.signum(moved) == Math.signum(rotation);
        }
        return moved == rotation;
    }

    /**
     * The board's listener: reads each event and zooms or moves the board through the two
     * callbacks. Every event is spent, so the scroll pane never scrolls it as well.
     */
    public static MouseWheelListener listener(final WheelGesture gesture,
            final Supplier<Device> device, final Zoomer zoomer, final Mover mover) {
        return listener(gesture, device, zoomer, mover, said -> { });
    }

    /** The board's listener, and what the gesture has to say once - see {@link #TOUCH_HINT}. */
    public static MouseWheelListener listener(final WheelGesture gesture,
            final Supplier<Device> device, final Zoomer zoomer, final Mover mover,
            final java.util.function.Consumer<String> hint) {
        return new MouseWheelListener() {
            @Override
            public void mouseWheelMoved(MouseWheelEvent event) {
                Move move = gesture.read(event.getWheelRotation(), event.getPreciseWheelRotation(),
                        event.getScrollAmount(), event.isShiftDown(),
                        event.isControlDown() || event.isMetaDown(), event.getWhen(), device.get());
                if (move.kind() == Move.Kind.ZOOM) {
                    zoomer.zoomBy(move.factor(), event);
                } else if (move.kind() == Move.Kind.MOVE) {
                    mover.moveBy(move.dx(), move.dy());
                }
                String said = gesture.takeHint();
                if (said != null) {
                    hint.accept(said);
                }
                event.consume();
            }
        };
    }
}
