package de.fizkarlsruhe.ise.ontoboard.odk;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;

/**
 * The settings in {@code <id>-odk.yaml} that change how OntoBoard behaves.
 *
 * <p>Reading and writing the configuration is not the same as honouring it, and until now
 * OntoBoard did the first two and not the third: the file was shown, edited and preserved
 * faithfully while five scalars drove anything at all, and those only through the regenerator,
 * which refuses a real ODK repository before reading them. Everything else was text the plugin
 * carried around.
 *
 * <p><b>The one that was actively wrong.</b> A build ran with a hardcoded
 * {@code ROBOT_JAVA_ARGS=-Xmx8G}, passed to the container with {@code -e}, which wins over
 * anything in the environment. So a project declaring {@code robot_java_args: "-Xmx16G"} got 8G
 * and no indication, and the advice this plugin printed when ROBOT ran out of memory - "give it
 * more with ROBOT_JAVA_ARGS" - could not work, because the plugin overrode exactly the variable
 * it was telling the user to set.
 *
 * <p>These settings have to be readable from any project, so every one of them is optional and
 * a missing or unreadable file yields the documented default rather than an error: a build
 * must not fail because a configuration key is absent. (The reader OntoBoard's older layout
 * had for its own five keys threw on a repository it did not know - which was every genuine
 * ODK repository.)
 *
 * <p>Read through {@link OdkYaml}, so quoting, comments and nesting are handled by the code that
 * is already tested for them rather than by a second regex.
 */
public final class OdkBuildSettings {

    /**
     * What a build gets when the project says nothing.
     *
     * <p>The value OntoBoard used unconditionally before it read the file, kept as the default
     * so a project without the key behaves exactly as it did.
     */
    public static final String DEFAULT_ROBOT_JAVA_ARGS = "-Xmx8G";

    private OdkBuildSettings() {
    }

    /**
     * The JVM arguments the project wants ROBOT run with, or the default.
     *
     * @param ontologyDirectory the project's {@code src/ontology}
     */
    public static String robotJavaArgs(File ontologyDirectory) {
        String declared = scalarAt(ontologyDirectory, "robot_java_args");
        return declared == null || declared.trim().isEmpty()
                ? DEFAULT_ROBOT_JAVA_ARGS : declared.trim();
    }

    /** Whether the project asked for labels in the ROBOT report, or null when it did not say. */
    public static Boolean reportUsesLabels(File ontologyDirectory) {
        return flagAt(ontologyDirectory, "robot_report.use_labels");
    }

    /**
     * The severity the project fails its report on - {@code ERROR}, {@code WARN}, {@code INFO} -
     * or null when it does not say.
     */
    public static String reportFailOn(File ontologyDirectory) {
        String declared = scalarAt(ontologyDirectory, "robot_report.fail_on");
        return declared == null || declared.trim().isEmpty()
                ? null : declared.trim().toUpperCase(Locale.ROOT);
    }

    /**
     * Where the project's own terms live, which is what the quality report is about: ODK's
     * {@code --base-iri} values. The {@code namespaces} the configuration lists, or else
     * {@code <uribase>/<ID>_} and {@code <uribase>/<id>}, as ODK's own Makefile has them. Empty -
     * report on everything - when the project turns this off ({@code robot_report.use_base_iris:
     * false}), has a {@code robot_report} block that does not ask for it (ODK's own reading,
     * {@link #reportUsesBaseIris}), or has no configuration to say.
     *
     * <p>Without it the report judged imported terms too. Measured on a project built on BFO
     * 2020, which writes its definitions as {@code skos:definition}: every build listed 33 BFO
     * terms as having no definition. And one that imported two library patterns carrying
     * different copies of an IAO term failed its build on that term - an error in nothing the
     * project wrote or could change, which ODK leaves to the ontology the term comes from.
     */
    public static java.util.List<String> reportBaseIris(File ontologyDirectory) {
        java.util.List<String> bases = new java.util.ArrayList<String>();
        if (!reportUsesBaseIris(ontologyDirectory)) {
            return bases;
        }
        for (int at = 0; ; at++) {
            String namespace = scalarAt(ontologyDirectory, "namespaces[" + at + "]");
            if (namespace == null) {
                break;
            }
            if (!namespace.trim().isEmpty()) {
                bases.add(namespace.trim());
            }
        }
        if (!bases.isEmpty()) {
            return bases;
        }
        String uribase = scalarAt(ontologyDirectory, "uribase");
        String id = scalarAt(ontologyDirectory, "id");
        if (uribase == null || uribase.trim().isEmpty() || id == null || id.trim().isEmpty()) {
            return bases;
        }
        String base = uribase.trim().replaceAll("/+$", "");
        bases.add(base + "/" + id.trim().toUpperCase(Locale.ROOT) + "_");
        bases.add(base + "/" + id.trim());
        return bases;
    }

    /**
     * Whether ODK's report recipe passes {@code --base-iri}: {@code robot_report.use_base_iris},
     * read as ODK reads it (D21, 1.156.0). ODK takes {@code robot_report} as a plain dict: a
     * configuration without the block gets every one of ReportConfig's defaults, use_base_iris
     * TRUE among them; one with the block gets exactly the block, so the template's
     * {@code if project.robot_report.use_base_iris} is false unless the block says it - as the
     * egg's and the pizzeria's do not, and their releases reported on all of the edit file.
     */
    static boolean reportUsesBaseIris(File ontologyDirectory) {
        Boolean said = flagAt(ontologyDirectory, "robot_report.use_base_iris");
        if (said != null) {
            return said.booleanValue();
        }
        return !hasEntry(ontologyDirectory, "robot_report");
    }

    /**
     * ODK's {@code $(OTHER_SRC)}: with {@code use_dosdps}, {@code ../patterns/definitions.owl},
     * then each declared component's {@code components/<filename>} - what {@code $(SRCMERGED)}
     * merges with the edit file, and so what ODK's report reads besides it (D21, 1.156.0). Only the
     * files that exist.
     */
    public static java.util.List<File> otherSources(File ontologyDirectory) {
        java.util.List<File> found = new java.util.ArrayList<File>();
        if (Boolean.TRUE.equals(flagAt(ontologyDirectory, "use_dosdps"))) {
            File definitions = new File(ontologyDirectory, "../patterns/definitions.owl");
            if (definitions.isFile()) {
                found.add(definitions);
            }
        }
        for (int at = 0; hasEntry(ontologyDirectory, "components.products[" + at + "]"); at++) {
            String filename = scalarAt(ontologyDirectory,
                    "components.products[" + at + "].filename");
            File component = filename == null || filename.trim().isEmpty() ? null
                    : new File(new File(ontologyDirectory, "components"), filename.trim());
            if (component != null && component.isFile()) {
                found.add(component);
            }
        }
        return found;
    }

    /** Whether the configuration has anything at this path. False on every failure, as above. */
    static boolean hasEntry(File ontologyDirectory, String path) {
        if (ontologyDirectory == null || !ontologyDirectory.isDirectory()) {
            return false;
        }
        File yaml = yamlIn(ontologyDirectory);
        if (yaml == null) {
            return false;
        }
        try {
            String text = new String(Files.readAllBytes(yaml.toPath()), StandardCharsets.UTF_8);
            for (OdkYaml.Entry entry : OdkYaml.entriesIn(text)) {
                if (path.equals(entry.getPath())) {
                    return true;
                }
            }
            return false;
        } catch (IOException unreadable) {
            return false;
        } catch (RuntimeException notYaml) {
            return false;
        }
    }

    /** Whether the project declares it ships its own report profile. */
    public static Boolean reportHasCustomProfile(File ontologyDirectory) {
        return flagAt(ontologyDirectory, "robot_report.custom_profile");
    }

    /**
     * One scalar, by path, or null.
     *
     * <p>Every failure is a null: no project, no file, unreadable YAML, a duplicate key, the
     * path naming a structure. A build that refused to start because a configuration file had a
     * problem somewhere else in it would be a worse tool than one that used its default.
     */
    static String scalarAt(File ontologyDirectory, String path) {
        if (ontologyDirectory == null || !ontologyDirectory.isDirectory()) {
            return null;
        }
        File yaml = yamlIn(ontologyDirectory);
        if (yaml == null) {
            return null;
        }
        try {
            String text = new String(Files.readAllBytes(yaml.toPath()), StandardCharsets.UTF_8);
            for (OdkYaml.Entry entry : OdkYaml.entriesIn(text)) {
                if (path.equals(entry.getPath())
                        && entry.getEditable() == OdkYaml.Editable.YES) {
                    return entry.getValue();
                }
            }
            return null;
        } catch (IOException unreadable) {
            return null;
        } catch (RuntimeException notYaml) {
            // Includes OdkYaml.UnreadableException: a duplicate key, or not a mapping at all.
            return null;
        }
    }

    /** YAML's booleans, which are not Java's: TRUE, True, true, yes, on. */
    private static Boolean flagAt(File ontologyDirectory, String path) {
        String declared = scalarAt(ontologyDirectory, path);
        if (declared == null) {
            return null;
        }
        String value = declared.trim().toLowerCase(Locale.ROOT);
        if ("true".equals(value) || "yes".equals(value) || "on".equals(value)) {
            return Boolean.TRUE;
        }
        if ("false".equals(value) || "no".equals(value) || "off".equals(value)) {
            return Boolean.FALSE;
        }
        return null;
    }

    /**
     * The project's {@code *-odk.yaml}, or null.
     *
     * <p>By suffix rather than by composing {@code <id>-odk.yaml}, because the id comes from the
     * same file and a project whose id and filename disagree would otherwise read as having no
     * configuration at all. More than one is ambiguous, so neither is chosen.
     */
    public static File yamlIn(File ontologyDirectory) {
        if (ontologyDirectory == null) {
            return null;
        }
        File[] found = ontologyDirectory.listFiles();
        if (found == null) {
            return null;
        }
        File only = null;
        for (File candidate : found) {
            if (candidate.isFile() && candidate.getName().endsWith("-odk.yaml")) {
                if (only != null) {
                    return null;
                }
                only = candidate;
            }
        }
        return only;
    }

    /**
     * Replaces the configuration, but only if it still holds what the caller last read.
     *
     * <p>Two hazards, one method. The file is the one ODK reads for every target, so a lost edit
     * is not a lost edit - it is a build that behaves differently from what somebody is looking
     * at. And a crash or a full disk during a plain write leaves a truncated configuration, which
     * breaks every target at once.
     *
     * <p>So: compare first and refuse, then write through a temporary file <em>in the same
     * directory</em> and move it into place. The directory matters - a move across filesystems is
     * not atomic, and the system temporary directory is frequently on another one.
     *
     * <p>Shared rather than copied. <i>Project configuration…</i> has written the file this way
     * since 1.89.0 and <i>Import terms…</i> needs the same guarantee to add an import product; two
     * implementations of an atomic replace is one that drifts.
     *
     * @param expected the text the caller read, which must still be what is on disk
     * @throws IOException if the file has changed, or cannot be written
     */
    public static void writeIfUnchanged(File yaml, String expected, String updated)
            throws IOException {
        String onDisk = new String(Files.readAllBytes(yaml.toPath()), StandardCharsets.UTF_8);
        if (!onDisk.equals(expected)) {
            throw new IOException(yaml.getName() + " has changed on disk since it was read, so "
                    + "nothing has been written - writing would have discarded that change.");
        }
        File directory = yaml.getAbsoluteFile().getParentFile();
        File temporary = File.createTempFile(yaml.getName(), ".tmp", directory);
        try {
            Files.write(temporary.toPath(), updated.getBytes(StandardCharsets.UTF_8));
            try {
                Files.move(temporary.toPath(), yaml.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException notAtomic) {
                // Some Windows filesystems refuse an atomic replace. A plain replace is still
                // better than writing in place, because the content is already complete on disk.
                Files.move(temporary.toPath(), yaml.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            if (temporary.exists() && !temporary.delete()) {
                temporary.deleteOnExit();
            }
        }
    }
}
