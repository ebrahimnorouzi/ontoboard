package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.odk.DosdpTools;
import java.awt.Component;
import java.util.Collection;
import java.util.Map;
import java.util.function.Supplier;
import javax.swing.JDialog;
import javax.swing.JOptionPane;

/**
 * The offer Build and Release make when OntoBoard's own engine refused for want of DOSDP-Tools:
 * download it and go on - and only then, as the download cures nothing else.
 *
 * <p>When to offer is decided here without a screen ({@link #forBuild}, {@link #forRelease});
 * the dialog is Swing, and the download is {@link GetToolDialog#installDosdpTools}'s.
 */
final class DosdpOffer {

    /** The button that downloads it. */
    static final String DOWNLOAD = "Download DOSDP-Tools " + DosdpTools.VERSION + " ("
            + DosdpTools.DOWNLOAD_SIZE + ") and go on";

    private static final String TEST = "test";

    private DosdpOffer() {
    }

    /**
     * What Build offers the download on, or null: the refusal when nothing runs for want of it,
     * else test's when test - the target the form starts with - is not run for want of it.
     *
     * @param nothingRuns why nothing runs, or null when something does
     * @param refused     the targets the engine does not run, each with its reason
     */
    static String forBuild(String nothingRuns, Map<String, String> refused) {
        if (nothingRuns != null) {
            return DosdpTools.isMissingIn(nothingRuns) ? nothingRuns : null;
        }
        String test = refused.get(TEST);
        return DosdpTools.isMissingIn(test) ? test : null;
    }

    /**
     * The refusal, then what is downloaded and under which licence (G1, 1.156.0): DOSDP-Tools
     * 0.19.3's own LICENSE, at its tag, is the MIT License.
     */
    static String question(String refusal) {
        return refusal + " DOSDP-Tools " + DosdpTools.VERSION + " is open source under the MIT "
                + "License (github.com/INCATools/dosdp-tools); it is downloaded from its "
                + "release page, not bundled with OntoBoard.";
    }

    /** What Release offers the download on, or null: its refusal, when that is the want of it. */
    static String forRelease(String refusal) {
        return DosdpTools.isMissingIn(refusal) ? refusal : null;
    }

    /**
     * Says the refusal and offers the download; true when DOSDP-Tools is installed now, and the
     * engine is to be asked again.
     *
     * @param goesOnWithout whether there is something to go on with without it: the other
     *                      button is then "Not now", else "Cancel"
     */
    static boolean ask(Component parent, String refusal, String title, boolean goesOnWithout) {
        JOptionPane pane = offer(refusal, title, goesOnWithout, ResultDialog.asker(parent),
                ResultContext::knownKeys);
        JDialog dialog = pane.createDialog(parent, title);
        dialog.setVisible(true);
        dialog.dispose();
        return DOWNLOAD.equals(pane.getValue()) && GetToolDialog.installDosdpTools(parent);
    }

    /**
     * The offer: the refusal and the licence, the download and the other button - and between
     * them, where there is an assistant to ask, "Ask the assistant" (N13, 1.158.0): pressed, the
     * offer closes, a no to the download, and the column is asked about the refusal.
     */
    static JOptionPane offer(String refusal, String title, boolean goesOnWithout,
            ResultDialog.Asking asking, Supplier<Collection<String>> keys) {
        JOptionPane pane = new JOptionPane(ReleaseAction.wrapped(question(refusal)),
                JOptionPane.QUESTION_MESSAGE, JOptionPane.DEFAULT_OPTION);
        String other = goesOnWithout ? "Not now" : "Cancel";
        pane.setOptions(asking == null ? new Object[] {DOWNLOAD, other}
                : new Object[] {DOWNLOAD, ResultDialog.askAbout(pane, title, refusal, asking,
                        keys), other});
        pane.setInitialValue(DOWNLOAD);
        return pane;
    }
}
