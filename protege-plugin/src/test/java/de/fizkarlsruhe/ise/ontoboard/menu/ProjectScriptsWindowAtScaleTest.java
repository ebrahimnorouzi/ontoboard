package de.fizkarlsruhe.ise.ontoboard.menu;

import static de.fizkarlsruhe.ise.ontoboard.menu.FindTermsWindowTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.odk.OdkContainer;
import de.fizkarlsruhe.ise.ontoboard.odk.ProjectScripts;
import de.fizkarlsruhe.ise.ontoboard.odk.ScriptRun;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * F5 (1.157.0): the Project scripts window's parts - the list, the script's text and the output -
 * each with room to be used, what each script is for in sight without scrolling sideways, and
 * every button inside the window: at the opening size, at the size a laptop's 1080p screen at
 * 150 % leaves, and on a 1,024 x 768 screen. Runs at the display's scale, and again at 1.5 in the
 * surefire run "scaled".
 */
class ProjectScriptsWindowAtScaleTest {

    /** The least height, in pixels, a part needs to show a few rows: the notes' 120. */
    private static final int ROOM = 120;

    @TempDir
    Path project;

    private File ontologyDirectory;
    private JFrame frame;
    private ProjectScriptsWindow window;

    @BeforeEach
    void aProjectWithScripts() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the window needs a display");
        ontologyDirectory = project.resolve("src").resolve("ontology").toFile();
        assertTrue(ontologyDirectory.mkdirs());
        File scripts = project.resolve("src").resolve("scripts").toFile();
        assertTrue(scripts.mkdirs());
        write(new File(scripts, "run-command.sh"), "#!/bin/sh\nset -e\n\"$@\"\n");
        // A first sentence as long as the list shows: it must not push the list sideways.
        write(new File(scripts, "check-the-labels-of-every-imported-term.py"),
                "#!/usr/bin/env python3\n# Checks that every imported term has an English label "
                        + "and a definition, and lists those that have neither of them.\n"
                        + "import sys\n");
        StringBuilder longScript = new StringBuilder("#!/bin/sh\n# Tidies the release files.\n");
        for (int line = 0; line < 80; line++) {
            longScript.append("echo \"step ").append(line).append(": a line long enough to "
                    + "reach past the edge of the text area, so it scrolls sideways\"\n");
        }
        write(new File(scripts, "tidy.sh"), longScript.toString());
    }

    @AfterEach
    void close() throws Exception {
        if (frame != null) {
            onTheEventThread(() -> {
                frame.dispose();
                return null;
            });
        }
    }

    @Test
    void everyPartHasRoomAtTheOpeningSize() throws Exception {
        opened(ProjectScriptsWindow.OPENING);
        hasRoom();
    }

    /** 1,920 x 1,080 at 150 % is 1,280 x 720, less the taskbar. */
    @Test
    void everyPartHasRoomOnALaptopAt150Percent() throws Exception {
        opened(new Dimension(1280, 680));
        hasRoom();
    }

    /** 1,024 x 768, less the taskbar. */
    @Test
    void everyPartHasRoomOnA1024Screen() throws Exception {
        opened(new Dimension(1024, 728));
        hasRoom();
    }

    /**
     * S9 (1.160.0): a window system may make the window smaller after its first layout and
     * before it is drawn - macOS's did in 1.157.0's PR run - and the output then had what the
     * first layout's divider left it. Each size is laid out in one event-thread task, so nothing
     * is painted in between; the content is sized, not a shown frame, so that the test runs on
     * a screen smaller than its sizes too.
     */
    @Test
    void theOutputKeepsItsRoomWhenTheWindowShrinksBeforeItIsDrawn() throws Exception {
        Dimension[][] shrinks = {{new Dimension(1280, 800), new Dimension(1280, 640)},
            {new Dimension(1024, 900), new Dimension(1024, 728)}};
        for (Dimension[] sizes : shrinks) {
            onTheEventThread(() -> {
                JComponent content = neverShown();
                laidOutAt(content, sizes[0]);
                laidOutAt(content, sizes[1]);
                int tall = enclosing(window.output()).getHeight();
                assertTrue(tall >= ROOM, "the output is " + tall + " px tall at "
                        + sizes[1].width + "x" + sizes[1].height + ", laid out at "
                        + sizes[0].width + "x" + sizes[0].height + " first");
                return null;
            });
        }
    }

    /** S9: a divider moved before the window is drawn - by a drag, or by code - stays there. */
    @Test
    void aDividerMovedBeforeItIsDrawnStaysWhereItWasPut() throws Exception {
        onTheEventThread(() -> {
            JComponent content = neverShown();
            laidOutAt(content, new Dimension(1280, 800));
            JSplitPane split = outputSplit(content);
            split.setDividerLocation(300);
            laidOutAt(content, new Dimension(1280, 640));
            assertEquals(300, split.getDividerLocation());
            return null;
        });
    }

    /**
     * S9: once drawn, a window made smaller shares the change by the split's weight, as before
     * 1.160.0 - the script's side takes 0.7 of it - and the divider is not placed again.
     */
    @Test
    void onceDrawnASmallerWindowSharesTheChangeByTheWeight() throws Exception {
        onTheEventThread(() -> {
            JComponent content = neverShown();
            laidOutAt(content, new Dimension(1280, 800));
            JSplitPane split = outputSplit(content);
            int before = split.getDividerLocation();
            int height = split.getHeight();
            painted(content, "project-scripts-drawn-once");
            laidOutAt(content, new Dimension(1280, 640));
            // As BasicSplitPaneUI.distributeSpace works it out, truncated alike.
            int share = (int) (split.getResizeWeight() * (double) (split.getHeight() - height));
            assertEquals(before + share, split.getDividerLocation(),
                    "the divider, at " + before + " for a height of " + height);
            return null;
        });
    }

    /**
     * S9: once drawn, the divider is not placed again. Seen in a layout where the split pane
     * takes the place it was given even after it is drawn: one in which the divider's own size
     * changes too, as with a new look and feel.
     */
    @Test
    void onceDrawnTheDividerIsNotPlacedAgain() throws Exception {
        onTheEventThread(() -> {
            JComponent content = neverShown();
            laidOutAt(content, new Dimension(1280, 800));
            JSplitPane split = outputSplit(content);
            int before = split.getDividerLocation();
            painted(content, "project-scripts-drawn-once");
            split.setDividerSize(split.getDividerSize() + 4);
            laidOutAt(content, new Dimension(1280, 640));
            assertEquals(before, split.getDividerLocation());
            return null;
        });
    }

    /** The question before a run, as it opens: in a window of its own, painted to be read. */
    @Test
    void theConsentIsPaintedAtThisScale() throws Exception {
        onTheEventThread(() -> {
            ProjectScripts.Script script = ProjectScripts.in(ontologyDirectory).get(0);
            List<String> arguments = Arrays.asList("--fix",
                    "src/ontology/imports/ro_import.owl", "my file.owl");
            ScriptRun.Plan plan = ScriptRun.planFor(script, ontologyDirectory, "docker", null,
                    false, arguments, "obolibrary/odkfull:v1.6.1", OdkContainer.Host.unknown(),
                    null);
            JOptionPane question = new JOptionPane(ProjectScriptsWindow.consent(
                    script.getName(), plan, arguments, "The project asks for ODK v1.6.1; this "
                            + "machine has v1.5.4, which is used.", null),
                    JOptionPane.WARNING_MESSAGE, JOptionPane.OK_CANCEL_OPTION);
            frame = new JFrame("Run " + script.getName() + "?");
            frame.setContentPane(question);
            frame.pack();
            frame.setVisible(true);
            frame.validate();
            assertTrue(frame.getWidth() <= 1024, "the question is " + frame.getWidth()
                    + " px wide");
            painted(frame.getContentPane(), "project-scripts-consent");
            return null;
        });
    }

    // ------------------------------------------------------------------------------------- helpers

    private void opened(Dimension size) throws Exception {
        // A size is measured on a screen that can show it whole (PR #46).
        FindTermsWindowAtScaleTest.shownWhole(size);
        onTheEventThread(() -> {
            window = new ProjectScriptsWindow(ontologyDirectory,
                    new ProjectScriptsWindowTest.Recorded());
            frame = new JFrame("Project scripts");
            frame.setContentPane(window.content());
            frame.setSize(size);
            frame.setVisible(true);
            frame.validate();
            // The longest purpose, selected, so the list and the text are seen at their widest.
            window.list().setSelectedIndex(0);
            frame.validate();
            return null;
        });
    }

    /**
     * The window's content in a frame made displayable and never shown, so that nothing paints
     * it but the test, and its own size, not the screen's, is what the content is laid out at.
     */
    private JComponent neverShown() {
        if (frame != null) {
            frame.dispose();
        }
        window = new ProjectScriptsWindow(ontologyDirectory,
                new ProjectScriptsWindowTest.Recorded());
        JComponent content = window.content();
        JPanel holder = new JPanel(null);
        holder.add(content);
        frame = new JFrame("Project scripts");
        frame.setContentPane(holder);
        frame.addNotify();
        return content;
    }

    private static void laidOutAt(JComponent content, Dimension size) {
        content.setSize(size);
        content.validate();
    }

    /** The split between the script's side and the output. */
    private static JSplitPane outputSplit(JComponent content) {
        for (JSplitPane split : all(content, JSplitPane.class)) {
            if (split.getOrientation() == JSplitPane.VERTICAL_SPLIT) {
                return split;
            }
        }
        throw new AssertionError("no split above the output");
    }

    private void hasRoom() throws Exception {
        onTheEventThread(() -> {
            Container content = frame.getContentPane();
            tall(enclosing(window.list()), "the list");
            tall(enclosing(window.text()), "the script's text");
            tall(enclosing(window.output()), "the output");
            assertTrue(window.about().isShowing(), "what the script is for is on the screen");
            assertTrue(window.arguments().isShowing(), "the Arguments field is on the screen");
            JScrollPane list = (JScrollPane) enclosing(window.list());
            assertFalse(list.getHorizontalScrollBar().isShowing(),
                    "what each script is for fits the list's width");
            cutWithRoomToSpare(window.list());
            Rectangle inside = new Rectangle(0, 0, content.getWidth(), content.getHeight());
            int buttons = 0;
            for (AbstractButton button : all(content, AbstractButton.class)) {
                if (button.isShowing()) {
                    buttons++;
                    Rectangle at = SwingUtilities.convertRectangle(button.getParent(),
                            button.getBounds(), content);
                    assertTrue(inside.contains(at), "'" + button.getText() + "' at " + at
                            + " lies outside " + inside);
                }
            }
            assertTrue(buttons >= 7, buttons + " buttons are showing");
            painted(content, "project-scripts-" + frame.getWidth() + "x" + frame.getHeight());
            return null;
        });
    }

    /**
     * Each row's words cut by the list itself, at a word, with room to spare. At 150 % Swing
     * draws text a little wider than it measures it, and a label cutting its own text lost the
     * "..." past its edge: the 1.5 picture read "has an English." for "has an English...".
     */
    private static void cutWithRoomToSpare(JList<ProjectScripts.Script> scripts) {
        for (int at = 0; at < scripts.getModel().getSize(); at++) {
            Component cell = scripts.getCellRenderer().getListCellRendererComponent(scripts,
                    scripts.getModel().getElementAt(at), at, false, false);
            cell.setSize(scripts.getWidth(), cell.getPreferredSize().height);
            cell.doLayout();
            for (JLabel label : all((Container) cell, JLabel.class)) {
                int needs = label.getFontMetrics(label.getFont()).stringWidth(label.getText());
                assertTrue(needs <= label.getWidth() * 0.96, "'" + label.getText() + "' needs "
                        + needs + " px of a label " + label.getWidth() + " px wide");
            }
        }
    }

    private static void write(File file, String text) throws Exception {
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Painted at the display's scale, as a person sees it: it must paint without throwing. Saved
     * to {@code -Dontoboard.pictures=<folder>} when that is given, to be looked at.
     */
    private static void painted(Component component, String name) throws Exception {
        java.awt.geom.AffineTransform scale = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice().getDefaultConfiguration().getDefaultTransform();
        java.awt.image.BufferedImage picture = new java.awt.image.BufferedImage(
                (int) Math.ceil(component.getWidth() * scale.getScaleX()),
                (int) Math.ceil(component.getHeight() * scale.getScaleY()),
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D graphics = picture.createGraphics();
        graphics.transform(scale);
        component.paint(graphics);
        graphics.dispose();
        String folder = System.getProperty("ontoboard.pictures");
        if (folder != null) {
            javax.imageio.ImageIO.write(picture, "png", new File(folder,
                    name + "-" + scale.getScaleX() + ".png"));
        }
    }

    private static void tall(JComponent part, String what) {
        assertTrue(part.isShowing(), what + " is on the screen");
        assertTrue(part.getHeight() >= ROOM, what + " is " + part.getHeight() + " px tall");
    }

    private static JComponent enclosing(JComponent part) {
        JComponent scroll = (JComponent) SwingUtilities.getAncestorOfClass(JScrollPane.class,
                part);
        return scroll == null ? part : scroll;
    }

    private static <T extends Component> List<T> all(Container in, Class<T> type) {
        List<T> found = new ArrayList<T>();
        for (Component child : in.getComponents()) {
            if (type.isInstance(child)) {
                found.add(type.cast(child));
            }
            if (child instanceof Container) {
                found.addAll(all((Container) child, type));
            }
        }
        return found;
    }
}
