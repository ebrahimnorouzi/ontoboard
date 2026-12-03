package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.robot.SourceHierarchy;
import de.fizkarlsruhe.ise.ontoboard.robot.TermSearch;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * F4 (1.157.0): Find terms separates classes, object, data and annotation properties and
 * individuals into tabs, each with its count and its hierarchy beside the search. On NFDIcore,
 * which holds BFO 2020's classes.
 */
class FindTermsWindowTest {

    static final IRI ENTITY = IRI.create("http://purl.obolibrary.org/obo/BFO_0000001");

    private static OWLOntology nfdicore;
    private static TermSearch index;
    private static Map<SourceHierarchy.Kind, SourceHierarchy> trees;

    private JFrame frame;
    private FindTermsWindow window;
    private ChosenTerms chosen;

    @BeforeAll
    static void load() throws Exception {
        nfdicore = OWLManager.createOWLOntologyManager().loadOntologyFromOntologyDocument(
                new File("../benchmarks/assistant/ontologies/nfdicore.owl"));
        index = TermSearch.ofEveryKind(nfdicore);
        trees = treesOf(nfdicore, index);
    }

    @BeforeEach
    void display() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the window needs a display");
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

    /** Each tab says how many terms of its kind the source has. */
    @Test
    void eachTabSaysItsCount() throws Exception {
        shown(nfdicore, index, trees);

        onTheEventThread(() -> {
            JTabbedPane tabs = window.tabs();
            assertEquals(5, tabs.getTabCount());
            String[] names = {"Classes", "Object properties", "Data properties",
                "Annotation properties", "Individuals"};
            String[] kinds = {"Class", "Object property", "Data property", "Annotation property",
                "Individual"};
            TermSearch.Found all = index.search("", null, 0, true);
            for (int tab = 0; tab < 5; tab++) {
                assertEquals(names[tab] + " (" + grouped(all.total(kinds[tab])) + ")",
                        tabs.getTitleAt(tab));
            }
            return null;
        });
    }

    /** While searching, each title says how many of its kind the search found. */
    @Test
    void aSearchSaysHowManyOfEach() throws Exception {
        shown(nfdicore, index, trees);

        onTheEventThread(() -> {
            window.search().setText("process");
            return null;
        });
        waitForTheSearch();

        onTheEventThread(() -> {
            TermSearch.Found found = index.search("process", null, 0, false);
            assertEquals("Classes (" + grouped(found.count("Class")) + " of "
                    + grouped(found.total("Class")) + ")", window.tabs().getTitleAt(0));
            assertEquals("Object properties (" + grouped(found.count("Object property")) + " of "
                    + grouped(found.total("Object property")) + ")",
                    window.tabs().getTitleAt(1));
            JTable classes = window.tableOf(SourceHierarchy.Kind.CLASSES);
            assertEquals(found.count("Class"), classes.getRowCount(),
                    "the classes' tab lists the classes found");
            return null;
        });
    }

    /** The tree shows the roots, then the classes with no place in it, and opens when asked. */
    @Test
    void theTreeOpensLazily() throws Exception {
        shown(nfdicore, index, trees);
        SourceHierarchy classes = trees.get(SourceHierarchy.Kind.CLASSES);

        onTheEventThread(() -> {
            JTree tree = window.treeOf(SourceHierarchy.Kind.CLASSES);
            DefaultMutableTreeNode root = (DefaultMutableTreeNode) tree.getModel().getRoot();
            List<String> expected = new ArrayList<String>();
            for (IRI top : classes.roots()) {
                expected.add(index.labelOf(top));
            }
            expected.add("Not in a hierarchy (" + grouped(classes.loose().size()) + ")");
            assertEquals(expected, texts(root));

            DefaultMutableTreeNode entity = (DefaultMutableTreeNode) root.getChildAt(
                    classes.roots().indexOf(ENTITY));
            assertEquals(1, entity.getChildCount(), "not opened yet: one placeholder");
            tree.expandPath(new TreePath(entity.getPath()));
            List<String> under = new ArrayList<String>();
            for (IRI child : classes.childrenOf(ENTITY)) {
                under.add(index.labelOf(child));
            }
            assertEquals(under, texts(entity));
            return null;
        });
    }

    /** A kind the source has none of keeps its tab, disabled, so the tabs never move. */
    @Test
    void aKindTheSourceLacksKeepsItsTabDisabled() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        OWLOntology small = manager.createOntology(IRI.create("http://example.org/small"));
        manager.addAxiom(small, df.getOWLDeclarationAxiom(df.getOWLClass(
                IRI.create("http://example.org/small#A"))));
        TermSearch smallIndex = TermSearch.ofEveryKind(small);
        shown(small, smallIndex, treesOf(small, smallIndex));

        onTheEventThread(() -> {
            assertEquals("Individuals (0)", window.tabs().getTitleAt(4));
            assertFalse(window.tabs().isEnabledAt(4));
            assertTrue(window.tabs().isEnabledAt(0));
            return null;
        });
    }

    /** Nothing is ticked or chosen until a person does it (D5). */
    @Test
    void nothingIsTickedOrChosen() throws Exception {
        shown(nfdicore, index, trees);

        onTheEventThread(() -> {
            for (SourceHierarchy.Kind kind : SourceHierarchy.Kind.values()) {
                JTable table = window.tableOf(kind);
                for (int row = 0; row < table.getRowCount(); row++) {
                    assertEquals(Boolean.FALSE, table.getModel().getValueAt(row, 0));
                }
                assertTrue(window.treeOf(kind).isSelectionEmpty());
            }
            assertEquals(0, chosen.count());
            return null;
        });
    }

    // ------------------------------------------------------------------------------------- helpers

    static Map<SourceHierarchy.Kind, SourceHierarchy> treesOf(OWLOntology ontology,
            TermSearch search) {
        Map<SourceHierarchy.Kind, SourceHierarchy> made =
                new EnumMap<SourceHierarchy.Kind, SourceHierarchy>(SourceHierarchy.Kind.class);
        for (SourceHierarchy.Kind kind : SourceHierarchy.Kind.values()) {
            made.put(kind, SourceHierarchy.of(ontology, kind, search::labelOf));
        }
        return made;
    }

    /** The window, shown in a frame at its opening size, with the source loaded. */
    private void shown(OWLOntology ontology, TermSearch search,
            Map<SourceHierarchy.Kind, SourceHierarchy> hierarchies) throws Exception {
        chosen = new ChosenTerms();
        onTheEventThread(() -> {
            window = new FindTermsWindow("Find the terms you need.", chooser(), () -> "",
                    chosen, Collections.<String>emptySet(), null, new NoActions());
            frame = new JFrame("Find terms");
            frame.setContentPane(window.content());
            frame.setSize(FindTermsWindow.OPENING);
            frame.setVisible(true);
            window.show(search, hierarchies, chosen.sourceFor(ontology,
                    "https://example.org/source.owl"));
            frame.validate();
            return null;
        });
    }

    /** What FindTermsAction's source chooser is: a box with the suggestions under it. */
    static JPanel chooser() {
        JPanel panel = new JPanel(new java.awt.BorderLayout(0, 2));
        panel.add(new JTextField(40), java.awt.BorderLayout.NORTH);
        JList<String> list = new JList<String>(new String[] {"https://example.org/a.owl",
            "https://example.org/b.owl", "https://example.org/c.owl"});
        list.setVisibleRowCount(8);
        panel.add(new JScrollPane(list), java.awt.BorderLayout.CENTER);
        return panel;
    }

    /** NFDIcore has fewer terms than the pause starts at; a turn of the event queue is enough. */
    private static void waitForTheSearch() throws Exception {
        Thread.sleep(FindTermsWindow.PAUSE_MILLIS + 100);
        onTheEventThread(() -> null);
    }

    private static List<String> texts(DefaultMutableTreeNode node) {
        List<String> texts = new ArrayList<String>();
        for (int i = 0; i < node.getChildCount(); i++) {
            texts.add(String.valueOf(((DefaultMutableTreeNode) node.getChildAt(i))
                    .getUserObject()));
        }
        return texts;
    }

    static String grouped(int count) {
        return String.format(Locale.ROOT, "%,d", count);
    }

    static <T> T onTheEventThread(Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<T>();
        AtomicReference<Exception> failed = new AtomicReference<Exception>();
        AtomicReference<Error> broke = new AtomicReference<Error>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                result.set(work.call());
            } catch (Exception e) {
                failed.set(e);
            } catch (Error e) {
                broke.set(e);
            }
        });
        if (broke.get() != null) {
            throw broke.get();
        }
        if (failed.get() != null) {
            throw failed.get();
        }
        return result.get();
    }

    /** The window's actions, none of which these tests take. */
    static final class NoActions implements FindTermsWindow.Actions {
        @Override
        public void load(String typed) {
        }

        @Override
        public void browse() {
        }

        @Override
        public void importChosen() {
        }

        @Override
        public void close() {
        }
    }
}
