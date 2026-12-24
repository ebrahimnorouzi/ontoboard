package de.fizkarlsruhe.ise.ontoboard.canvas;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Rectangle;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JViewport;
import javax.swing.ScrollPaneConstants;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.UIManager;

/**
 * What the canvas shows before anything is on it.
 *
 * <p>An empty grid is a dead end: it looks broken, and it gives no clue that the canvas is
 * empty <em>by design</em> because Protégé opens ontologies far too large to draw whole. This
 * replaces that with the three things someone actually wants first — start a project, open one
 * they already have, or put an existing entity on the board — and explains the opt-in
 * behaviour rather than leaving it to be discovered.
 */
public final class StartPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    /**
     * Taken from the look and feel, with the old hexes as the fallback.
     *
     * <p>Prot&eacute;g&eacute; 5.6 ships a dark theme, and this is the first screen anybody sees. It
     * hardcoded four light colours and painted itself on the canvas background, so on a dark IDE it
     * was a bright slab with dark-on-light text - the one panel in the workbench that had not been
     * told. The canvas itself stays light deliberately (see {@code SchemaStyles.CANVAS_BACKGROUND});
     * this panel is not the canvas, it is the thing standing in front of it.
     */
    private static final Color INK = uiColour("Label.foreground", 0x1A, 0x1D, 0x21);
    private static final Color CARD = cardColour();
    /**
     * The theme's quiet grey only where it can be read on the card: in Protégé 5.6.9's look and
     * feel on Windows, {@code Label.disabledForeground} is near white, and every line below the
     * heading was all but invisible (see {@link ReadableText}).
     */
    private static final Color MUTED = ReadableText.muted(CARD);
    private static final Color EDGE = uiColour("controlShadow", 0xD8, 0xDD, 0xE3);

    /** A look-and-feel colour, or the given fallback when the theme does not define it. */
    private static Color uiColour(String key, int r, int g, int b) {
        Color themed = javax.swing.UIManager.getColor(key);
        return themed != null ? themed : new Color(r, g, b);
    }

    /**
     * A surface that sits <em>above</em> the panel behind it, whichever way the theme runs.
     *
     * <p>Swing has no "card" or "surface" token, and the obvious substitute is wrong: taking
     * {@code Panel.background} makes the card exactly the colour of what it is supposed to be raised
     * off, and on the default light theme it came out darker than its own surround - a card pressed
     * into the page rather than lifted off it. So: white on a light theme, and a step lighter than
     * the panel on a dark one.
     */
    private static Color cardColour() {
        Color panel = javax.swing.UIManager.getColor("Panel.background");
        if (panel == null) {
            return Color.WHITE;
        }
        double luminance = (0.2126 * panel.getRed() + 0.7152 * panel.getGreen()
                + 0.0722 * panel.getBlue()) / 255.0;
        if (luminance >= 0.4) {
            return Color.WHITE;
        }
        return new Color(Math.min(255, panel.getRed() + 14),
                Math.min(255, panel.getGreen() + 14), Math.min(255, panel.getBlue() + 16));
    }

    /**
     * @param onNewProject     create a new ODK project
     * @param onOpenProject    open an existing ODK repository
     * @param onAddSelected    put the entity selected in Protégé onto the canvas
     */
    public StartPanel(Runnable onNewProject, Runnable onOpenProject, Runnable onAddSelected,
            Runnable onAddAll) {
        this(null, onNewProject, onOpenProject, onAddSelected, onAddAll);
    }

    /**
     * With the guide offered first, for somebody who does not yet know which of the others they
     * want - the case the guide was asked for.
     */
    public StartPanel(Runnable onGuide, Runnable onNewProject, Runnable onOpenProject,
            Runnable onAddSelected, Runnable onAddAll) {
        this(onGuide, null, onNewProject, onOpenProject, onAddSelected, onAddAll);
    }

    /**
     * The card's widest. Its sentences wrap to the card (D15, 1.156.0): they were labels broken
     * into lines by hand for a card about 412 px wide, and in a 1024 px window, where the board is
     * 480 px wide, a wider font or a wider left column cut them.
     */
    private static final int CARD_WIDEST = 440;
    /** Beside the card. */
    private static final int MARGIN = 24;
    /**
     * Above and below the card: less than beside it, so that in a 1024 x 768 window, where the
     * board is about 480 px tall, the card does not scroll.
     */
    private static final int ABOVE = 12;

    /** With "Create the first class" too - the one thing an empty ontology needs most. */
    public StartPanel(Runnable onGuide, Runnable onCreateClass, Runnable onNewProject,
            Runnable onOpenProject, Runnable onAddSelected, Runnable onAddAll) {
        super(new BorderLayout());
        // The IDE's panel colour, not the canvas colour. This card stands in FRONT of the board -
        // showAppropriateCard swaps the whole component out - so painting it the canvas's near-white
        // made the first screen anybody sees a bright slab in a dark workbench, and pretended to be
        // a board that is not there.
        Color surround = uiColour("Panel.background", 0xF7, 0xF8, 0xFA);
        setBackground(surround);

        JPanel card = new JPanel(new Column());
        card.setBackground(CARD);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(EDGE),
                BorderFactory.createEmptyBorder(24, 28, 24, 28)));

        card.add(heading("Nothing on the board yet"));
        card.add(Box.createVerticalStrut(6));
        // Since 1.131.0 the board shows every term of the open ontology, so this card is what an
        // ontology with no terms yet looks like - or a board whose terms were all hidden.
        card.add(words("The board shows every class, property and individual of the open ontology "
                + "- and there are none yet, or all of them are hidden.", 12f, 0));
        card.add(Box.createVerticalStrut(18));

        if (onGuide != null) {
            card.add(action("New to this? Start the guide…",
                    "The steps from an idea to a released ontology, one at a time", onGuide));
            card.add(Box.createVerticalStrut(8));
        }
        if (onCreateClass != null) {
            card.add(action("Create the first class…",
                    "Name it, and it is on the board - then Tab gives it a subclass",
                    onCreateClass));
            card.add(Box.createVerticalStrut(8));
        }
        card.add(action("New ODK project…",
                "Make a project folder for a new ontology: tests, imports, releases", onNewProject));
        card.add(Box.createVerticalStrut(8));
        card.add(action("Open existing ODK project…",
                "Open a project folder you already have", onOpenProject));
        card.add(Box.createVerticalStrut(8));
        if (onAddSelected != null) {
            card.add(action("Add the selected entity",
                    "Put whatever is selected in the class hierarchy on the board",
                    onAddSelected));
        }
        if (onAddAll != null) {
            card.add(Box.createVerticalStrut(16));
            card.add(action("Show every term",
                    "Every class, property and individual of the ontology, from now on",
                    onAddAll));
        }
        card.add(javax.swing.Box.createVerticalStrut(14));
        // Two corrections. This used to say "double-click the board", which cannot be done while
        // this card is covering it, and "the palette on the left", which is not the name of
        // anything: the left column of the OntoBoard tab is Protege's own entity views, the first
        // labelled Classes.
        card.add(words("Create a class in the Classes tab on the left, and it appears here.", 12f,
                0));
        card.add(javax.swing.Box.createVerticalStrut(10));
        // Said here because it is the single most consequential thing about this canvas, and
        // nothing anywhere else says it until somebody presses Delete and reads the status bar.
        card.add(words("Taking something off the board never deletes it from the ontology.", 12f,
                0));

        CardHolder holder = new CardHolder(card);
        holder.setBackground(surround);
        // Taller than the board, the card scrolls: squeezed, its last lines were cut.
        JScrollPane scroll = new JScrollPane(holder,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(surround);
        add(scroll, BorderLayout.CENTER);
    }

    private static JLabel heading(String text) {
        JLabel label = new JLabel(text);
        label.setForeground(INK);
        label.setFont(label.getFont().deriveFont(Font.BOLD, 15f));
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    /**
     * Words that wrap at the card's width. Not a label: a label's preferred width is its whole
     * text on one line, and a label narrower than that is cut.
     */
    private static JTextArea words(String text, float size, int indent) {
        JTextArea words = new JTextArea(text);
        // Never scrolls the card (Task 44, 1.160.0): the last sentence's caret scrolled a
        // card taller than the board to its end.
        words.setCaret(new StillCaret());
        words.setEditable(false);
        words.setFocusable(false);
        words.setLineWrap(true);
        words.setWrapStyleWord(true);
        words.setOpaque(false);
        words.setBorder(BorderFactory.createEmptyBorder(0, indent, 0, 0));
        words.setForeground(MUTED);
        Font font = UIManager.getFont("Label.font");
        words.setFont((font != null ? font : new JLabel().getFont()).deriveFont(Font.PLAIN, size));
        return words;
    }

    /** A primary action plus the one line that says what it will do. */
    private static JPanel action(String label, String explanation, Runnable onClick) {
        JButton button = new JButton(label);
        button.setAlignmentX(Component.LEFT_ALIGNMENT);
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setPreferredSize(new Dimension(300, 30));
        button.setMaximumSize(new Dimension(300, 30));
        if (onClick != null) {
            button.addActionListener(e -> onClick.run());
        } else {
            button.setEnabled(false);
        }

        JPanel row = new JPanel(new Column());
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(button);
        row.add(words(explanation, 11f, 18));
        return row;
    }

    /**
     * Children one under another, each as wide as the column - or as its own maximum where that
     * is less, as a button's 300 px - and as tall as it needs at that width, so words wrap. The
     * width is given first and the height asked after, which BoxLayout cannot do.
     */
    private static final class Column implements LayoutManager {

        static int heightAt(Component child, int width) {
            child.setSize(width, Math.max(child.getHeight(), 1));
            if (child instanceof Container) {
                ((Container) child).doLayout();
            }
            return child.getPreferredSize().height;
        }

        private static int widthFor(Component child, int column) {
            return Math.min(column, child.getMaximumSize().width);
        }

        @Override
        public Dimension preferredLayoutSize(Container target) {
            synchronized (target.getTreeLock()) {
                Insets insets = target.getInsets();
                int width = target.getWidth() > 0 ? target.getWidth() : CARD_WIDEST;
                int column = Math.max(1, width - insets.left - insets.right);
                int height = insets.top + insets.bottom;
                for (Component child : target.getComponents()) {
                    if (child.isVisible()) {
                        height += heightAt(child, widthFor(child, column));
                    }
                }
                return new Dimension(width, height);
            }
        }

        @Override
        public Dimension minimumLayoutSize(Container target) {
            return preferredLayoutSize(target);
        }

        @Override
        public void layoutContainer(Container target) {
            synchronized (target.getTreeLock()) {
                Insets insets = target.getInsets();
                int column = Math.max(1, target.getWidth() - insets.left - insets.right);
                int y = insets.top;
                for (Component child : target.getComponents()) {
                    if (!child.isVisible()) {
                        continue;
                    }
                    int width = widthFor(child, column);
                    int height = heightAt(child, width);
                    child.setBounds(insets.left, y, width, height);
                    y += height;
                }
            }
        }

        @Override
        public void addLayoutComponent(String name, Component component) {
        }

        @Override
        public void removeLayoutComponent(Component component) {
        }
    }

    /**
     * The card, centred, at most {@link #CARD_WIDEST} wide and as tall as its words need at that
     * width. In a viewport it is as wide as the viewport, and as tall as it unless the card needs
     * more - then the viewport scrolls.
     */
    private static final class CardHolder extends JPanel implements Scrollable {

        private static final long serialVersionUID = 1L;

        private final JComponent card;

        CardHolder(JComponent card) {
            super(null);
            this.card = card;
            add(card);
        }

        /** The width this will get: its viewport's, its own, or its nearest ancestor's. */
        private int widthGiven() {
            if (getParent() instanceof JViewport && getParent().getWidth() > 0) {
                return getParent().getWidth();
            }
            int width = getWidth();
            for (Container up = getParent(); width <= 0 && up != null; up = up.getParent()) {
                width = up.getWidth();
            }
            return width > 0 ? width : CARD_WIDEST + 2 * MARGIN;
        }

        private static int cardWidth(int given) {
            return Math.max(1, Math.min(CARD_WIDEST, given - 2 * MARGIN));
        }

        @Override
        public Dimension getPreferredSize() {
            int width = cardWidth(widthGiven());
            return new Dimension(width + 2 * MARGIN, Column.heightAt(card, width) + 2 * ABOVE);
        }

        @Override
        public void doLayout() {
            int width = cardWidth(getWidth());
            int height = Column.heightAt(card, width);
            card.setBounds((getWidth() - width) / 2, Math.max(ABOVE, (getHeight() - height) / 2),
                    width, height);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation,
                int direction) {
            return orientation == SwingConstants.VERTICAL ? visible.height : visible.width;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return getParent() instanceof JViewport
                    && getParent().getHeight() > getPreferredSize().height;
        }
    }
}
