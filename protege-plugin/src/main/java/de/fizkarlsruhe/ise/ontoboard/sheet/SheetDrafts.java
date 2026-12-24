package de.fizkarlsruhe.ise.ontoboard.sheet;

import de.fizkarlsruhe.ise.ontoboard.robot.TemplateSheet;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;

/**
 * Drafts of unsaved sheets, kept outside the project (1.160.0, F3).
 *
 * <p>Protégé asks about unsaved ontologies when it quits and gives a plug-in no say in it, so an
 * edit in the Sheets tab that had not been saved was simply lost at Exit - or at a crash, or when
 * the process was killed. The sheet editor now keeps a draft of every unsaved sheet here, a
 * little after each edit and once more when its view is disposed, and offers the draft back the
 * next time the same folder is opened.
 *
 * <p>The sheet's own file is never written by any of this: closing a view is not consent to save.
 * The store is one folder per sheets folder, named by a hash of the folder's path. In it,
 * {@code folder.txt} names the folder; each sheet's rows are a file named by their own hash, so
 * nothing is ever renamed or overwritten in place; and {@code draft.properties}, written last,
 * says which of those files make up the draft and what each sheet's file held when it was read.
 */
public final class SheetDrafts {

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final String FOLDER_FILE = "folder.txt";
    private static final String PROPERTIES = "draft.properties";

    private final File store;

    /** Drafts kept under {@code store}, which is made when the first draft is kept. */
    public SheetDrafts(File store) {
        this.store = store;
    }

    /** The store every Protégé of this account shares: {@code ~/.ontoboard/sheet-drafts}. */
    public static SheetDrafts inUserHome() {
        return new SheetDrafts(new File(new File(System.getProperty("user.home", "."),
                ".ontoboard"), "sheet-drafts"));
    }

    /**
     * Keeps every unsaved sheet of a book opened from {@code folder}; with nothing unsaved, the
     * folder's draft is removed.
     *
     * @throws IOException when the store cannot be written; nothing in the folder is touched
     */
    public void keep(File folder, SheetBook book) throws IOException {
        List<SheetBook.Sheet> unsaved = new ArrayList<SheetBook.Sheet>();
        for (SheetBook.Sheet sheet : book.getSheets()) {
            // A sheet never on disk has no file to come back to; the editor writes new sheets
            // at once, so there is none in practice.
            if (sheet.isUnsaved() && sheet.getFile() != null && !asItsFileIs(book, sheet)) {
                unsaved.add(sheet);
            }
        }
        if (unsaved.isEmpty()) {
            discard(folder);
            return;
        }
        File place = placeOf(folder);
        if (!place.isDirectory() && !place.mkdirs() && !place.isDirectory()) {
            throw new IOException("cannot make " + place);
        }
        Properties properties = new Properties();
        properties.setProperty("savedAt", Long.toString(System.currentTimeMillis()));
        properties.setProperty("sheets", Integer.toString(unsaved.size()));
        Set<String> kept = new HashSet<String>();
        kept.add(FOLDER_FILE);
        kept.add(PROPERTIES);
        int at = 0;
        for (SheetBook.Sheet sheet : unsaved) {
            byte[] rows = book.render(sheet.getName()).getBytes(UTF8);
            String hash = SheetBook.hashOf(rows);
            String fileName = sheet.getFile().getName();
            String draftName = stem(fileName) + "-" + hash.substring(0, 12) + extension(fileName);
            File draft = new File(place, draftName);
            if (!draft.isFile() || !hash.equals(SheetBook.hashOf(draft))) {
                Files.write(draft.toPath(), rows);
            }
            kept.add(draftName);
            String key = "sheet." + at + ".";
            properties.setProperty(key + "name", sheet.getName());
            properties.setProperty(key + "file", fileName);
            properties.setProperty(key + "draft", draftName);
            properties.setProperty(key + "hash", hash);
            String base = book.baseHashOf(sheet.getName());
            if (base != null) {
                properties.setProperty(key + "base", base);
            }
            at++;
        }
        Files.write(new File(place, FOLDER_FILE).toPath(), pathOf(folder).getBytes(UTF8));
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        properties.store(text, "OntoBoard: sheets not saved");
        Files.write(new File(place, PROPERTIES).toPath(), text.toByteArray());
        File[] there = place.listFiles();
        if (there != null) {
            for (File each : there) {
                if (!kept.contains(each.getName())) {
                    Files.deleteIfExists(each.toPath());
                }
            }
        }
    }

    /**
     * Whether a sheet's words are its file's as the book last read or wrote it (Task 44, 1.160.0):
     * Undo can take a sheet back there and leave it marked unsaved, with nothing to keep.
     */
    private static boolean asItsFileIs(SheetBook book, SheetBook.Sheet sheet) {
        String base = book.baseHashOf(sheet.getName());
        return base != null
                && base.equals(SheetBook.hashOf(book.render(sheet.getName()).getBytes(UTF8)));
    }

    /** The draft kept for {@code folder}, or null when there is none to offer. */
    public Draft draftFor(File folder) {
        File place = placeOf(folder);
        File propertiesFile = new File(place, PROPERTIES);
        if (!propertiesFile.isFile()) {
            return null;
        }
        try {
            String named = new String(Files.readAllBytes(new File(place, FOLDER_FILE).toPath()),
                    UTF8);
            if (!named.equals(pathOf(folder))) {
                return null;
            }
            Properties properties = new Properties();
            properties.load(new ByteArrayInputStream(Files.readAllBytes(propertiesFile.toPath())));
            long savedAt = Long.parseLong(properties.getProperty("savedAt", "0"));
            int count = Integer.parseInt(properties.getProperty("sheets", "0"));
            List<Entry> entries = new ArrayList<Entry>();
            for (int at = 0; at < count; at++) {
                String key = "sheet." + at + ".";
                String name = properties.getProperty(key + "name");
                String fileName = properties.getProperty(key + "file");
                String draftName = properties.getProperty(key + "draft");
                String hash = properties.getProperty(key + "hash");
                if (name == null || fileName == null || draftName == null || hash == null) {
                    continue;
                }
                File draft = new File(place, draftName);
                // A draft file that is not what was written - cut short by a crash, say - is
                // not offered: putting half a sheet back would be worse than nothing.
                if (!hash.equals(SheetBook.hashOf(draft))) {
                    continue;
                }
                entries.add(new Entry(name, new File(folder, fileName), draft,
                        properties.getProperty(key + "base")));
            }
            return entries.isEmpty() ? null : new Draft(savedAt, entries);
        } catch (IOException | RuntimeException unreadable) {
            return null;
        }
    }

    /**
     * Puts a draft's rows back into a book opened from its folder, each sheet as one change that
     * Undo takes back. A sheet whose file is gone, or that the book does not have, is left out.
     *
     * @return the sheets put back, in the draft's order
     */
    public List<String> restore(Draft draft, SheetBook book) {
        List<String> restored = new ArrayList<String>();
        if (draft == null) {
            return restored;
        }
        String when = draft.when();
        for (Entry entry : draft.entries) {
            if (!entry.file.isFile() || book.get(entry.name) == null) {
                continue;
            }
            List<List<String>> rows = TemplateSheet.read(entry.draft);
            book.restore(entry.name, rows, "restoring " + entry.name + " as it was on " + when);
            restored.add(entry.name);
        }
        return restored;
    }

    /** Removes the draft kept for {@code folder}, if any. */
    public void discard(File folder) {
        File place = placeOf(folder);
        File[] there = place.listFiles();
        if (there != null) {
            for (File each : there) {
                each.delete();
            }
        }
        place.delete();
    }

    /** One folder per sheets folder, named by the first 16 hex digits of its path's hash. */
    private File placeOf(File folder) {
        return new File(store, SheetBook.hashOf(pathOf(folder).getBytes(UTF8)).substring(0, 16));
    }

    private static String pathOf(File folder) {
        try {
            return folder.getCanonicalPath();
        } catch (IOException notResolvable) {
            return folder.getAbsolutePath();
        }
    }

    private static String stem(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    private static String extension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(dot) : "";
    }

    private static final class Entry {
        private final String name;
        private final File file;
        private final File draft;
        private final String base;

        Entry(String name, File file, File draft, String base) {
            this.name = name;
            this.file = file;
            this.draft = draft;
            this.base = base;
        }
    }

    /** A draft as it is offered: which sheets, when, and what changed on disk since. */
    public static final class Draft {
        private final long savedAt;
        private final List<Entry> entries;

        Draft(long savedAt, List<Entry> entries) {
            this.savedAt = savedAt;
            this.entries = entries;
        }

        /** When the draft was last kept, in milliseconds since 1970. */
        public long getSavedAt() {
            return savedAt;
        }

        /** Every sheet the draft holds, in sheet order. */
        public List<String> getSheets() {
            List<String> names = new ArrayList<String>();
            for (Entry entry : entries) {
                names.add(entry.name);
            }
            return Collections.unmodifiableList(names);
        }

        /** The sheets whose file now holds something other than it did when it was read. */
        public List<String> getChangedSince() {
            List<String> names = new ArrayList<String>();
            for (Entry entry : entries) {
                if (entry.file.isFile() && entry.base != null
                        && !entry.base.equals(SheetBook.hashOf(entry.file))) {
                    names.add(entry.name);
                }
            }
            return Collections.unmodifiableList(names);
        }

        /** The sheets whose file is no longer in the folder. */
        public List<String> getGone() {
            List<String> names = new ArrayList<String>();
            for (Entry entry : entries) {
                if (!entry.file.isFile()) {
                    names.add(entry.name);
                }
            }
            return Collections.unmodifiableList(names);
        }

        /** What the offer says: the sheets, the date, and any file changed or gone since. */
        public String describe() {
            StringBuilder text = new StringBuilder();
            text.append("Changes to ").append(list(getSheets())).append(" were not saved when ")
                    .append(getSheets().size() == 1 ? "it was" : "they were")
                    .append(" last open (").append(when()).append(").");
            List<String> changed = getChangedSince();
            if (!changed.isEmpty()) {
                text.append(' ').append(list(changed)).append(changed.size() == 1 ? " has" : " have")
                        .append(" changed on disk since: putting the changes back puts the rows "
                                + "as they were kept over what is there now.");
            }
            List<String> gone = getGone();
            if (!gone.isEmpty()) {
                text.append(' ').append(list(gone)).append(gone.size() == 1 ? " is" : " are")
                        .append(" no longer in the folder, so its changes cannot be put back.");
            }
            return text.toString();
        }

        String when() {
            return new SimpleDateFormat("d MMM yyyy, HH:mm", Locale.ENGLISH)
                    .format(new Date(savedAt));
        }

        private static String list(List<String> names) {
            if (names.size() == 1) {
                return names.get(0);
            }
            StringBuilder text = new StringBuilder();
            for (int at = 0; at < names.size(); at++) {
                if (at > 0) {
                    text.append(at == names.size() - 1 ? " and " : ", ");
                }
                text.append(names.get(at));
            }
            return text.toString();
        }
    }
}
