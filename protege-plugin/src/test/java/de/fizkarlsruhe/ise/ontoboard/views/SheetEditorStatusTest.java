package de.fizkarlsruhe.ise.ontoboard.views;

import static de.fizkarlsruhe.ise.ontoboard.views.SuggestingEditorTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.sheet.SheetBook;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import javax.swing.JComponent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * The sheet editor's status line (S8, 1.159.0): read whole, and true after a save.
 */
class SheetEditorStatusTest {

    @TempDir
    File folder;

    private OWLOntology ontology;

    /** The editor, built as Protégé builds it, on the pizzeria's two sheets. */
    private SheetEditorView opened() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the editor needs a display");
        write("pizzas.tsv", "ID\tLabel\tKind\tToppings\n"
                + "ID\tLABEL\tTYPE\tI 'has topping'\n"
                + "ex:margherita\tmargherita\tex:Pizza\tex:tomato\n"
                + "ex:odd\todd pizza\tex:Pizza\tnothing called this\n");
        write("toppings.tsv", "ID\tLabel\tKind\n"
                + "ID\tLABEL\tTYPE\n"
                + "ex:tomato\ttomato\tex:Topping\n");
        ontology = SheetGraphPanelTest.pizzeria();
        final SheetBook book = SheetBook.open(folder).against(ontology, "the open ontology");
        return onTheEventThread(() -> {
            SheetEditorView view = new SheetEditorView();
            java.lang.reflect.Method build = SheetEditorView.class.getDeclaredMethod("buildView");
            build.setAccessible(true);
            build.invoke(view);
            view.open(book);
            return view;
        });
    }

    private void write(String name, String text) throws Exception {
        Files.write(new File(folder, name).toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private static void say(SheetEditorView view, String text) throws Exception {
        java.lang.reflect.Method say = SheetEditorView.class.getDeclaredMethod("say",
                String.class);
        say.setAccessible(true);
        say.invoke(view, text);
    }

    /**
     * S1's minor, and 1.157.0's on Linux: the status line was one line, and at the window's
     * opening size "0 with an obvious correction." could not be read beside Declare kg:. On a
     * bar 560 px wide - a window held to 560 - it takes a second line rather than cutting.
     */
    @Test
    void aLongStatusIsReadWhole() throws Exception {
        SheetEditorView view = opened();

        onTheEventThread(() -> {
            view.declared(ontology, "ex");
            JComponent line = view.statusLine();
            Container bar = line.getParent();
            // A line that wraps asks for its height once it knows its width: the layout runs
            // again. doLayout, as validate lays out nothing that is not on a screen.
            for (int pass = 0; pass < 3; pass++) {
                bar.setSize(560, bar.getPreferredSize().height);
                bar.doLayout();
            }
            assertTrue(view.statusText().length() > 100, "a long status: " + view.statusText());
            assertEquals(view.statusText(), shownOn(line), "the status line, " + line.getWidth()
                    + " x " + line.getHeight() + " px");
            return null;
        });
    }

    /**
     * 1.157.0's minor: after Declare, the status line said "save it, File > Save" - and still did
     * after File > Save. Protégé's save says which ontologies are still unsaved: once the one
     * declared in is not among them, the status line says it is saved, the check's words kept.
     */
    @Test
    void theAdviceToSaveGoesOnceTheOntologyIsSaved() throws Exception {
        SheetEditorView view = opened();

        onTheEventThread(() -> {
            view.declared(ontology, "ex");
            assertTrue(view.statusText().contains("save it, File > Save"), view.statusText());
            view.ontologySaved(Collections.singleton(ontology));
            assertTrue(view.statusText().contains("save it, File > Save"),
                    "another ontology was saved: " + view.statusText());

            view.ontologySaved(Collections.<OWLOntology>emptySet());

            String now = view.statusText();
            assertFalse(now.contains("save it"), now);
            assertTrue(now.startsWith("Declared ex: in ") && now.contains("saved"), now);
            assertTrue(now.contains("finding"), "the check's words stay: " + now);
            return null;
        });
    }

    /** What was said after the advice is not the advice: a save leaves it as it is. */
    @Test
    void aSaveLeavesWhatWasSaidSinceAlone() throws Exception {
        SheetEditorView view = opened();

        onTheEventThread(() -> {
            view.declared(ontology, "ex");
            say(view, "Something else happened.");
            view.ontologySaved(Collections.<OWLOntology>emptySet());
            assertEquals("Something else happened.", view.statusText());
            return null;
        });
    }

    /**
     * What a person reads on the line: a label's text as Swing cuts it to fit, or a text area's
     * text when its last character lies inside its height (SchemaCanvasViewTest's reading).
     */
    private static String shownOn(JComponent line) throws Exception {
        if (line instanceof javax.swing.JLabel) {
            javax.swing.JLabel label = (javax.swing.JLabel) line;
            java.awt.Rectangle inside = javax.swing.SwingUtilities.calculateInnerArea(label, null);
            return javax.swing.SwingUtilities.layoutCompoundLabel(label,
                    label.getFontMetrics(label.getFont()), label.getText(), label.getIcon(),
                    label.getVerticalAlignment(), label.getHorizontalAlignment(),
                    label.getVerticalTextPosition(), label.getHorizontalTextPosition(), inside,
                    new java.awt.Rectangle(), new java.awt.Rectangle(), label.getIconTextGap());
        }
        javax.swing.text.JTextComponent area = (javax.swing.text.JTextComponent) line;
        @SuppressWarnings("deprecation")
        java.awt.Rectangle end = area.modelToView(area.getDocument().getLength());
        return end != null && end.y + end.height <= area.getHeight() ? area.getText()
                : "cut at " + area.getHeight() + " px: " + area.getText();
    }
}
