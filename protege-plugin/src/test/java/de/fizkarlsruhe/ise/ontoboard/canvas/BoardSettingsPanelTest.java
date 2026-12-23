package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * More > Board settings... (1.155.0): each kind's colour, shape and line, the arrangement, for
 * all of a person's ontologies or for this project - shared through git - with Reset and a
 * preview.
 */
class BoardSettingsPanelTest {

    private static Map<String, String> of(String... keysAndValues) {
        Map<String, String> map = new LinkedHashMap<String, String>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put(keysAndValues[i], keysAndValues[i + 1]);
        }
        return map;
    }

    @Test
    void itEditsThePersonsLookOrTheProjectsAndNeverMixesThem() {
        BoardSettingsPanel panel = new BoardSettingsPanel(of("obClass.fill", "#111111"),
                Collections.<String, String>emptyMap(), true);
        assertEquals("#111111", panel.shownValue("obClass.fill"), "the person's look to start");

        panel.set("obSubClass.colour", "#222222");
        panel.setForProject(true);
        assertEquals(BoardLook.defaults().get("obClass.fill"), panel.shownValue("obClass.fill"),
                "the project's own look: nothing of the person's");
        panel.set("obClass.fill", "#333333");

        assertEquals(of("obClass.fill", "#111111", "obSubClass.colour", "#222222"), panel.personChanges());
        assertEquals(of("obClass.fill", "#333333"), panel.projectChanges());
        assertEquals("#333333", panel.previewLook().get("obClass.fill"), "the preview: the project's over the person's");
        assertEquals("#222222", panel.previewLook().get("obSubClass.colour"));
    }

    @Test
    void resetTakesWhatIsEditedBackToTheDefaults() {
        BoardSettingsPanel panel = new BoardSettingsPanel(of("obClass.fill", "#111111"),
                of("board.spacing", "roomy"), true);

        panel.reset();

        assertEquals(Collections.emptyMap(), panel.personChanges());
        assertEquals(of("board.spacing", "roomy"), panel.projectChanges(), "only what is edited");
        assertEquals(BoardLook.defaults().get("obClass.fill"), panel.shownValue("obClass.fill"));
    }

    @Test
    void aBoardWithNoProjectFileHasNoProjectToKeepALookIn() {
        BoardSettingsPanel panel = new BoardSettingsPanel(Collections.<String, String>emptyMap(),
                Collections.<String, String>emptyMap(), false);

        panel.setForProject(true);
        panel.set("obClass.fill", "#333333");

        assertFalse(panel.forProject());
        assertEquals(of("obClass.fill", "#333333"), panel.personChanges());
    }

    /** The outline and the fill each go by namespace or by kind (1.157.0, H6). */
    @Test
    void theOutlineAndTheFillGoByNamespaceOrByKind() {
        BoardSettingsPanel panel = new BoardSettingsPanel(Collections.<String, String>emptyMap(),
                Collections.<String, String>emptyMap(), true);
        assertEquals("namespace", panel.shownValue(BoardLook.OUTLINE_BY), "as the board was");
        assertEquals("kind", panel.shownValue(BoardLook.FILL_BY), "as the board was");

        panel.set(BoardLook.OUTLINE_BY, "kind");
        panel.set(BoardLook.FILL_BY, "namespace");
        panel.set(BoardLook.OUTLINE_BY, "sideways");

        assertEquals(of(BoardLook.OUTLINE_BY, "kind", BoardLook.FILL_BY, "namespace"),
                panel.personChanges());
    }

    /** Board settings lists the namespaces on the board by their prefixes, the IRI for none. */
    @Test
    void theNamespacesSectionListsTheBoardsNamespacesByPrefix() {
        BoardSettingsPanel panel = new BoardSettingsPanel(Collections.<String, String>emptyMap(),
                Collections.<String, String>emptyMap(), true,
                of("http://example.org/pizza#", "pizza:", "http://purl.obolibrary.org/obo/", "obo:",
                        "urn:x:", "urn:x:"),
                of("http://example.org/pizza#", "#2B7FD4"), Collections.<String, String>emptyMap());

        assertEquals(java.util.Arrays.asList("obo:", "pizza:", "urn:x:"), panel.namespacesShown());
    }

    /**
     * A namespace's outline and fill are changed in the panel, on copies: the view keeps them in
     * the board's file on OK, and a Cancel leaves the board as it was.
     */
    @Test
    void aNamespacesColoursAreChangedOnCopies() {
        Map<String, String> outlines = of("http://example.org/pizza#", "#2B7FD4");
        Map<String, String> fills = new LinkedHashMap<String, String>();
        BoardSettingsPanel panel = new BoardSettingsPanel(Collections.<String, String>emptyMap(),
                Collections.<String, String>emptyMap(), true, of("http://example.org/pizza#", "pizza:"),
                outlines, fills);

        panel.setNamespaceColour("http://example.org/pizza#", false, "#123456");
        panel.setNamespaceColour("http://example.org/pizza#", true, "#ABCDEF");

        assertEquals("#123456", panel.namespaceOutlines().get("http://example.org/pizza#"));
        assertEquals("#ABCDEF", panel.namespaceFills().get("http://example.org/pizza#"));
        assertEquals("#2B7FD4", outlines.get("http://example.org/pizza#"), "the board's own map");
        assertTrue(fills.isEmpty(), "the board's own map");
    }

    /** Line labels are small, normal or large (1.157.0, H6). */
    @Test
    void theLabelSizeIsASetting() {
        BoardSettingsPanel panel = new BoardSettingsPanel(Collections.<String, String>emptyMap(),
                Collections.<String, String>emptyMap(), true);
        assertEquals("normal", panel.shownValue(BoardLook.LABEL_SIZE));

        panel.set(BoardLook.LABEL_SIZE, "large");

        assertEquals(of(BoardLook.LABEL_SIZE, "large"), panel.personChanges());
    }

    /**
     * Every setting shows in a preview of the open board (1.157.0, H6): the arrangement, the
     * spacing, the label size, the outline and the fill each change what the preview draws.
     */
    @Test
    void everySettingShowsInThePreview() throws Exception {
        BoardSettingsPanel panel = new BoardSettingsPanel(Collections.<String, String>emptyMap(),
                Collections.<String, String>emptyMap(), true);
        panel.previewTheBoard(BoardPreviewTest.pizzeriaPreview());
        String before = BoardPreviewTest.drawing(panel.previewGraph());

        for (String[] change : new String[][] {{BoardLook.ARRANGEMENT, "HIERARCHICAL"},
            {BoardLook.SPACING, "roomy"}, {BoardLook.LABEL_SIZE, "large"},
            {BoardLook.OUTLINE_BY, "kind"}, {BoardLook.FILL_BY, "namespace"}}) {
            panel.reset();
            panel.set(change[0], change[1]);
            assertTrue(!before.equals(BoardPreviewTest.drawing(panel.previewGraph())),
                    change[0] + " " + change[1] + " left the preview as it was");
        }
    }

    @Test
    void theSettingsReadAt1024By768() throws Exception {
        BoardSettingsPanel panel = new BoardSettingsPanel(of("obClass.fill", "#FFF7E6"),
                Collections.<String, String>emptyMap(), true);
        // The dialog's content at 1024x768: the window's frame and its buttons take the rest.
        panel.setSize(980, 640);
        layOut(panel);
        BufferedImage picture = new BufferedImage(980, 640, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D graphics = picture.createGraphics();
        panel.printAll(graphics);
        graphics.dispose();
        File png = new File("target/board-settings.png");
        ImageIO.write(picture, "PNG", png);
        assertTrue(png.length() > 0);
        assertTrue(panel.getPreferredSize().width <= 980 && panel.getPreferredSize().height <= 640,
                "fits a 1024x768 screen: " + panel.getPreferredSize());
    }

    private static void layOut(java.awt.Component component) {
        component.doLayout();
        if (component instanceof java.awt.Container) {
            for (java.awt.Component child : ((java.awt.Container) component).getComponents()) {
                layOut(child);
            }
        }
    }

    /** The namespaces Protégé showed in the maintainer's board, two with long IRIs. */
    private static final String[] NAMESPACES = {
        "http://www.ontologydesignpatterns.org/cp/owl/componency.owl#",
        "https://ebrahimnorouzi.github.io/pizza-ontology/pizza.owl#",
        "https://example.org/pizzabfo/", "https://nfdi.fiz-karlsruhe.de/ontology/",
        "http://purl.obolibrary.org/obo/"};

    /**
     * A long namespace is named by its end in Board settings (1.157.0): its whole IRI widened the
     * form until a scroll bar ran under it (Task 31's hand check). The IRI is in its tooltip.
     */
    @Test
    void aLongNamespaceIsNamedByItsEnd() {
        assertEquals("\u2026/pizza-ontology/pizza.owl#",
                BoardSettingsPanel.shortName("https://ebrahimnorouzi.github.io/pizza-ontology/pizza.owl#"));
        assertEquals("\u2026/cp/owl/componency.owl#",
                BoardSettingsPanel.shortName("http://www.ontologydesignpatterns.org/cp/owl/componency.owl#"));
        assertEquals("nfdi.fiz-karlsruhe.de/ontology/",
                BoardSettingsPanel.shortName("https://nfdi.fiz-karlsruhe.de/ontology/"));
        assertEquals("example.org/pizzabfo/", BoardSettingsPanel.shortName("https://example.org/pizzabfo/"));
        assertEquals("obo:", BoardSettingsPanel.shortName("obo:"));
    }

    /**
     * With the board's namespaces listed, the form still needs no scroll bar across. Laid out as
     * Board settings opens it: JOptionPane packs its dialog to the panel's own size.
     */
    @Test
    void longNamespacesKeepTheFormFromScrollingAcross() {
        BoardSettingsPanel panel = withTheNamespaces();
        panel.setSize(panel.getPreferredSize());
        layOut(panel);

        javax.swing.JScrollPane form = formOf(panel);
        int wide = form.getViewport().getView().getPreferredSize().width;
        int room = form.getViewport().getExtentSize().width;
        assertTrue(wide <= room, "the form is " + wide + " px wide in " + room + " px");
    }

    /**
     * In a wider font the form still needs no scroll bar across: its pane is as wide as the form
     * (Task 46). GitHub's Linux runner draws Board settings in DejaVu Sans, where the form came to
     * 643 px in a pane held at 560. Here its fonts are made 3 points larger, on any system. That the
     * settings still fit a 1024x768 screen is {@link #theSettingsReadAt1024By768}'s, in the system's
     * own fonts - DejaVu Sans on Linux, and in release-checks.ps1: a larger font than any system
     * draws in would not fit, and is not asked to.
     */
    @Test
    void inAWiderFontTheFormStillNeedsNoScrollBarAcross() {
        BoardSettingsPanel panel = withTheNamespaces();
        javax.swing.JScrollPane form = formOf(panel);
        int before = form.getViewport().getView().getPreferredSize().width;
        larger(form.getViewport().getView(), 3f);
        panel.setSize(panel.getPreferredSize());
        layOut(panel);

        int wide = form.getViewport().getView().getPreferredSize().width;
        int room = form.getViewport().getExtentSize().width;
        assertTrue(wide > before, "the larger fonts widened the form: " + before + " -> " + wide);
        assertTrue(wide <= room, "the form is " + wide + " px wide in " + room + " px");
    }

    /**
     * On a screen with 672 px above the taskbar - 1920 x 1080 at 150 % - Board settings fits, its
     * OK and Cancel too (Task 51's hand check): its dialog was 720 px high, and the buttons were
     * under the taskbar. The panel takes what is left once the dialog's title bar and buttons are
     * round it; its form scrolls, and still needs no scroll bar across.
     */
    @Test
    void onAScreenOf672PixelsTheDialogFits() {
        BoardSettingsPanel panel = withTheNamespaces();
        panel.fitScreenHeight(672);
        int high = panel.getPreferredSize().height;
        assertTrue(high + BoardSettingsPanel.DIALOG_CHROME <= 672, "the panel is " + high + " px high");

        panel.setSize(panel.getPreferredSize());
        layOut(panel);
        javax.swing.JScrollPane form = formOf(panel);
        int view = form.getViewport().getView().getPreferredSize().height;
        assertTrue(form.getViewport().getExtentSize().height < view, "the form scrolls");
        assertTrue(form.getViewport().getView().getPreferredSize().width
                <= form.getViewport().getExtentSize().width, "and needs no scroll bar across");
    }

    /**
     * The dialog is placed inside the screen's usable part, above its taskbar (Task 52's re-check
     * on Windows): held to 662 px, it was still centred on the board, at y 58, and Java keeps a
     * window inside the whole screen only - its bottom at 720, OK and Cancel under the taskbar at
     * 672. On a second screen it stays on that screen.
     */
    @Test
    void theDialogIsPlacedAboveTheTaskbar() {
        java.awt.Point at = BoardSettingsPanel.placeInside(new java.awt.Rectangle(284, 58, 996, 662),
                new java.awt.Rectangle(0, 0, 1280, 672));
        assertEquals(new java.awt.Point(284, 10), at, "its bottom at 672");

        assertEquals(new java.awt.Point(2204, 0), BoardSettingsPanel.placeInside(
                new java.awt.Rectangle(2300, -20, 996, 662), new java.awt.Rectangle(1920, 0, 1280, 672)),
                "on the second screen, inside it");
        assertEquals(new java.awt.Point(300, 100), BoardSettingsPanel.placeInside(
                new java.awt.Rectangle(300, 100, 996, 500), new java.awt.Rectangle(0, 0, 1920, 1040)),
                "a dialog that fits stays where it is");
    }

    private static BoardSettingsPanel withTheNamespaces() {
        Map<String, String> names = new LinkedHashMap<String, String>();
        Map<String, String> outlines = new LinkedHashMap<String, String>();
        for (String namespace : NAMESPACES) {
            names.put(namespace, namespace.endsWith("obo/") ? "obo:" : namespace);
            outlines.put(namespace, "#2B7FD4");
        }
        return new BoardSettingsPanel(Collections.<String, String>emptyMap(),
                Collections.<String, String>emptyMap(), true, names, outlines,
                Collections.<String, String>emptyMap());
    }

    private static javax.swing.JScrollPane formOf(BoardSettingsPanel panel) {
        javax.swing.JScrollPane form = null;
        for (java.awt.Component part : panel.getComponents()) {
            if (part instanceof javax.swing.JScrollPane) {
                form = (javax.swing.JScrollPane) part;
            }
        }
        return form;
    }

    /** Every font in the component and inside it, made larger by the points given. */
    private static void larger(java.awt.Component component, float points) {
        java.awt.Font font = component.getFont();
        if (font != null) {
            component.setFont(font.deriveFont(font.getSize2D() + points));
        }
        if (component instanceof java.awt.Container) {
            for (java.awt.Component child : ((java.awt.Container) component).getComponents()) {
                larger(child, points);
            }
        }
    }

    /**
     * The open board's preview is never drawn below half size, the smallest the board itself shows
     * so that labels can be read: fitted to its pane, the pizzeria's came out at a quarter, and none
     * of it could be read (Task 31's hand check). What does not fit scrolls.
     */
    @Test
    void thePreviewIsNeverDrawnBelowHalfSize() throws Exception {
        BoardSettingsPanel panel = new BoardSettingsPanel(Collections.<String, String>emptyMap(),
                Collections.<String, String>emptyMap(), true);

        panel.previewTheBoard(BoardPreviewTest.pizzeriaPreview());

        double scale = panel.previewGraph().getView().getScale();
        assertTrue(scale >= 0.5, "drawn at " + scale);
    }

    /** A list on the form whose first choice reads this, or null. */
    private static javax.swing.JComboBox<?> listStartingWith(java.awt.Container in, String first) {
        for (java.awt.Component child : in.getComponents()) {
            if (child instanceof javax.swing.JComboBox) {
                javax.swing.JComboBox<?> list = (javax.swing.JComboBox<?>) child;
                if (list.getItemCount() > 0 && first.equals(list.getItemAt(0))) {
                    return list;
                }
            }
            if (child instanceof java.awt.Container) {
                javax.swing.JComboBox<?> found = listStartingWith((java.awt.Container) child, first);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** Whether a label on the form reads this. */
    private static boolean labelled(java.awt.Container in, String text) {
        for (java.awt.Component child : in.getComponents()) {
            if (child instanceof javax.swing.JLabel && text.equals(((javax.swing.JLabel) child).getText())) {
                return true;
            }
            if (child instanceof java.awt.Container && labelled((java.awt.Container) child, text)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The look phase (1.159.0): the style is chosen in Board settings - Cards, the default, or
     * Classic, the board as 1.158.0 drew it - and kept as the person's change.
     */
    @Test
    void theStyleIsChosenInBoardSettings() {
        final BoardSettingsPanel panel = new BoardSettingsPanel(Collections.<String, String>emptyMap(),
                Collections.<String, String>emptyMap(), true);
        final javax.swing.JComboBox<?> list = listStartingWith(panel, "Cards");

        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals("cards", panel.shownValue(BoardLook.STYLE)),
                () -> assertTrue(labelled(panel, "Style"), "a row named Style"),
                () -> assertTrue(list != null, "a list of styles, Cards first"),
                () -> assertEquals("Classic (1.158.0's board)",
                        list == null || list.getItemCount() < 2 ? null : list.getItemAt(1)));

        list.setSelectedIndex(1);

        assertEquals(of(BoardLook.STYLE, "classic"), panel.personChanges(),
                "chosen, and kept as the person's");
    }

    /**
     * The preview is painted by the board's own canvas (1.159.0, the look phase), so it shows the
     * style as the board draws it: on a plain canvas a box on Cards had no shadow at all.
     */
    @Test
    void thePreviewIsPaintedByTheBoardsCanvas() {
        BoardSettingsPanel panel = new BoardSettingsPanel(Collections.<String, String>emptyMap(),
                Collections.<String, String>emptyMap(), false);
        java.util.List<com.mxgraph.swing.mxGraphComponent> boards =
                new java.util.ArrayList<com.mxgraph.swing.mxGraphComponent>();
        java.util.Deque<java.awt.Component> left = new java.util.ArrayDeque<java.awt.Component>();
        left.add(panel);
        while (!left.isEmpty()) {
            java.awt.Component next = left.pop();
            if (next instanceof com.mxgraph.swing.mxGraphComponent) {
                boards.add((com.mxgraph.swing.mxGraphComponent) next);
            } else if (next instanceof java.awt.Container) {
                left.addAll(java.util.Arrays.asList(((java.awt.Container) next).getComponents()));
            }
        }
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(1, boards.size(), "one preview"),
                () -> assertTrue(!boards.isEmpty() && boards.get(0).getCanvas() instanceof BoardCanvas,
                        "painted by " + (boards.isEmpty() ? null
                                : boards.get(0).getCanvas().getClass().getName())));
    }

    /** The list of pointing devices on the form: the one whose first choice is Auto's. */
    private static javax.swing.JComboBox<?> pointingDeviceList(java.awt.Container in) {
        for (java.awt.Component child : in.getComponents()) {
            if (child instanceof javax.swing.JComboBox) {
                javax.swing.JComboBox<?> list = (javax.swing.JComboBox<?>) child;
                if (list.getItemCount() > 0
                        && WheelGesture.Device.AUTO.getLabel().equals(list.getItemAt(0))) {
                    return list;
                }
            }
            if (child instanceof java.awt.Container) {
                javax.swing.JComboBox<?> found = pointingDeviceList((java.awt.Container) child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /**
     * The pointing device (1.159.0, N11) is on the form, with Auto, Mouse and Trackpad, and shows
     * the one the person chose.
     */
    @Test
    void theFormOffersAutoMouseAndTrackpad() {
        BoardSettingsPanel panel = new BoardSettingsPanel(Collections.<String, String>emptyMap(),
                Collections.<String, String>emptyMap(), true);
        panel.showPointingDevice(WheelGesture.Device.MOUSE);

        javax.swing.JComboBox<?> list = pointingDeviceList(panel);

        assertTrue(list != null, "no list of pointing devices on the form");
        assertEquals(3, list.getItemCount());
        assertEquals(WheelGesture.Device.MOUSE.getLabel(), list.getSelectedItem());
        assertEquals(WheelGesture.Device.TRACKPAD.getLabel(), list.getItemAt(2));
    }

    /**
     * The device is the person's alone, whichever look is edited: never in the project's file,
     * which everybody who opens the project shares, and not part of the person's look either.
     */
    @Test
    void thePointingDeviceIsThePersonsWhicheverLookIsEdited() {
        BoardSettingsPanel panel = new BoardSettingsPanel(Collections.<String, String>emptyMap(),
                Collections.<String, String>emptyMap(), true);
        panel.showPointingDevice(WheelGesture.Device.AUTO);
        panel.setForProject(true);

        pointingDeviceList(panel).setSelectedIndex(WheelGesture.Device.TRACKPAD.ordinal());
        panel.setForProject(false);

        assertEquals(WheelGesture.Device.TRACKPAD, panel.pointingDevice(),
                "kept through the switch of the look edited");
        assertEquals(Collections.emptyMap(), panel.projectChanges(), "nothing in the project's file");
        assertEquals(Collections.emptyMap(), panel.personChanges(), "nor in the person's look");
    }
}
