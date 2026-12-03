package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.odk.ImportModules;
import de.fizkarlsruhe.ise.ontoboard.odk.ImportedTerms;
import de.fizkarlsruhe.ise.ontoboard.odk.ModuleRebuild;
import de.fizkarlsruhe.ise.ontoboard.prov.Provenance;
import de.fizkarlsruhe.ise.ontoboard.robot.RobotException;
import de.fizkarlsruhe.ise.ontoboard.robot.TermExtract;
import de.fizkarlsruhe.ise.ontoboard.robot.WebOntology;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.RowFilter;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableRowSorter;
import org.protege.editor.owl.ui.action.ProtegeOWLAction;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.parameters.Imports;

/**
 * OntoBoard &gt; Imported terms... - which terms come from which ontology, with their labels,
 * and taking terms out of an import or adding more to it.
 *
 * <p>Asked for: "how can a user see which terms are imported from which ontologies? Is there a
 * way to add or remove terms imported before, by seeing the terms - with their labels - and
 * adding or deleting?" Before this, the only view was Term lists..., which showed one import's
 * list as IRIs, could add only a term already in the ontology - which a term not yet imported
 * never is - and left the module unchanged until Refresh imports was run as well.
 *
 * <p>Here each import is listed with every term it brings: chosen ones, which can be taken out,
 * and the ones that came along because a chosen term needs them. Adding opens Find terms on the
 * import's own source; adding or taking out rebuilds the module straight away and changes the
 * copy Prot&eacute;g&eacute; has open, so the change is visible at once and saved.
 */
public class ImportedTermsAction extends ProtegeOWLAction {

    private static final long serialVersionUID = 1L;

    private JDialog dialog;
    private final DefaultListModel<ImportedTerms.Source> sources =
            new DefaultListModel<ImportedTerms.Source>();
    private JList<ImportedTerms.Source> sourceList;
    private TermsModel terms;
    private JTable table;
    private TableRowSorter<TermsModel> sorter;
    private JTextField filter;
    private JLabel heading;
    private JLabel status;
    private JButton add;
    private JButton remove;
    private JButton rebuild;
    private JButton showIt;
    private JButton stop;
    /** D20: shown while the imports give some classes two definitions in the release. */
    private JButton keepOne;
    /** N13 (H3, 1.157.0): which annotations of its source a module left out. */
    private JButton leftOut;
    private ImportedTerms.TwoDefinitions twoDefinitions;
    private WebOntology.Attempt working;
    private File projectRoot;
    private File ontologyDirectory;

    @Override
    public void initialise() {
    }

    @Override
    public void dispose() {
    }

    @Override
    public void actionPerformed(ActionEvent event) {
        OWLOntology ontology = active();
        if (ontology == null) {
            JOptionPane.showMessageDialog(getOWLWorkspace(), "Open an ontology first.",
                    "Imported terms", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        File editFile = fileOf(ontology);
        ontologyDirectory = editFile == null ? null : editFile.getAbsoluteFile().getParentFile();
        projectRoot = editFile == null ? null : ReleaseAction.projectRootOf(editFile);
        show();
        refresh(null);
    }

    private OWLOntology active() {
        return getOWLModelManager() == null ? null : getOWLModelManager().getActiveOntology();
    }

    private File fileOf(OWLOntology ontology) {
        try {
            java.net.URI document = getOWLModelManager().getOWLOntologyManager()
                    .getOntologyDocumentIRI(ontology).toURI();
            return "file".equalsIgnoreCase(document.getScheme()) ? new File(document) : null;
        } catch (RuntimeException notAFile) {
            return null;
        }
    }

    private void show() {
        dialog = new JDialog(javax.swing.SwingUtilities.getWindowAncestor(getOWLWorkspace()),
                "Imported terms", java.awt.Dialog.ModalityType.MODELESS);

        JLabel intro = new JLabel("<html><b>Which terms your ontology takes from other "
                + "ontologies, and where from.</b> Choose an import on the left. <i>Chosen</i> "
                + "terms are on its list and can be taken out; <i>brought along</i> terms are "
                + "there because a chosen term needs them, and go when those go. Adding or "
                + "taking out terms rebuilds the import at once.</html>");
        intro.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));

        sourceList = new JList<ImportedTerms.Source>(sources);
        sourceList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        sourceList.setCellRenderer(new DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> list, Object value,
                    int index, boolean selected, boolean focused) {
                ImportedTerms.Source source = (ImportedTerms.Source) value;
                String counts = source.getModule() == null
                        ? source.getTerms().size() + " terms, imported whole"
                        : (source.getOntology() == null ? "not imported now - " : "")
                                + source.countChosen() + " chosen, " + source.getTerms().size()
                                + " in all";
                return super.getListCellRendererComponent(list, "<html><b>"
                        + escape(source.getName()) + "</b><br><font color=gray>" + counts
                        + "</font></html>", index, selected, focused);
            }
        });
        sourceList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                showSelected();
            }
        });
        JScrollPane left = new JScrollPane(sourceList);
        left.setPreferredSize(new Dimension(250, 400));

        heading = new JLabel(" ");
        filter = new JTextField(24);
        filter.setToolTipText("Part of a label or of the term's address");
        filter.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                applyFilter();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                applyFilter();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                applyFilter();
            }
        });
        JPanel search = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        search.add(new JLabel("Search:"));
        search.add(filter);

        terms = new TermsModel();
        table = new JTable(terms) {
            private static final long serialVersionUID = 1L;

            @Override
            public String getToolTipText(java.awt.event.MouseEvent event) {
                int row = rowAtPoint(event.getPoint());
                if (row < 0) {
                    return null;
                }
                ImportedTerms.Term term = terms.at(convertRowIndexToModel(row));
                int column = columnAtPoint(event.getPoint());
                if (column >= 0 && convertColumnIndexToModel(column) == USED) {
                    // I2 (1.156.0): what the number counts, and a 0 explained.
                    return usedCellTip(term.getUsedByYou());
                }
                String tip = term.getIri().toString();
                if (!term.getNeededBy().isEmpty()) {
                    tip += " - brought along for " + String.join(", ", term.getNeededBy());
                }
                if (!term.describeAgreement().isEmpty()) {
                    tip += " - " + term.describeAgreement();
                }
                return tip + ". Double-click to show it in Prot\u00e9g\u00e9.";
            }
        };
        table.setTableHeader(new javax.swing.table.JTableHeader(table.getColumnModel()) {
            private static final long serialVersionUID = 1L;

            @Override
            public String getToolTipText(java.awt.event.MouseEvent event) {
                int column = columnAtPoint(event.getPoint());
                return column >= 0 && table.convertColumnIndexToModel(column) == USED
                        ? usedColumnTip() : null;
            }
        });
        javax.swing.ToolTipManager.sharedInstance().registerComponent(table.getTableHeader());
        sorter = new TableRowSorter<TermsModel>(terms);
        table.setRowSorter(sorter);
        // A double-click shows the term in Protege, and on the board, as a click on a report's
        // row about a term does (1.155.0). Double, because a click here selects rows to remove.
        // On the last column's number, it lists the axioms the number counts (I2, 1.156.0).
        final java.util.function.Consumer<String> opening = TermLink.opener(getOWLWorkspace());
        table.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent event) {
                int row = table.rowAtPoint(event.getPoint());
                int column = table.columnAtPoint(event.getPoint());
                if (event.getClickCount() != 2 || row < 0) {
                    return;
                }
                ImportedTerms.Term term = terms.at(table.convertRowIndexToModel(row));
                if (column >= 0 && table.convertColumnIndexToModel(column) == USED) {
                    showAxiomsUsing(term);
                } else if (opening != null) {
                    opening.accept(term.getIri().toString());
                }
            }
        });
        table.setRowHeight(22);
        sizeColumns(table);
        table.getSelectionModel().addListSelectionListener(e -> enableButtons());

        add = new JButton("Add terms...");
        add.addActionListener(e -> addTerms());
        remove = new JButton("Take out of the import");
        remove.addActionListener(e -> removeSelected());
        rebuild = new JButton("Rebuild from the source");
        rebuild.setToolTipText("Cut the import again from its source - when the source has a new "
                + "release, say");
        rebuild.addActionListener(e -> rebuildSelected());
        showIt = new JButton("Show in Protege");
        showIt.addActionListener(e -> showInProtege());
        leftOut = new JButton("What was left out?");
        leftOut.setToolTipText("The annotations this import's source gives its chosen terms that "
                + "ODK did not keep, read from ODK's copy of the source - and Keep them");
        leftOut.addActionListener(e -> whatWasLeftOut());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        actions.add(add);
        actions.add(remove);
        actions.add(rebuild);
        actions.add(showIt);
        actions.add(leftOut);

        JPanel right = new JPanel(new BorderLayout(0, 6));
        JPanel top = new JPanel(new BorderLayout(0, 4));
        top.add(heading, BorderLayout.NORTH);
        top.add(search, BorderLayout.SOUTH);
        right.add(top, BorderLayout.NORTH);
        right.add(new JScrollPane(table), BorderLayout.CENTER);
        right.add(actions, BorderLayout.SOUTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        split.setResizeWeight(0.22);

        status = new JLabel(" ");
        stop = new JButton("Stop");
        stop.setVisible(false);
        stop.addActionListener(e -> {
            if (working != null) {
                working.stop();
            }
        });
        JButton findTerms = new JButton("Find terms in another ontology...");
        findTerms.addActionListener(e -> {
            FindTermsAction finder = new FindTermsAction();
            finder.setEditorKit(getOWLEditorKit());
            finder.actionPerformed(null);
        });
        JButton close = new JButton("Close");
        close.addActionListener(e -> {
            if (working != null) {
                working.stop();
            }
            dialog.dispose();
        });
        DialogKeys.escapePresses(dialog.getRootPane(), close);
        // D20 (1.156.0): beside Close, where the row is never cut short, and only while two
        // definitions of some classes reach the release.
        keepOne = new JButton("Keep one definition...");
        keepOne.setToolTipText("Some classes get two definitions in the release, one from each "
                + "of two imports: choose which stays, and the other is taken out where ODK's "
                + "filter of an import can do it");
        keepOne.setVisible(false);
        keepOne.addActionListener(e -> keepOneDefinition());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(stop);
        buttons.add(keepOne);
        buttons.add(findTerms);
        buttons.add(close);
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(status, BorderLayout.CENTER);
        bottom.add(buttons, BorderLayout.EAST);

        JPanel content = new JPanel(new BorderLayout(0, 6));
        content.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        content.add(intro, BorderLayout.NORTH);
        content.add(split, BorderLayout.CENTER);
        content.add(bottom, BorderLayout.SOUTH);
        dialog.setContentPane(content);
        dialog.setSize(1120, 640);
        dialog.setLocationRelativeTo(getOWLWorkspace());
        dialog.setVisible(true);
    }

    /** Reads every import again, keeping the one that was selected selected. */
    private void refresh(String keep) {
        List<ImportedTerms.Source> found = ImportedTerms.of(active(), projectRoot,
                ontologyDirectory);
        twoDefinitions = ImportedTerms.twoDefinitionsIn(found);
        keepOne.setVisible(twoDefinitions != null);
        sources.clear();
        int select = found.isEmpty() ? -1 : 0;
        for (int at = 0; at < found.size(); at++) {
            sources.addElement(found.get(at));
            if (found.get(at).getName().equals(keep)) {
                select = at;
            }
        }
        if (select >= 0) {
            sourceList.setSelectedIndex(select);
        } else {
            heading.setText("<html><b>Your ontology imports nothing yet.</b> Find terms in "
                    + "another ontology... finds terms by their labels and adds them as an "
                    + "import, which is then listed here.</html>");
            terms.show(new ArrayList<ImportedTerms.Term>());
        }
        showSelected();
    }

    private ImportedTerms.Source selected() {
        return sourceList == null ? null : sourceList.getSelectedValue();
    }

    private void showSelected() {
        ImportedTerms.Source source = selected();
        if (source == null) {
            enableButtons();
            return;
        }
        terms.show(source.getTerms());
        applyFilter();
        StringBuilder text = new StringBuilder("<html><b>").append(escape(source.getName()))
                .append("</b> - ");
        if (source.getModule() == null) {
            text.append("imported whole: ").append(source.getTerms().size()).append(" terms")
                    .append(source.getFrom() == null ? "" : " from " + escape(source.getFrom()))
                    .append(". There is no list to take one out of; to use only some of its "
                            + "terms, find them in it with Find terms instead.");
        } else {
            int chosen = source.countChosen();
            text.append(chosen).append(chosen == 1 ? " chosen term, " : " chosen terms, ")
                    .append(source.getTerms().size() - chosen).append(" brought along");
            if (source.getFrom() != null) {
                text.append(", from ").append(escape(source.getFrom()));
            }
            if (source.getRepository() != null) {
                // I1 (1.157.0): where the source is kept, as its term list records it.
                text.append(", kept at ").append(escape(source.getRepository()));
            }
            text.append(" (").append(source.getMethod().getLabel()).append(").");
            // Said first, for a pattern's module too: after Edit > Undo of an import, its row
            // read as if it were imported - a tester's finding.
            if (source.getOntology() == null) {
                text.append(" <b>Your ontology does not import it at the moment</b>: its files are"
                        + " still in the project.");
            }
            if (source.getPattern() != null) {
                text.append(" From OntoBoard's pattern library: it changes when the pattern is "
                        + "imported again (OntoBoard &gt; Reuse &gt; Pattern library...).");
            } else if (source.getFrom() == null) {
                text.append(" Its term list does not say where it comes from, so it cannot be "
                        + "rebuilt here.");
            }
        }
        // H3 (1.157.0): what ODK keeps of the terms' annotations, said of every module it builds.
        String config = odkConfiguration();
        if (source.getModule() != null && source.getPattern() == null && config != null) {
            try {
                text.append(" ").append(escape(odkKeeps(config, source.getName())));
            } catch (RuntimeException unreadable) {
                // A configuration that cannot be read says nothing here; the release says it.
            }
        }
        // D20 (1.156.0): said of the import, not left to a tooltip.
        int twice = 0;
        for (ImportedTerms.Term term : source.getTerms()) {
            twice += term.getAgreement() == ImportedTerms.Agreement.TWO_DEFINITIONS ? 1 : 0;
        }
        if (twice > 0) {
            text.append(" <b>").append(twice).append(twice == 1 ? " of its classes gets"
                    : " of its classes get").append(" two definitions in the release</b>, this"
                    + " import's and another's: Keep one definition... says what can be done.");
        }
        heading.setText(text.append("</html>").toString());
        add.setText(source.isEditable() ? "Add terms from " + source.getName() + "..."
                : "Add terms...");
        enableButtons();
    }

    private void applyFilter() {
        final String wanted = filter.getText().trim().toLowerCase(java.util.Locale.ROOT);
        sorter.setRowFilter(wanted.isEmpty() ? null
                : new RowFilter<TermsModel, Integer>() {
                    @Override
                    public boolean include(Entry<? extends TermsModel, ? extends Integer> row) {
                        ImportedTerms.Term term = terms.at(row.getIdentifier());
                        return term.getLabel().toLowerCase(java.util.Locale.ROOT).contains(wanted)
                                || term.getIri().toString().toLowerCase(java.util.Locale.ROOT)
                                        .contains(wanted);
                    }
                });
    }

    private void enableButtons() {
        ImportedTerms.Source source = selected();
        boolean idle = working == null;
        boolean editable = source != null && source.isEditable();
        add.setEnabled(idle && editable);
        rebuild.setEnabled(idle && editable);
        remove.setEnabled(idle && editable && table.getSelectedRowCount() > 0);
        showIt.setEnabled(table.getSelectedRowCount() == 1);
        // An import ODK does not build has nothing left out by ODK's list: the heading says so.
        String config = source == null ? null : odkConfiguration();
        leftOut.setEnabled(idle && source != null && source.getModule() != null
                && source.getPattern() == null && config != null
                && !keptAsItIs(config, source.getName()));
    }

    /** The ODK project's configuration, as text; null where the project has none. */
    private String odkConfiguration() {
        File yaml = ontologyDirectory == null ? null
                : de.fizkarlsruhe.ise.ontoboard.odk.OdkBuildSettings.yamlIn(ontologyDirectory);
        try {
            return yaml == null ? null : read(yaml);
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    /**
     * What ODK keeps of an import's terms' annotations, in one sentence (H3) - of an import it
     * does not build, that its terms keep what they were cut with.
     */
    static String odkKeeps(String config, String importId) {
        if (keptAsItIs(config, importId)) {
            return "ODK does not build this import (module_type: custom): its terms keep the "
                    + "annotations they were cut with.";
        }
        if (!de.fizkarlsruhe.ise.ontoboard.odk.ImportAnnotations.strips(config)) {
            return "ODK keeps every annotation of its terms "
                    + "(import_group.strip_annotation_properties is false).";
        }
        List<String> kept = de.fizkarlsruhe.ise.ontoboard.odk.ImportAnnotations.keptBy(config);
        String listed = kept.size() <= 1 ? String.join("", kept)
                : String.join(", ", kept.subList(0, kept.size() - 1)) + " and "
                        + kept.get(kept.size() - 1);
        return "ODK keeps " + listed + " of its terms' annotations, for every import, and strips "
                + "the rest.";
    }

    /**
     * Whether ODK leaves this import as it is - declared custom, as a file source and a pattern
     * are - so that its list strips nothing of it (Phase 1's hand check: Imported terms said ODK
     * stripped a file source's terms, and that a refresh would download its source).
     */
    static boolean keptAsItIs(String config, String importId) {
        de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Product product =
                de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.named(
                        de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.declaredIn(config),
                        importId);
        return product != null && "custom".equals(product.getModuleType());
    }

    /**
     * What What was left out? found, in words (N13): what ODK's list names already is marked -
     * the module's next refresh brings it - and Keep them is offered for the rest alone.
     */
    static String leftOutMessage(String name, java.util.Map<org.semanticweb.owlapi.model.IRI,
            Integer> found, int chosen, Set<org.semanticweb.owlapi.model.IRI> onTheList) {
        if (found.isEmpty()) {
            return name + " keeps every annotation its source gives its "
                    + de.fizkarlsruhe.ise.ontoboard.Counted.of(chosen, "chosen term",
                            "chosen terms") + ".";
        }
        StringBuilder said = new StringBuilder(name + " left out these annotations, which its "
                + "source gives its terms:\n");
        for (java.util.Map.Entry<org.semanticweb.owlapi.model.IRI, Integer> each
                : found.entrySet()) {
            said.append("  ").append(de.fizkarlsruhe.ise.ontoboard.odk.ImportAnnotations
                    .written(each.getKey())).append(" - on ").append(each.getValue())
                    .append(" of ").append(de.fizkarlsruhe.ise.ontoboard.Counted.of(chosen,
                            "chosen term", "chosen terms"))
                    .append(onTheList.contains(each.getKey()) ? " - on ODK's list already" : "")
                    .append('\n');
        }
        List<String> toKeep = toKeep(found, onTheList);
        String inLine = "bring the project's files in line with "
                + "OntoBoard > Project > Update project files..."
                + ", then refresh the imports with "
                + "OntoBoard > Reuse > Refresh imports...";
        if (toKeep.isEmpty()) {
            return said.append("\nAll of them are on ODK's list already, "
                    + "import_group.annotation_properties, so ").append(name)
                    .append(" keeps them from its next refresh: ").append(inLine).toString();
        }
        if (toKeep.size() == found.size()) {
            return said.append("\nKeep them adds them to the project's "
                    + "import_group.annotation_properties - ODK's one list for all imports - so "
                    + "every import keeps them from its next refresh.").toString();
        }
        return said.append("\nKeep them adds ").append(String.join(", ", toKeep))
                .append(" to the project's import_group.annotation_properties - ODK's one list "
                        + "for all imports. ").append(name)
                .append(" keeps what is on that list from its next refresh: ").append(inLine)
                .toString();
    }

    /** What Keep them adds: what was left out and is not on ODK's list, as ROBOT reads it. */
    static List<String> toKeep(java.util.Map<org.semanticweb.owlapi.model.IRI, Integer> found,
            Set<org.semanticweb.owlapi.model.IRI> onTheList) {
        List<String> toKeep = new ArrayList<String>();
        for (org.semanticweb.owlapi.model.IRI property : found.keySet()) {
            if (!onTheList.contains(property)) {
                toKeep.add(de.fizkarlsruhe.ise.ontoboard.odk.ImportAnnotations.written(property));
            }
        }
        return toKeep;
    }

    /**
     * N13 (H3, 1.157.0): reads ODK's copy of the selected import's source and says which
     * annotations its chosen terms carry there that the module lacks; Keep them adds them to the
     * group's list, which ODK reads for every import.
     */
    private void whatWasLeftOut() {
        final ImportedTerms.Source source = selected();
        final String config = odkConfiguration();
        if (source == null || source.getModule() == null || config == null) {
            return;
        }
        final File mirror = de.fizkarlsruhe.ise.ontoboard.odk.ImportAnnotations.mirrorOf(
                projectRoot, source.getName());
        if (mirror == null) {
            JOptionPane.showMessageDialog(dialog, message(escape(source.getName() + "'s source "
                    + "is not on this machine: ODK keeps it as src/ontology/mirror/"
                    + source.getName() + ".owl after a refresh, which downloads it: "
                    + "OntoBoard > Reuse > Refresh imports...")), "What was left out",
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        final List<org.semanticweb.owlapi.model.IRI> chosen =
                new ArrayList<org.semanticweb.owlapi.model.IRI>();
        for (ImportedTerms.Term term : source.getTerms()) {
            if (term.isRemovable()) {
                chosen.add(term.getIri());
            }
        }
        leftOut.setEnabled(false);
        status.setText("Reading " + mirror.getName() + ", ODK's copy of the source...");
        new javax.swing.SwingWorker<java.util.Map<org.semanticweb.owlapi.model.IRI, Integer>,
                Void>() {
            @Override
            protected java.util.Map<org.semanticweb.owlapi.model.IRI, Integer> doInBackground()
                    throws Exception {
                OWLOntology read = de.fizkarlsruhe.ise.ontoboard.robot.OntologySource.loadFile(
                        org.semanticweb.owlapi.apibinding.OWLManager.createOWLOntologyManager(),
                        mirror);
                OWLOntology module = source.getOntology() != null ? source.getOntology()
                        : de.fizkarlsruhe.ise.ontoboard.robot.OntologySource.loadFile(
                                org.semanticweb.owlapi.apibinding.OWLManager
                                        .createOWLOntologyManager(),
                                source.getModule().getModuleFile());
                return de.fizkarlsruhe.ise.ontoboard.odk.ImportAnnotations.leftOut(read, module,
                        chosen);
            }

            @Override
            protected void done() {
                status.setText(" ");
                enableButtons();
                java.util.Map<org.semanticweb.owlapi.model.IRI, Integer> found;
                try {
                    found = get();
                } catch (Exception failed) {
                    Throwable cause = failed.getCause() != null ? failed.getCause() : failed;
                    JOptionPane.showMessageDialog(dialog, message(escape("Could not read "
                            + mirror.getName() + ": " + cause.getMessage())),
                            "What was left out", JOptionPane.WARNING_MESSAGE);
                    return;
                }
                Set<org.semanticweb.owlapi.model.IRI> listed;
                try {
                    listed = de.fizkarlsruhe.ise.ontoboard.odk.ImportAnnotations.onTheList(config,
                            found.keySet());
                } catch (RuntimeException unreadable) {
                    listed = java.util.Collections.<org.semanticweb.owlapi.model.IRI>emptySet();
                }
                String said = escape(leftOutMessage(source.getName(), found, chosen.size(),
                        listed)).replace("\n", "<br>");
                List<String> written = toKeep(found, listed);
                if (written.isEmpty()) {
                    JOptionPane.showMessageDialog(dialog, message(said), "What was left out",
                            JOptionPane.INFORMATION_MESSAGE);
                    return;
                }
                Object[] options = {"Keep them", "Close"};
                if (JOptionPane.showOptionDialog(dialog, message(said), "What was left out",
                        JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, options,
                        options[1]) != 0) {
                    return;
                }
                File yaml = de.fizkarlsruhe.ise.ontoboard.odk.OdkBuildSettings.yamlIn(
                        ontologyDirectory);
                String result;
                try {
                    String before = read(yaml);
                    String after = de.fizkarlsruhe.ise.ontoboard.odk.ImportAnnotations.withKept(
                            before, written);
                    de.fizkarlsruhe.ise.ontoboard.odk.OdkBuildSettings.writeIfUnchanged(yaml,
                            before, after);
                    result = "Kept for every import: " + String.join(", ", written) + ", in "
                            + yaml.getName() + "'s import_group.annotation_properties. To have "
                            + "them, bring the project's files in line with "
                            + "OntoBoard > Project > Update project files..., then refresh the "
                            + "imports with OntoBoard > Reuse > Refresh imports...";
                } catch (IOException | RuntimeException unwritten) {
                    result = "Nothing was written to " + yaml.getName() + ": "
                            + unwritten.getMessage();
                }
                JOptionPane.showMessageDialog(dialog, message(escape(result)),
                        "What was left out", JOptionPane.INFORMATION_MESSAGE);
                showSelected();
            }
        }.execute();
    }

    private List<ImportedTerms.Term> selectedTerms() {
        List<ImportedTerms.Term> picked = new ArrayList<ImportedTerms.Term>();
        for (int row : table.getSelectedRows()) {
            picked.add(terms.at(table.convertRowIndexToModel(row)));
        }
        return picked;
    }

    /**
     * D20 (1.156.0): two definitions of some classes reach the release, one from each of two
     * imports. The person chooses which stays; for each import that gives the other, ODK's own
     * filter of a module it builds - the import's annotation_properties - is written where it can
     * take it out, and where it cannot, the reason is said. The person then refreshes that
     * import; nothing here rebuilds it.
     */
    private void keepOneDefinition() {
        ImportedTerms.TwoDefinitions two = twoDefinitions;
        if (two == null) {
            return;
        }
        File yaml = ontologyDirectory == null ? null
                : de.fizkarlsruhe.ise.ontoboard.odk.OdkBuildSettings.yamlIn(ontologyDirectory);
        if (yaml == null) {
            JOptionPane.showMessageDialog(dialog, keepOneWithoutOdk(two.count(), two.describe()),
                    "Keep one definition", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        List<String> properties = new ArrayList<String>(two.getFrom().keySet());
        Object[] options = new Object[properties.size() + 1];
        for (int at = 0; at < properties.size(); at++) {
            options[at] = "Keep " + ImportedTerms.shortName(properties.get(at));
        }
        options[properties.size()] = "Cancel";
        int chosen = JOptionPane.showOptionDialog(dialog,
                keepOneQuestion(two.count(), two.describe()), "Keep one definition",
                JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, options,
                options[properties.size()]);
        if (chosen < 0 || chosen >= properties.size()) {
            return;
        }
        String original = read(yaml);
        String text = original;
        List<String> said = new ArrayList<String>();
        for (String property : properties) {
            if (property.equals(properties.get(chosen))) {
                continue;
            }
            for (String name : two.getFrom().get(property)) {
                try {
                    ImportedTerms.KeepOne kept = ImportedTerms.keepingOne(text, name, property);
                    if (kept.getConfig() != null) {
                        text = kept.getConfig();
                    }
                    said.add(kept.getSaid());
                } catch (RuntimeException unreadable) {
                    said.add(name + ": the configuration could not be changed - "
                            + unreadable.getMessage());
                }
            }
        }
        if (!text.equals(original)) {
            try {
                de.fizkarlsruhe.ise.ontoboard.odk.OdkBuildSettings.writeIfUnchanged(yaml,
                        original, text);
                said.add(0, "Written to " + yaml.getName() + ".");
            } catch (IOException | RuntimeException failed) {
                said.add(0, "Nothing was written to " + yaml.getName() + ": "
                        + failed.getMessage());
            }
        }
        JOptionPane.showMessageDialog(dialog, keepOneDone(said), "Keep one definition",
                JOptionPane.INFORMATION_MESSAGE);
    }

    /** The first sentence of every Keep one definition message. */
    private static String twoDefinitionsFound(int count, String described) {
        return "<b>" + count + (count == 1 ? " class gets" : " classes get")
                + " two definitions in the release</b>, which merges the imports: "
                + escape(described) + ".";
    }

    /**
     * Where a Keep one definition message wraps. A probe of pizza-bfo found its question one line
     * 2,468 px wide on a 1,280 px screen, Keep skos:definition cut and Cancel off the screen: an
     * HTML message without a width is as wide as its longest line.
     */
    private static final int MESSAGE_WIDTH = 460;

    /** {@code html} as a message that wraps at {@link #MESSAGE_WIDTH}. */
    private static String message(String html) {
        return "<html><body style='width:" + MESSAGE_WIDTH + "px'>" + html + "</body></html>";
    }

    /** Keep one definition's question: which definition stays. */
    static String keepOneQuestion(int count, String described) {
        return message(twoDefinitionsFound(count, described) + "<br>Which should stay? The "
                + "other is taken out of each import that gives it, where ODK's filter of the "
                + "import can do it.");
    }

    /** Keep one definition in a project without an ODK configuration: nothing to change. */
    static String keepOneWithoutOdk(int count, String described) {
        return message(twoDefinitionsFound(count, described) + "<br>This project has no ODK"
                + " configuration, so there is no ODK filter to take one out: OntoBoard's"
                + " modules keep every annotation of their source.");
    }

    /** What Keep one definition did, a line each. */
    static String keepOneDone(List<String> said) {
        StringBuilder lines = new StringBuilder();
        for (String line : said) {
            lines.append(escape(line)).append("<br>");
        }
        return message(lines.toString());
    }

    /** Find terms, on this import's source, adding what is chosen to this import. */
    private void addTerms() {
        final ImportedTerms.Source source = selected();
        if (source == null || !source.isEditable()) {
            return;
        }
        FindTermsAction.openToAddTo(getOWLEditorKit(), source.getFrom(), source.getName(),
                (labels, upstream, sourceText) -> {
                    String before = read(source.getModule().getTermsFile());
                    String after = ImportedTerms.withTerms(before, labels);
                    int added = de.fizkarlsruhe.ise.ontoboard.odk.TermFile.termsIn(after).size()
                            - de.fizkarlsruhe.ise.ontoboard.odk.TermFile.termsIn(before).size();
                    if (added == 0) {
                        status.setText("Those terms are in " + source.getName() + " already.");
                        return;
                    }
                    change(source, before, after, upstream, "Added " + added
                            + (added == 1 ? " term to " : " terms to ") + source.getName() + ".");
                });
    }

    private void removeSelected() {
        ImportedTerms.Source source = selected();
        if (source == null || !source.isEditable()) {
            return;
        }
        Set<IRI> out = new LinkedHashSet<IRI>();
        List<String> kept = new ArrayList<String>();
        List<String> used = new ArrayList<String>();
        for (ImportedTerms.Term term : selectedTerms()) {
            if (term.isRemovable()) {
                out.add(term.getIri());
                if (term.getUsedByYou() > 0) {
                    used.add(term.getLabel() + " (" + term.getUsedByYou()
                            + (term.getUsedByYou() == 1 ? " axiom)" : " axioms)"));
                }
            } else {
                kept.add(term.getLabel() + (term.getNeededBy().isEmpty() ? ""
                        : " - needed by " + String.join(", ", term.getNeededBy())));
            }
        }
        if (out.isEmpty()) {
            JOptionPane.showMessageDialog(dialog, "These are in " + source.getName()
                    + " only because chosen terms need them, so they go when those are taken "
                    + "out:\n\n  " + String.join("\n  ", kept), "Brought along",
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        StringBuilder message = new StringBuilder("Take " + out.size()
                + (out.size() == 1 ? " term" : " terms") + " out of " + source.getName()
                + "? The import is rebuilt without " + (out.size() == 1 ? "it" : "them")
                + " straight away.");
        if (!used.isEmpty()) {
            message.append("\n\nYour own axioms use:\n  ").append(String.join("\n  ", used))
                    .append("\nThose axioms stay. Unless something else brings the term in, it "
                            + "will have no label or parents in your ontology.");
        }
        if (!kept.isEmpty()) {
            message.append("\n\nNot taken out, because chosen terms need them:\n  ")
                    .append(String.join("\n  ", kept));
        }
        if (JOptionPane.showConfirmDialog(dialog, message.toString(), "Take terms out",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE)
                != JOptionPane.OK_OPTION) {
            return;
        }
        String before = read(source.getModule().getTermsFile());
        String after = ImportedTerms.withoutTerms(before, out, ImportedTerms.prefixesOf(active()));
        if (de.fizkarlsruhe.ise.ontoboard.odk.TermFile.termsIn(after).isEmpty()) {
            JOptionPane.showMessageDialog(dialog, "That would leave " + source.getName()
                    + " with no terms at all. To stop importing it, remove the import "
                    + "(Active ontology tab > Imported ontologies) and delete its files under "
                    + ImportModules.IMPORTS_DIRECTORY + ".", "Nothing would be left",
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        change(source, before, after, null, "Took " + out.size()
                + (out.size() == 1 ? " term" : " terms") + " out of " + source.getName() + ".");
    }

    private void rebuildSelected() {
        ImportedTerms.Source source = selected();
        if (source == null || !source.isEditable()) {
            return;
        }
        String list = read(source.getModule().getTermsFile());
        change(source, list, list, null, "Rebuilt " + source.getName() + " from "
                + source.getFrom() + ".");
    }

    /**
     * Writes the new term list, cuts the module again and makes the open copy match it - off the
     * event thread for the download and the extraction, on it for the change to the model.
     */
    private void change(final ImportedTerms.Source source, final String listBefore,
            final String listAfter, final OWLOntology alreadyLoaded, final String said) {
        final File list = source.getModule().getTermsFile();
        final File moduleFile = source.getModule().getModuleFile();
        final WebOntology.Attempt attempt = new WebOntology.Attempt();
        final List<String> notes = new java.util.concurrent.CopyOnWriteArrayList<String>();
        working = attempt;
        stop.setVisible(true);
        enableButtons();
        status.setText("Rebuilding " + source.getName() + "...");
        new SwingWorker<TermExtract.Result, String>() {
            @Override
            protected TermExtract.Result doInBackground() throws Exception {
                if (!listAfter.equals(listBefore)) {
                    writeIfUnchanged(list, listBefore, listAfter);
                }
                List<IRI> wanted = ImportModules.readTerms(list);
                OWLOntology upstream = alreadyLoaded != null ? alreadyLoaded
                        : ModuleRebuild.upstream(projectRoot, source.getFrom(), attempt,
                                what -> publish(what), notes);
                IRI moduleIri = source.getOntology() != null
                        && source.getOntology().getOntologyID().getOntologyIRI().isPresent()
                        ? source.getOntology().getOntologyID().getOntologyIRI().get()
                        : ModuleRebuild.declaredIriOf(moduleFile);
                if (moduleIri == null) {
                    // Called what its file is: pmdco, not the source's own short name, co
                    // (1.135.2 review).
                    OWLOntology yours = active();
                    moduleIri = TermExtract.moduleIriIn(
                            yours.getOntologyID().getOntologyIRI().isPresent()
                                    ? yours.getOntologyID().getOntologyIRI().get() : null,
                            upstream, source.getName());
                }
                publish("Cutting " + wanted.size() + " terms out of " + source.getFrom() + "...");
                return ModuleRebuild.extract(upstream, wanted, source.getMethod(), moduleIri,
                        Provenance.today());
            }

            @Override
            protected void process(List<String> steps) {
                status.setText(steps.get(steps.size() - 1));
            }

            @Override
            protected void done() {
                working = null;
                stop.setVisible(false);
                TermExtract.Result rebuilt;
                try {
                    rebuilt = get();
                } catch (Exception failed) {
                    Throwable cause = failed.getCause() != null ? failed.getCause() : failed;
                    status.setText("<html>Nothing was rebuilt: " + escape(cause.getMessage())
                            + (listAfter.equals(listBefore) ? ""
                                    : " The term list was saved; Rebuild from the source tries "
                                            + "again.") + "</html>");
                    refresh(source.getName());
                    return;
                }
                String outcome;
                try {
                    outcome = install(rebuilt.getModule(), moduleFile);
                } catch (Exception cannotSave) {
                    status.setText("<html>The module was rebuilt but could not be saved: "
                            + escape(cannotSave.getMessage()) + "</html>");
                    refresh(source.getName());
                    return;
                }
                List<String> told = new ArrayList<String>();
                told.add(said + " " + outcome);
                for (IRI missing : rebuilt.getMissing()) {
                    told.add(missing + " is not in " + source.getFrom() + " any more.");
                }
                told.addAll(notes);
                status.setText("<html>" + escape(String.join(" ", told)) + "</html>");
                refresh(source.getName());
            }
        }.execute();
    }

    /**
     * Puts a rebuilt module in place: into the copy Prot&eacute;g&eacute; has open, through the
     * model manager so the hierarchy shows it at once, and saved; or straight to its file when it
     * is not open.
     */
    private String install(OWLOntology rebuilt, File moduleFile) throws Exception {
        OWLOntology open = ModuleRebuild.openFrom(active(), moduleFile);
        if (open == null) {
            rebuilt.getOWLOntologyManager().saveOntology(rebuilt, IRI.create(moduleFile.toURI()));
            return "Saved " + moduleFile.getName() + ".";
        }
        List<OWLOntologyChange> changes = ModuleRebuild.changesToMatch(open, rebuilt);
        if (changes.isEmpty()) {
            return "The module was already up to date.";
        }
        getOWLModelManager().applyChanges(changes);
        getOWLModelManager().save(open);
        return "The module now has " + ImportedTerms.termsOf(open).size()
                + " terms, and is saved.";
    }

    private void showInProtege() {
        List<ImportedTerms.Term> picked = selectedTerms();
        if (picked.size() != 1) {
            return;
        }
        for (OWLEntity entity : active().getEntitiesInSignature(picked.get(0).getIri(),
                Imports.INCLUDED)) {
            getOWLWorkspace().getOWLSelectionModel().setSelectedEntity(entity);
            status.setText("Selected " + picked.get(0).getLabel() + " in Protege.");
            return;
        }
        status.setText(picked.get(0).getLabel() + " is not in your ontology's imports yet - "
                + "rebuild the import to bring it in.");
    }

    /**
     * Writes a term list, refusing when it changed since it was read here - a text editor, a git
     * pull - so that change is not overwritten with text built from the older one.
     */
    private static void writeIfUnchanged(File file, String expected, String updated)
            throws IOException {
        String now = file.isFile() ? new String(Files.readAllBytes(file.toPath()),
                StandardCharsets.UTF_8) : "";
        if (!now.equals(expected)) {
            throw new RobotException(file.getName() + " changed while this was open - in a text "
                    + "editor, or by a git pull - so it was left as it is. Close this window and "
                    + "open it again to see the new list.");
        }
        File temporary = File.createTempFile(file.getName(), ".tmp",
                file.getAbsoluteFile().getParentFile());
        Files.write(temporary.toPath(), updated.getBytes(StandardCharsets.UTF_8));
        try {
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (java.nio.file.AtomicMoveNotSupportedException notAtomic) {
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            if (temporary.exists() && !temporary.delete()) {
                temporary.deleteOnExit();
            }
        }
    }

    private static String read(File file) {
        try {
            return file != null && file.isFile() ? new String(Files.readAllBytes(file.toPath()),
                    StandardCharsets.UTF_8) : "";
        } catch (IOException unreadable) {
            throw new RobotException("Could not read " + file + ": " + unreadable.getMessage(),
                    unreadable);
        }
    }

    private static String escape(String text) {
        return text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    /**
     * The last column's heading (I2, 1.156.0). "Used by you" did not say what it counted, and a 0
     * read as a term nobody needs.
     */
    static final String USED_COLUMN = "Used in your axioms";

    /** The last column's place in the table's model. */
    static final int USED = 5;

    /** What the last column's heading says when hovered. */
    /**
     * The table's columns, each as wide as it needs to be read. The last is never narrower than
     * its heading: at 80 px "Used in your axioms" read "Used in y..." on Linux and "Used in yo..."
     * on Windows at the dialog's opening size, the very words I2 gave it (the release's hand
     * check).
     */
    static void sizeColumns(JTable table) {
        table.getColumnModel().getColumn(0).setPreferredWidth(260);
        table.getColumnModel().getColumn(1).setPreferredWidth(110);
        table.getColumnModel().getColumn(2).setPreferredWidth(170);
        table.getColumnModel().getColumn(3).setPreferredWidth(170);
        table.getColumnModel().getColumn(4).setPreferredWidth(200);
        java.awt.FontMetrics metrics =
                table.getTableHeader().getFontMetrics(table.getTableHeader().getFont());
        int heading = metrics.stringWidth(USED_COLUMN) + 16;
        table.getColumnModel().getColumn(USED).setMinWidth(heading);
        table.getColumnModel().getColumn(USED).setPreferredWidth(heading);
    }

    static String usedColumnTip() {
        return "How many axioms of your own ontology mention the term, declarations aside. "
                + "Double-click a number to see them.";
    }

    /** What a cell of the last column says when hovered: a 0 explained, the others counted. */
    static String usedCellTip(int count) {
        if (count == 0) {
            return "None of your axioms mention it, declarations aside: it was brought along, or "
                    + "chosen and not used yet.";
        }
        return de.fizkarlsruhe.ise.ontoboard.Counted.of(count, "of your axioms mentions it",
                "of your axioms mention it") + ", declarations aside. Double-click to see "
                + (count == 1 ? "it." : "them.");
    }

    /** The axioms the last column counts for this term, as {@link ImportedTerms} counts them. */
    static List<org.semanticweb.owlapi.model.OWLAxiom> axiomsUsing(OWLOntology ontology,
            IRI term) {
        return ImportedTerms.axiomsUsing(ontology, term);
    }

    /**
     * The axioms the last column counted for a term, as Protégé writes them (I2): a double-click
     * on the number.
     */
    private void showAxiomsUsing(ImportedTerms.Term term) {
        OWLOntology open = getOWLModelManager().getActiveOntology();
        List<org.semanticweb.owlapi.model.OWLAxiom> using = axiomsUsing(open, term.getIri());
        if (using.isEmpty()) {
            JOptionPane.showMessageDialog(dialog, usedCellTip(0),
                    term.getLabel(), JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        List<String> written = new ArrayList<String>();
        for (org.semanticweb.owlapi.model.OWLAxiom axiom : using) {
            written.add(getOWLModelManager().getRendering(axiom));
        }
        java.util.Collections.sort(written, String.CASE_INSENSITIVE_ORDER);
        javax.swing.JList<String> list = new javax.swing.JList<String>(
                written.toArray(new String[0]));
        list.setVisibleRowCount(Math.min(14, written.size()));
        JScrollPane scroll = new JScrollPane(list);
        scroll.setPreferredSize(new Dimension(Math.min(640,
                Math.max(360, list.getPreferredSize().width + 24)),
                Math.min(360, list.getPreferredSize().height + 8)));
        JOptionPane.showMessageDialog(dialog, scroll, term.getLabel() + ": "
                + de.fizkarlsruhe.ise.ontoboard.Counted.of(using.size(), "of your axioms",
                        "of your axioms"), JOptionPane.PLAIN_MESSAGE);
    }

    /** One import's terms: label, kind, short name, how it came in and how much you use it. */
    static final class TermsModel extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private final String[] columns = {"Label", "Kind", "Term", "How it came in",
            "Also in", USED_COLUMN};
        private List<ImportedTerms.Term> rows = new ArrayList<ImportedTerms.Term>();

        void show(List<ImportedTerms.Term> shown) {
            rows = new ArrayList<ImportedTerms.Term>(shown);
            fireTableDataChanged();
        }

        ImportedTerms.Term at(int row) {
            return rows.get(row);
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return columns[column];
        }

        @Override
        public Class<?> getColumnClass(int column) {
            return column == 5 ? Integer.class : String.class;
        }

        @Override
        public Object getValueAt(int row, int column) {
            ImportedTerms.Term term = rows.get(row);
            switch (column) {
                case 0:
                    return term.getLabel();
                case 1:
                    return term.getKind();
                case 2:
                    return shortForm(term.getIri());
                case 3:
                    return term.getHow().getWords() + (term.getNeededBy().isEmpty() ? ""
                            : " (for " + String.join(", ", term.getNeededBy()) + ")");
                case 4:
                    return term.describeAlsoIn();
                default:
                    return term.getUsedByYou();
            }
        }

        private static String shortForm(IRI iri) {
            String text = iri.toString();
            int cut = Math.max(text.lastIndexOf('#'), text.lastIndexOf('/'));
            return cut >= 0 && cut < text.length() - 1 ? text.substring(cut + 1) : text;
        }
    }

    /** Opens Imported terms from elsewhere - the board, the guide - on the open ontology. */
    public static void open(org.protege.editor.owl.OWLEditorKit kit) {
        ImportedTermsAction action = new ImportedTermsAction();
        action.setEditorKit(kit);
        action.actionPerformed(null);
    }
}
