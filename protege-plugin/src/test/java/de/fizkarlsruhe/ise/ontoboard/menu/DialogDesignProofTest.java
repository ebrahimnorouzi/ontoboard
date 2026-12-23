package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.swing.JPanel;
import org.junit.jupiter.api.Test;

/**
 * Renders the parameter form to a PNG so its appearance can be looked at.
 *
 * <p>{@code CanvasDesignProofTest} does this for the diagram, and the reasoning is the same and
 * applies more strongly here: the form is what every single operation in this plugin puts in
 * front of a user, and until now the only way to see one was to launch Prot&eacute;g&eacute;,
 * find the menu item and open it. A claim about how it looks rested on somebody squinting.
 *
 * <p>A Swing panel paints headlessly as long as it is given a size and laid out, which is all
 * this does. The images land in {@code target/design/}, beside the canvas ones.
 *
 * <p>What it asserts is deliberately weak, for the reason the canvas proof gives: a test cannot
 * tell handsome from ugly. It can tell blank from not blank, and it can measure the things that
 * are actually decidable - that every control fits inside the panel, and that the form does not
 * run off the bottom of a laptop screen - which are the two ways a form goes wrong without
 * anybody noticing until a user reports it.
 */
class DialogDesignProofTest {

    private static File designDirectory() {
        File directory = new File("target/design");
        directory.mkdirs();
        return directory;
    }

    /**
     * One of each kind of control, with the help text and defaults a real operation supplies.
     *
     * <p>Taken from the real actions rather than invented: the choice and the two flags are
     * <i>Refresh imports</i>'s, the multiline is a commit message, the file field is
     * <i>Import terms…</i>'s, and the long help is the sort those actions actually carry. A
     * form reviewed on three short labels is a form reviewed on nothing.
     */
    private static List<Parameter> representativeForm() {
        return Arrays.asList(
                Parameter.of("what", "Do what", Parameter.Kind.CHOICE)
                        .choices("Show what is open", "Open a pull request for this branch")
                        .defaultValue("Show what is open")
                        .help("Showing what is open needs nothing but a GitHub remote and a "
                                + "logged-in gh.\n\nOpening one proposes the branch you are "
                                + "currently on. It is checked with gh's own --dry-run first, "
                                + "and you see the exact command before anything is created.")
                        .build(),
                Parameter.of("title", "Title", Parameter.Kind.TEXT)
                        .defaultValue("")
                        .help("What the pull request is called. Required when opening one.")
                        .build(),
                Parameter.of("body", "Description", Parameter.Kind.MULTILINE)
                        .defaultValue("")
                        .help("What changed and why, for whoever reviews it. Worth saying: "
                                + "which terms were added or obsoleted, and whether the "
                                + "quality report is clean.")
                        .build(),
                Parameter.of("source", "Take terms from", Parameter.Kind.FILE)
                        .defaultValue("")
                        .help("An OWL file on this machine, or an IRI to download.")
                        .build(),
                Parameter.of("rebuild", "Rebuild the modules", Parameter.Kind.FLAG)
                        .defaultValue("false")
                        .help("Off by default, so this reports without touching anything.")
                        .build(),
                Parameter.of("draft", "Open it as a draft", Parameter.Kind.FLAG)
                        .defaultValue("false")
                        .help("A draft is visible and reviewable but cannot be merged.")
                        .build());
    }

    /**
     * Lays the panel out at its preferred size and paints it.
     *
     * <p><b>{@code validate()}, not {@code doLayout()}.</b> This used recursive {@code doLayout}
     * and produced a picture of the result dialog with no column headers on its table - which
     * looked exactly like a real defect and was not one. A {@code JTable}'s header lives in its
     * scroll pane's column-header viewport, and only {@code validate} lays that out; checked
     * afterwards, the header is there with its three columns at 672x20. A proof image that
     * lies about the product is worse than no proof image.
     *
     * <p>{@code addNotify} comes first because validation needs a peer-ish hierarchy to settle
     * sizes against.
     */
    private static BufferedImage render(javax.swing.JComponent panel) {
        Dimension size = panel.getPreferredSize();
        panel.setSize(size);
        panel.addNotify();
        panel.validate();
        BufferedImage image = new BufferedImage(Math.max(1, size.width),
                Math.max(1, size.height), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
        panel.paint(graphics);
        graphics.dispose();
        return image;
    }

    private static int distinctColours(BufferedImage image) {
        java.util.Set<Integer> seen = new java.util.HashSet<Integer>();
        for (int y = 0; y < image.getHeight(); y += 2) {
            for (int x = 0; x < image.getWidth(); x += 2) {
                seen.add(image.getRGB(x, y));
                if (seen.size() > 64) {
                    return seen.size();
                }
            }
        }
        return seen.size();
    }

    /**
     * Build's form for an ODK project: the target, ODK's four switches ticked as ODK's
     * defaults are, and under them the make command they come to - written again as a box or
     * the target changes. Rendered for a look, as the other forms are.
     */
    @Test
    void buildsFormSaysTheMakeCommandItsBoxesComeTo() throws Exception {
        Map<String, java.awt.Component> controls =
                new java.util.LinkedHashMap<String, java.awt.Component>();
        JPanel content = ParameterDialog.content(null, "Docker is not running, so OntoBoard "
                + "runs ODK's own recipes itself, inside Protege - the same Makefile, without "
                + "the container.", BuildAction.form(Arrays.asList("test", "test_fast",
                        "reason_test"), "test", "The targets OntoBoard's own engine can run.",
                        true, null), controls, BuildAction::commandShown);
        javax.swing.JLabel line = named(content, ParameterDialog.PREVIEW);

        assertEquals("make test", line.getText());
        ((javax.swing.JCheckBox) controls.get("switch.MIR")).setSelected(false);
        assertEquals("make test MIR=false", line.getText());
        ((javax.swing.JCheckBox) controls.get("switch.IMP")).setSelected(false);
        assertEquals("make test IMP=false MIR=false", line.getText());
        // The chosen words stay true with the boxes unticked (the 1.154.0 review's M3).
        String chosen = String.valueOf(((javax.swing.JComboBox<?>) controls.get("target"))
                .getSelectedItem());
        assertFalse(chosen.toLowerCase(java.util.Locale.ROOT).contains("download"), chosen);
        ((javax.swing.JComboBox<?>) controls.get("target")).setSelectedItem(
                de.fizkarlsruhe.ise.ontoboard.odk.TargetWords.choice("test_fast"));
        assertEquals("make test_fast IMP=false MIR=false", line.getText());

        BufferedImage image = render(content);
        File png = new File(designDirectory(), "build-form.png");
        ImageIO.write(image, "PNG", png);
        assertTrue(png.isFile() && png.length() > 2048, png.getAbsolutePath());
    }

    /**
     * E3: an ODK project's targets in plain words - what each does, then make's command - in
     * the plan's order, the plan's first choice chosen; a plain Makefile's targets as they are.
     */
    @Test
    void buildsChoicesAreThePlansTargetsInPlainWords(@org.junit.jupiter.api.io.TempDir File temp)
            throws Exception {
        File root = new File(temp, "eggboil");
        for (Map.Entry<String, byte[]> file : de.fizkarlsruhe.ise.ontoboard.odk.seed.Goldens
                .seedTree("eggboil").entrySet()) {
            File target = new File(root, file.getKey());
            java.nio.file.Files.createDirectories(target.getParentFile().toPath());
            java.nio.file.Files.write(target.toPath(), file.getValue());
        }
        de.fizkarlsruhe.ise.ontoboard.odk.BuildPlan plan =
                de.fizkarlsruhe.ise.ontoboard.odk.BuildPlan.inContainer(
                        new File(root, "src/ontology/eggboil-edit.owl"),
                        "obolibrary/odkfull:v1.6.1", "docker");

        Parameter target = BuildAction.form(plan.targets(), plan.defaultTarget(), plan.help(),
                true, null).get(0);

        List<String> words = new java.util.ArrayList<String>();
        for (String one : plan.targets()) {
            words.add(de.fizkarlsruhe.ise.ontoboard.odk.TargetWords.choice(one));
        }
        assertEquals(words, target.getChoices());
        assertEquals("Check everything - make test", target.getDefaultValue());
        assertTrue(target.getChoices().contains("Check quickly (keeps the imports as they are)"
                + " - make test_fast"), target.getChoices().toString());
        assertEquals(Arrays.asList("all", "test"), BuildAction.form(Arrays.asList("all", "test"),
                "test", "Read from this project's own Makefile.", false, null).get(0)
                .getChoices());
    }

    /**
     * ODK's update is not a target Build offers for ODK's Makefile, whichever list the form is
     * given - the Makefile's own, as the container's and ODK's tools' routes give it (the 1.154.0
     * review's I1: 83dbf29 filtered another list). Update project files... runs it. A plain
     * Makefile's targets are offered as they are.
     */
    @Test
    void buildDoesNotOfferOdksUpdateForOdksMakefile(@org.junit.jupiter.api.io.TempDir File temp)
            throws Exception {
        File root = new File(temp, "eggboil");
        for (Map.Entry<String, byte[]> file : de.fizkarlsruhe.ise.ontoboard.odk.seed.Goldens
                .seedTree("eggboil").entrySet()) {
            File target = new File(root, file.getKey());
            java.nio.file.Files.createDirectories(target.getParentFile().toPath());
            java.nio.file.Files.write(target.toPath(), file.getValue());
        }
        List<String> makefiles = de.fizkarlsruhe.ise.ontoboard.odk.MakeRun.targetsFor(
                new File(root, "src/ontology/eggboil-edit.owl"));
        assertTrue(makefiles.contains("update_repo"), makefiles.toString());

        List<String> offered = BuildAction.form(makefiles, "test",
                "Read from this project's own Makefile.", true, null).get(0).getChoices();

        assertTrue(offered.contains(de.fizkarlsruhe.ise.ontoboard.odk.TargetWords.choice("test")),
                offered.toString());
        assertTrue(offered.stream().noneMatch(choice -> choice.endsWith("update_repo")),
                offered.toString());
        assertTrue(BuildAction.form(Arrays.asList("all", "update_repo"), "all",
                "Read from this project's own Makefile.", false, null).get(0).getChoices()
                .contains("update_repo"));
    }

    /** What Build runs is the target a choice names - the words are only said. */
    @Test
    void theTargetBuildRunsIsTheOneTheChoiceNames() {
        Map<String, String> chosen = new HashMap<String, String>();
        chosen.put("target", "Check quickly (keeps the imports as they are) - make test_fast");
        assertEquals("test_fast", BuildAction.targetIn(chosen));
        chosen.put("target", "reason_test");
        assertEquals("reason_test", BuildAction.targetIn(chosen));
    }

    /**
     * A line under the form wider than the explanation wraps at the explanation's width: a
     * release's command with a version IRI of its own does not make the dialog that wide.
     */
    @Test
    void aLongLineUnderTheFormWrapsAtTheExplanationsWidth() throws Exception {
        final String command = "Release, with fresh imports - make clean, then make "
                + "prepare_release VERSION=1.0.0 ANNOTATE_ONTOLOGY_VERSION='annotate -V "
                + "https://example.org/eggboil/eggboil/1.0.0/$@ --annotation owl:versionInfo "
                + "1.0.0'";
        List<Parameter> version = Arrays.asList(Parameter.of("version", "Version",
                Parameter.Kind.TEXT).defaultValue("1.0.0")
                .help("It becomes the tag v<version> and part of the version IRI.").build());
        String explanation = "Builds the release with ODK's prepare_release, in ODK's container.";
        JPanel content = ParameterDialog.content(null, explanation, version,
                new java.util.LinkedHashMap<String, java.awt.Component>(), values -> command);
        JPanel without = ParameterDialog.content(null, explanation, version,
                new java.util.LinkedHashMap<String, java.awt.Component>(), null);
        javax.swing.JLabel line = named(content, ParameterDialog.PREVIEW);

        assertTrue(line.getText().contains("ANNOTATE_ONTOLOGY_VERSION='annotate -V https://"
                + "example.org/eggboil/eggboil/1.0.0/$@ --annotation owl:versionInfo 1.0.0'"),
                line.getText());
        assertTrue(content.getPreferredSize().width <= without.getPreferredSize().width,
                content.getPreferredSize().width + " px with the line, "
                        + without.getPreferredSize().width + " px without");
        assertTrue(line.getPreferredSize().height
                >= 2 * line.getFontMetrics(line.getFont()).getHeight(),
                "wrapped: " + line.getPreferredSize());
        File png = new File(designDirectory(), "long-line-form.png");
        ImageIO.write(render(content), "PNG", png);
        assertTrue(png.isFile() && png.length() > 2048, png.getAbsolutePath());
    }

    /**
     * Found by hand in 1.154.0's release check: choosing another version IRI in Release... made
     * the line under the form wrap to four lines after the dialog had been laid out, and the
     * dialog - which cannot be resized - kept its height, so OK and Cancel slid below its edge
     * with two pixels of them left. A line that grows takes its dialog with it.
     */
    @Test
    void aLineThatGrowsTakesItsDialogWithItSoOkStaysInView() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(
                java.awt.GraphicsEnvironment.isHeadless(), "Swing needs a display");
        final String wrapped = "Release, with fresh imports - make clean, then make "
                + "prepare_release VERSION=1.0.0 ANNOTATE_ONTOLOGY_VERSION='annotate -V "
                + "https://example.org/eggboil/eggboil/1.0.0 --annotation owl:versionInfo "
                + "1.0.0'";
        List<Parameter> shape = Arrays.asList(Parameter.of("shape", "Version IRI",
                Parameter.Kind.TEXT).defaultValue("odk")
                .help("The shape of the version IRI.").build());
        Map<String, java.awt.Component> controls =
                new java.util.LinkedHashMap<String, java.awt.Component>();
        JPanel content = ParameterDialog.content(null, "Builds the release.", shape, controls,
                values -> "odk".equals(values.get("shape"))
                        ? "Release, with fresh imports - make clean, then make prepare_release"
                        : wrapped);
        javax.swing.JDialog dialog = new javax.swing.JOptionPane(content,
                javax.swing.JOptionPane.PLAIN_MESSAGE, javax.swing.JOptionPane.OK_CANCEL_OPTION)
                .createDialog(null, "Release");
        try {
            // Typed as a person types: on Swing's thread. What the change queues - the dialog
            // made to fit - runs before the second call does.
            final javax.swing.JTextField field = (javax.swing.JTextField) controls.get("shape");
            javax.swing.SwingUtilities.invokeAndWait(() -> field.setText("version only"));
            final int[] measured = new int[2];
            javax.swing.SwingUtilities.invokeAndWait(() -> {
                dialog.validate();
                java.awt.Container pane = dialog.getContentPane();
                javax.swing.JButton ok = buttonCalled(pane, "OK");
                measured[0] = javax.swing.SwingUtilities.convertPoint(ok, 0, ok.getHeight(),
                        pane).y;
                measured[1] = pane.getHeight();
            });

            assertTrue(measured[0] <= measured[1], "OK ends at " + measured[0]
                    + " px, the dialog's content at " + measured[1] + " px");
        } finally {
            dialog.dispose();
        }
    }

    private static javax.swing.JButton buttonCalled(java.awt.Container in, String text) {
        for (java.awt.Component child : in.getComponents()) {
            if (child instanceof javax.swing.JButton
                    && text.equals(((javax.swing.JButton) child).getText())) {
                return (javax.swing.JButton) child;
            }
            if (child instanceof java.awt.Container) {
                javax.swing.JButton found = buttonCalled((java.awt.Container) child, text);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static javax.swing.JLabel named(java.awt.Container in, String name) {
        for (java.awt.Component child : in.getComponents()) {
            if (name.equals(child.getName()) && child instanceof javax.swing.JLabel) {
                return (javax.swing.JLabel) child;
            }
            if (child instanceof java.awt.Container) {
                javax.swing.JLabel found = named((java.awt.Container) child, name);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    @Test
    void theFormRendersToAnImageSomebodyCanLookAt() throws Exception {
        Map<String, java.awt.Component> controls = new HashMap<String, java.awt.Component>();
        JPanel form = ParameterDialog.buildForm(null, representativeForm(), controls);

        BufferedImage image = render(form);
        File png = new File(designDirectory(), "parameter-form.png");
        ImageIO.write(image, "PNG", png);

        assertTrue(png.isFile() && png.length() > 2048,
                "no usable image at " + png.getAbsolutePath());
        assertTrue(distinctColours(image) > 8,
                "the form rendered as " + distinctColours(image) + " colours - it is blank");
    }

    /**
     * Every control is inside the panel it was laid out in.
     *
     * <p>A control whose bounds fall outside its parent is one a user cannot reach, and
     * {@code GridBagLayout} produces that silently when a cell's fill and weight disagree. This
     * is decidable, unlike whether the form looks nice.
     */
    @Test
    void noControlFallsOutsideTheForm() {
        Map<String, java.awt.Component> controls = new HashMap<String, java.awt.Component>();
        JPanel form = ParameterDialog.buildForm(null, representativeForm(), controls);
        form.setSize(form.getPreferredSize());
        form.addNotify();
        form.validate();

        for (Map.Entry<String, java.awt.Component> each : controls.entrySet()) {
            java.awt.Rectangle bounds = each.getValue().getBounds();
            java.awt.Component parent = each.getValue().getParent();
            assertTrue(parent != null, each.getKey() + " is in no container");
            assertTrue(bounds.width > 0 && bounds.height > 0,
                    each.getKey() + " laid out to " + bounds.width + "x" + bounds.height);
            assertTrue(bounds.x >= 0 && bounds.y >= 0,
                    each.getKey() + " is at " + bounds.x + "," + bounds.y);
            assertTrue(bounds.x + bounds.width <= parent.getWidth() + 1,
                    each.getKey() + " runs " + (bounds.x + bounds.width - parent.getWidth())
                            + "px past the right edge of its container");
        }
    }

    /**
     * A six-field form fits on a laptop screen without scrolling.
     *
     * <p>{@code TallForm} exists because a dialog once ran off the bottom of a 640px screen and
     * its buttons went with it. That fix wraps a tall form in a scroll pane; this checks the
     * other half, that an ordinary form does not need one. The threshold is deliberately the
     * smallest screen this plugin is smoked against rather than a round number.
     */
    @Test
    void anOrdinaryFormFitsWithoutScrolling() {
        JPanel form = ParameterDialog.buildForm(null, representativeForm(),
                new HashMap<String, java.awt.Component>());

        int height = form.getPreferredSize().height;

        assertTrue(height <= TallForm.tallestUnscrolled(),
                "a six-field form wants " + height + "px, and anything over "
                        + TallForm.tallestUnscrolled() + " gets a scroll pane - which is the "
                        + "right behaviour for a long form and a bad sign for a short one");
    }

    // ---------------------------------------------------------------- the result

    /**
     * The panel every operation shows when it finishes, rendered so it can be looked at.
     *
     * <p>Built from a real result shape: a summary, a table with the columns
     * <i>Refresh imports</i> uses, two warnings of the length those actions actually produce,
     * and a written file. A result panel reviewed on "Done." is a panel reviewed on nothing.
     */
    @Test
    void theResultPanelRendersToAnImageSomebodyCanLookAt() throws Exception {
        OperationResult result = OperationResult.of("Refresh imports")
                .columns("Import", "Declared as", "Module", "Term list", "Source")
                .row("bfo", "mirror", "present", "not used",
                        "http://purl.obolibrary.org/obo/bfo/2020/notime/bfo.owl")
                .row("iao", "custom", "present", "present",
                        "http://purl.obolibrary.org/obo/iao.owl")
                .row("obi", "slme BOT, individuals exclude", "present", "present",
                        "http://purl.obolibrary.org/obo/obi.owl")
                .row("schema", "NOT DECLARED", "present", "present", "unrecorded")
                .note("Branch: main")
                .warn("schema is in src/ontology/imports but is not in this project's "
                        + "import_group.products, so make refresh-imports leaves it alone.")
                .warn("iao: module_type: custom - ODK's own generated rule for a custom module "
                        + "fails on purpose, because the real command is hand-written.")
                .summary("4 declared, 1 on disk and undeclared, 1 rebuildable here.")
                .build();

        JPanel content = ResultDialog.buildContent(result);
        BufferedImage image = render(content);
        File png = new File(designDirectory(), "result-dialog.png");
        ImageIO.write(image, "PNG", png);

        assertTrue(png.isFile() && png.length() > 2048, png.getAbsolutePath());
        assertTrue(distinctColours(image) > 8,
                "the result panel rendered as " + distinctColours(image) + " colours");
    }

    /** A fix that only says it was made. */
    private static OperationResult.Fix fix(final String label) {
        return new OperationResult.Fix() {
            @Override
            public String label() {
                return label;
            }

            @Override
            public OperationResult apply() {
                return OperationResult.of(label).summary("Applied.").build();
            }
        };
    }

    /** The buttons a person presses: not a scroll bar's arrows, which are buttons too. */
    private static List<javax.swing.JButton> buttons(java.awt.Container in) {
        List<javax.swing.JButton> found = new java.util.ArrayList<javax.swing.JButton>();
        for (java.awt.Component child : in.getComponents()) {
            if (child instanceof javax.swing.JButton) {
                found.add((javax.swing.JButton) child);
            } else if (child instanceof java.awt.Container
                    && !(child instanceof javax.swing.JScrollBar)) {
                found.addAll(buttons((java.awt.Container) child));
            }
        }
        return found;
    }

    /**
     * Check imports in an ODK project: a warning that carries its fix has a button beside it
     * that applies it - in the panel, its words whole, the log keeping its room - and pressed,
     * it hands the fix on to be applied and is off: a fix is applied once.
     */
    @Test
    void eachWarningWithAFixHasItsButton() throws Exception {
        final List<OperationResult.Fixable> applied =
                new java.util.ArrayList<OperationResult.Fixable>();
        OperationResult result = OperationResult.of("Imports")
                .columns("Import", "Resolved to", "Cut from")
                .row("https://example.invalid/whole.owl", "whole.owl", "not recorded")
                .row("https://example.invalid/broken.owl", "NOT RESOLVED", "")
                .warn("https://example.invalid/whole.owl is imported by the edit file, and the "
                        + "project's configuration does not declare it: ODK's update would take "
                        + "it out. Declared, it becomes the product whole, its module the whole "
                        + "ontology.", fix("Declare it"))
                .warn("https://example.invalid/broken.owl is imported by the edit file, and the "
                        + "project's configuration does not declare it, and it cannot be read: "
                        + "ODK's update stops until it is taken out.", fix("Take it out"))
                .warn("ro: cut from 2024-01-01, and upstream has moved since.")
                .summary("1 of 2 imports did not resolve.").build();

        JPanel content = ResultDialog.buildContent(result, applied::add);
        BufferedImage image = render(content);
        ImageIO.write(image, "PNG", new File(designDirectory(), "result-dialog-fixes.png"));

        List<javax.swing.JButton> buttons = buttons(content);
        List<String> labels = new java.util.ArrayList<String>();
        for (javax.swing.JButton button : buttons) {
            labels.add(button.getText());
            java.awt.Rectangle at = javax.swing.SwingUtilities.convertRectangle(
                    button.getParent(), button.getBounds(), content);
            assertTrue(new java.awt.Rectangle(content.getSize()).contains(at),
                    button.getText() + " at " + at + " in " + content.getSize());
            assertTrue(button.getWidth() >= button.getPreferredSize().width,
                    "its words whole: " + button.getText());
        }
        assertEquals(Arrays.asList("Declare it", "Take it out"), labels);
        javax.swing.JTabbedPane tabs = find(content, javax.swing.JTabbedPane.class);
        assertTrue(tabs.getHeight() >= LOG_NEEDS, "the log keeps its room: " + tabs.getHeight());

        buttons.get(1).doClick();
        assertEquals(1, applied.size());
        assertEquals("Take it out", applied.get(0).fix().label());
        assertTrue(!buttons.get(1).isEnabled(), "pressed once, it is off");
        assertTrue(buttons.get(0).isEnabled(), "the other is still there to press");
    }

    /**
     * N13 (1.158.0): "Ask the assistant" beside Save report... and Close, at the panel's two
     * widths - 520 px with no table, 680 with one: every button in the dialog, its words whole,
     * and the dialog no wider for the new one.
     */
    @Test
    void askTheAssistantFitsBesideSaveReportAtBothWidths() throws Exception {
        OperationResult withTable = OperationResult.of("Quality report")
                .columns("rule", "term", "message")
                .row("missing_definition", "margherita", "No definition.")
                .summary("1 violation of the ROBOT report.").warn("1 violation.").build();
        OperationResult[] results = {aFailureOf(2), withTable};
        int[] widths = {520, 680};
        for (int i = 0; i < results.length; i++) {
            javax.swing.JOptionPane pane = ResultDialog.pane(null, results[i],
                    (chips, question) -> { }, ResultDialogTest.NO_KEYS);
            javax.swing.JOptionPane without = ResultDialog.pane(null, results[i], null,
                    ResultDialogTest.NO_KEYS);
            assertEquals(widths[i], ((JPanel) pane.getMessage()).getPreferredSize().width);
            BufferedImage image = render(pane);
            ImageIO.write(image, "PNG", new File(designDirectory(),
                    "result-dialog-ask-" + widths[i] + ".png"));

            List<String> labels = new java.util.ArrayList<String>();
            for (javax.swing.JButton button : buttons(pane)) {
                labels.add(button.getText());
                java.awt.Rectangle at = javax.swing.SwingUtilities.convertRectangle(
                        button.getParent(), button.getBounds(), pane);
                assertTrue(new java.awt.Rectangle(pane.getSize()).contains(at), widths[i]
                        + ": " + button.getText() + " at " + at + " in " + pane.getSize());
                assertTrue(button.getWidth() >= button.getPreferredSize().width,
                        widths[i] + ": its words whole: " + button.getText());
            }
            assertEquals(Arrays.asList("Ask the assistant", "Save report...", "Close"), labels);
            assertEquals(without.getPreferredSize().width, pane.getPreferredSize().width,
                    widths[i] + ": the dialog is no wider for it");
        }
    }

    // ---------------------------------------------------------------- the log stays on screen

    /** How much of the panel's height the log needs for its tab and a handful of lines. */
    private static final int LOG_NEEDS = 110;

    private static <T extends java.awt.Component> T find(java.awt.Container in, Class<T> type) {
        for (java.awt.Component child : in.getComponents()) {
            if (type.isInstance(child)) {
                return type.cast(child);
            }
            if (child instanceof java.awt.Container) {
                T deeper = find((java.awt.Container) child, type);
                if (deeper != null) {
                    return deeper;
                }
            }
        }
        return null;
    }

    private static void labelTexts(java.awt.Container in, StringBuilder into) {
        for (java.awt.Component child : in.getComponents()) {
            if (child instanceof javax.swing.JLabel) {
                into.append(((javax.swing.JLabel) child).getText()).append('\n');
            }
            if (child instanceof java.awt.Container) {
                labelTexts((java.awt.Container) child, into);
            }
        }
    }

    /** A release of an ODK project: twelve files written, a transcript of a hundred lines. */
    private static OperationResult aReleasesResult(List<File> files) {
        OperationResult.Builder result = OperationResult.of("Release");
        result.note("Project: C:\\Users\\somebody\\Documents\\ontologies\\eggboil");
        for (int line = 0; line < 100; line++) {
            result.note("robot --catalog catalog-v001.xml merge --input line-" + line + ".owl");
        }
        for (File file : files) {
            result.wrote(file);
        }
        return result.summary("Released eggboil 1.0.0: 6 files at the top of the project, a "
                + "copy under releases/1.0.0, committed and tagged v1.0.0 on main. Nothing was "
                + "pushed - when you are ready, in a terminal: git push --follow-tags").build();
    }

    private static List<File> twelveFiles() {
        List<File> files = new java.util.ArrayList<File>();
        File root = new File("C:\\Users\\somebody\\Documents\\ontologies\\eggboil");
        for (String folder : new String[] {"", "releases/1.0.0/"}) {
            for (String name : new String[] {"eggboil.obo", "eggboil.owl", "eggboil-base.obo",
                "eggboil-base.owl", "eggboil-full.obo", "eggboil-full.owl"}) {
                files.add(new File(root, folder + name));
            }
        }
        return files;
    }

    /**
     * The result dialog cannot be resized, so what is pushed out of it cannot be reached. A
     * release writes a dozen files; listed one a line above the log, they took the whole panel
     * and the transcript of the build was not on screen at all - seen in a live run of
     * 1.153.0's Release, where only "Save report..." still led to it.
     */
    @Test
    void aResultThatWroteManyFilesStillShowsItsLog() throws Exception {
        List<File> files = twelveFiles();
        JPanel content = ResultDialog.buildContent(aReleasesResult(files));
        BufferedImage image = render(content);
        ImageIO.write(image, "PNG", new File(designDirectory(), "result-dialog-release.png"));

        javax.swing.JTabbedPane tabs = find(content, javax.swing.JTabbedPane.class);
        assertTrue(tabs.getHeight() >= LOG_NEEDS, "the log has " + tabs.getHeight()
                + " px of the panel's " + content.getHeight());
        assertTrue(content.getPreferredSize().height <= 560, "and the panel still fits a "
                + "laptop screen: " + content.getPreferredSize().height + " px");

        // Every file is still named somewhere a person can read it.
        StringBuilder shown = new StringBuilder();
        labelTexts(content, shown);
        String log = find(tabs, javax.swing.JTextArea.class).getText();
        for (File file : files) {
            assertTrue(shown.toString().contains(file.getAbsolutePath())
                    || log.contains(file.getAbsolutePath()), file + " is named nowhere");
        }
        assertTrue(shown.toString().contains(files.get(0).getAbsolutePath()),
                "the first file is still above the log, where it was");
        // And the dialog stays the size it has for every other result: a dozen paths are
        // counted above the log, not stacked there.
        assertTrue(shown.toString().contains("and 10 more"), shown.toString());
        assertTrue(content.getPreferredSize().height <= 300, "the panel is "
                + content.getPreferredSize().height + " px high");
    }

    /** Up to three files are listed as they always were, and the log is not added to. */
    @Test
    void aFewFilesAreListedAsBefore() {
        List<File> files = twelveFiles().subList(0, 3);
        OperationResult result = aReleasesResult(files);
        JPanel content = ResultDialog.buildContent(result);
        render(content);

        StringBuilder shown = new StringBuilder();
        labelTexts(content, shown);
        for (File file : files) {
            assertTrue(shown.toString().contains(file.getAbsolutePath()), file.toString());
        }
        assertTrue(find(content, javax.swing.JTextArea.class).getText()
                .equals(String.join("\n", result.getLog())), "the log is the log");
    }

    /**
     * A failure's sentence can be long - it says what happened, what is on disk and what to
     * do. The panel grows for it instead of taking the log's room.
     */
    @Test
    void aLongSummaryStillLeavesTheLogItsRoom() {
        JPanel content = ResultDialog.buildContent(aFailureOf(12));
        render(content);

        javax.swing.JTabbedPane tabs = find(content, javax.swing.JTabbedPane.class);
        assertTrue(tabs.getHeight() >= LOG_NEEDS, "the log has " + tabs.getHeight()
                + " px of the panel's " + content.getHeight() + "; above it "
                + content.getComponent(0).getClass().getSimpleName() + " of "
                + content.getComponent(0).getHeight() + " px");
        assertTrue(content.getHeight() > 260, "the panel grew for it: " + content.getHeight());
        assertTrue(content.getPreferredSize().height <= 560,
                content.getPreferredSize().height + " px");
        assertTrue(content.getComponent(0) instanceof JPanel, "and nothing needs scrolling");
    }

    /**
     * Past what a laptop screen holds the panel grows no further: then it is the sentence that
     * scrolls, and the log still has its room.
     */
    @Test
    void aSummaryLongerThanTheScreenScrollsAndTheLogStays() {
        JPanel content = ResultDialog.buildContent(aFailureOf(60));
        render(content);

        javax.swing.JTabbedPane tabs = find(content, javax.swing.JTabbedPane.class);
        assertTrue(tabs.getHeight() >= LOG_NEEDS, "the log has " + tabs.getHeight()
                + " px of the panel's " + content.getHeight());
        assertTrue(content.getPreferredSize().height <= 560,
                content.getPreferredSize().height + " px");
        assertTrue(content.getComponent(0) instanceof javax.swing.JScrollPane,
                "the sentence scrolls: " + content.getComponent(0).getClass().getSimpleName());
    }

    /** A failed result whose reason is this many sentences long. */
    private static OperationResult aFailureOf(int sentences) {
        StringBuilder reason = new StringBuilder();
        for (int i = 0; i < sentences; i++) {
            reason.append("The release was built, and then something about it was not as it "
                    + "should be, which this sentence explains at length. ");
        }
        return OperationResult.of("Release").note("a line of the log")
                .failed(reason.toString()).build();
    }

    /**
     * The git commands of a release, shown before they run. The line that adds the release's
     * files is long - six names, twelve with more formats - and has to be on screen whole:
     * seen cut off at the dialog's edge in a live run, behind a sideways scroll bar.
     */
    @Test
    void theGitCommandsOfAReleaseAreOnScreenWithoutScrollingSideways() throws Exception {
        String commands = "The release is built. To record it, these git commands run in\n"
                + "C:\\Users\\somebody\\Documents\\ontologies\\eggboil\non branch main:\n\n"
                + "git add -u -- .\ngit add -f -- eggboil.obo eggboil.owl eggboil.json eggboil.ttl "
                + "eggboil-base.obo eggboil-base.owl eggboil-base.json eggboil-base.ttl "
                + "eggboil-full.obo eggboil-full.owl eggboil-full.json eggboil-full.ttl\n"
                + "git add -- releases/1.0.0\ngit commit -m \"release(1.0.0)\"\n"
                + "git tag -a v1.0.0 -m \"eggboil 1.0.0\"\n\nNothing is pushed.";
        javax.swing.JScrollPane scroll = ReleaseAction.commandsShown(commands);
        JPanel holder = new JPanel(new java.awt.BorderLayout());
        holder.add(scroll);
        BufferedImage image = render(holder);
        ImageIO.write(image, "PNG", new File(designDirectory(), "release-git-question.png"));

        javax.swing.JTextArea text = find(scroll, javax.swing.JTextArea.class);
        assertTrue(text.getWidth() <= scroll.getViewport().getWidth(), "the text is "
                + text.getWidth() + " px wide in a view of " + scroll.getViewport().getWidth());
        assertTrue(text.getText().contains("eggboil-full.ttl\ngit add -- releases/1.0.0"),
                "the commands themselves are unchanged: a wrapped line is still one line");
    }

    // ---------------------------------------------------------------- a cut cell can be read

    /**
     * The dialog cannot be resized, so a cell too long for its column stays cut - a state of
     * Update project files was, in both hosts (1.153.0, live run), and nothing showed the
     * rest. Pointed at, a cut cell says its whole text; one that fits says nothing twice.
     */
    @Test
    void aCellThatIsCutSaysItsWholeTextWhenPointedAt() {
        String cut = "changes: its import declarations are brought in line with the "
                + "configuration, and its annotations are written again from the project's "
                + "configuration file, as ODK writes them";
        OperationResult result = OperationResult.of("Update project files")
                .columns("File", "State")
                .row("src/ontology/Makefile", "changes")
                .row("src/ontology/eggboil-edit.owl", cut)
                .summary("2 files would change.")
                .build();
        JPanel content = ResultDialog.buildContent(result);
        render(content);
        javax.swing.JTable table = find(content, javax.swing.JTable.class);
        java.awt.Rectangle cell = table.getCellRect(1, 1, false);
        assertTrue(cell.width > 100 && table.prepareRenderer(table.getCellRenderer(1, 1), 1, 1)
                .getPreferredSize().width > cell.width, "the cell is laid out, and too narrow "
                        + "for its text: " + cell);

        assertEquals(cut, table.getToolTipText(over(table, 1, 1)));
        assertNull(table.getToolTipText(over(table, 0, 1)), "a state that fits");
        assertNull(table.getToolTipText(over(table, 0, 0)), "a path that fits");
        assertNull(table.getToolTipText(at(table, 10, table.getRowHeight() * 2 + 30)),
                "below the last row");
    }

    /**
     * S8 (1.159.0; 1.157.0's minor): Check sheets' list gave its five columns 135 px each, and
     * Where and What were cut beside a Why that needs the room of three. A column that needs less
     * than an even share has what it needs, so Where, What, Cell and Change it to read whole; Why
     * has what is left - cut, and its whole text when pointed at.
     */
    @Test
    void aShortColumnIsReadWholeAndTheLongestHasWhatIsLeft() {
        String why = "The name is not a label, a CURIE or an identifier of any term the "
                + "ontology, its imports or the sheets have, so ROBOT would make a new term of "
                + "it, with no label and no type, in the place of the one the row means.";
        OperationResult result = OperationResult.of("Check sheets")
                .columns("Where", "What", "Cell", "Change it to", "Why")
                .row("02_pizzerias.tsv, row 14", "An unresolved reference", "D14", "", why)
                .summary("1 finding across 10 sheets, 0 of them with an obvious correction.")
                .build();
        JPanel content = ResultDialog.buildContent(result);
        render(content);
        javax.swing.JTable table = find(content, javax.swing.JTable.class);

        for (int column = 0; column < 4; column++) {
            java.awt.Rectangle cell = table.getCellRect(0, column, false);
            int wanted = table.prepareRenderer(table.getCellRenderer(0, column), 0, column)
                    .getPreferredSize().width;
            assertTrue(wanted <= cell.width, table.getColumnName(column) + ": " + wanted
                    + " px of words in " + cell.width + " px");
        }
        assertEquals(why, table.getToolTipText(over(table, 0, 4)), "Why, cut, said whole");
    }

    private static java.awt.event.MouseEvent over(javax.swing.JTable table, int row,
            int column) {
        java.awt.Rectangle cell = table.getCellRect(row, column, false);
        return at(table, cell.x + 4, cell.y + 4);
    }

    /** The pointer over a place of a table that is on no screen: its place there is given. */
    private static java.awt.event.MouseEvent at(javax.swing.JTable table, int x, int y) {
        return new java.awt.event.MouseEvent(table, java.awt.event.MouseEvent.MOUSE_MOVED,
                0L, 0, x, y, x, y, 0, false, java.awt.event.MouseEvent.NOBUTTON);
    }

    /**
     * A field's name has room beyond what Swing measures for it: Protege's look paints a label a
     * few pixels wider than it measures, and the Release form showed "Release even when it cannot
     * be compared with the last releas" and "Commit the project's 1 new file firs" (Phase 7, probe
     * host, 2026-11-20) - Board settings had the same (1.155.0, Phase 6). A test that renders the
     * cut cannot see it headless; this pins the room.
     */
    @Test
    void aFieldsNameHasRoomBeyondItsMeasuredText() {
        String name = "Commit the project's 1 new file first";
        JPanel content = ParameterDialog.content(null, "Explained.", Arrays.asList(
                Parameter.of("commit", name, Parameter.Kind.FLAG).help("Commits the "
                        + "project's new file before the release, so that the release holds it.")
                        .build()),
                new java.util.LinkedHashMap<String, java.awt.Component>(), null);
        javax.swing.JLabel label = labelSaying(content, name);

        int measured = label.getFontMetrics(label.getFont()).stringWidth(label.getText());
        assertTrue(label.getPreferredSize().width >= measured + 12,
                label.getPreferredSize().width + " for text measured at " + measured);
    }

    private static javax.swing.JLabel labelSaying(java.awt.Container in, String text) {
        for (java.awt.Component child : in.getComponents()) {
            if (child instanceof javax.swing.JLabel
                    && text.equals(((javax.swing.JLabel) child).getText())) {
                return (javax.swing.JLabel) child;
            }
            if (child instanceof java.awt.Container) {
                javax.swing.JLabel deeper = labelSaying((java.awt.Container) child, text);
                if (deeper != null) {
                    return deeper;
                }
            }
        }
        return null;
    }
}
