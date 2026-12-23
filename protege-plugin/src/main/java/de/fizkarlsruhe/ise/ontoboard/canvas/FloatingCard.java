package de.fizkarlsruhe.ise.ontoboard.canvas;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Area;
import java.awt.geom.RoundRectangle2D;
import javax.swing.BorderFactory;
import javax.swing.JPanel;

/**
 * A panel that floats over the board (1.159.0, the look phase): the zoom cluster and the
 * Overview. A white face with round corners and a hairline, lifted off the board by a soft
 * shadow - the boxes' own on Cards, painted outside the face, so it never shows through it.
 *
 * <p>A component cannot paint outside its bounds, so the card's bounds take in the shadow: they
 * are the face and {@link #SHADOW} round it, which is transparent. Whoever places a card places
 * its face ({@link #around}) and asks where it is seen ({@link #faceOf}).
 */
public class FloatingCard extends JPanel {

    private static final long serialVersionUID = 1L;

    /** The room round the card's face that its shadow takes: above, left, below, right. */
    public static final Insets SHADOW = new Insets(5, 8, 11, 8);

    /** The face's corner, the boxes' own on Cards. */
    static final int CORNER = 10;

    /** How far inside the face its contents start. */
    static final int PADDING = 2;

    /** The face's hairline: lighter than the grey line the panels had before. */
    static final Color EDGE = new Color(0xE1, 0xE6, 0xEC);

    /** The shadow's colour, the boxes' deep slate, and its darkest, next to the face. */
    private static final Color SHADE = new Color(0x0F, 0x17, 0x2A);
    private static final double PEAK = 0.16;

    /** How far the shadow reaches past the face, and how far it is dropped. */
    private static final double REACH = 8;
    private static final double DROP = 3;

    public FloatingCard(LayoutManager layout) {
        super(layout);
        setOpaque(false);
        setBackground(Color.WHITE);
        setBorder(BorderFactory.createEmptyBorder(SHADOW.top + PADDING, SHADOW.left + PADDING,
                SHADOW.bottom + PADDING, SHADOW.right + PADDING));
    }

    /** The bounds of a card whose face is {@code face}. */
    public static Rectangle around(Rectangle face) {
        return new Rectangle(face.x - SHADOW.left, face.y - SHADOW.top,
                face.width + SHADOW.left + SHADOW.right, face.height + SHADOW.top + SHADOW.bottom);
    }

    /** The size of a card whose face is {@code face} big. */
    public static Dimension around(Dimension face) {
        return new Dimension(face.width + SHADOW.left + SHADOW.right,
                face.height + SHADOW.top + SHADOW.bottom);
    }

    /** Where the face of a card with these bounds is: what is seen of it. */
    public static Rectangle faceOf(Rectangle bounds) {
        return new Rectangle(bounds.x + SHADOW.left, bounds.y + SHADOW.top,
                Math.max(0, bounds.width - SHADOW.left - SHADOW.right),
                Math.max(0, bounds.height - SHADOW.top - SHADOW.bottom));
    }

    /** How big the face of a card this size is. */
    public static Dimension faceOf(Dimension size) {
        return new Dimension(Math.max(0, size.width - SHADOW.left - SHADOW.right),
                Math.max(0, size.height - SHADOW.top - SHADOW.bottom));
    }

    @Override
    protected void paintComponent(Graphics g) {
        Rectangle seen = faceOf(new Rectangle(0, 0, getWidth(), getHeight()));
        if (seen.width <= 0 || seen.height <= 0) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D face = new RoundRectangle2D.Double(seen.x, seen.y, seen.width,
                    seen.height, 2 * CORNER, 2 * CORNER);
            paintShadow(g2, face);
            g2.setColor(getBackground());
            g2.fill(face);
            g2.setColor(EDGE);
            g2.draw(new RoundRectangle2D.Double(seen.x + 0.5, seen.y + 0.5, seen.width - 1,
                    seen.height - 1, 2 * CORNER - 1, 2 * CORNER - 1));
        } finally {
            g2.dispose();
        }
    }

    /**
     * The face grown step by step to {@link #REACH}, each step a little more of the shade where
     * they overlap, dropped {@link #DROP} and painted outside the face only.
     */
    private void paintShadow(Graphics2D g2, RoundRectangle2D face) {
        Graphics2D shadow = (Graphics2D) g2.create();
        try {
            Area outside = new Area(new Rectangle(0, 0, getWidth(), getHeight()));
            outside.subtract(new Area(face));
            shadow.clip(outside);
            int steps = (int) REACH;
            float each = (float) (1 - Math.pow(1 - PEAK, 1.0 / steps));
            shadow.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, each));
            shadow.setColor(SHADE);
            for (int i = steps; i >= 1; i--) {
                double by = REACH * i / steps;
                shadow.fill(new RoundRectangle2D.Double(face.getX() - by, face.getY() - by + DROP,
                        face.getWidth() + 2 * by, face.getHeight() + 2 * by,
                        face.getArcWidth() + 2 * by, face.getArcHeight() + 2 * by));
            }
        } finally {
            shadow.dispose();
        }
    }
}
