package de.fizkarlsruhe.ise.ontoboard.proc;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * What a program of Cygwin's family started, as the family's own table has it (1.160.0, S3 on
 * Windows).
 *
 * <p>Git for Windows' {@code sh} is of that family - it is MSYS2's, which is Cygwin's - and it
 * is the shell OntoBoard tells a Windows machine to install. Such a program starts another
 * through a process of its own that ends as soon as the other runs. Windows then knows no
 * living parent for it, and what Java reads as a process's descendants, which are Windows'
 * parent links, does not hold it: seen in Protégé on 2026-12-22, a script's {@code sleep}
 * running on after a Stop that said it had ended the programs the script started.
 *
 * <p>The family keeps a table of its own - each program's id there, its parent's, its group's
 * and its Windows id - and the {@code ps.exe} beside the program prints it. This reads that
 * table. No Windows process is looked at or ended here: {@link ProcessTree} does that, and
 * looks at each program the table names before it takes it.
 */
final class CygwinProcesses {

    /** The runtime every program of the family loads, by which one is known. */
    private static final String[] RUNTIMES = {"msys-2.0.dll", "cygwin1.dll", "msys-1.0.dll"};

    /** How long {@code ps} gets, in seconds. */
    static final int PATIENCE = 5;

    /**
     * What {@code ps} prints in place of the path of a program that has ended and that its
     * parent has not collected yet. Its row still holds the Windows id the program had.
     */
    private static final String ENDED = "<defunct>";

    private CygwinProcesses() {
    }

    /** A program in the table. */
    static final class Row {
        private final long id;
        private final long parent;
        private final long group;
        private final long windowsId;

        Row(long id, long parent, long group, long windowsId) {
            this.id = id;
            this.parent = parent;
            this.group = group;
            this.windowsId = windowsId;
        }

        /** Its id in the family's table: not Windows'. */
        long id() {
            return id;
        }

        /** The table's id of the program that started it; 1 once that one has ended. */
        long parent() {
            return parent;
        }

        /** The table's id of the program that leads its group: a shell's, for what it runs. */
        long group() {
            return group;
        }

        /** The Windows process it is now. */
        long windowsId() {
            return windowsId;
        }
    }

    /** Asks a {@code ps.exe} for its table. Replaced in tests. */
    interface Asker {
        /** The lines it printed; null where it could not be asked, or did not finish. */
        List<String> ask(File ps);
    }

    /**
     * The folder of a program of the family - the one its runtime is in; null for any other
     * program, and for one whose path is not known.
     */
    static File familyFolderOf(String program) {
        if (program == null || program.trim().isEmpty()) {
            return null;
        }
        File folder = new File(program).getParentFile();
        if (folder == null) {
            return null;
        }
        for (String runtime : RUNTIMES) {
            if (new File(folder, runtime).isFile()) {
                return folder;
            }
        }
        return null;
    }

    /**
     * The table as {@code ps -e} printed it: {@code PID PPID PGID WINPID} first in each row,
     * after the letter a stopped or waiting program has before them. Null where the lines are
     * not that table - another program's words, or none.
     *
     * <p>The row of a program that has ended is left out: there is nothing of it to stop, and
     * the Windows id in it may be another program's by now.
     */
    static List<Row> parse(List<String> lines) {
        if (lines == null) {
            return null;
        }
        List<Row> rows = null;
        for (String line : lines) {
            String[] words = line.trim().split("\\s+");
            if (rows == null) {
                if (line.trim().isEmpty()) {
                    continue;
                }
                if (words.length < 4 || !"PID".equals(words[0]) || !"PPID".equals(words[1])
                        || !"PGID".equals(words[2]) || !"WINPID".equals(words[3])) {
                    return null;
                }
                rows = new ArrayList<Row>();
                continue;
            }
            int first = words[0].matches("[A-Za-z]") ? 1 : 0;
            if (words.length < first + 4 || ENDED.equals(words[words.length - 1])) {
                continue;
            }
            try {
                rows.add(new Row(Long.parseLong(words[first]), Long.parseLong(words[first + 1]),
                        Long.parseLong(words[first + 2]), Long.parseLong(words[first + 3])));
            } catch (NumberFormatException noRow) {
                // Not a row: left out.
            }
        }
        return rows;
    }

    /**
     * The programs that those of {@code ours} started: a generation, not theirs in turn - the
     * caller looks at each before it holds it to be ours, and asks again.
     *
     * <p>A program is one of them by its parent, or by its group where one of ours leads that
     * group: a program whose parent has ended is given parent 1, and keeps the group of the
     * shell that ran it. A group is followed from its leader alone - one of ours that sits in
     * another's group does not make that group ours.
     *
     * @param ours the Windows ids of the processes already held to be ours
     */
    static List<Row> startedBy(List<Row> table, Set<Long> ours) {
        List<Row> found = new ArrayList<Row>();
        if (table == null || ours == null) {
            return found;
        }
        Set<Long> ourIds = new HashSet<Long>();
        Set<Long> ourGroups = new HashSet<Long>();
        for (Row row : table) {
            if (ours.contains(row.windowsId)) {
                ourIds.add(row.id);
                if (row.group == row.id) {
                    ourGroups.add(row.id);
                }
            }
        }
        for (Row row : table) {
            if (!ours.contains(row.windowsId)
                    && (ourIds.contains(row.parent) || ourGroups.contains(row.group))) {
                found.add(row);
            }
        }
        return found;
    }

    /**
     * {@code ps -e}, waited for at most {@link #PATIENCE} seconds, and read while it runs: a
     * machine's table can be longer than a pipe holds. Null where it cannot be started, does
     * not finish, or ends in a failure.
     */
    static List<String> ask(File ps) {
        final List<String> lines = Collections.synchronizedList(new ArrayList<String>());
        final boolean[] cut = {false};
        Process process = null;
        try {
            ProcessBuilder builder = new ProcessBuilder(ps.getAbsolutePath(), "-e");
            builder.redirectErrorStream(true);
            process = builder.start();
            process.getOutputStream().close();
            final Process asked = process;
            Thread reader = new Thread(() -> {
                try (BufferedReader from = new BufferedReader(new InputStreamReader(
                        asked.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = from.readLine()) != null) {
                        lines.add(line);
                    }
                } catch (IOException ended) {
                    // Ended under the read: what was read by then is not the whole table.
                    synchronized (lines) {
                        cut[0] = true;
                    }
                }
            }, "ontoboard-process-table");
            reader.setDaemon(true);
            reader.start();
            if (!process.waitFor(PATIENCE, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return null;
            }
            reader.join(2000);
            if (reader.isAlive() || process.exitValue() != 0) {
                return null;
            }
            synchronized (lines) {
                if (cut[0]) {
                    return null;
                }
            }
            synchronized (lines) {
                return new ArrayList<String>(lines);
            }
        } catch (IOException cannotRun) {
            return null;
        } catch (InterruptedException interrupted) {
            if (process != null) {
                process.destroyForcibly();
            }
            Thread.currentThread().interrupt();
            return null;
        }
    }
}
