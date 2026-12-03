package de.fizkarlsruhe.ise.ontoboard.menu;

import static de.fizkarlsruhe.ise.ontoboard.menu.FindTermsWindowTest.onTheEventThread;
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
import javax.swing.JScrollPane;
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

    /**
     * At the size Project scripts... opens the window at: its opening size, or the screen's usable
     * size where that is smaller. At 1,280 x 800 on GitHub's Mac runner the output was 96 px tall,
     * where 1,280 x 680 had room: macOS fits a window to its screen after its first layout, and
     * the output took all of the loss (PR #46).
     */
    @Test
    void everyPartHasRoomAtTheOpeningSize() throws Exception {
        Rectangle usable = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getMaximumWindowBounds();
        opened(new Dimension(Math.min(ProjectScriptsWindow.OPENING.width, usable.width),
                Math.min(ProjectScriptsWindow.OPENING.height, usable.height)));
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
