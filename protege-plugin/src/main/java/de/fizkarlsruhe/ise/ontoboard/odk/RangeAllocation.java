package de.fizkarlsruhe.ise.ontoboard.odk;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * A block of identifiers allocated to an editor in a project's ranges file (E1, 1.156.0): the
 * one function behind Project &gt; ID ranges... and the offer made before a project opens, which
 * had been the menu's own, private to it.
 */
public final class RangeAllocation {

    /** ODK's own size for a block, where the project has none to go by. */
    public static final long DEFAULT_BLOCK = 1000;

    private RangeAllocation() {
    }

    /**
     * Adds the editor's block to the ranges file and writes it back - and refuses, writing
     * nothing, where the file says what the replacement would not: a range of the same name,
     * or a line OntoBoard cannot reproduce.
     *
     * @return the ranges as written
     * @throws IOException when the file cannot be read or written
     * @throws IllegalArgumentException with what to do instead, when refused
     */
    public static IdRanges allocate(File rangesFile, String editor, long blockSize)
            throws IOException {
        String original = new String(Files.readAllBytes(rangesFile.toPath()),
                StandardCharsets.UTF_8);
        if (editor == null || editor.trim().isEmpty()) {
            throw new IllegalArgumentException("A block has to belong to somebody. Give the name "
                    + "the editor mints under.");
        }
        IdRanges ranges = IdRanges.parse(original);
        IdRanges.Range existing = ranges.rangeFor(editor);
        if (existing != null) {
            // Not refused outright - a second block for somebody who has exhausted the first is
            // legitimate - but not done by accident either, since the usual cause is a name typed
            // slightly differently from the one already there.
            throw new IllegalArgumentException("'" + editor + "' already has " + existing
                    + ". If that block is exhausted, allocate a second one by editing "
                    + rangesFile.getName() + " directly; if you meant a different person, check "
                    + "the spelling - the existing owners are " + ranges.owners() + ".");
        }
        // Throws, with the reason, where the block would overlap one already there.
        IdRanges updated = ranges.withRangeFor(editor, blockSize);
        // Nothing is overwritten until the replacement is shown to contain everything the
        // original did. IdRanges renders from a fixed template, so a declaration it has no field
        // for would simply not be in the output - and allocating a range is not an operation
        // anybody expects to delete a line from their file. Measured on a real project before
        // this existed: one lost declaration, silently.
        String replacement = updated.toManchester();
        List<String> lost = IdRanges.whatWouldBeLost(original, replacement);
        if (!lost.isEmpty()) {
            throw new IllegalArgumentException("Allocating this range would drop " + lost.size()
                    + (lost.size() == 1 ? " line" : " lines") + " from " + rangesFile.getName()
                    + " that OntoBoard cannot reproduce: " + quoted(lost) + ". Nothing has been "
                    + "written. Add the range by hand, or remove the line if it is no longer "
                    + "needed.");
        }
        Files.write(rangesFile.toPath(), replacement.getBytes(StandardCharsets.UTF_8));
        return updated;
    }

    /** The size of the blocks this project already uses, so everybody gets the same allowance. */
    public static long suggestedBlockSize(File rangesFile) {
        try {
            IdRanges ranges = IdRanges.parse(new String(Files.readAllBytes(rangesFile.toPath()),
                    StandardCharsets.UTF_8));
            for (IdRanges.Range range : ranges.getRanges()) {
                long size = range.getUpper() - range.getLower() + 1;
                if (size > 0) {
                    return size;
                }
            }
        } catch (IOException | RuntimeException notRanges) {
            return DEFAULT_BLOCK;
        }
        return DEFAULT_BLOCK;
    }

    /** The lost lines, quoted, for a refusal a person can act on. */
    private static String quoted(List<String> lines) {
        StringBuilder joined = new StringBuilder();
        for (String line : lines) {
            if (joined.length() > 0) {
                joined.append("; ");
            }
            joined.append('"').append(line).append('"');
        }
        return joined.toString();
    }
}
