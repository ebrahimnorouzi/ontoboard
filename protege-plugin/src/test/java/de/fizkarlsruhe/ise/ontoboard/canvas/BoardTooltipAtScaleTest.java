package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.model.CanvasNode;
import de.fizkarlsruhe.ise.ontoboard.model.NodeKind;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import javax.swing.BorderFactory;
import javax.swing.JToolTip;
import javax.swing.UIManager;
import javax.swing.plaf.BorderUIResource;
import javax.swing.plaf.ColorUIResource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * J3 (1.155.0 study, T4): "the blocks disappear sometimes when hovering with the mouse; this made
 * it very difficult to edit the classes".
 *
 * <p>Reproduced with a real pointer on Protégé 5.6.9 and 5.5.0 for Linux (ledger, Task 3): no box
 * lost a pixel to a repaint and nothing was thrown. What hid the boxes was the board's own hover
 * tooltip, in the look and feel's colours - (250,250,250) with a one-pixel (200,200,200) edge, on
 * a board of (247,248,250) - and, for an imported term, about 700 pixels wide below and beside the
 * pointer: the boxes under it looked gone. The board's tooltip now looks like a card laid over the
 * board, in the pinned card's colours, and is far narrower.
 *
 * <p>Runs at the display's scale, and again at 1.5 in the surefire execution "scaled".
 */
class BoardTooltipAtScaleTest {

    private Object lafBackground;
    private Object lafBorder;

    @BeforeEach
    void protegesTooltipColoursAsMeasuredOnLinux() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the board needs a display");
        lafBackground = UIManager.get("ToolTip.background");
        lafBorder = UIManager.get("ToolTip.border");
        UIManager.put("ToolTip.background", new ColorUIResource(250, 250, 250));
        UIManager.put("ToolTip.border",
                new BorderUIResource(BorderFactory.createLineBorder(new Color(200, 200, 200))));
    }

    @AfterEach
    void lookAndFeelAsItWas() {
        UIManager.put("ToolTip.background", lafBackground);
        UIManager.put("ToolTip.border", lafBorder);
    }

    /** Its edge is drawn and its inside is not the board: a card over the board, not a hole in it. */
    @Test
    void theBoardsTooltipStandsOutFromTheBoard() {
        BufferedImage picture = painted(boardTip("<html><b>occurrent</b><br>Class</html>"));
        Color board = Color.decode(SchemaStyles.CANVAS_BACKGROUND);
        Color edge = new Color(picture.getRGB(0, picture.getHeight() / 2));
        Color inside = new Color(picture.getRGB(picture.getWidth() - 3, picture.getHeight() - 3));

        assertTrue(distance(edge, board) >= 150, "the tooltip's edge is drawn: " + edge);
        assertTrue(distance(inside, board) >= 25, "the tooltip is not the board's colour: " + inside);
    }

    /** An imported term's tooltip is far narrower than its longest sentence on one line. */
    @Test
    void anImportedTermsTooltipIsFarNarrowerThanItsLongestSentence() {
        JToolTip tip = boardTip(CanvasTooltips.forNode(new CanvasNode(
                "http://purl.obolibrary.org/obo/BFO_0000003", NodeKind.CLASS, "occurrent")
                .asImported()));
        FontMetrics metrics = tip.getFontMetrics(tip.getFont());
        int sentence = metrics.stringWidth("Imported - defined in another ontology. Refer to it "
                + "freely; editing it here writes into your file, not the import.");

        int width = tip.getPreferredSize().width;
        assertTrue(width <= sentence * 0.75,
                "the tooltip is " + width + " px wide, the sentence on one line " + sentence + " px");
    }

    /** The board's tooltip, made as the board makes it when a pointer rests on a box. */
    private static JToolTip boardTip(String text) {
        CollaborativeGraphComponent board = new CollaborativeGraphComponent(new SchemaGraph());
        JToolTip tip = board.getGraphControl().createToolTip();
        tip.setTipText(text);
        tip.setSize(tip.getPreferredSize());
        return tip;
    }

    /** At the display's scale: what a person sees, pixel for pixel. */
    private static BufferedImage painted(JToolTip tip) {
        AffineTransform scale = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice().getDefaultConfiguration().getDefaultTransform();
        Dimension size = tip.getSize();
        BufferedImage picture = new BufferedImage((int) Math.ceil(size.width * scale.getScaleX()),
                (int) Math.ceil(size.height * scale.getScaleY()), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = picture.createGraphics();
        graphics.transform(scale);
        tip.paint(graphics);
        graphics.dispose();
        return picture;
    }

    private static int distance(Color a, Color b) {
        return Math.abs(a.getRed() - b.getRed()) + Math.abs(a.getGreen() - b.getGreen())
                + Math.abs(a.getBlue() - b.getBlue());
    }
}
