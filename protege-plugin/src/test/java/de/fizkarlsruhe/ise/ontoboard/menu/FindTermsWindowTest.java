package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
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

    /** Rows selected as a range are ticked together, and untick together the second time. */
    @Test
    void tickSelectedTicksTheSelectedRows() throws Exception {
        shown(nfdicore, index, trees);

        onTheEventThread(() -> {
            JTable table = window.tableOf(SourceHierarchy.Kind.CLASSES);
            table.setRowSelectionInterval(2, 5);
            window.tickSelectedButton().doClick();
            for (int row = 0; row < table.getRowCount(); row++) {
                assertEquals(row >= 2 && row <= 5, table.getModel().getValueAt(row, 0),
                        "row " + row);
            }
            assertEquals(4, chosen.count());
            window.tickSelectedButton().doClick();
            assertEquals(0, chosen.count(), "the second time unticks them");
            return null;
        });
    }

    /** Tick all shown ticks this tab's rows for the search, and nothing in the other tabs. */
    @Test
    void tickAllShownTicksWhatTheSearchShows() throws Exception {
        shown(nfdicore, index, trees);
        onTheEventThread(() -> {
            window.search().setText("process");
            return null;
        });
        waitForTheSearch();

        onTheEventThread(() -> {
            JTable classes = window.tableOf(SourceHierarchy.Kind.CLASSES);
            window.tickAllShownButton().doClick();
            assertTrue(classes.getRowCount() > 0);
            for (int row = 0; row < classes.getRowCount(); row++) {
                assertEquals(Boolean.TRUE, classes.getModel().getValueAt(row, 0), "row " + row);
            }
            assertEquals(classes.getRowCount(), chosen.count());
            window.tabs().setSelectedIndex(1);
            JTable properties = window.tableOf(SourceHierarchy.Kind.OBJECT_PROPERTIES);
            assertTrue(properties.getRowCount() > 0, "'process' finds object properties too");
            for (int row = 0; row < properties.getRowCount(); row++) {
                assertEquals(Boolean.FALSE, properties.getModel().getValueAt(row, 0));
            }
            return null;
        });
    }

    /** A node of the tree is chosen with everything under it, as one entry. */
    @Test
    void aBranchIsChosenAsOneEntry() throws Exception {
        shown(nfdicore, index, trees);
        IRI materialEntity = IRI.create("http://purl.obolibrary.org/obo/BFO_0000040");

        onTheEventThread(() -> {
            assertTrue(window.revealInTree(SourceHierarchy.Kind.CLASSES, materialEntity)
                    != null, "material entity is in the tree");
            window.chooseBranchButton().doClick();
            List<ChosenTerms.Source> sources = chosen.sources();
            assertEquals(1, sources.size());
            List<ChosenTerms.Entry> entries = sources.get(0).entries();
            assertEquals(1, entries.size());
            assertTrue(entries.get(0).isBranch());
            assertEquals(trees.get(SourceHierarchy.Kind.CLASSES).branchOf(materialEntity)
                    .size(), entries.get(0).size(), "NFDIcore marks none of these obsolete");
            assertEquals("material entity, with everything under it ("
                    + entries.get(0).size() + " terms)", entries.get(0).describe());
            return null;
        });
    }

    /** Obsolete terms under a branch are left out unless shown, and the entry says how many. */
    @Test
    void obsoleteTermsInABranchAreLeftOutAndSaid() throws Exception {
        OWLOntology made = withObsoleteChildren();
        TermSearch madeIndex = TermSearch.ofEveryKind(made);
        shown(made, madeIndex, treesOf(made, madeIndex));
        IRI top = IRI.create("http://example.org/made#Top");

        onTheEventThread(() -> {
            window.revealInTree(SourceHierarchy.Kind.CLASSES, top);
            window.chooseBranchButton().doClick();
            ChosenTerms.Entry entry = chosen.sources().get(0).entries().get(0);
            assertEquals(2, entry.size(), "Top and Kept");
            assertEquals(2, entry.obsoleteLeftOut());
            assertEquals("Top, with everything under it (2 terms; 2 obsolete left out)",
                    entry.describe());
            return null;
        });
    }

    /** More than 5,000 terms under a node: asked first, and a no adds nothing. */
    @Test
    void aBranchOverFiveThousandTermsAsksFirst() throws Exception {
        OWLOntology wide = wideOntology(FindTermsWindow.ASK_ABOVE);
        TermSearch wideIndex = TermSearch.ofEveryKind(wide);
        List<String> asked = new ArrayList<String>();
        AtomicReference<Boolean> answer = new AtomicReference<Boolean>(false);
        shown(wide, wideIndex, treesOf(wide, wideIndex), new NoActions() {
            @Override
            public boolean largeBranch(String label, int terms) {
                asked.add(label + " " + terms);
                return answer.get();
            }
        });
        IRI top = IRI.create("http://example.org/wide#Top");

        onTheEventThread(() -> {
            window.revealInTree(SourceHierarchy.Kind.CLASSES, top);
            window.chooseBranchButton().doClick();
            assertEquals(Collections.singletonList("Top " + (FindTermsWindow.ASK_ABOVE + 1)),
                    asked);
            assertEquals(0, chosen.count(), "no: nothing chosen");
            answer.set(true);
            window.chooseBranchButton().doClick();
            assertEquals(FindTermsWindow.ASK_ABOVE + 1, chosen.count());
            return null;
        });
    }

    /** In the Individuals tab, a class's node chooses its individuals together, not the class. */
    @Test
    void aClassesIndividualsAreChosenTogether() throws Exception {
        shown(nfdicore, index, trees);
        SourceHierarchy individuals = trees.get(SourceHierarchy.Kind.INDIVIDUALS);
        IRI type = individuals.roots().get(0);

        onTheEventThread(() -> {
            window.revealInTree(SourceHierarchy.Kind.INDIVIDUALS, type);
            window.chooseBranchButton().doClick();
            ChosenTerms.Entry entry = chosen.sources().get(0).entries().get(0);
            assertEquals(new java.util.HashSet<IRI>(individuals.childrenOf(type)), entry.terms());
            assertFalse(entry.terms().contains(type), "the class is not chosen with them");
            assertTrue(entry.describe().startsWith(index.labelOf(type) + ": its "),
                    entry.describe());
            return null;
        });
    }

    /** The term selected in the table or the tree is shown with its definition and axioms. */
    @Test
    void selectingATermShowsItInThePane() throws Exception {
        shown(nfdicore, index, trees);

        onTheEventThread(() -> {
            assertTrue(window.termView().shownText().startsWith("Select a term"),
                    window.termView().shownText());
            JTable classes = window.tableOf(SourceHierarchy.Kind.CLASSES);
            classes.setRowSelectionInterval(0, 0);
            String label = index.search("", "Class", 1, false).terms().get(0).getLabel();
            assertTrue(window.termView().shownText().startsWith(label),
                    window.termView().shownText());

            window.revealInTree(SourceHierarchy.Kind.CLASSES,
                    IRI.create("http://purl.obolibrary.org/obo/BFO_0000040"));
            String shown = window.termView().shownText();
            assertTrue(shown.startsWith("material entity"), shown);
            assertTrue(shown.contains("Defined by"), shown);
            assertTrue(shown.contains("Used in"), shown);
            return null;
        });
    }

    /** I1 (N17): the source's repository is a link in the status, hidden when there is none. */
    @Test
    void theRepositoryIsALink() throws Exception {
        shown(nfdicore, index, trees);

        onTheEventThread(() -> {
            assertFalse(window.repositoryLink().isVisible(), "none yet");
            window.repository("Repository: github.com/o/r", "https://github.com/o/r");
            assertTrue(window.repositoryLink().isShowing());
            assertTrue(window.repositoryLink().getText().contains("github.com/o/r"),
                    window.repositoryLink().getText());
            assertEquals("https://github.com/o/r", window.repositoryLink().getToolTipText());
            window.repository(null, null);
            assertFalse(window.repositoryLink().isVisible());
            return null;
        });
    }

    /** The chosen list: each source's heading, then what is chosen from it. */
    @Test
    void theChosenListShowsSourcesThenEntries() throws Exception {
        shown(nfdicore, index, trees);

        onTheEventThread(() -> {
            window.revealInTree(SourceHierarchy.Kind.CLASSES,
                    IRI.create("http://purl.obolibrary.org/obo/BFO_0000040"));
            window.chooseBranchButton().doClick();
            JList<Object> list = window.chosenList();
            assertEquals(2, list.getModel().getSize());
            ChosenTerms.Source source = chosen.sources().get(0);
            assertEquals(source, list.getModel().getElementAt(0));
            assertTrue(source.describe().endsWith(": 1 branch, " + source.count() + " terms"),
                    source.describe());
            assertEquals(source.entries().get(0), list.getModel().getElementAt(1));
            return null;
        });
    }

    /**
     * Phase 1's hand check: a branch's entry is wider than the chosen list, which cut it short;
     * the whole of it shows when the pointer rests on it. A heading the list shows whole has no
     * tooltip.
     */
    @Test
    void aChosenEntryCutShortShowsWholeWhenThePointerRestsOnIt() throws Exception {
        shown(nfdicore, index, trees);
        onTheEventThread(() -> {
            window.revealInTree(SourceHierarchy.Kind.CLASSES,
                    IRI.create("http://purl.obolibrary.org/obo/BFO_0000040"));
            window.chooseBranchButton().doClick();
            return null;
        });

        onTheEventThread(() -> {
            JList<Object> list = window.chosenList();
            ChosenTerms.Entry branch = chosen.sources().get(0).entries().get(0);
            assertEquals(branch.describe(), list.getToolTipText(pointerOn(list, 1)));
            assertNull(list.getToolTipText(pointerOn(list, 0)),
                    chosen.sources().get(0).describe() + " is shown whole");
            return null;
        });
    }

    // ------------------------------------------------------------------------------------- helpers

    /** Top with Kept, and two obsolete classes, under it. */
    private static OWLOntology withObsoleteChildren() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        OWLOntology made = manager.createOntology(IRI.create("http://example.org/made"));
        IRI top = IRI.create("http://example.org/made#Top");
        labelled(manager, made, top, "Top");
        for (String name : new String[] {"Kept", "OldOne", "OldTwo"}) {
            IRI child = IRI.create("http://example.org/made#" + name);
            labelled(manager, made, child, name);
            manager.addAxiom(made, df.getOWLSubClassOfAxiom(df.getOWLClass(child),
                    df.getOWLClass(top)));
            if (name.startsWith("Old")) {
                manager.addAxiom(made, df.getOWLAnnotationAssertionAxiom(df.getOWLDeprecated(),
                        child, df.getOWLLiteral(true)));
            }
        }
        return made;
    }

    /** Top with {@code under} classes under it: a branch of under + 1 terms. */
    private static OWLOntology wideOntology(int under) throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        OWLOntology made = manager.createOntology(IRI.create("http://example.org/wide"));
        IRI top = IRI.create("http://example.org/wide#Top");
        labelled(manager, made, top, "Top");
        java.util.Set<org.semanticweb.owlapi.model.OWLAxiom> axioms =
                new java.util.HashSet<org.semanticweb.owlapi.model.OWLAxiom>();
        for (int i = 0; i < under; i++) {
            org.semanticweb.owlapi.model.OWLClass child = df.getOWLClass(
                    IRI.create("http://example.org/wide#C" + i));
            axioms.add(df.getOWLDeclarationAxiom(child));
            axioms.add(df.getOWLSubClassOfAxiom(child, df.getOWLClass(top)));
        }
        manager.addAxioms(made, axioms);
        return made;
    }

    private static void labelled(OWLOntologyManager manager, OWLOntology ontology, IRI iri,
            String label) {
        OWLDataFactory df = manager.getOWLDataFactory();
        manager.addAxiom(ontology, df.getOWLDeclarationAxiom(df.getOWLClass(iri)));
        manager.addAxiom(ontology, df.getOWLAnnotationAssertionAxiom(df.getRDFSLabel(), iri,
                df.getOWLLiteral(label, "en")));
    }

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
    /** C3 (1.159.0): Ask the assistant asks about the words typed, once a source is shown. */
    @Test
    void askTheAssistantAsksWithTheWordsTyped() throws Exception {
        List<String> asked = new ArrayList<String>();
        shown(nfdicore, index, trees, new NoActions() {
            @Override
            public boolean canAsk() {
                return true;
            }

            @Override
            public void ask(String words) {
                asked.add(words);
            }
        });
        boolean[] before = onTheEventThread(() -> new boolean[] {
            window.askButton().isVisible(), window.askButton().isEnabled()});
        onTheEventThread(() -> {
            window.search().setText("process");
            return null;
        });
        waitForTheSearch();
        boolean enabled = onTheEventThread(() -> window.askButton().isEnabled());
        onTheEventThread(() -> {
            window.askButton().doClick();
            return null;
        });
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertTrue(before[0], "offered"),
                () -> assertFalse(before[1], "nothing typed: nothing to ask about"),
                () -> assertTrue(enabled, "words typed"),
                () -> assertEquals(Collections.singletonList("process"), asked));
    }

    /** C3 (1.159.0): with no assistant to ask, Find terms offers none. */
    @Test
    void withNobodyToAskThereIsNoAskButton() throws Exception {
        shown(nfdicore, index, trees);
        assertFalse(onTheEventThread(() -> window.askButton().isVisible()));
    }

    private void shown(OWLOntology ontology, TermSearch search,
            Map<SourceHierarchy.Kind, SourceHierarchy> hierarchies) throws Exception {
        shown(ontology, search, hierarchies, new NoActions());
    }

    private void shown(OWLOntology ontology, TermSearch search,
            Map<SourceHierarchy.Kind, SourceHierarchy> hierarchies, NoActions actions)
            throws Exception {
        chosen = new ChosenTerms();
        onTheEventThread(() -> {
            window = new FindTermsWindow("Find the terms you need.", chooser(), () -> "",
                    chosen, Collections.<String>emptySet(), null, actions);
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

    /** The pointer resting on a row of a list, as the tooltip manager asks about it. */
    private static java.awt.event.MouseEvent pointerOn(JList<Object> list, int row) {
        java.awt.Rectangle cell = list.getCellBounds(row, row);
        return new java.awt.event.MouseEvent(list, java.awt.event.MouseEvent.MOUSE_MOVED,
                System.currentTimeMillis(), 0, cell.x + 4, cell.y + cell.height / 2, 0, false);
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

    /** The window's actions, none of which these tests take; a large branch is let through. */
    static class NoActions implements FindTermsWindow.Actions {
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
