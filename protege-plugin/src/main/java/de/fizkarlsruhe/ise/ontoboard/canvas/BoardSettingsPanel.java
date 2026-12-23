package de.fizkarlsruhe.ise.ontoboard.canvas;

import com.mxgraph.swing.mxGraphComponent;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasEdge;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasNode;
import de.fizkarlsruhe.ise.ontoboard.model.NodeKind;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;

/**
 * More &gt; Board settings... (1.155.0): each kind of box's fill, outline and shape, each kind of
 * line's colour and dash, how faded an imported term is, and the arrangement - for all of a
 * person's ontologies, kept in Prot&eacute;g&eacute;'s preferences, or for this project, kept in
 * the board's sidecar and shared through git. A project's settings are over a person's.
 *
 * <p>The two are edited apart: "this project" starts from the defaults and what the project sets,
 * never from the person's own look, so nothing personal goes into the shared file. The preview
 * shows the board as the person will see it: the defaults, theirs, the project's.
 */
public final class BoardSettingsPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    /** The dashes a line can take: what each is called, and its pattern ("" solid). */
    private static final String[][] DASHES = {
        {"solid", ""}, {"dashed", "8 4"}, {"short dashes", "4 4"}, {"dotted", "2 3"},
        {"fine dots", "1 5"},
    };

    /** What each box kind is called here. */
    private static final Map<String, String> BOX_NAMES = new LinkedHashMap<String, String>();

    static {
        BOX_NAMES.put(SchemaStyles.CLASS, "Class");
        BOX_NAMES.put(SchemaStyles.INDIVIDUAL, "Individual");
        BOX_NAMES.put(SchemaStyles.DATATYPE, "Datatype");
        BOX_NAMES.put(SchemaStyles.LITERAL, "Literal");
        BOX_NAMES.put(SchemaStyles.EXPRESSION, "Class expression");
        BOX_NAMES.put(SchemaStyles.OBJECT_PROPERTY_NODE, "Object property box");
        BOX_NAMES.put(SchemaStyles.DATA_PROPERTY_NODE, "Data property box");
        BOX_NAMES.put(SchemaStyles.STICKY_NOTE, "Sticky note");
        BOX_NAMES.put(SchemaStyles.FRAME, "Frame");
    }

    private final Map<String, String> person;
    private final Map<String, String> project;
    private final boolean projectPossible;
    private boolean forProject;

    /** The control for each key, to show a value again after a change, a switch or a Reset. */
    private final Map<String, Object> controls = new HashMap<String, Object>();
    private boolean showing;

    /** The person's pointing device, and the list it is chosen in (1.159.0, N11). */
    private WheelGesture.Device pointingDevice = WheelGesture.Device.AUTO;
    private final JComboBox<String> deviceList = deviceList();

    private final JRadioButton mine = new JRadioButton("All my ontologies");
    private final JRadioButton theProject = new JRadioButton("This project (shared through git)");
    /** The namespaces on the board: each one's name here, its outline and its chosen fill. */
    private final Map<String, String> namespaceNames;
    private final Map<String, String> outlines;
    private final Map<String, String> fills;

    private final SchemaGraph preview = new SchemaGraph();
    /** The open board's preview (1.157.0, H6); null for the sample, on a board with no terms. */
    private BoardPreview board;
    private final Projection sample = sample();
    private final CanvasLayout sampleLayout = sampleLayout();

    public BoardSettingsPanel(Map<String, String> person, Map<String, String> project,
            boolean projectPossible) {
        this(person, project, projectPossible, java.util.Collections.<String, String>emptyMap(),
                java.util.Collections.<String, String>emptyMap(),
                java.util.Collections.<String, String>emptyMap());
    }

    /**
     * With the namespaces on the board (1.157.0, H6), each to have its outline and its fill
     * changed: kept with the board, whichever look is edited.
     *
     * @param names each namespace on the board, to what it is called here: its prefix, or its IRI
     * @param outlines each one's outline, as the board has it
     * @param fills the fills somebody chose, by namespace
     */
    public BoardSettingsPanel(Map<String, String> person, Map<String, String> project,
            boolean projectPossible, Map<String, String> names, Map<String, String> outlines,
            Map<String, String> fills) {
        super(new BorderLayout(8, 8));
        this.namespaceNames = new LinkedHashMap<String, String>(names);
        this.outlines = new LinkedHashMap<String, String>(outlines);
        this.fills = new LinkedHashMap<String, String>(fills);
        this.person = new LinkedHashMap<String, String>(
                BoardLook.defaults().withChanges(person).changes());
        this.project = new LinkedHashMap<String, String>(
                BoardLook.defaults().withChanges(project).changes());
        this.projectPossible = projectPossible;
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        add(scopeBar(), BorderLayout.NORTH);
        JScrollPane form = new FormPane(form());
        form.setBorder(BorderFactory.createEmptyBorder());
        form.getVerticalScrollBar().setUnitIncrement(16);
        add(form, BorderLayout.CENTER);
        add(previewPanel(), BorderLayout.EAST);
        showLook();
    }

    /** The form's least width, and its height: what does not fit below scrolls. */
    private static final int FORM_W = 560;
    private static final int FORM_H = 560;

    /**
     * What the dialog adds round the panel - its title bar, OK and Cancel, and their margins: 92 px
     * on Windows at 100 % (a dialog 720 px high round a panel of 628), kept as 100.
     */
    public static final int DIALOG_CHROME = 100;

    /** The least the panel is given, whatever the screen: the scope, and some of form and preview. */
    private static final int LEAST_HIGH = 360;

    /**
     * Holds the panel to what a screen of {@code usableHeight} pixels - its height above the
     * taskbar - leaves once the dialog's title bar and buttons are round it (Task 51's hand check):
     * the dialog was 720 px high, and on 1920 x 1080 at 150 %, 672 px above the taskbar, OK and
     * Cancel were under the taskbar. The form and the preview scroll instead.
     */
    public void fitScreenHeight(int usableHeight) {
        Dimension wanted = getPreferredSize();
        int most = Math.max(LEAST_HIGH, usableHeight - DIALOG_CHROME);
        if (wanted.height > most) {
            setPreferredSize(new Dimension(wanted.width, most));
        }
    }

    /**
     * Where a window goes so that all of it is inside {@code usable} - a screen above its taskbar
     * (Task 52's re-check on Windows): as near where it was as can be; at the usable part's top left
     * corner when it is bigger. Held to its height, the dialog was still centred on the board, and
     * Java keeps a window inside the whole screen only: OK and Cancel were under the taskbar.
     */
    public static java.awt.Point placeInside(java.awt.Rectangle window, java.awt.Rectangle usable) {
        int x = Math.max(usable.x, Math.min(window.x, usable.x + usable.width - window.width));
        int y = Math.max(usable.y, Math.min(window.y, usable.y + usable.height - window.height));
        return new java.awt.Point(x, y);
    }

    /** The part of a screen no taskbar or dock takes: where a window can be reached. */
    public static java.awt.Rectangle usableScreen(java.awt.GraphicsConfiguration screen) {
        java.awt.Rectangle all = screen.getBounds();
        Insets taken = java.awt.Toolkit.getDefaultToolkit().getScreenInsets(screen);
        return new java.awt.Rectangle(all.x + taken.left, all.y + taken.top,
                all.width - taken.left - taken.right, all.height - taken.top - taken.bottom);
    }

    /**
     * The form's pane: as wide as the form and its scroll bar, so that no scroll bar runs across it
     * in any font, and {@value #FORM_H} high. Held at 560 across, it fitted the form in Windows'
     * fonts (517 px with the board's namespaces) but not in DejaVu Sans, as GitHub's Linux runner
     * draws it: 643 px, 599 without them (Task 46).
     */
    private static final class FormPane extends JScrollPane {
        FormPane(Component form) {
            super(form);
        }

        @Override
        public Dimension getPreferredSize() {
            if (isPreferredSizeSet()) {
                return super.getPreferredSize();
            }
            Insets insets = getInsets();
            int across = getViewport().getView().getPreferredSize().width
                    + getVerticalScrollBar().getPreferredSize().width + insets.left + insets.right;
            return new Dimension(Math.max(FORM_W, across), FORM_H);
        }
    }

    /** What the person's own look changes of the defaults, as edited. */
    public Map<String, String> personChanges() {
        return new LinkedHashMap<String, String>(person);
    }

    /** What the project's look changes of the defaults, as edited. */
    public Map<String, String> projectChanges() {
        return new LinkedHashMap<String, String>(project);
    }

    /** Shows the person's pointing device, as the preferences have it. */
    public void showPointingDevice(WheelGesture.Device device) {
        pointingDevice = device == null ? WheelGesture.Device.AUTO : device;
        deviceList.setSelectedIndex(pointingDevice.ordinal());
    }

    /**
     * The person's pointing device, as chosen (1.159.0, N11): theirs alone, whichever look is
     * edited - never in the project's file, which everybody who opens the project shares.
     */
    public WheelGesture.Device pointingDevice() {
        return pointingDevice;
    }

    /** Whether the project's look is the one being edited. */
    public boolean forProject() {
        return forProject;
    }

    /**
     * Previews the open board instead of the sample (1.157.0, H6): its terms selected, or those in
     * view. Null keeps the sample.
     */
    public void previewTheBoard(BoardPreview open) {
        board = open;
        showLook();
    }

    /** The preview as drawn, for a test. */
    SchemaGraph previewGraph() {
        return preview;
    }

    /** Each namespace's outline, as edited: a copy, for the board to keep on OK. */
    public Map<String, String> namespaceOutlines() {
        return new LinkedHashMap<String, String>(outlines);
    }

    /** The fills chosen for namespaces, as edited: a copy, for the board to keep on OK. */
    public Map<String, String> namespaceFills() {
        return new LinkedHashMap<String, String>(fills);
    }

    /** The namespaces listed, by what they are called here, in order. */
    List<String> namespacesShown() {
        List<String> shown = new ArrayList<String>(namespaceNames.values());
        java.util.Collections.sort(shown);
        return shown;
    }

    /** Gives a namespace an outline, or a fill, as its colour button does. */
    void setNamespaceColour(String namespace, boolean fill, String colour) {
        (fill ? fills : outlines).put(namespace, colour);
        repaint();
        showLook();
    }

    /** A namespace's fill as drawn: the chosen one, or its outline's tint. */
    private String fillOf(String namespace) {
        String chosen = fills.get(namespace);
        return chosen != null ? chosen : PrefixColours.tintOf(outlines.get(namespace));
    }

    /** Edits the project's look, or the person's; a board with no project file has only theirs. */
    void setForProject(boolean edit) {
        forProject = edit && projectPossible;
        (forProject ? theProject : mine).setSelected(true);
        showLook();
    }

    /** Sets one value of the look being edited, as one of the controls does. */
    void set(String key, String value) {
        Map<String, String> edited = forProject ? project : person;
        Map<String, String> changes = BoardLook.defaults().withChanges(edited).with(key, value).changes();
        edited.clear();
        edited.putAll(changes);
        showLook();
    }

    /** The look being edited back to the defaults; the other is left as it is. */
    void reset() {
        (forProject ? project : person).clear();
        showLook();
    }

    /** A value of the look being edited. */
    String shownValue(String key) {
        return editing().get(key);
    }

    /** The board as the person will see it: the defaults, theirs, the project's. */
    BoardLook previewLook() {
        return BoardLook.effective(person, project);
    }

    private BoardLook editing() {
        return BoardLook.defaults().withChanges(forProject ? project : person);
    }

    // ---------------------------------------------------------------- what the panel is made of

    private JPanel scopeBar() {
        JPanel bar = new JPanel(new BorderLayout());
        JPanel scope = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        scope.add(new JLabel("Apply to:"));
        ButtonGroup group = new ButtonGroup();
        group.add(mine);
        group.add(theProject);
        mine.setSelected(true);
        // Room beyond the measured text, as the form's names have it: in Protégé "All my
        // ontologies" ran into the next button's circle (probe host, 2026-11-20).
        mine.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 12));
        theProject.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 12));
        mine.setToolTipText("Every board you open, kept in Protégé's preferences.");
        theProject.setToolTipText(projectPossible
                ? "<html>This ontology's board, kept in its sidecar file beside it -<br>"
                        + "committed with it, everybody who opens it sees it.<br>"
                        + "What the project sets is over what each person sets.</html>"
                : "Save the ontology to a file first: a project's settings are kept beside it.");
        theProject.setEnabled(projectPossible);
        mine.addActionListener(a -> setForProject(false));
        theProject.addActionListener(a -> setForProject(true));
        scope.add(mine);
        scope.add(theProject);
        bar.add(scope, BorderLayout.WEST);
        JButton reset = new JButton("Reset to defaults");
        reset.setToolTipText("Back to the board OntoBoard draws, for what is being edited.");
        reset.addActionListener(a -> reset());
        bar.add(reset, BorderLayout.EAST);
        return bar;
    }

    private JPanel form() {
        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints at = new GridBagConstraints();
        at.insets = new Insets(2, 4, 2, 4);
        at.anchor = GridBagConstraints.WEST;
        at.gridy = 0;

        // How the board is painted (1.159.0, the look phase). Nothing moves either way.
        setting(form, at, "Style", choice(BoardLook.STYLE,
                Arrays.asList("Cards", "Classic (1.158.0's board)"), Arrays.asList("cards", "classic")),
                "<html>Cards: boxes lift off the board with soft shadows, frames are white panels"
                        + "<br>and line labels sit on rounded chips. Classic: the board as 1.158.0"
                        + " drew it.<br>Only the painting changes: no box, line or label moves.</html>");
        heading(form, at, "Boxes", "Fill", "Outline", "Shape");
        for (String[] box : BoardLook.BOXES) {
            String kind = box[0];
            at.gridx = 0;
            form.add(name(BOX_NAMES.get(kind)), at);
            at.gridx = 1;
            // A frame is drawn unfilled, and a sticky note in the colour each note was given.
            form.add(SchemaStyles.FRAME.equals(kind) || SchemaStyles.STICKY_NOTE.equals(kind)
                    ? new JLabel("") : colourButton(kind + ".fill", BOX_NAMES.get(kind) + " fill"), at);
            at.gridx = 2;
            // Drawn on the board while outlines say the kind; saying the namespace, a box takes its
            // namespace's (1.157.0, H6).
            form.add(colourButton(kind + ".stroke", BOX_NAMES.get(kind) + " outline"), at);
            at.gridx = 3;
            // A class's rows and a defined class's badge are drawn in a rectangle.
            List<String> shapes = SchemaStyles.CLASS.equals(kind)
                    ? Arrays.asList("rectangle", "rounded") : BoardLook.SHAPES;
            form.add(choice(kind + ".shape", shapes, shapes), at);
            at.gridy++;
        }

        setting(form, at, "Outlines say", choice(BoardLook.OUTLINE_BY,
                Arrays.asList("the namespace", "the kind"), Arrays.asList("namespace", "kind")),
                "Each box outlined in its namespace's colour, or in its kind's from the list above.");
        setting(form, at, "Fills say", choice(BoardLook.FILL_BY,
                Arrays.asList("the kind", "the namespace"), Arrays.asList("kind", "namespace")),
                "Each box filled in its kind's colour from the list above, or in its namespace's.");
        if (!namespaceNames.isEmpty()) {
            heading(form, at, "Namespaces", "Fill", "Outline", "");
            List<Map.Entry<String, String>> named =
                    new ArrayList<Map.Entry<String, String>>(namespaceNames.entrySet());
            java.util.Collections.sort(named, (one, other) -> one.getValue().compareTo(other.getValue()));
            for (Map.Entry<String, String> namespace : named) {
                at.gridx = 0;
                JLabel name = name(shortName(namespace.getValue()));
                name.setToolTipText(namespace.getKey()
                        + " - kept with this board, whichever look is edited.");
                form.add(name, at);
                at.gridx = 1;
                form.add(namespaceButton(namespace.getKey(), true, namespace.getValue() + " fill"), at);
                at.gridx = 2;
                form.add(namespaceButton(namespace.getKey(), false,
                        namespace.getValue() + " outline"), at);
                at.gridy++;
            }
        }

        heading(form, at, "Lines", "Colour", "Line", "");
        Map<String, String> lineNames = new HashMap<String, String>();
        for (CanvasLegend.Entry entry : CanvasLegend.entries()) {
            if (entry.getForm() == CanvasLegend.Form.EDGE) {
                lineNames.put(entry.getStyleName(), entry.getLabel());
            }
        }
        for (String[] line : BoardLook.LINES) {
            String kind = line[0];
            String name = lineNames.containsKey(kind) ? lineNames.get(kind) : kind;
            at.gridx = 0;
            form.add(name(name), at);
            at.gridx = 1;
            form.add(colourButton(kind + ".colour", name), at);
            at.gridx = 2;
            List<String> names = new ArrayList<String>();
            List<String> patterns = new ArrayList<String>();
            for (String[] dash : DASHES) {
                names.add(dash[0]);
                patterns.add(dash[1]);
            }
            if (!patterns.contains(line[2])) {
                names.add("as drawn (" + line[2] + ")");
                patterns.add(line[2]);
            }
            form.add(choice(kind + ".line", names, patterns), at);
            at.gridy++;
        }

        setting(form, at, "Line labels", choice(BoardLook.LABEL_SIZE,
                Arrays.asList("normal", "small", "large"), Arrays.asList("normal", "small", "large")),
                "How large every line's label is drawn. The boxes keep theirs.");

        heading(form, at, "Imported terms", "", "", "");
        at.gridx = 0;
        form.add(name("How solid, in %"), at);
        at.gridx = 1;
        JSpinner fade = new JSpinner(new SpinnerNumberModel(55, 20, 100, 5));
        fade.setToolTipText("An imported term is drawn faded: context, not your work.");
        fade.addChangeListener(e -> {
            if (!showing) {
                set(BoardLook.IMPORTED_OPACITY, String.valueOf(fade.getValue()));
            }
        });
        controls.put(BoardLook.IMPORTED_OPACITY, fade);
        form.add(fade, at);
        at.gridy++;

        heading(form, at, "Arrangement", "", "", "");
        List<String> algorithms = new ArrayList<String>();
        List<String> algorithmNames = new ArrayList<String>();
        for (CanvasLayouts.Algorithm algorithm : CanvasLayouts.Algorithm.values()) {
            algorithms.add(algorithm.name());
            algorithmNames.add(algorithm.getDisplayName());
        }
        settingBelow(form, at, "Lays itself out as", choice(BoardLook.ARRANGEMENT, algorithmNames,
                algorithms), "The arrangement a new board, and a board that arranges itself, is laid out in.");
        setting(form, at, "A tree runs", choice(BoardLook.DIRECTION,
                Arrays.asList("down", "to the right"), Arrays.asList("down", "right")),
                "Hierarchical: superclasses above their subclasses, or on their left.");
        setting(form, at, "Spacing", choice(BoardLook.SPACING,
                Arrays.asList("normal", "compact", "roomy"), Arrays.asList("normal", "compact", "roomy")),
                "How far apart the boxes stand, the Outline's columns and sections too. Roomy also"
                        + " keeps other lines further from each label.");
        setting(form, at, "Properties", choice(BoardLook.PROPERTIES,
                Arrays.asList("rows and arrows (UML-like)", "boxes of their own"), Arrays.asList("rows", "boxes")),
                "A data property a row in its class's box and an object property its arrows, or "
                        + "every property a box.");
        heading(form, at, "Your pointing device", "", "", "");
        settingBelow(form, at, "The wheel, or two fingers", deviceList,
                "<html>Yours alone, whichever look is edited: kept in Protégé's preferences.<br>"
                        + "On any device a pinch, or Cmd + scroll (Ctrl + scroll), zooms,<br>"
                        + "and Shift + scroll moves the board sideways.</html>");
        // What is left of the column takes the slack, so the rows stay at the top.
        at.gridx = 0;
        at.weighty = 1;
        form.add(new JLabel(""), at);
        return form;
    }

    /** Auto, Mouse and Trackpad, in that order: a choice is the person's at once. */
    private JComboBox<String> deviceList() {
        List<String> labels = new ArrayList<String>();
        for (WheelGesture.Device device : WheelGesture.Device.values()) {
            labels.add(device.getLabel());
        }
        final JComboBox<String> list = new JComboBox<String>(labels.toArray(new String[0]));
        list.addActionListener(a -> {
            int chosen = list.getSelectedIndex();
            if (chosen >= 0) {
                pointingDevice = WheelGesture.Device.values()[chosen];
            }
        });
        return list;
    }

    /**
     * A name in the form's first column, with room beyond what Swing measures: in Protégé a name
     * held to its measured width lost its last letter - "Class expressio", "Sticky not" - the
     * text painted a few pixels wider than measured (probe host, 2026-11-20).
     */
    private static JLabel name(String text) {
        JLabel label = new JLabel(text);
        label.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 14));
        return label;
    }

    private static void heading(JPanel form, GridBagConstraints at, String title, String a, String b,
            String c) {
        at.gridx = 0;
        at.insets = new Insets(at.gridy == 0 ? 2 : 12, 4, 2, 4);
        String[] texts = {title, a, b, c};
        for (int i = 0; i < texts.length; i++) {
            at.gridx = i;
            JLabel label = new JLabel(texts[i]);
            label.setFont(label.getFont().deriveFont(i == 0 ? Font.BOLD : Font.PLAIN));
            form.add(label, at);
        }
        at.insets = new Insets(2, 4, 2, 4);
        at.gridy++;
    }

    private static void setting(JPanel form, GridBagConstraints at, String name, JComboBox<String> box,
            String tip) {
        at.gridx = 0;
        JLabel label = name(name);
        label.setToolTipText(tip);
        form.add(label, at);
        at.gridx = 1;
        at.gridwidth = 3;
        box.setToolTipText(tip);
        form.add(box, at);
        at.gridwidth = 1;
        at.gridy++;
    }

    /**
     * A setting whose choices are long: its name, and its list on the row below, across the whole
     * form. The arrangements' names, each saying what it is for (1.157.0), took 405 px beside the
     * first column in DejaVu Sans, as Linux draws it, and made the form 643 px in a pane of 560;
     * the columns' own widths come to 542 (Task 46).
     */
    private static void settingBelow(JPanel form, GridBagConstraints at, String name,
            JComboBox<String> box, String tip) {
        at.gridx = 0;
        JLabel label = name(name);
        label.setToolTipText(tip);
        form.add(label, at);
        at.gridy++;
        at.gridwidth = 4;
        box.setToolTipText(tip);
        form.add(box, at);
        at.gridwidth = 1;
        at.gridy++;
    }

    /** A button showing a colour; a click asks for another. */
    private JButton colourButton(final String key, final String what) {
        final JButton button = new JButton();
        button.setMargin(new Insets(1, 1, 1, 1));
        button.setIcon(new Swatch(key));
        button.addActionListener(a -> {
            Color now = decode(shownValue(key));
            Color chosen = javax.swing.JColorChooser.showDialog(this, what, now == null ? Color.WHITE : now);
            if (chosen != null) {
                set(key, String.format("#%02X%02X%02X", chosen.getRed(), chosen.getGreen(),
                        chosen.getBlue()));
            }
        });
        controls.put(key, button);
        return button;
    }

    /** The most characters a namespace's name takes in the form. */
    private static final int LONGEST_NAME = 32;

    /**
     * A namespace's name short enough for the form (Task 31's hand check): without its scheme and
     * its "www.", and when that is still long, its end from a slash, after an ellipsis - the end is
     * what tells two of one site apart. The whole IRI is in the name's tooltip. Its whole IRI
     * widened the form until a scroll bar ran under it.
     */
    static String shortName(String name) {
        if (name == null) {
            return null;
        }
        String shown = name.replaceFirst("^https?://", "").replaceFirst("^www\\.", "");
        if (shown.length() <= LONGEST_NAME) {
            return shown;
        }
        String tail = shown.substring(shown.length() - (LONGEST_NAME - 1));
        int slash = tail.indexOf('/');
        return "\u2026" + (slash >= 0 && slash < tail.length() - 1 ? tail.substring(slash) : tail);
    }

    /** A button showing a namespace's fill or outline; a click asks for another. */
    private JButton namespaceButton(final String namespace, final boolean fill, final String what) {
        final JButton button = new JButton();
        button.setMargin(new Insets(1, 1, 1, 1));
        button.setIcon(new Icon() {
            @Override
            public void paintIcon(Component host, Graphics graphics, int x, int y) {
                Color colour = decode(fill ? fillOf(namespace) : outlines.get(namespace));
                graphics.setColor(colour == null ? Color.WHITE : colour);
                graphics.fillRect(x, y, getIconWidth(), getIconHeight());
                graphics.setColor(Color.GRAY);
                graphics.drawRect(x, y, getIconWidth() - 1, getIconHeight() - 1);
            }

            @Override
            public int getIconWidth() {
                return 34;
            }

            @Override
            public int getIconHeight() {
                return 14;
            }
        });
        button.setToolTipText(what);
        button.addActionListener(a -> {
            Color now = decode(fill ? fillOf(namespace) : outlines.get(namespace));
            Color chosen = javax.swing.JColorChooser.showDialog(this, what,
                    now == null ? Color.WHITE : now);
            if (chosen != null) {
                setNamespaceColour(namespace, fill, String.format("#%02X%02X%02X", chosen.getRed(),
                        chosen.getGreen(), chosen.getBlue()));
            }
        });
        return button;
    }

    /** A list of choices, each shown by its name and kept by its value. */
    private JComboBox<String> choice(final String key, final List<String> names, final List<String> values) {
        final JComboBox<String> box = new JComboBox<String>(names.toArray(new String[0]));
        box.putClientProperty("values", values);
        box.addActionListener(a -> {
            if (!showing && box.getSelectedIndex() >= 0) {
                set(key, values.get(box.getSelectedIndex()));
            }
        });
        controls.put(key, box);
        return box;
    }

    /** Every control showing the look being edited, and the preview the board. */
    @SuppressWarnings("unchecked")
    private void showLook() {
        showing = true;
        try {
            BoardLook look = editing();
            for (Map.Entry<String, Object> control : controls.entrySet()) {
                String value = look.get(control.getKey());
                if (control.getValue() instanceof JComboBox) {
                    JComboBox<String> box = (JComboBox<String>) control.getValue();
                    List<String> values = (List<String>) box.getClientProperty("values");
                    box.setSelectedIndex(Math.max(0, values.indexOf(value)));
                } else if (control.getValue() instanceof JSpinner) {
                    ((JSpinner) control.getValue()).setValue(Integer.valueOf(value));
                } else if (control.getValue() instanceof JButton) {
                    ((JButton) control.getValue()).setToolTipText(value);
                    ((JButton) control.getValue()).repaint();
                }
            }
        } finally {
            showing = false;
        }
        if (board != null) {
            board.drawIn(preview, previewLook());
            fitThePreview();
        } else {
            preview.useLook(previewLook());
            preview.render(sample, sampleLayout);
            preview.routeEdges();
        }
        preview.refresh();
    }

    /** The preview's width and height, inside its border. */
    private static final double PREVIEW_W = 370;
    private static final double PREVIEW_H = 550;

    /**
     * The board's preview fitted to its pane, never drawn larger than the board draws it, nor
     * smaller than half - the smallest the board shows, so that a label can be read. What does not
     * fit then scrolls (Task 31's hand check: the pizzeria's was drawn at a quarter).
     */
    private void fitThePreview() {
        preview.getView().setScale(1);
        com.mxgraph.util.mxRectangle bounds = preview.getGraphBounds();
        if (bounds == null || bounds.getWidth() <= 0 || bounds.getHeight() <= 0) {
            return;
        }
        preview.getView().setScale(Math.max(SMALLEST_PREVIEW, Math.min(1, Math.min(
                PREVIEW_W / (bounds.getX() + bounds.getWidth()),
                PREVIEW_H / (bounds.getY() + bounds.getHeight())))));
    }

    /** The smallest the preview of the board is drawn: half, as the board itself. */
    private static final double SMALLEST_PREVIEW = 0.5;

    private JPanel previewPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 4));
        JLabel title = new JLabel("Preview");
        title.setFont(title.getFont().deriveFont(Font.BOLD));
        panel.add(title, BorderLayout.NORTH);
        // Painted as the board is (1.159.0): a plain canvas draws a box on Cards with no shadow.
        mxGraphComponent board = BoardCanvas.componentFor(preview);
        board.setEnabled(false);
        board.setConnectable(false);
        board.getViewport().setBackground(Color.decode(SchemaStyles.CANVAS_BACKGROUND));
        board.setBorder(BorderFactory.createLineBorder(new Color(0xD8, 0xDD, 0xE3)));
        board.setPreferredSize(new Dimension(380, 560));
        panel.add(board, BorderLayout.CENTER);
        return panel;
    }

    /** A small board of each kind the look changes most: classes, rows, a defined class, arrows. */
    private static Projection sample() {
        String u = "http://example.org/preview#";
        List<CanvasNode> nodes = new ArrayList<CanvasNode>();
        nodes.add(new CanvasNode(u + "Food", NodeKind.CLASS, "Food").asImported());
        nodes.add(new CanvasNode(u + "Pizza", NodeKind.CLASS, "Pizza")
                .withRows(Arrays.asList("name : string [1]", "key: id")));
        nodes.add(new CanvasNode(u + "Topping", NodeKind.CLASS, "Topping"));
        nodes.add(new CanvasNode(u + "Margherita", NodeKind.CLASS, "≡ Margherita"));
        nodes.add(new CanvasNode(u + "mine", NodeKind.INDIVIDUAL, "my pizza"));
        List<CanvasEdge> edges = new ArrayList<CanvasEdge>();
        edges.add(new CanvasEdge("sub|p", u + "Pizza", u + "Food", "", CanvasEdge.Kind.SUBCLASS));
        edges.add(new CanvasEdge("sub|m", u + "Margherita", u + "Pizza", "", CanvasEdge.Kind.SUBCLASS));
        edges.add(new CanvasEdge("rest|some|p|t", u + "Pizza", u + "Topping", "∃ has topping",
                CanvasEdge.Kind.OBJECT_PROPERTY));
        edges.add(new CanvasEdge("rest|only|m|t", u + "Margherita", u + "Topping", "∀ has topping",
                CanvasEdge.Kind.OBJECT_PROPERTY));
        edges.add(new CanvasEdge("type|i|m", u + "mine", u + "Margherita", "", CanvasEdge.Kind.TYPE));
        return new Projection(nodes, edges);
    }

    private static CanvasLayout sampleLayout() {
        String u = "http://example.org/preview#";
        CanvasLayout layout = new CanvasLayout();
        layout.nodes.put(u + "Food", new CanvasLayout.NodeLayout(20, 20));
        layout.nodes.put(u + "Pizza", new CanvasLayout.NodeLayout(20, 120));
        layout.nodes.put(u + "Topping", new CanvasLayout.NodeLayout(196, 300));
        layout.nodes.put(u + "Margherita", new CanvasLayout.NodeLayout(20, 300));
        layout.nodes.put(u + "mine", new CanvasLayout.NodeLayout(20, 440));
        return layout;
    }

    private static Color decode(String colour) {
        try {
            return colour == null || !colour.startsWith("#") ? null : Color.decode(colour);
        } catch (NumberFormatException notAColour) {
            return null;
        }
    }

    /** The colour a key has in the look being edited. */
    private final class Swatch implements Icon {
        private final String key;

        Swatch(String key) {
            this.key = key;
        }

        @Override
        public void paintIcon(Component host, Graphics graphics, int x, int y) {
            Color colour = decode(shownValue(key));
            graphics.setColor(colour == null ? Color.WHITE : colour);
            graphics.fillRect(x, y, getIconWidth(), getIconHeight());
            graphics.setColor(Color.GRAY);
            graphics.drawRect(x, y, getIconWidth() - 1, getIconHeight() - 1);
        }

        @Override
        public int getIconWidth() {
            return 34;
        }

        @Override
        public int getIconHeight() {
            return 14;
        }
    }
}
