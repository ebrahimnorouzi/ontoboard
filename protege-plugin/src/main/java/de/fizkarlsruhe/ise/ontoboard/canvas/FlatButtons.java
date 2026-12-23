package de.fizkarlsruhe.ise.ontoboard.canvas;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.ButtonModel;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.JToolBar;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicToggleButtonUI;

/**
 * Flat buttons (1.159.0, the look phase): the board's toolbar and its floating cards. At rest a
 * button is its words and icon on whatever it stands on; under the pointer it has a faint
 * background, pressed a darker one, and a mode that is on - Focus, Pan or Select, Inferences,
 * Properties - the selection's blue, faint, ringed in it.
 *
 * <p>A button keeps its size: the room its look and feel's border gave it is kept, as an empty
 * border, so a toolbar that wraps wraps where it did. It keeps its words, icon, tooltip and
 * actions; only how it is painted changes. Should the look and feel change while Protégé runs,
 * a button gets that look and feel's painting back, still borderless.
 */
public final class FlatButtons {

    /** Under the pointer: the board's ink at 8%, which reads on a grey bar and on a white card. */
    static final Color HOVER = new Color(0x0F, 0x17, 0x2A, 0x14);

    /** Pressed: the same ink at 15%. */
    static final Color PRESSED = new Color(0x0F, 0x17, 0x2A, 0x26);

    /** A mode that is on: the selection's blue at 14%, and its ring in that blue. */
    static final Color ON = new Color(0x3D, 0x5A, 0xFE, 0x24);
    static final Color ON_RING = Color.decode(SchemaStyles.SELECTION);

    /** The background's corner. */
    private static final int ARC = 8;

    private FlatButtons() {
    }

    /** {@code button}, flat. Once: flat again, it is left as it is. */
    public static <B extends AbstractButton> B flat(B button) {
        if (button.getUI() instanceof Flat) {
            return button;
        }
        Insets room = button.getInsets();
        button.setUI(button instanceof JToggleButton ? new FlatToggleUI() : new FlatUI());
        button.setBorder(BorderFactory.createEmptyBorder(room.top, room.left, room.bottom,
                room.right));
        button.setContentAreaFilled(false);
        button.setOpaque(false);
        button.setRolloverEnabled(true);
        return button;
    }

    /**
     * Every button in {@code container}, flat - and in the panels and toolbars inside it, but not
     * inside a combo box or the like, whose arrow is a button of its own.
     */
    public static <C extends Container> C flatten(C container) {
        for (Component part : container.getComponents()) {
            if (part instanceof AbstractButton) {
                flat((AbstractButton) part);
            } else if (part instanceof JPanel || part instanceof JToolBar) {
                flatten((Container) part);
            }
        }
        return container;
    }

    /** The two painters, told apart from a look and feel's. */
    private interface Flat {
    }

    private static final class FlatUI extends BasicButtonUI implements Flat {
        @Override
        public void update(Graphics g, JComponent c) {
            paintBackground(g, (AbstractButton) c);
            paint(g, c);
        }
    }

    private static final class FlatToggleUI extends BasicToggleButtonUI implements Flat {
        @Override
        public void update(Graphics g, JComponent c) {
            paintBackground(g, (AbstractButton) c);
            paint(g, c);
        }
    }

    /** The background a button has in its state now: none at rest. */
    static void paintBackground(Graphics g, AbstractButton button) {
        ButtonModel model = button.getModel();
        if (!button.isEnabled()) {
            return;
        }
        Color fill = model.isArmed() && model.isPressed() ? PRESSED
                : model.isSelected() ? ON
                : model.isRollover() ? HOVER : null;
        if (fill == null) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D face = new RoundRectangle2D.Double(0.5, 0.5, button.getWidth() - 1,
                    button.getHeight() - 1, ARC, ARC);
            g2.setColor(fill);
            g2.fill(face);
            if (model.isSelected()) {
                g2.setColor(ON_RING);
                g2.draw(face);
            }
        } finally {
            g2.dispose();
        }
    }
}
