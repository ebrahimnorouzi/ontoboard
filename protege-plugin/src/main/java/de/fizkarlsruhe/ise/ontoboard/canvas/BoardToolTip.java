package de.fizkarlsruhe.ise.ontoboard.canvas;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JToolTip;

/**
 * The board's hover tooltip: a card laid over the board, in the pinned card's colours.
 *
 * <p>J3 (1.155.0 study, T4): "the blocks disappear sometimes when hovering with the mouse; this made
 * it very difficult to edit the classes". Reproduced with a real pointer on Protégé 5.6.9 and 5.5.0
 * for Linux: no box lost a pixel to a repaint and nothing was thrown. The tooltip came up in the look
 * and feel's colours - in Protégé on Linux (250,250,250) with a one-pixel (200,200,200) edge, on a
 * board of (247,248,250) - so the boxes under it looked gone rather than covered. In the colours a
 * pinned card already has ({@link PinnedTooltipLayer}) it reads as what it is, whatever the look and
 * feel. Colours set here are not the look and feel's resources, so a look and feel installed later
 * leaves them alone.
 */
final class BoardToolTip extends JToolTip {

    private static final long serialVersionUID = 1L;

    BoardToolTip(JComponent owner) {
        setComponent(owner);
        setOpaque(true);
        setBackground(PinnedTooltipLayer.BACKGROUND);
        setForeground(PinnedTooltipLayer.TEXT);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(PinnedTooltipLayer.BORDER),
                BorderFactory.createEmptyBorder(3, 6, 3, 6)));
    }
}
