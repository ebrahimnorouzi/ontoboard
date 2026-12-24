package de.fizkarlsruhe.ise.ontoboard.menu;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.Window;

/**
 * Where OntoBoard's own windows go on the screen (M34, 1.160.0). Find terms, Imports graph and
 * Project scripts open as tall as the screen's usable part allows and are then centred on the
 * workspace; centred on a workspace lower on the screen, their bottom - Close with it - ran under
 * the taskbar.
 */
public final class Windows {

    private Windows() {
    }

    /**
     * {@code window} moved - and made smaller, when it is larger - to lie inside {@code usable}:
     * the screen less its taskbar and docks. A new rectangle; neither given is changed.
     */
    public static Rectangle insideUsable(Rectangle window, Rectangle usable) {
        int width = Math.min(window.width, usable.width);
        int height = Math.min(window.height, usable.height);
        int x = Math.max(usable.x, Math.min(window.x, usable.x + usable.width - width));
        int y = Math.max(usable.y, Math.min(window.y, usable.y + usable.height - height));
        return new Rectangle(x, y, width, height);
    }

    /**
     * The usable part of the screen {@code owner} is on: that screen less its taskbar and docks;
     * the default screen's when {@code owner} is on none.
     */
    public static Rectangle usableScreenOf(Component owner) {
        GraphicsConfiguration screen = owner == null ? null : owner.getGraphicsConfiguration();
        if (screen == null) {
            return GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        }
        Rectangle bounds = screen.getBounds();
        Insets bars = Toolkit.getDefaultToolkit().getScreenInsets(screen);
        return new Rectangle(bounds.x + bars.left, bounds.y + bars.top,
                bounds.width - bars.left - bars.right, bounds.height - bars.top - bars.bottom);
    }

    /**
     * Where a dialog goes to be centred over {@code frame}, kept inside {@code usable} (L1,
     * 1.160.0): under Xvfb the question about a release that did not finish opened at the
     * screen's corner while Protégé's window was elsewhere. One larger than {@code usable} goes
     * to its corner.
     */
    public static Point centredOver(Rectangle frame, Dimension dialog, Rectangle usable) {
        return insideUsable(new Rectangle(frame.x + (frame.width - dialog.width) / 2,
                frame.y + (frame.height - dialog.height) / 2, dialog.width, dialog.height),
                usable).getLocation();
    }

    /** {@code window}, placed already, kept inside the usable part of {@code owner}'s screen. */
    public static void keepInside(Window window, Component owner) {
        window.setBounds(insideUsable(window.getBounds(), usableScreenOf(owner)));
    }
}
