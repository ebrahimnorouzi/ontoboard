package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.LinkedHashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The cards the board's controls float on (1.159.0, the look phase), in pixels: a white face with
 * round corners, lifted off the board by a soft shadow that its own bounds leave room for.
 */
class FloatingCardTest {

    private static final int BOARD = Color.decode(SchemaStyles.CANVAS_BACKGROUND).getRGB()
            & 0xFFFFFF;

    /** A card of {@code width} x {@code height}, painted on the board 20 px in from the corner. */
    private static BufferedImage painted(FloatingCard card, int width, int height) {
        card.setSize(width, height);
        card.doLayout();
        BufferedImage image = new BufferedImage(width + 40, height + 40,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(BOARD));
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        g.translate(20, 20);
        card.paint(g);
        g.dispose();
        return image;
    }

    /** Where the face of a card painted by {@link #painted} is: its bounds less the shadow's room. */
    private static Rectangle faceOf(int width, int height) {
        return new Rectangle(20 + FloatingCard.SHADOW.left, 20 + FloatingCard.SHADOW.top,
                width - FloatingCard.SHADOW.left - FloatingCard.SHADOW.right,
                height - FloatingCard.SHADOW.top - FloatingCard.SHADOW.bottom);
    }

    private static String hex(int rgb) {
        return String.format("%06X", rgb & 0xFFFFFF);
    }

    /**
     * The face is white, its corner is not its edge - it is round - and below it the shadow fades
     * over several shades, inside the card's own bounds.
     */
    @Test
    void aCardIsRoundWithASoftShadow() {
        BufferedImage image = painted(new FloatingCard(new BorderLayout()), 200, 60);
        Rectangle face = faceOf(200, 60);
        int middle = face.x + face.width / 2;
        Set<String> below = new LinkedHashSet<String>();
        for (int y = face.y + face.height; y < face.y + face.height + 8; y++) {
            int rgb = image.getRGB(middle, y) & 0xFFFFFF;
            if (rgb != BOARD) {
                below.add(hex(rgb));
            }
        }
        assertAll(
                () -> assertEquals("FFFFFF", hex(image.getRGB(middle, face.y + face.height / 2)),
                        "a white face"),
                () -> assertTrue(image.getRGB(face.x, face.y) != image.getRGB(middle, face.y),
                        "a round corner: its corner " + hex(image.getRGB(face.x, face.y))
                                + ", its top edge " + hex(image.getRGB(middle, face.y))),
                () -> assertTrue(below.size() >= 4, "a soft shadow below it: " + below));
    }
}
