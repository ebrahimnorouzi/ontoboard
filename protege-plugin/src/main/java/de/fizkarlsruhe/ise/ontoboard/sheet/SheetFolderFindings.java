package de.fizkarlsruhe.ise.ontoboard.sheet;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * The findings the sheet editor's check marks in a project's sheets, read from their files
 * (1.160.0, F3), for What next? before the Sheets tab has been shown: until then no editor holds
 * the sheets, and the next step said they had none.
 *
 * <p>Read as the editor reads them: the folder {@link TemplateDiscovery} chooses, every sheet in
 * it checked against the open ontology, the sheets without findings left out. Reading checks
 * every row, so it is done off the event thread.
 */
public final class SheetFolderFindings {

    private final Map<String, Integer> bySheet;
    private final List<String> unreadable;

    private SheetFolderFindings(Map<String, Integer> bySheet, List<String> unreadable) {
        this.bySheet = Collections.unmodifiableMap(bySheet);
        this.unreadable = Collections.unmodifiableList(unreadable);
    }

    /**
     * The folder the Sheets tab opens for this edit file: the first place holding a sheet.
     *
     * @return null for no edit file, or when no place holds a sheet
     */
    public static File folderOf(File editFile) {
        if (editFile == null) {
            return null;
        }
        TemplateDiscovery.Candidate chosen = TemplateDiscovery.of(editFile).getChosen();
        return chosen == null ? null : chosen.getFolder();
    }

    /** The folder's sheets, each checked against {@code ontologyOrNull} as the editor checks it. */
    public static SheetFolderFindings read(File folder, OWLOntology ontologyOrNull) {
        SheetBook book = SheetBook.open(folder).against(ontologyOrNull, "the open ontology");
        Map<String, Integer> found = new LinkedHashMap<String, Integer>();
        for (SheetBook.Sheet sheet : book.getSheets()) {
            int count = book.audit(sheet.getName()).size();
            if (count > 0) {
                found.put(sheet.getName(), count);
            }
        }
        List<String> unread = new ArrayList<String>();
        for (SheetBook.Unreadable file : book.getUnreadable()) {
            unread.add(file.getName() + " (" + file.getReason() + ")");
        }
        return new SheetFolderFindings(found, unread);
    }

    /** How many findings in each sheet that has any, in the editor's order. */
    public Map<String, Integer> getBySheet() {
        return bySheet;
    }

    /** The sheet files that could not be read, each with why: their findings are not known. */
    public List<String> getUnreadable() {
        return unreadable;
    }
}
