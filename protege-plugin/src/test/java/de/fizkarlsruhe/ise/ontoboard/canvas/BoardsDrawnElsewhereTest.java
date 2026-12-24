package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.layout.EdgeRouter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Pattern boards drawn in other fonts than this system's - on a Mac, in Helvetica Neue, and here in
 * eight fonts of Windows's - routed again here and held to the rules PatternBoardsTest holds every
 * board to (1.156.0).
 *
 * <p>1.156.0's first macOS run failed two of those rules - on basicplan two lines ran on top of
 * each other for 30px, and on five patterns imported together a line ran through two arrowheads -
 * on boards no system here draws: their boxes and labels are as wide as Helvetica Neue makes them.
 * Drawn here in ten fonts, eight put a line through an arrowhead on that five-pattern board; Segoe
 * UI and DejaVu Sans, which the tests had drawn it in, did not. PatternBoardsTest writes every
 * board as the router was given it, and those boards are kept under
 * {@code src/test/resources/board-replay/}: routed here, they are routed as where they were drawn.
 * {@code fonts/}: that board in the eight fonts. {@code macos/}: basicplan and the five patterns as
 * the second macOS run wrote them, where a change of the router to keep lines off arrowheads ran an
 * arrow 10px beside a lane for 80px. {@code dejavu-sans/}: trajectory as Linux draws it, which a
 * change that would have cured basicplan sent two arrows side by side for 67px on.
 *
 * <p>Their lines only: JGraphX places the labels in the fonts of the system that draws them. A
 * board the router had no time to spare for there is left out - notepattern, which until 1.160.0
 * the clock stopped somewhere different each time. Each is routed here with all the time it needs,
 * and held to the router's steps as PatternBoardsTest holds its own (1.160.0, T1).
 *
 * <p>{@code -Dontoboard.replayDir} reads other folders of such files, separated by {@code ;} -
 * another system's, as a CI job's {@code surefire-reports/board-replay/}, or this one's in another
 * font.
 */
class BoardsDrawnElsewhereTest {

    private static final File FOLDER = new File(System.getProperty("ontoboard.replayDir",
            "src/test/resources/board-replay"));

    @Test
    void boardsDrawnInOtherFontsAreRoutedHereAsCleanlyAsTheRulesSay() throws IOException {
        List<File> files = new ArrayList<File>();
        for (String folder : FOLDER.getPath().split(";")) {
            try (java.util.stream.Stream<java.nio.file.Path> found =
                    Files.walk(new File(folder).toPath())) {
                found.filter(path -> path.toString().endsWith(".tsv")).sorted()
                        .forEach(path -> files.add(path.toFile()));
            }
        }
        assertTrue(!files.isEmpty(), "no boards in " + FOLDER.getAbsolutePath());
        List<String> wrong = new ArrayList<String>();
        int looked = 0;
        int noTimeToSpare = 0;
        for (File file : files) {
            List<String> records = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
            if (!routedWithTimeToSpare(records)) {
                noTimeToSpare++;
                continue;
            }
            looked++;
            ReplayedBoard board = ReplayedBoard.of(records);
            BoardMeasures measured = board.routedHere();
            for (String line : board.unrouted) {
                wrong.add(board.board + ": not routed: " + line);
            }
            // Held to the steps PatternBoardsTest holds its boards to (1.160.0, T1): what these
            // fonts make of a board is what another system's routing of it costs.
            System.out.println(file.getName() + ": " + board.steps + " search steps");
            if (board.steps > PatternBoardsTest.BOARD_STEPS) {
                wrong.add(board.board + " (" + board.system + "): " + board.steps
                        + " search steps, more than " + PatternBoardsTest.BOARD_STEPS);
            }
            List<String> broken = new ArrayList<String>(measured.through);
            if (board.board.contains(" + ") || board.board.startsWith("made up")) {
                // Several patterns, or the made-up board: nothing on top of or beside anything.
                broken.addAll(measured.sharing);
                broken.addAll(measured.beside);
                if (board.board.contains(" + ")) {
                    broken.addAll(measured.throughArrowheads);
                }
            } else if (!PatternBoardsTest.FULL.contains(board.board)
                    && (measured.longestShared > PatternBoardsTest.MOST_SHARED
                            || measured.longestClose > PatternBoardsTest.MOST_CLOSE)) {
                broken.add(measured.summary());
                broken.addAll(measured.sharing);
                broken.addAll(measured.beside);
            }
            for (String one : broken) {
                wrong.add(board.board + " (" + board.system + "): " + one);
            }
        }
        System.out.println(looked + " boards from " + FOLDER.getPath() + " routed here, "
                + noTimeToSpare + " left out as routed there with no time to spare");
        assertTrue(looked > 0);
        assertEquals(new ArrayList<String>(), wrong);
    }

    /** Whether the board's routing there was done in full with half its time to spare. */
    static boolean routedWithTimeToSpare(List<String> records) {
        for (String record : records) {
            String[] f = record.split("\t");
            if ("fullyrouted".equals(f[0])) {
                long millis = Long.parseLong(f[2].split(" ")[0]);
                return Boolean.parseBoolean(f[1]) && millis * 1_000_000L <= EdgeRouter.MOST_TIME / 2;
            }
        }
        return false;
    }
}
